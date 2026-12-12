const express = require("express");
const authMiddleware = require("../middleware/authMiddleware");
const rateLimit = require("../middleware/rateLimit");
const { getIceServers, getCallHistory } = require("../controllers/callController");

const router = express.Router();

router.use(authMiddleware);

router.get("/ice-servers", rateLimit({ max: 60 }), getIceServers);
router.get("/history", rateLimit({ max: 60 }), getCallHistory);

module.exports = router;
