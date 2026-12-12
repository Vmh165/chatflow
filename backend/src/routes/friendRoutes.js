const express = require("express");
const router = express.Router();

const authMiddleware = require("../middleware/authMiddleware");
const rateLimit = require("../middleware/rateLimit");

const {
  sendFriendRequest,
  getIncomingRequests,
  getOutgoingRequests,
  acceptFriendRequest,
  rejectFriendRequest,
  cancelFriendRequest,
  getFriends,
  unfriend
} = require("../controllers/friendController");

router.use(authMiddleware);

router.get("/", getFriends);
router.delete("/:friendId", rateLimit({ max: 10 }), unfriend);

router.post("/requests", rateLimit({ max: 10 }), sendFriendRequest);
router.get("/requests/incoming", getIncomingRequests);
router.get("/requests/outgoing", getOutgoingRequests);
router.post("/requests/:requestId/accept", rateLimit({ max: 20 }), acceptFriendRequest);
router.post("/requests/:requestId/reject", rateLimit({ max: 20 }), rejectFriendRequest);
router.post("/requests/:requestId/cancel", rateLimit({ max: 20 }), cancelFriendRequest);

module.exports = router;
