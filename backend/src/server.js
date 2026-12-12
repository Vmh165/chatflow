require("dotenv").config();

const express = require("express");
const http = require("http");
const { Server } = require("socket.io");
const initializeSocket = require("./socket/chatSocket");
const cors = require("cors");
const helmet = require("helmet");
const prisma = require("./config/prisma");

const authRoutes = require("./routes/authRoutes");
const userRoutes = require("./routes/userRoutes");
const friendRoutes = require("./routes/friendRoutes");
const chatRoutes = require("./routes/chatRoutes");
const notificationRoutes = require("./routes/notificationRoutes");
const callRoutes = require("./routes/callRoutes");

const allowedOrigins = (process.env.CORS_ORIGINS || "http://localhost:3000")
  .split(",").map(origin => origin.trim()).filter(Boolean);
const corsOptions = {
  origin(origin, callback) {
    if (!origin || allowedOrigins.includes(origin)) return callback(null, true);
    return callback(new Error("Origin không được phép."));
  },
  methods: ["GET", "POST", "PATCH", "DELETE", "OPTIONS"],
  credentials: true
};
const isAllowedSocketOrigin = origin => !origin || allowedOrigins.includes(origin);

const app = express();
const trustedProxyValue = process.env.TRUSTED_PROXY_ADDRESSES;
const trustedProxyAddresses = trustedProxyValue === undefined
  ? []
  : trustedProxyValue.split(",").map(address => address.trim()).filter(Boolean);
if (trustedProxyAddresses.length) app.set("trust proxy", trustedProxyAddresses);

app.use(helmet());
app.use(cors(corsOptions));
app.use(express.json({ limit: "1mb" }));

app.get("/", (req, res) => {
  res.json({ message: "ChatFlow API is running." });
});

app.get("/livez", (_req, res) => res.json({ status: "OK" }));

const readiness = async (req, res) => {
  try {
    await prisma.$queryRaw`SELECT 1`;
    const missingRequirements = await getMissingSchemaRequirements();
    if (missingRequirements.length) {
      return res.status(503).json({
        status: "ERROR",
        database: "Connected",
        schema: "Outdated",
        missingRequirements
      });
    }

    res.json({
      status: "OK",
      database: "Connected",
      schema: "Ready"
    });
  } catch (error) {
    res.status(req.path === "/readyz" ? 503 : 500).json({
      status: "ERROR",
      database: "Disconnected"
    });
  }
};

app.get("/health", readiness);
app.get("/readyz", readiness);

app.use("/api/auth", authRoutes);
app.use("/api/users", userRoutes);
app.use("/api/friends", friendRoutes);
app.use("/api/chat", chatRoutes);
app.use("/api/notifications", notificationRoutes);
app.use("/api/call", callRoutes);

app.use((error, req, res, next) => {
  if (res.headersSent) return next(error);
  if (error?.type === "entity.too.large") {
    return res.status(413).json({ message: "Nội dung yêu cầu vượt quá giới hạn." });
  }
  if (error?.type === "entity.parse.failed") {
    return res.status(400).json({ message: "JSON yêu cầu không hợp lệ." });
  }
  if (error?.message === "Origin không được phép.") {
    return res.status(403).json({ message: "Origin không được phép." });
  }
  console.error("Unhandled request error:", error?.type || error?.code || "internal");
  return res.status(500).json({ message: "Lỗi máy chủ." });
});

const PORT = process.env.PORT || 3000;
const HOST = process.env.HOST || "0.0.0.0";

async function getMissingSchemaRequirements() {
  const missingColumns = await prisma.$queryRaw`
    SELECT expected.table_name || '.' || expected.column_name AS requirement
    FROM (VALUES
      ('User', 'lastSeenAt'),
      ('User', 'bio'),
      ('User', 'phoneNumber'),
      ('Message', 'pinnedAt'),
      ('Message', 'clientMessageId'),
      ('Notification', 'eventKey')
    ) AS expected(table_name, column_name)
    LEFT JOIN information_schema.columns actual
      ON actual.table_schema = current_schema()
      AND actual.table_name = expected.table_name
      AND actual.column_name = expected.column_name
    WHERE actual.column_name IS NULL
  `;
  const missingEnumValues = await prisma.$queryRaw`
    SELECT expected.enum_name || '.' || expected.enum_value AS requirement
    FROM (VALUES
      ('UserStatus', 'ONLINE'),
      ('UserStatus', 'OFFLINE'),
      ('UserStatus', 'BUSY'),
      ('FriendRequestStatus', 'PENDING'),
      ('FriendRequestStatus', 'ACCEPTED'),
      ('FriendRequestStatus', 'REJECTED'),
      ('FriendRequestStatus', 'CANCELLED'),
      ('ConversationType', 'DIRECT'),
      ('ConversationType', 'GROUP'),
      ('MemberRole', 'OWNER'),
      ('MemberRole', 'DEPUTY'),
      ('MemberRole', 'MEMBER'),
      ('GroupRequestStatus', 'PENDING'),
      ('GroupRequestStatus', 'APPROVED'),
      ('GroupRequestStatus', 'REJECTED'),
      ('GroupRequestStatus', 'CANCELLED'),
      ('MessageStatus', 'SENT'),
      ('MessageStatus', 'DELETED'),
      ('ReceiptStatus', 'SENT'),
      ('ReceiptStatus', 'DELIVERED'),
      ('ReceiptStatus', 'READ'),
      ('NotificationType', 'FRIEND_REQUEST'),
      ('NotificationType', 'FRIEND_ACCEPTED'),
      ('NotificationType', 'FRIEND_REQUEST_REJECTED'),
      ('NotificationType', 'FRIEND_REQUEST_CANCELLED'),
      ('NotificationType', 'NEW_MESSAGE'),
      ('NotificationType', 'GROUP_INVITATION'),
      ('NotificationType', 'GROUP_JOIN_REQUEST'),
      ('NotificationType', 'GROUP_MEMBER_ADDED'),
      ('NotificationType', 'GROUP_MEMBER_REMOVED'),
      ('NotificationType', 'GROUP_ROLE_CHANGED'),
      ('CallLogStatus', 'COMPLETED'),
      ('CallLogStatus', 'MISSED'),
      ('CallLogStatus', 'REJECTED'),
      ('CallLogStatus', 'CANCELLED'),
      ('CallLogStatus', 'INTERRUPTED')
    ) AS expected(enum_name, enum_value)
    LEFT JOIN pg_type enum_type ON enum_type.typname = expected.enum_name
    LEFT JOIN pg_namespace enum_schema ON enum_schema.oid = enum_type.typnamespace
      AND enum_schema.nspname = current_schema()
    LEFT JOIN pg_enum enum_value ON enum_value.enumtypid = enum_type.oid
      AND enum_value.enumlabel = expected.enum_value
    WHERE enum_schema.oid IS NULL OR enum_value.enumlabel IS NULL
  `;
  const missingIndexes = await prisma.$queryRaw`
    SELECT expected.index_name AS requirement
    FROM (VALUES
      ('Message_senderId_conversationId_clientMessageId_key'),
      ('Notification_eventKey_key'),
      ('CallLog_callId_key')
    ) AS expected(index_name)
    WHERE to_regclass(format('%I.%I', current_schema(), expected.index_name)) IS NULL
  `;
  return [...missingColumns, ...missingEnumValues, ...missingIndexes].map(item => item.requirement);
}

// Tạo HTTP server dùng chung cho Express và Socket.IO
const httpServer = http.createServer(app);

// Khởi tạo Socket.IO
const io = new Server(httpServer, {
  cors: corsOptions,
  allowRequest: (request, callback) => {
    const origin = request.headers.origin;
    callback(null, isAllowedSocketOrigin(origin));
  }
});

// Cho phép các controller REST sử dụng Socket.IO
app.set("io", io);

// Khởi tạo xác thực và các sự kiện Socket.IO
initializeSocket(io);

const shutdown = async () => {
  console.log("Đang đóng ChatFlow server...");
  await new Promise(resolve => io.close(resolve));
  await prisma.$disconnect();
  process.exit(0);
};

async function start() {
  if (!process.env.JWT_SECRET || process.env.JWT_SECRET.length < 32) {
    throw new Error("JWT_SECRET must be configured with at least 32 characters.");
  }
  if (process.env.NODE_ENV === "production" && (!process.env.CORS_ORIGINS || allowedOrigins.includes("*"))) {
    throw new Error("CORS_ORIGINS must explicitly list production frontend origins.");
  }
  if (trustedProxyValue !== undefined && (!trustedProxyAddresses.length || trustedProxyAddresses.some(address => ["*", "true"].includes(address.toLowerCase())))) {
    throw new Error("TRUSTED_PROXY_ADDRESSES must list explicit trusted proxy IPs or CIDRs.");
  }
  const missingSchemaRequirements = await getMissingSchemaRequirements();
  if (missingSchemaRequirements.length) {
    throw new Error(`Database schema is outdated; required migrations are missing (${missingSchemaRequirements.join(", ")}).`);
  }
  // Process-local presence tracking assumes one server instance.
  await prisma.user.updateMany({ where: { status: "ONLINE" }, data: { status: "OFFLINE", lastSeenAt: new Date() } });
  httpServer.listen(PORT, HOST, () => {
    console.log(`ChatFlow API running on port ${PORT}`);
    console.log("ChatFlow Socket.IO is ready.");
  });
  httpServer.on("error", error => {
    console.error("HTTP server startup error:", error?.code || "internal");
    process.exitCode = 1;
  });
  process.on("SIGINT", shutdown);
  process.on("SIGTERM", shutdown);
  return httpServer;
}

if (require.main === module) {
  start().catch(async error => {
    console.error("Server startup failed:", error?.code || "configuration/database error");
    await prisma.$disconnect().catch(() => {});
    process.exitCode = 1;
  });
}

module.exports = { app, io, httpServer, start, shutdown, isAllowedSocketOrigin, getMissingSchemaRequirements };
