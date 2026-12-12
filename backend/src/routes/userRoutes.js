const express = require("express");
const { searchUsers, getMe, updateMe, setAvatar, downloadAvatar, setMyStatus } = require("../controllers/userController");
const blockController = require("../controllers/blockController");
const authMiddleware = require("../middleware/authMiddleware");
const rateLimit = require("../middleware/rateLimit");
const { receiveAvatar } = require("../middleware/avatarUpload");

const router = express.Router();

router.get("/me", authMiddleware, getMe);
router.patch("/me", authMiddleware, rateLimit({ max: 20 }), updateMe);
router.patch("/me/avatar", authMiddleware, rateLimit({ max: 5 }), receiveAvatar, setAvatar);
router.patch("/me/status", authMiddleware, rateLimit({ max: 20 }), setMyStatus);
router.get("/search", authMiddleware, rateLimit({ max: 60 }), searchUsers);

// Block routes
router.get("/blocked", authMiddleware, rateLimit({ max: 60 }), blockController.getBlockedUsers);
router.post("/:targetUserId/block", authMiddleware, rateLimit({ max: 20 }), blockController.blockUser);
router.delete("/:targetUserId/block", authMiddleware, rateLimit({ max: 20 }), blockController.unblockUser);
router.get("/:targetUserId/block-status", authMiddleware, rateLimit({ max: 60 }), blockController.getBlockStatus);

router.get("/:userId/avatar/:filename", authMiddleware, rateLimit({ max: 60 }), downloadAvatar);

module.exports = router;
