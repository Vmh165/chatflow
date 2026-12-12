const jwt = require("jsonwebtoken");
const fs = require("node:fs");
const path = require("node:path");
const prisma = require("../config/prisma");
const { createNotification } = require("../services/notifications");
const { registerCallHandlers, handleCallDisconnect } = require("./callSocket");
const uploadDir = path.resolve(__dirname, "../../uploads");

const onlineUsers = new Map();
const socketRateBuckets = new Map();

function socketRateLimited(userId, event, max, windowMs = 60_000) {
  let userBuckets = socketRateBuckets.get(userId);
  if (!userBuckets) {
    userBuckets = new Map();
    socketRateBuckets.set(userId, userBuckets);
  }
  const now = Date.now();
  let bucket = userBuckets.get(event);
  if (!bucket || now - bucket.startedAt >= windowMs) {
    bucket = { startedAt: now, count: 0 };
    userBuckets.set(event, bucket);
  }
  if (bucket.count >= max) return true;
  bucket.count += 1;
  return false;
}

async function acknowledgeSocketMessageConflict(error, { userId, conversationId, clientMessageId, callback }) {
  if (error?.code !== "P2002" || typeof clientMessageId !== "string" || !clientMessageId.trim()) return false;
  try {
    const message = await prisma.message.findFirst({
      where: { senderId: userId, conversationId, clientMessageId: clientMessageId.trim() },
      include: {
        sender: { select: { id: true, username: true, displayName: true, avatarUrl: true } },
        receipts: true,
        replyTo: { select: { id: true, content: true, senderId: true, status: true, deletedAt: true } }
      }
    });
    if (!message) return false;
    callback?.({ success: true, message, duplicate: true });
    return true;
  } catch {
    return false;
  }
}

function initializeSocket(io) {
  io.use(async (socket, next) => {
    try {
      const token = socket.handshake.auth?.token;

      if (!token) {
        return next(new Error("Chưa cung cấp token."));
      }

      const decoded = jwt.verify(token, process.env.JWT_SECRET);

      const user = await prisma.user.findUnique({
        where: { id: decoded.userId },
        select: { id: true, username: true }
      });

      if (!user) {
        return next(new Error("Tài khoản không tồn tại."));
      }

      socket.user = user;
      next();
    } catch {
      next(new Error("Token không hợp lệ hoặc đã hết hạn."));
    }
  });

  io.on("connection", async (socket) => {
    const userId = socket.user.id;
console.log("[SOCKET CONNECT]", {
  userId,
  socketId: socket.id,
  onlineCount: (onlineUsers.get(userId) || 0) + 1
});
    let connectionActive = true;

    const count = onlineUsers.get(userId) || 0;
    onlineUsers.set(userId, count + 1);
    socket.join(`user:${userId}`);
    registerCallHandlers(io, socket, { onlineUsers, socketRateLimited });

    const typingConversations = new Set();

    socket.on("join_conversation", async (data = {}, callback) => {
      try {
        if (socketRateLimited(userId, "join_conversation", 120)) return callback?.({ success: false, message: "Thao tác quá nhanh." });
        const { conversationId } = data || {};
        if (typeof conversationId !== "string" || !conversationId) return callback?.({ success: false, message: "Dữ liệu không hợp lệ." });
        const member = await prisma.conversationMember.findUnique({
          where: {
            conversationId_userId: {
              conversationId,
              userId
            }
          }
        });

        if (!member) {
          return callback?.({
            success: false,
            message: "Bạn không thuộc cuộc trò chuyện này."
          });
        }

        socket.join(`conversation:${conversationId}`);

        callback?.({ success: true });
      } catch {
        callback?.({ success: false, message: "Lỗi máy chủ." });
      }
    });

    socket.on("leave_conversation", async (data = {}, callback) => {
      try {
        if (socketRateLimited(userId, "leave_conversation", 120)) return callback?.({ success: false, message: "Thao tác quá nhanh." });
        const { conversationId } = data || {};
        if (typeof conversationId !== "string") return callback?.({ success: false, message: "Dữ liệu không hợp lệ." });
        const member = await prisma.conversationMember.findUnique({ where: { conversationId_userId: { conversationId, userId } }, select: { id: true } });
        if (!member) return callback?.({ success: false, message: "Không có quyền truy cập." });
        if (typingConversations.delete(conversationId)) {
          socket.to(`conversation:${conversationId}`).emit("typing", { conversationId, userId, isTyping: false });
        }
        socket.leave(`conversation:${conversationId}`);
        callback?.({ success: true });
      } catch {
        callback?.({ success: false, message: "Lỗi máy chủ." });
      }
    });

    let lastTypingAt = 0;
    socket.on("typing", async (data = {}, callback) => {
      try {
        if (socketRateLimited(userId, "typing", 90)) return callback?.({ success: false, message: "Thao tác quá nhanh." });
        const { conversationId, isTyping } = data || {};
        if (typeof conversationId !== "string" || typeof isTyping !== "boolean") return callback?.({ success: false, message: "Dữ liệu không hợp lệ." });
        const now = Date.now();
        if (isTyping && now - lastTypingAt < 750) return callback?.({ success: false, message: "Thao tác quá nhanh." });
        const member = await prisma.conversationMember.findUnique({ where: { conversationId_userId: { conversationId, userId } }, select: { id: true } });
        if (!member) return callback?.({ success: false, message: "Không có quyền truy cập." });
        if (isTyping) { typingConversations.add(conversationId); lastTypingAt = now; }
        else typingConversations.delete(conversationId);
        socket.to(`conversation:${conversationId}`).emit("typing", { conversationId, userId, isTyping });
        callback?.({ success: true });
      } catch {
        callback?.({ success: false, message: "Lỗi máy chủ." });
      }
    });


    // Người nhận xác nhận thiết bị đã nhận tin nhắn
    socket.on("message_delivered", async (data, callback) => {
      try {
        if (socketRateLimited(userId, "message_delivered", 120)) return callback?.({ success: false, message: "Thao tác quá nhanh." });
        const { conversationId, messageIds } = data || {};

        if (typeof conversationId !== "string" || !conversationId || !Array.isArray(messageIds) ||
            messageIds.length === 0 || messageIds.length > 100 || messageIds.some(id => typeof id !== "string" || !id)) {
          return callback?.({ success: false, message: "Dữ liệu không hợp lệ." });
        }

        const member = await prisma.conversationMember.findUnique({
          where: {
            conversationId_userId: { conversationId, userId }
          }
        });

        if (!member) {
          return callback?.({ success: false, message: "Không có quyền truy cập." });
        }
        socket.join(`conversation:${conversationId}`);

        const now = new Date();

        const result = await prisma.messageReceipt.updateMany({
          where: {
            userId,
            status: "SENT",
            messageId: { in: messageIds },
            message: {
              conversationId,
              senderId: { not: userId }
            }
          },
          data: {
            status: "DELIVERED",
            deliveredAt: now
          }
        });

        const receipts = await prisma.messageReceipt.findMany({
          where: {
            userId,
            messageId: { in: messageIds },
            message: { conversationId }
          }
        });

        const senderIds = await prisma.message.findMany({
          where: { id: { in: messageIds }, conversationId },
          select: { senderId: true },
          distinct: ["senderId"]
        });

        for (const sender of senderIds) {
          io.to(`user:${sender.senderId}`).emit("message_delivery_updated", {
            conversationId,
            userId,
            receipts
          });
        }
        io.to(`user:${userId}`).emit("message_delivery_updated", { conversationId, userId, receipts });

        callback?.({ success: true, updatedCount: result.count });
      } catch (error) {
        console.error("message_delivered:", error?.code || "internal");
        callback?.({ success: false, message: "Lỗi máy chủ." });
      }
    });

    // Người nhận mở cuộc trò chuyện và xác nhận đã đọc
    socket.on("mark_messages_read", async (data, callback) => {
      try {
        if (socketRateLimited(userId, "mark_messages_read", 120)) return callback?.({ success: false, message: "Thao tác quá nhanh." });
        const { conversationId, messageIds } = data || {};

        if (typeof conversationId !== "string" || !conversationId) {
          return callback?.({ success: false, message: "Thiếu conversationId." });
        }

        if (messageIds !== undefined &&
            (!Array.isArray(messageIds) || messageIds.length > 100 || messageIds.some(id => typeof id !== "string" || !id))) {
          return callback?.({ success: false, message: "Danh sách tin nhắn không hợp lệ." });
        }

        const member = await prisma.conversationMember.findUnique({
          where: {
            conversationId_userId: { conversationId, userId }
          }
        });

        if (!member) {
          return callback?.({ success: false, message: "Không có quyền truy cập." });
        }
        socket.join(`conversation:${conversationId}`);

        const now = new Date();

        let targetMessageIds = Array.isArray(messageIds) && messageIds.length > 0
          ? messageIds
          : null;

        if (!targetMessageIds) {
          const pendingReceipts = await prisma.messageReceipt.findMany({
            where: {
              userId,
              status: { in: ["SENT", "DELIVERED"] },
              message: {
                conversationId,
                senderId: { not: userId },
                deletedAt: null
              }
            },
            select: { messageId: true }
          });

          targetMessageIds = pendingReceipts.map(item => item.messageId);
        }

        const result = await prisma.messageReceipt.updateMany({
          where: {
            userId,
            messageId: { in: targetMessageIds },
            status: { in: ["SENT", "DELIVERED"] },
            message: {
              conversationId,
              senderId: { not: userId },
              deletedAt: null
            }
          },
          data: {
            status: "READ",
            readAt: now,
            deliveredAt: now
          }
        });

        await prisma.conversationMember.update({
          where: {
            conversationId_userId: { conversationId, userId }
          },
          data: { lastReadAt: now }
        });

        const readReceipts = await prisma.messageReceipt.findMany({
          where: { userId, status: "READ", readAt: now, message: { conversationId } },
          select: { messageId: true }
        });

        io.to(`conversation:${conversationId}`).emit("message_read", {
          conversationId,
          userId,
          messageIds: readReceipts.map(receipt => receipt.messageId),
          readAt: now
        });

        callback?.({ success: true, updatedCount: result.count, readAt: now });
      } catch (error) {
        console.error("mark_messages_read:", error?.code || "internal");
        callback?.({ success: false, message: "Lỗi máy chủ." });
      }
    });


    // Sửa tin nhắn qua Socket.IO
    socket.on("edit_message", async (data, callback) => {
      try {
        if (socketRateLimited(userId, "edit_message", 60)) return callback?.({ success: false, message: "Thao tác quá nhanh." });
        const { conversationId, messageId, content } = data || {};
        const cleanContent = typeof content === "string" ? content.trim() : "";

        if (typeof conversationId !== "string" || !conversationId || typeof messageId !== "string" || !messageId || !cleanContent || cleanContent.length > 10_000) {
          return callback?.({ success: false, message: "Dữ liệu không hợp lệ." });
        }

        const member = await prisma.conversationMember.findUnique({
          where: {
            conversationId_userId: { conversationId, userId }
          }
        });

        if (!member) {
          return callback?.({ success: false, message: "Không có quyền truy cập." });
        }
        socket.join(`conversation:${conversationId}`);

        const message = await prisma.message.findFirst({
          where: {
            id: messageId,
            conversationId,
            senderId: userId,
            deletedAt: null
          }
        });

        if (!message) {
          return callback?.({
            success: false,
            message: "Không tìm thấy tin nhắn hoặc bạn không có quyền sửa."
          });
        }

        const updated = await prisma.message.update({
          where: { id: messageId },
          data: { content: cleanContent },
          include: {
            sender: {
              select: { id: true, username: true, displayName: true, avatarUrl: true }
            },
            receipts: true
          }
        });

        io.to(`conversation:${conversationId}`).emit("message_edited", {
          conversationId,
          message: updated
        });

        callback?.({ success: true, message: updated });
      } catch (error) {
        console.error("edit_message:", error?.code || "internal");
        callback?.({ success: false, message: "Lỗi máy chủ." });
      }
    });

    // Thu hồi tin nhắn qua Socket.IO
    socket.on("recall_message", async (data, callback) => {
      try {
        if (socketRateLimited(userId, "recall_message", 30)) return callback?.({ success: false, message: "Thao tác quá nhanh." });
        const { conversationId, messageId } = data || {};

        if (typeof conversationId !== "string" || !conversationId || typeof messageId !== "string" || !messageId) {
          return callback?.({ success: false, message: "Dữ liệu không hợp lệ." });
        }

        const member = await prisma.conversationMember.findUnique({
          where: {
            conversationId_userId: { conversationId, userId }
          }
        });

        if (!member) {
          return callback?.({ success: false, message: "Không có quyền truy cập." });
        }
        socket.join(`conversation:${conversationId}`);

        const message = await prisma.message.findFirst({
          where: {
            id: messageId,
            conversationId,
            senderId: userId,
            deletedAt: null
          }
        });

        if (!message) {
          return callback?.({
            success: false,
            message: "Không tìm thấy tin nhắn hoặc bạn không có quyền thu hồi."
          });
        }

        const now = new Date();
        await prisma.message.update({
          where: { id: messageId },
          data: {
            content: "",
            attachmentUrl: null,
            attachmentType: null,
            status: "DELETED",
            deletedAt: now,
            pinnedAt: null
          }
        });
        if (message.attachmentUrl && path.basename(message.attachmentUrl) === message.attachmentUrl) {
          await fs.promises.unlink(path.join(uploadDir, message.attachmentUrl)).catch(() => {});
        }

        const payload = {
          conversationId,
          messageId,
          senderId: userId,
          status: "DELETED",
          deletedAt: now
        };

        io.to(`conversation:${conversationId}`).emit("message_recalled", payload);
        callback?.({ success: true, ...payload });
      } catch (error) {
        console.error("recall_message:", error?.code || "internal");
        callback?.({ success: false, message: "Lỗi máy chủ." });
      }
    });

    socket.on("send_message", async (data, callback) => {
      try {
        if (socketRateLimited(userId, "send_message", 30)) return callback?.({ success: false, message: "Thao tác quá nhanh." });
        const {
          conversationId,
          content,
          attachmentUrl,
          attachmentType,
          replyToId,
          clientMessageId
        } = data || {};

        const cleanContent =
          typeof content === "string" ? content.trim() : "";

        if (typeof conversationId !== "string" || !conversationId || !cleanContent || cleanContent.length > 10_000 || attachmentUrl || attachmentType || (replyToId !== undefined && typeof replyToId !== "string") || (clientMessageId !== undefined && (typeof clientMessageId !== "string" || !clientMessageId.trim() || clientMessageId.length > 128))) {
          return callback?.({
            success: false,
            message: "Nội dung tin nhắn không hợp lệ."
          });
        }

        const member = await prisma.conversationMember.findUnique({
          where: {
            conversationId_userId: {
              conversationId,
              userId
            }
          }
        });

        if (!member) {
          return callback?.({
            success: false,
            message: "Bạn không thuộc cuộc trò chuyện này."
          });
        }
        socket.join(`conversation:${conversationId}`);

        const convInfo = typeof prisma.conversation?.findUnique === "function"
          ? await prisma.conversation.findUnique({
              where: { id: conversationId },
              select: { type: true, members: { select: { userId: true } } }
            })
          : null;

        if (convInfo?.type === "DIRECT") {
          const other = convInfo.members?.find(m => m.userId !== userId);
          if (other && typeof prisma.block?.findFirst === "function") {
            const isBlocked = await prisma.block.findFirst({
              where: {
                OR: [
                  { blockerId: userId, blockedId: other.userId },
                  { blockerId: other.userId, blockedId: userId }
                ]
              }
            });
            if (isBlocked) {
              return callback?.({
                success: false,
                code: "USER_BLOCKED",
                message: "Không thể gửi tin nhắn do người dùng đã bị chặn."
              });
            }
          }
        }

        if (replyToId) {
          const parent = await prisma.message.findFirst({
            where: {
              id: replyToId,
              conversationId
            }
          });

          if (!parent) {
            return callback?.({
              success: false,
              message: "Tin nhắn trả lời không hợp lệ."
            });
          }
        }

        if (clientMessageId) {
          const previous = await prisma.message.findFirst({
            where: { senderId: userId, conversationId, clientMessageId: clientMessageId.trim() },
            include: {
              sender: { select: { id: true, username: true, displayName: true, avatarUrl: true } },
              receipts: true,
              replyTo: { select: { id: true, content: true, senderId: true, status: true, deletedAt: true } }
            }
          });
          if (previous) return callback?.({ success: true, message: previous, duplicate: true });
        }

        const recipients = await prisma.conversationMember.findMany({
          where: {
            conversationId,
            userId: { not: userId }
          },
          select: { userId: true }
        });

        const message = await prisma.$transaction(async tx => {
          const created = await tx.message.create({
            data: {
              conversationId,
              senderId: userId,
              content: cleanContent,
              attachmentUrl: attachmentUrl || null,
              attachmentType: attachmentType || null,
              replyToId: replyToId || null,
              ...(clientMessageId ? { clientMessageId: clientMessageId.trim() } : {}),
              receipts: {
                create: recipients.map(recipient => ({
                  userId: recipient.userId,
                  status: "SENT",
                  deliveredAt: null
                }))
              }
            },
            include: {
              sender: {
                select: {
                  id: true,
                  username: true,
                  displayName: true,
                  avatarUrl: true
                }
              },
              receipts: true,
              replyTo: {
                select: {
                  id: true,
                  content: true,
                  senderId: true,
                  status: true,
                  deletedAt: true
                }
              }
            }
          });
          await tx.conversation.update({
            where: { id: conversationId },
            data: { updatedAt: new Date() }
          });
          return created;
        });

        for (const recipient of recipients) io.in(`user:${recipient.userId}`).socketsJoin(`conversation:${conversationId}`);
        io.to(`conversation:${conversationId}`).emit(
          "new_message",
          message
        );

        await Promise.allSettled(message.receipts.map(async receipt => {
          const notification = await createNotification({
            recipientId: receipt.userId, actorId: userId, conversationId,
            type: "NEW_MESSAGE", title: "Tin nhắn mới", body: "Bạn nhận được tin nhắn mới.",
            eventKey: `message:${message.id}:${receipt.userId}`
          });
          if (notification) io.to(`user:${receipt.userId}`).emit("notification_new", notification);
        }));

        callback?.({ success: true, message });
      } catch (error) {
        const { conversationId, clientMessageId } = data || {};
        if (await acknowledgeSocketMessageConflict(error, { userId, conversationId, clientMessageId, callback })) return;
        console.error("Socket send_message:", error?.code || "internal");
        callback?.({
          success: false,
          message: "Không gửi được tin nhắn."
        });
      }
    });

    socket.on("disconnect", async () => {
      connectionActive = false;
      handleCallDisconnect(io, socket, { onlineUsers });
      for (const conversationId of typingConversations) {
        socket.to(`conversation:${conversationId}`).emit("typing", { conversationId, userId, isTyping: false });
      }
      const remaining = (onlineUsers.get(userId) || 1) - 1;

      if (remaining > 0) {
        onlineUsers.set(userId, remaining);
        return;
      }

      onlineUsers.delete(userId);
      socketRateBuckets.delete(userId);

      const lastSeenAt = new Date();

      await prisma.user.updateMany({
        where: { id: userId, status: { not: "BUSY" } },
        data: { status: "OFFLINE", lastSeenAt }
      });
      if (onlineUsers.get(userId)) {
        await prisma.user.updateMany({
          where: { id: userId, status: { not: "BUSY" } },
          data: { status: "ONLINE", lastSeenAt: null }
        });
        return;
      }
      const currentUser = await prisma.user.findUnique({ where: { id: userId }, select: { status: true } });
      const status = currentUser?.status || "OFFLINE";
      const memberships = await prisma.conversationMember.findMany({ where: { userId }, select: { conversationId: true } });
      if (onlineUsers.get(userId)) {
        await prisma.user.updateMany({
          where: { id: userId, status: { not: "BUSY" } },
          data: { status: "ONLINE", lastSeenAt: null }
        });
        return;
      }
      for (const item of memberships) io.to(`conversation:${item.conversationId}`).emit("user_status", {
        userId, status, ...(status === "OFFLINE" ? { lastSeenAt } : {})
      });
    });

    (async () => {
      if (!connectionActive) return;
      await prisma.user.updateMany({
        where: { id: userId, status: { not: "BUSY" } },
        data: { status: "ONLINE", lastSeenAt: null }
      });
      const currentUser = await prisma.user.findUnique({ where: { id: userId }, select: { status: true } });
      if (!connectionActive || !(onlineUsers.get(userId) || 0)) {
        if (!(onlineUsers.get(userId) || 0)) await prisma.user.updateMany({
          where: { id: userId, status: { not: "BUSY" } },
          data: { status: "OFFLINE", lastSeenAt: new Date() }
        });
        return;
      }
      const memberships = await prisma.conversationMember.findMany({ where: { userId }, select: { conversationId: true } });
      if (!connectionActive || !(onlineUsers.get(userId) || 0)) {
        if (!(onlineUsers.get(userId) || 0)) await prisma.user.updateMany({
          where: { id: userId, status: { not: "BUSY" } },
          data: { status: "OFFLINE", lastSeenAt: new Date() }
        });
        return;
      }
      memberships.forEach(({ conversationId }) => socket.join(`conversation:${conversationId}`));
      const status = currentUser?.status || "ONLINE";
      for (const item of memberships) io.to(`conversation:${item.conversationId}`).emit("user_status", { userId, status });
    })().catch(error => console.error("presence initialization:", error?.code || "internal"));
  });
}

module.exports = initializeSocket;
module.exports.onlineUsers = onlineUsers;
module.exports.socketRateLimited = socketRateLimited;
module.exports.acknowledgeSocketMessageConflict = acknowledgeSocketMessageConflict;
