const prisma = require("../config/prisma");

const blockUser = async (req, res) => {
  try {
    const { targetUserId } = req.params;
    const userId = req.user.id;

    if (!targetUserId || typeof targetUserId !== "string" || targetUserId === userId) {
      return res.status(400).json({ message: "Người dùng không hợp lệ." });
    }

    const target = await prisma.user.findUnique({
      where: { id: targetUserId },
      select: { id: true, username: true, displayName: true }
    });

    if (!target) {
      return res.status(404).json({ message: "Không tìm thấy người dùng." });
    }

    const block = await prisma.block.upsert({
      where: {
        blockerId_blockedId: { blockerId: userId, blockedId: targetUserId }
      },
      update: {},
      create: {
        blockerId: userId,
        blockedId: targetUserId
      }
    });

    const io = req.app.get("io");
    io?.to(`user:${userId}`).emit("user_blocked", { blockerId: userId, blockedId: targetUserId });
    io?.to(`user:${targetUserId}`).emit("user_blocked", { blockerId: userId, blockedId: targetUserId });

    return res.status(201).json({ message: "Đã chặn người dùng.", block });
  } catch (error) {
    console.error("blockUser:", error?.code || "internal");
    return res.status(500).json({ message: "Lỗi máy chủ." });
  }
};

const unblockUser = async (req, res) => {
  try {
    const { targetUserId } = req.params;
    const userId = req.user.id;

    if (!targetUserId || typeof targetUserId !== "string" || targetUserId === userId) {
      return res.status(400).json({ message: "Người dùng không hợp lệ." });
    }

    const result = await prisma.block.deleteMany({
      where: { blockerId: userId, blockedId: targetUserId }
    });

    if (result.count === 0) {
      return res.status(404).json({ message: "Người dùng chưa bị chặn." });
    }

    const io = req.app.get("io");
    io?.to(`user:${userId}`).emit("user_unblocked", { blockerId: userId, blockedId: targetUserId });
    io?.to(`user:${targetUserId}`).emit("user_unblocked", { blockerId: userId, blockedId: targetUserId });

    return res.json({ message: "Đã bỏ chặn người dùng." });
  } catch (error) {
    console.error("unblockUser:", error?.code || "internal");
    return res.status(500).json({ message: "Lỗi máy chủ." });
  }
};

const getBlockedUsers = async (req, res) => {
  try {
    const userId = req.user.id;
    const blocks = await prisma.block.findMany({
      where: { blockerId: userId },
      orderBy: { createdAt: "desc" },
      include: {
        blocked: {
          select: {
            id: true,
            username: true,
            displayName: true,
            avatarUrl: true
          }
        }
      }
    });

    return res.json({
      blockedUsers: blocks.map(b => ({
        id: b.id,
        createdAt: b.createdAt,
        user: b.blocked
      }))
    });
  } catch (error) {
    console.error("getBlockedUsers:", error?.code || "internal");
    return res.status(500).json({ message: "Lỗi máy chủ." });
  }
};

const getBlockStatus = async (req, res) => {
  try {
    const { targetUserId } = req.params;
    const userId = req.user.id;

    if (!targetUserId || typeof targetUserId !== "string" || targetUserId === userId) {
      return res.status(400).json({ message: "Người dùng không hợp lệ." });
    }

    const [blockedByMe, blockedByThem] = await Promise.all([
      prisma.block.findUnique({
        where: { blockerId_blockedId: { blockerId: userId, blockedId: targetUserId } }
      }),
      prisma.block.findUnique({
        where: { blockerId_blockedId: { blockerId: targetUserId, blockedId: userId } }
      })
    ]);

    return res.json({
      isBlockedByMe: !!blockedByMe,
      isBlockedByThem: !!blockedByThem,
      isBlocked: !!(blockedByMe || blockedByThem)
    });
  } catch (error) {
    console.error("getBlockStatus:", error?.code || "internal");
    return res.status(500).json({ message: "Lỗi máy chủ." });
  }
};

module.exports = {
  blockUser,
  unblockUser,
  getBlockedUsers,
  getBlockStatus
};
