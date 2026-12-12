const express = require("express");
const fs = require("node:fs/promises");
const router = express.Router();

const authMiddleware = require("../middleware/authMiddleware");
const prisma = require("../config/prisma");
const { upload } = require("../middleware/upload");
const rateLimit = require("../middleware/rateLimit");
const groupController = require("../controllers/groupController");
const searchController = require("../controllers/searchController");
const { setPinned } = require("../controllers/pinController");
const { getConversationCallLogs } = require("../controllers/callLogController");

const {
  getOrCreateDirectConversation,
  getConversations,
  getConversationDetail,
  getConversationMedia,
  getConversationFiles,
  clearConversationHistory,
  getMessages,
  sendMessage,
  markMessagesDelivered,
  markMessagesRead,
  editMessage,
  recallMessage,
  downloadAttachment,
  downloadMessageAttachment
} = require("../controllers/chatController");

router.use(authMiddleware);
router.get("/files/:filename", rateLimit({ max: 60 }), downloadAttachment);
router.get("/attachments/:filename", rateLimit({ max: 60 }), downloadAttachment);
router.get("/messages/:messageId/attachment", rateLimit({ max: 60 }), downloadMessageAttachment);
router.get("/conversations/:conversationId/messages/:messageId/attachment", rateLimit({ max: 60 }), downloadMessageAttachment);
router.get("/group-images/:filename", rateLimit({ max: 60 }), groupController.downloadGroupImage);

const requireConversationMember = async (req, res, next) => {
  try {
    const member = await prisma.conversationMember.findUnique({
      where: { conversationId_userId: { conversationId: req.params.conversationId, userId: req.user.id } },
      select: { id: true }
    });
    if (!member) return res.status(403).json({ message: "Bạn không thuộc cuộc trò chuyện này." });
    return next();
  } catch {
    return res.status(500).json({ message: "Lỗi máy chủ." });
  }
};

const receiveAttachment = (req, res, next) => upload.single("file")(req, res, error => {
  if (error) {
    const status = error.code === "LIMIT_FILE_SIZE" ? 413 : 400;
    return res.status(status).json({ message: error.message || "Tệp đính kèm không hợp lệ." });
  }
  if (!req.file) return next();
  fs.chmod(req.file.path, 0o600).then(() => next()).catch(async () => {
    await fs.unlink(req.file.path).catch(() => {});
    return res.status(500).json({ message: "Không thể lưu tệp an toàn." });
  });
});

router.post("/direct", rateLimit({ max: 20 }), getOrCreateDirectConversation);
router.post("/groups", rateLimit({ max: 10 }), groupController.createGroup);
router.patch("/groups/:conversationId", rateLimit({ max: 15 }), requireConversationMember, receiveAttachment, groupController.updateGroup);
router.post("/groups/:conversationId/members", rateLimit({ max: 20 }), groupController.addGroupMember);
router.get("/groups/:conversationId/requests", rateLimit({ max: 60 }), groupController.listGroupRequests);
router.post("/groups/:conversationId/requests/:requestId/:decision", rateLimit({ max: 20 }), groupController.decideGroupRequest);
router.delete("/groups/:conversationId/members/:userId", rateLimit({ max: 20 }), groupController.removeGroupMember);
router.patch("/groups/:conversationId/members/:userId/role", rateLimit({ max: 20 }), groupController.changeMemberRole);
router.post("/groups/:conversationId/transfer-ownership", rateLimit({ max: 5 }), groupController.transferOwnership);
router.delete("/groups/:conversationId", rateLimit({ max: 5 }), groupController.dissolveGroup);
router.get("/conversations", rateLimit({ max: 60 }), getConversations);
router.get("/conversations/search", rateLimit({ max: 60 }), searchController.searchConversations);
router.get("/conversations/:conversationId", rateLimit({ max: 60 }), getConversationDetail);
router.get("/conversations/:conversationId/media", rateLimit({ max: 60 }), getConversationMedia);
router.get("/conversations/:conversationId/files", rateLimit({ max: 60 }), getConversationFiles);
router.post("/conversations/:conversationId/clear", rateLimit({ max: 20 }), clearConversationHistory);
router.delete("/conversations/:conversationId/history", rateLimit({ max: 20 }), clearConversationHistory);
router.get("/conversations/:conversationId/messages/search", rateLimit({ max: 60 }), searchController.searchMessages);
router.get("/conversations/:conversationId/messages", rateLimit({ max: 60 }), getMessages);
router.get("/conversations/:conversationId/call-logs", rateLimit({ max: 60 }), requireConversationMember, getConversationCallLogs);
router.post("/conversations/:conversationId/messages", rateLimit({ max: 10 }), requireConversationMember, receiveAttachment, sendMessage);

router.post(
  "/conversations/:conversationId/delivered",
  rateLimit({ max: 60 }),
  markMessagesDelivered
);

router.post(
  "/conversations/:conversationId/read",
  rateLimit({ max: 60 }),
  markMessagesRead
);
router.patch(
  "/conversations/:conversationId/messages/:messageId",
  rateLimit({ max: 30 }), editMessage
);
router.delete(
  "/conversations/:conversationId/messages/:messageId",
  rateLimit({ max: 30 }), recallMessage
);
router.patch("/conversations/:conversationId/messages/:messageId/pin", rateLimit({ max: 30 }), setPinned);

module.exports = router;
