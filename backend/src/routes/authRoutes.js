const express = require("express");
const { register, login } = require("../controllers/authController");
const rateLimit = require("../middleware/rateLimit");

const router = express.Router();

router.post("/register", rateLimit({ max: 5 }), register);
router.post("/login", rateLimit({ max: 10 }), login);

module.exports = router;
