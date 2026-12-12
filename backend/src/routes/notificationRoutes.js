const express = require("express");
const authMiddleware = require("../middleware/authMiddleware");
const rateLimit = require("../middleware/rateLimit");
const { listNotifications, markNotificationRead, markAllNotificationsRead } = require("../controllers/notificationController");

const router = express.Router();
router.use(authMiddleware);
router.get("/", rateLimit({ max: 60 }), listNotifications);
router.patch("/read-all", rateLimit({ max: 60 }), markAllNotificationsRead);
router.patch("/:notificationId/read", rateLimit({ max: 60 }), markNotificationRead);

module.exports = router;
