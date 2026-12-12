const prisma = require("../config/prisma");

const listNotifications = async (req, res) => {
  try {
    const limit = req.query.limit === undefined ? 30 : Number(req.query.limit);
    if (!Number.isInteger(limit) || limit < 1 || limit > 100) return res.status(400).json({ message: "limit phải từ 1 đến 100." });
    const cursor = req.query.before;
    if (cursor) {
      const exists = await prisma.notification.findFirst({ where: { id: cursor, recipientId: req.user.id }, select: { id: true } });
      if (!exists) return res.status(400).json({ message: "Cursor không hợp lệ." });
    }
    const [notifications, unreadCount] = await Promise.all([
      prisma.notification.findMany({
        where: { recipientId: req.user.id }, take: limit + 1,
        ...(cursor ? { cursor: { id: cursor }, skip: 1 } : {}),
        orderBy: [{ createdAt: "desc" }, { id: "desc" }],
        select: {
          id: true, type: true, title: true, body: true, isRead: true, createdAt: true, conversationId: true,
          actor: { select: { id: true, username: true, displayName: true, avatarUrl: true } }
        }
      }),
      prisma.notification.count({ where: { recipientId: req.user.id, isRead: false } })
    ]);
    const hasMore = notifications.length > limit;
    if (hasMore) notifications.pop();
    return res.json({ notifications, unreadCount, nextCursor: hasMore ? notifications.at(-1).id : null });
  } catch (error) {
    console.error("listNotifications:", error?.code || "internal");
    return res.status(500).json({ message: "Lỗi máy chủ." });
  }
};

const markNotificationRead = async (req, res) => {
  try {
    const result = await prisma.notification.updateMany({ where: { id: req.params.notificationId, recipientId: req.user.id, isRead: false }, data: { isRead: true } });
    if (!result.count) {
      const exists = await prisma.notification.findFirst({ where: { id: req.params.notificationId, recipientId: req.user.id }, select: { id: true } });
      if (!exists) return res.status(404).json({ message: "Không tìm thấy thông báo." });
    }
    const unreadCount = await prisma.notification.count({ where: { recipientId: req.user.id, isRead: false } });
    req.app.get("io")?.to(`user:${req.user.id}`).emit("notification_read", { notificationId: req.params.notificationId, unreadCount });
    return res.json({ success: true, unreadCount });
  } catch (error) {
    console.error("markNotificationRead:", error?.code || "internal");
    return res.status(500).json({ message: "Lỗi máy chủ." });
  }
};

const markAllNotificationsRead = async (req, res) => {
  try {
    const result = await prisma.notification.updateMany({
      where: { recipientId: req.user.id, isRead: false },
      data: { isRead: true }
    });
    req.app.get("io")?.to(`user:${req.user.id}`).emit("notification_read_all", { unreadCount: 0 });
    return res.json({ success: true, updatedCount: result.count, unreadCount: 0 });
  } catch (error) {
    console.error("markAllNotificationsRead:", error?.code || "internal");
    return res.status(500).json({ message: "Lỗi máy chủ." });
  }
};

module.exports = { listNotifications, markNotificationRead, markAllNotificationsRead };
