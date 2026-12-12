const prisma = require("../config/prisma");

const setPinned = async (req, res) => {
  try {
    const { conversationId, messageId } = req.params;
    const member = await prisma.conversationMember.findUnique({
      where: { conversationId_userId: { conversationId, userId: req.user.id } },
      include: { conversation: { select: { type: true, allowMemberPin: true } } }
    });
    if (!member) return res.status(403).json({ message: "Bạn không thuộc cuộc trò chuyện này." });
    if (member.conversation.type === "GROUP" && !member.conversation.allowMemberPin && member.role === "MEMBER") return res.status(403).json({ message: "Không đủ quyền ghim tin nhắn." });
    const message = await prisma.message.findFirst({ where: { id: messageId, conversationId, deletedAt: null }, select: { id: true, pinnedAt: true } });
    if (!message) return res.status(404).json({ message: "Không tìm thấy tin nhắn." });
    const updated = await prisma.message.update({ where: { id: messageId }, data: { pinnedAt: message.pinnedAt ? null : new Date() }, select: { id: true, pinnedAt: true } });
    req.app.get("io")?.to(`conversation:${conversationId}`).emit("message_pin_updated", { conversationId, ...updated });
    return res.json({ message: updated });
  } catch (error) {
    console.error("setPinned:", error?.code || "internal");
    return res.status(500).json({ message: "Lỗi máy chủ." });
  }
};

module.exports = { setPinned };
