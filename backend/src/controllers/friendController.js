const prisma = require("../config/prisma");
const { createNotification } = require("../services/notifications");

// Gửi lời mời kết bạn
const sendFriendRequest = async (req, res) => {
  try {
    const { receiverId } = req.body || {};
    const senderId = req.user.id;

    if (typeof receiverId !== "string" || !receiverId || receiverId.length > 128) {
      return res.status(400).json({ message: "Thiếu receiverId." });
    }

    if (receiverId === senderId) {
      return res.status(400).json({
        message: "Không thể gửi lời mời cho chính mình."
      });
    }

    const userAId = [senderId, receiverId].sort()[0];
    const userBId = [senderId, receiverId].sort()[1];
    const pairKey = JSON.stringify([userAId, userBId]);
    const result = await prisma.$transaction(async tx => {
      // Serialize both directions so simultaneous reciprocal requests cannot both become pending.
      await tx.$queryRaw`SELECT 1 AS lock_acquired FROM (SELECT pg_advisory_xact_lock(hashtextextended(${pairKey}, 0))) AS pair_lock`;
      const receiver = await tx.user.findUnique({
        where: { id: receiverId },
        select: { id: true, username: true, displayName: true }
      });
      if (!receiver) return { status: 404, message: "Không tìm thấy người dùng." };

      const friendship = await tx.friendship.findFirst({ where: { userAId, userBId } });
      if (friendship) return { status: 409, message: "Hai người đã là bạn bè." };

      const isBlocked = typeof tx.block?.findFirst === "function"
        ? await tx.block.findFirst({
            where: {
              OR: [
                { blockerId: senderId, blockedId: receiverId },
                { blockerId: receiverId, blockedId: senderId }
              ]
            }
          })
        : null;
      if (isBlocked) return { status: 403, message: "Không thể gửi lời mời kết bạn do bị chặn." };

      const existingRequest = await tx.friendRequest.findFirst({
        where: {
          OR: [
            { senderId, receiverId },
            { senderId: receiverId, receiverId: senderId }
          ],
          status: "PENDING"
        }
      });
      if (existingRequest) return { status: 409, message: "Đã tồn tại lời mời kết bạn đang chờ xử lý." };

      const request = await tx.friendRequest.upsert({
        where: { senderId_receiverId: { senderId, receiverId } },
        update: { status: "PENDING" },
        create: { senderId, receiverId }
      });
      return { status: 201, request };
    });

    if (result.status !== 201) return res.status(result.status).json({ message: result.message });
    const request = result.request;

    const notification = await createNotification({
      recipientId: receiverId, actorId: senderId, type: "FRIEND_REQUEST",
      title: "Lời mời kết bạn mới", body: "Bạn nhận được lời mời kết bạn.",
      eventKey: `friend-request:${request.id}:${request.updatedAt.toISOString()}:${receiverId}`
    });
    if (notification) req.app.get("io")?.to(`user:${receiverId}`).emit("notification_new", notification);

    return res.status(201).json({
      message: "Đã gửi lời mời kết bạn.",
      request
    });
  } catch (error) {
    console.error("sendFriendRequest:", error?.code || "internal");
    if (error?.code === "P2002") return res.status(409).json({ message: "Đã tồn tại lời mời kết bạn." });
    return res.status(500).json({
      message: "Lỗi máy chủ."
    });
  }
};

// Xem lời mời kết bạn đến
const getIncomingRequests = async (req, res) => {
  try {
    const requests = await prisma.friendRequest.findMany({
      where: {
        receiverId: req.user.id,
        status: "PENDING"
      },
      include: {
        sender: {
          select: {
            id: true,
            username: true,
            displayName: true,
            avatarUrl: true
          }
        }
      },
      orderBy: { createdAt: "desc" }
    });

    return res.json({ requests });
  } catch (error) {
    console.error("getIncomingRequests:", error?.code || "internal");
    return res.status(500).json({ message: "Lỗi máy chủ." });
  }
};

// Xem lời mời đã gửi
const getOutgoingRequests = async (req, res) => {
  try {
    const requests = await prisma.friendRequest.findMany({
      where: {
        senderId: req.user.id,
        status: "PENDING"
      },
      include: {
        receiver: {
          select: {
            id: true,
            username: true,
            displayName: true,
            avatarUrl: true
          }
        }
      },
      orderBy: { createdAt: "desc" }
    });

    return res.json({ requests });
  } catch (error) {
    console.error("getOutgoingRequests:", error?.code || "internal");
    return res.status(500).json({ message: "Lỗi máy chủ." });
  }
};

// Chấp nhận lời mời kết bạn
const acceptFriendRequest = async (req, res) => {
  try {
    const { requestId } = req.params;
    const receiverId = req.user.id;
    const request = await prisma.$transaction(async tx => {
      const pending = await tx.friendRequest.findFirst({
        where: { id: requestId, receiverId, status: "PENDING" }
      });
      if (!pending) return null;
      const transitioned = await tx.friendRequest.updateMany({
        where: { id: requestId, receiverId, status: "PENDING" },
        data: { status: "ACCEPTED" }
      });
      if (!transitioned.count) return null;
      const userAId = [pending.senderId, pending.receiverId].sort()[0];
      const userBId = [pending.senderId, pending.receiverId].sort()[1];
      await tx.friendship.upsert({
        where: { userAId_userBId: { userAId, userBId } },
        update: {},
        create: { userAId, userBId }
      });
      return pending;
    });

    if (!request) return res.status(404).json({ message: "Không tìm thấy lời mời hợp lệ." });

    const notification = await createNotification({
      recipientId: request.senderId, actorId: receiverId, type: "FRIEND_ACCEPTED",
      title: "Lời mời kết bạn được chấp nhận", eventKey: `friend-accepted:${request.id}:${request.senderId}`
    });
    if (notification) req.app.get("io")?.to(`user:${request.senderId}`).emit("notification_new", notification);

    return res.json({ message: "Đã chấp nhận lời mời kết bạn." });
  } catch (error) {
    console.error("acceptFriendRequest:", error?.code || "internal");
    return res.status(500).json({ message: "Lỗi máy chủ." });
  }
};

// Từ chối lời mời kết bạn
const rejectFriendRequest = async (req, res) => {
  try {
    const { requestId } = req.params;
    const receiverId = req.user.id;
    const request = await prisma.$transaction(async tx => {
      const pending = await tx.friendRequest.findFirst({ where: { id: requestId, receiverId, status: "PENDING" } });
      if (!pending) return null;
      const transitioned = await tx.friendRequest.updateMany({
        where: { id: requestId, receiverId, status: "PENDING" },
        data: { status: "REJECTED" }
      });
      return transitioned.count ? pending : null;
    });
    if (!request) return res.status(404).json({ message: "Không tìm thấy lời mời hợp lệ." });

    const notification = await createNotification({
      recipientId: request.senderId, actorId: req.user.id, type: "FRIEND_REQUEST_REJECTED",
      title: "Lời mời kết bạn bị từ chối", eventKey: `friend-rejected:${request.id}:${request.senderId}`
    });
    if (notification) req.app.get("io")?.to(`user:${request.senderId}`).emit("notification_new", notification);

    return res.json({ message: "Đã từ chối lời mời kết bạn." });
  } catch (error) {
    console.error("rejectFriendRequest:", error?.code || "internal");
    return res.status(500).json({ message: "Lỗi máy chủ." });
  }
};

// Hủy lời mời đã gửi
const cancelFriendRequest = async (req, res) => {
  try {
    const { requestId } = req.params;
    const senderId = req.user.id;
    const request = await prisma.$transaction(async tx => {
      const pending = await tx.friendRequest.findFirst({ where: { id: requestId, senderId, status: "PENDING" } });
      if (!pending) return null;
      const transitioned = await tx.friendRequest.updateMany({
        where: { id: requestId, senderId, status: "PENDING" },
        data: { status: "CANCELLED" }
      });
      return transitioned.count ? pending : null;
    });
    if (!request) return res.status(404).json({ message: "Không tìm thấy lời mời hợp lệ." });

    const notification = await createNotification({
      recipientId: request.receiverId, actorId: req.user.id, type: "FRIEND_REQUEST_CANCELLED",
      title: "Lời mời kết bạn đã được hủy", eventKey: `friend-cancelled:${request.id}:${request.receiverId}`
    });
    if (notification) req.app.get("io")?.to(`user:${request.receiverId}`).emit("notification_new", notification);

    return res.json({ message: "Đã hủy lời mời kết bạn." });
  } catch (error) {
    console.error("cancelFriendRequest:", error?.code || "internal");
    return res.status(500).json({ message: "Lỗi máy chủ." });
  }
};

module.exports = {
  sendFriendRequest,
  getIncomingRequests,
  getOutgoingRequests,
  acceptFriendRequest,
  rejectFriendRequest,
  cancelFriendRequest
};

// Lấy danh sách bạn bè
const getFriends = async (req, res) => {
  try {
    const userId = req.user.id;

    const friendships = await prisma.friendship.findMany({
      where: {
        OR: [
          { userAId: userId },
          { userBId: userId }
        ]
      },
      include: {
        userA: {
          select: {
            id: true,
            username: true,
            displayName: true,
            avatarUrl: true,
            status: true,
            lastSeenAt: true
          }
        },
        userB: {
          select: {
            id: true,
            username: true,
            displayName: true,
            avatarUrl: true,
            status: true,
            lastSeenAt: true
          }
        }
      },
      orderBy: { createdAt: "desc" }
    });

    const friends = friendships.map((item) =>
      item.userAId === userId ? item.userB : item.userA
    );

    return res.json({ friends });
  } catch (error) {
    console.error("getFriends:", error?.code || "internal");
    return res.status(500).json({ message: "Lỗi máy chủ." });
  }
};

// Hủy kết bạn
const unfriend = async (req, res) => {
  try {
    const userId = req.user.id;
    const { friendId } = req.params;

    if (userId === friendId) {
      return res.status(400).json({
        message: "Yêu cầu không hợp lệ."
      });
    }

    const userAId = [userId, friendId].sort()[0];
    const userBId = [userId, friendId].sort()[1];

    const result = await prisma.friendship.deleteMany({
      where: { userAId, userBId }
    });

    if (result.count === 0) {
      return res.status(404).json({
        message: "Không tìm thấy quan hệ bạn bè."
      });
    }

    return res.json({ message: "Đã hủy kết bạn." });
  } catch (error) {
    console.error("unfriend:", error?.code || "internal");
    return res.status(500).json({ message: "Lỗi máy chủ." });
  }
};

module.exports.getFriends = getFriends;
module.exports.unfriend = unfriend;
