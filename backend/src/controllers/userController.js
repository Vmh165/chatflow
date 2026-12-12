const prisma = require("../config/prisma");
const fs = require("node:fs/promises");
const path = require("node:path");
const { uploadDir } = require("../middleware/upload");

const meSelect = {
  id: true,
  username: true,
  email: true,
  displayName: true,
  avatarUrl: true,
  bio: true,
  phoneNumber: true,
  status: true,
  lastSeenAt: true,
  createdAt: true,
  updatedAt: true
};

function avatarFilenameForUser(avatarUrl, userId) {
  if (typeof avatarUrl !== "string") return null;
  const prefix = `/api/users/${userId}/avatar/`;
  if (!avatarUrl.startsWith(prefix)) return null;
  const filename = avatarUrl.slice(prefix.length);
  return /^[0-9a-f-]{36}\.(jpg|jpeg|png|gif|webp)$/.test(filename) ? filename : null;
}

async function removeStoredAvatar(userId, avatarUrl) {
  const filename = avatarFilenameForUser(avatarUrl, userId);
  if (filename) await fs.unlink(path.join(uploadDir, filename)).catch(() => {});
}

const getMe = async (req, res) => {
  try {
    const user = await prisma.user.findUnique({ where: { id: req.user.id }, select: meSelect });
    if (!user) return res.status(401).json({ code: "UNAUTHENTICATED", message: "Phiên đăng nhập không còn hợp lệ." });
    return res.json({ user });
  } catch (error) {
    console.error("Get profile error:", error?.code || "internal");
    return res.status(500).json({ code: "INTERNAL_ERROR", message: "Không thể tải hồ sơ." });
  }
};

const updateMe = async (req, res) => {
  const body = req.body || {};
  const allowed = new Set(["displayName", "avatarUrl", "bio", "phoneNumber"]);
  if (!body || typeof body !== "object" || Array.isArray(body) || Object.keys(body).some(key => !allowed.has(key))) {
    return res.status(400).json({ code: "VALIDATION_ERROR", message: "Profile chứa trường không được hỗ trợ." });
  }
  const data = {};
  if (Object.hasOwn(body, "displayName")) {
    if (typeof body.displayName !== "string" || !body.displayName.trim() || body.displayName.trim().length > 80) {
      return res.status(400).json({ code: "VALIDATION_ERROR", message: "displayName phải có từ 1 đến 80 ký tự." });
    }
    data.displayName = body.displayName.trim();
  }
  if (Object.hasOwn(body, "avatarUrl")) {
    if (body.avatarUrl !== null && (typeof body.avatarUrl !== "string" || body.avatarUrl.length > 2048 || !/^https:\/\//i.test(body.avatarUrl))) {
      return res.status(400).json({ code: "VALIDATION_ERROR", message: "avatarUrl phải là URL HTTPS hoặc null." });
    }
    data.avatarUrl = body.avatarUrl;
  }
  if (Object.hasOwn(body, "bio")) {
    if (body.bio !== null && typeof body.bio !== "string") {
      return res.status(400).json({ code: "VALIDATION_ERROR", message: "bio phải là chuỗi hoặc null." });
    }
    const bio = typeof body.bio === "string" ? body.bio.trim() : "";
    if (bio.length > 500) return res.status(400).json({ code: "VALIDATION_ERROR", message: "bio không được vượt quá 500 ký tự." });
    data.bio = bio || null;
  }
  if (Object.hasOwn(body, "phoneNumber")) {
    if (body.phoneNumber !== null && typeof body.phoneNumber !== "string") {
      return res.status(400).json({ code: "VALIDATION_ERROR", message: "phoneNumber phải là chuỗi hoặc null." });
    }
    const supplied = typeof body.phoneNumber === "string" ? body.phoneNumber.trim() : "";
    const phoneNumber = supplied.replace(/[\s().-]/g, "");
    if (phoneNumber && !/^\+?[0-9]{7,15}$/.test(phoneNumber)) {
      return res.status(400).json({ code: "VALIDATION_ERROR", message: "phoneNumber phải có 7 đến 15 chữ số, có thể bắt đầu bằng dấu +." });
    }
    data.phoneNumber = phoneNumber || null;
  }
  if (!Object.keys(data).length) return res.status(400).json({ code: "VALIDATION_ERROR", message: "Không có trường profile hợp lệ để cập nhật." });
  try {
    const previousAvatar = Object.hasOwn(data, "avatarUrl")
      ? await prisma.user.findUnique({ where: { id: req.user.id }, select: { avatarUrl: true } })
      : null;
    const user = await prisma.user.update({ where: { id: req.user.id }, data, select: meSelect });
    if (previousAvatar && previousAvatar.avatarUrl !== user.avatarUrl) {
      await removeStoredAvatar(req.user.id, previousAvatar.avatarUrl);
    }
    return res.json({ user });
  } catch (error) {
    console.error("Update profile error:", error?.code || "internal");
    if (error?.code === "P2025") return res.status(401).json({ code: "UNAUTHENTICATED", message: "Tài khoản không còn tồn tại." });
    return res.status(500).json({ code: "INTERNAL_ERROR", message: "Không thể cập nhật hồ sơ." });
  }
};

const setAvatar = async (req, res) => {
  if (!req.file) return res.status(400).json({ code: "VALIDATION_ERROR", message: "Cần gửi ảnh trong field file." });
  const avatarUrl = `/api/users/${req.user.id}/avatar/${req.file.filename}`;
  try {
    const previous = await prisma.user.findUnique({ where: { id: req.user.id }, select: { avatarUrl: true } });
    if (!previous) {
      await fs.unlink(req.file.path).catch(() => {});
      return res.status(401).json({ code: "UNAUTHENTICATED", message: "Tài khoản không còn tồn tại." });
    }
    const user = await prisma.user.update({ where: { id: req.user.id }, data: { avatarUrl }, select: meSelect });
    if (previous.avatarUrl !== avatarUrl) await removeStoredAvatar(req.user.id, previous.avatarUrl);
    return res.json({ user });
  } catch (error) {
    await fs.unlink(req.file.path).catch(() => {});
    console.error("Set avatar error:", error?.code || "internal");
    return res.status(500).json({ code: "INTERNAL_ERROR", message: "Không thể cập nhật ảnh đại diện." });
  }
};

const downloadAvatar = async (req, res) => {
  try {
    const { userId, filename } = req.params;
    if (path.basename(filename) !== filename || !/^[0-9a-f-]{36}\.(jpg|jpeg|png|gif|webp)$/.test(filename)) {
      return res.status(404).json({ message: "Không tìm thấy ảnh đại diện." });
    }
    const user = await prisma.user.findUnique({ where: { id: userId }, select: { avatarUrl: true } });
    if (!user || user.avatarUrl !== `/api/users/${userId}/avatar/${filename}`) {
      return res.status(404).json({ message: "Không tìm thấy ảnh đại diện." });
    }
    const mimeType = { jpg: "image/jpeg", jpeg: "image/jpeg", png: "image/png", gif: "image/gif", webp: "image/webp" }[path.extname(filename).slice(1)];
    res.set({ "X-Content-Type-Options": "nosniff", "Cache-Control": "private, no-store" });
    return res.type(mimeType).sendFile(path.join(uploadDir, filename));
  } catch (error) {
    console.error("Download avatar error:", error?.code || "internal");
    return res.status(500).json({ message: "Không thể tải ảnh đại diện." });
  }
};

const setMyStatus = async (req, res) => {
  const status = req.body?.status;
  if (!new Set(["ONLINE", "OFFLINE", "BUSY"]).has(status)) {
    return res.status(400).json({ code: "VALIDATION_ERROR", message: "status phải là ONLINE, OFFLINE hoặc BUSY." });
  }
  try {
    const memberships = await prisma.conversationMember.findMany({
      where: { userId: req.user.id },
      select: { conversationId: true }
    });
    const lastSeenAt = status === "OFFLINE" ? new Date() : null;
    const user = await prisma.user.update({
      where: { id: req.user.id },
      data: { status, lastSeenAt },
      select: meSelect
    });
    const io = req.app.get("io");
    for (const { conversationId } of memberships) {
      io?.to(`conversation:${conversationId}`).emit("user_status", {
        userId: req.user.id,
        status,
        ...(lastSeenAt ? { lastSeenAt } : {})
      });
    }
    return res.json({ user });
  } catch (error) {
    console.error("Set status error:", error?.code || "internal");
    if (error?.code === "P2025") return res.status(401).json({ code: "UNAUTHENTICATED", message: "Tài khoản không còn tồn tại." });
    return res.status(500).json({ code: "INTERNAL_ERROR", message: "Không thể cập nhật trạng thái." });
  }
};

const searchUsers = async (req, res) => {
  try {
    const keyword = typeof req.query.q === "string" ? req.query.q.trim() : "";

    if (keyword.length < 2 || keyword.length > 100) {
      return res.status(400).json({
        message: "Từ khóa tìm kiếm phải dài từ 2 đến 100 ký tự."
      });
    }

    const limit = req.query.limit === undefined ? 20 : Number(req.query.limit);
    if (!Number.isInteger(limit) || limit < 1 || limit > 100) return res.status(400).json({ message: "limit phải từ 1 đến 100." });
    const where = {
        AND: [
          { id: { not: req.user.id } },
          {
            OR: [
              { username: { contains: keyword, mode: "insensitive" } },
              { displayName: { contains: keyword, mode: "insensitive" } }
            ]
          }
        ]
      };
    if (req.query.before) {
      const cursor = await prisma.user.findFirst({ where: { id: req.query.before, ...where }, select: { id: true } });
      if (!cursor) return res.status(400).json({ message: "Cursor không hợp lệ." });
    }
    const users = await prisma.user.findMany({
      where,
      ...(req.query.before ? { cursor: { id: req.query.before }, skip: 1 } : {}),
      select: {
        id: true,
        username: true,
        displayName: true,
        avatarUrl: true,
        status: true
      },
      take: limit + 1,
      orderBy: [{ username: "asc" }, { id: "asc" }]
    });

    const hasMore = users.length > limit;
    if (hasMore) users.pop();

    return res.json({ users, nextCursor: hasMore ? users.at(-1).id : null });
  } catch (error) {
    console.error("Search users error:", error?.code || "internal");
    return res.status(500).json({
      message: "Không thể tìm kiếm người dùng."
    });
  }
};

module.exports = { searchUsers, getMe, updateMe, setAvatar, downloadAvatar, setMyStatus };
