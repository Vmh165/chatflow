const prisma = require("../config/prisma");

function parseLimit(value) {
  const limit = value === undefined ? 30 : Number(value);
  return Number.isInteger(limit) && limit >= 1 && limit <= 100 ? limit : null;
}

const searchConversations = async (req, res) => {
  try {
    const q = typeof req.query.q === "string" ? req.query.q.trim() : "";
    const take = parseLimit(req.query.limit);
    if (q.length < 2 || q.length > 100 || !take) return res.status(400).json({ message: "Từ khóa hoặc limit không hợp lệ." });
    const where = {
      members: { some: { userId: req.user.id } },
      OR: [
        { name: { contains: q, mode: "insensitive" } },
        { members: { some: { userId: { not: req.user.id }, user: { OR: [
          { username: { contains: q, mode: "insensitive" } },
          { displayName: { contains: q, mode: "insensitive" } }
        ] } } } }
      ]
    };
    if (req.query.before) {
      const validCursor = await prisma.conversation.findFirst({ where: { id: req.query.before, members: { some: { userId: req.user.id } } }, select: { id: true } });
      if (!validCursor) return res.status(400).json({ message: "Cursor không hợp lệ." });
    }
    const conversations = await prisma.conversation.findMany({
      where,
      take: take + 1,
      ...(req.query.before ? { cursor: { id: req.query.before }, skip: 1 } : {}),
      orderBy: [{ updatedAt: "desc" }, { id: "desc" }],
      select: { id: true, type: true, name: true, imageUrl: true, updatedAt: true }
    });
    const hasMore = conversations.length > take;
    if (hasMore) conversations.pop();
    return res.json({ conversations, nextCursor: hasMore ? conversations.at(-1).id : null });
  } catch (error) {
    console.error("searchConversations:", error?.code || "internal");
    return res.status(500).json({ message: "Lỗi máy chủ." });
  }
};

const searchMessages = async (req, res) => {
  try {
    const { conversationId } = req.params;
    const q = typeof req.query.q === "string" ? req.query.q.trim() : "";
    const take = parseLimit(req.query.limit);
    if (q.length < 2 || q.length > 200 || !take) return res.status(400).json({ message: "Từ khóa hoặc limit không hợp lệ." });
    const member = await prisma.conversationMember.findUnique({ where: { conversationId_userId: { conversationId, userId: req.user.id } }, select: { id: true, clearedAt: true } });
    if (!member) return res.status(403).json({ message: "Bạn không thuộc cuộc trò chuyện này." });
    const where = {
      conversationId,
      deletedAt: null,
      content: { contains: q, mode: "insensitive" },
      ...(member.clearedAt ? { createdAt: { gt: member.clearedAt } } : {})
    };
    if (req.query.before) {
      const validCursor = await prisma.message.findFirst({ where: { id: req.query.before, ...where }, select: { id: true } });
      if (!validCursor) return res.status(400).json({ message: "Cursor không hợp lệ." });
    }
    const messages = await prisma.message.findMany({
      where,
      take: take + 1,
      ...(req.query.before ? { cursor: { id: req.query.before }, skip: 1 } : {}),
      orderBy: [{ createdAt: "desc" }, { id: "desc" }],
      include: { sender: { select: { id: true, username: true, displayName: true, avatarUrl: true } } }
    });
    const hasMore = messages.length > take;
    if (hasMore) messages.pop();
    return res.json({ messages, nextCursor: hasMore ? messages.at(-1).id : null });
  } catch (error) {
    console.error("searchMessages:", error?.code || "internal");
    return res.status(500).json({ message: "Lỗi máy chủ." });
  }
};

module.exports = { searchConversations, searchMessages };
