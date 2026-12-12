const prisma = require("../config/prisma");

const getIceServers = (req, res) => {
  try {
    const stunServers = (process.env.STUN_SERVER || "stun:stun.l.google.com:19302")
      .split(",")
      .map(s => s.trim())
      .filter(Boolean);

    const iceServers = [
      { urls: stunServers }
    ];

    if (process.env.TURN_SERVER && process.env.TURN_USERNAME && process.env.TURN_CREDENTIAL) {
      const turnServers = process.env.TURN_SERVER
        .split(",")
        .map(s => s.trim())
        .filter(Boolean);

      iceServers.push({
        urls: turnServers,
        username: process.env.TURN_USERNAME,
        credential: process.env.TURN_CREDENTIAL
      });
    }

    return res.json({
      iceServers,
      signaling: "socket.io",
      media: "webrtc-p2p"
    });
  } catch (error) {
    console.error("getIceServers:", error?.code || "internal");
    return res.status(500).json({ message: "Lỗi máy chủ." });
  }
};

const getCallHistory = async (req, res) => {
  try {
    const userId = req.user.id;
    const limit = req.query.limit === undefined ? 30 : Number(req.query.limit);
    if (!Number.isInteger(limit) || limit < 1 || limit > 100) {
      return res.status(400).json({ message: "limit phải từ 1 đến 100." });
    }

    if (req.query.before) {
      const cursor = await prisma.call.findFirst({
        where: { id: req.query.before, OR: [{ callerId: userId }, { calleeId: userId }] },
        select: { id: true }
      });
      if (!cursor) return res.status(400).json({ message: "Cursor không hợp lệ." });
    }

    const calls = await prisma.call.findMany({
      where: {
        OR: [
          { callerId: userId },
          { calleeId: userId }
        ]
      },
      take: limit + 1,
      ...(req.query.before ? { cursor: { id: req.query.before }, skip: 1 } : {}),
      orderBy: [{ startedAt: "desc" }, { id: "desc" }],
      include: {
        caller: {
          select: { id: true, username: true, displayName: true, avatarUrl: true }
        },
        callee: {
          select: { id: true, username: true, displayName: true, avatarUrl: true }
        }
      }
    });

    const hasMore = calls.length > limit;
    if (hasMore) calls.pop();

    return res.json({
      calls,
      nextCursor: hasMore ? calls.at(-1).id : null
    });
  } catch (error) {
    console.error("getCallHistory:", error?.code || "internal");
    return res.status(500).json({ message: "Lỗi máy chủ." });
  }
};

module.exports = {
  getIceServers,
  getCallHistory
};
