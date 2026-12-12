const defaultPrisma = require("../config/prisma");
const { formatCallLogForClient } = require("../services/callLogService");

function createCallLogController(db = defaultPrisma) {
  const getConversationCallLogs = async (req, res) => {
    try {
      const userId = req.user.id;
      const { conversationId } = req.params;

      if (typeof conversationId !== "string" || !conversationId.trim()) {
        return res.status(400).json({ message: "conversationId không hợp lệ." });
      }

      const cleanConversationId = conversationId.trim();
      const limit = req.query.limit === undefined ? 30 : Number(req.query.limit);
      if (!Number.isInteger(limit) || limit < 1 || limit > 100) {
        return res.status(400).json({ message: "limit phải từ 1 đến 100." });
      }

      const member = await db.conversationMember.findUnique({
        where: {
          conversationId_userId: {
            conversationId: cleanConversationId,
            userId
          }
        },
        select: { id: true, clearedAt: true }
      });

      if (!member) {
        return res.status(403).json({ message: "Bạn không thuộc cuộc trò chuyện này." });
      }

      const whereClause = {
        conversationId: cleanConversationId,
        ...(member.clearedAt ? { createdAt: { gt: member.clearedAt } } : {})
      };

      let cursorOption = {};
      const before = typeof req.query.before === "string" ? req.query.before.trim() : "";
      if (before) {
        const cursorRecord = await db.callLog.findFirst({
          where: {
            id: before,
            conversationId: cleanConversationId
          },
          select: { id: true }
        });

        if (cursorRecord) {
          cursorOption = { cursor: { id: cursorRecord.id }, skip: 1 };
        } else {
          const parsedDate = new Date(before);
          if (Number.isNaN(parsedDate.getTime())) {
            return res.status(400).json({ message: "Cursor không hợp lệ." });
          }
          whereClause.createdAt = {
            ...(whereClause.createdAt || {}),
            lt: parsedDate
          };
        }
      }

      const rows = await db.callLog.findMany({
        where: whereClause,
        take: limit + 1,
        ...cursorOption,
        orderBy: [{ createdAt: "desc" }, { id: "desc" }]
      });

      const hasMore = rows.length > limit;
      if (hasMore) rows.pop();

      const callLogs = rows.map(formatCallLogForClient);
      const nextCursor = hasMore && callLogs.length > 0 ? callLogs[callLogs.length - 1].id : null;

      return res.json({
        callLogs,
        pagination: {
          limit,
          hasMore,
          nextCursor
        }
      });
    } catch (error) {
      console.error("getConversationCallLogs:", error?.code || "internal");
      return res.status(500).json({ message: "Lỗi máy chủ." });
    }
  };

  return { getConversationCallLogs };
}

const defaultController = createCallLogController(defaultPrisma);

module.exports = {
  createCallLogController,
  getConversationCallLogs: defaultController.getConversationCallLogs
};
