const jwt = require("jsonwebtoken");
const prisma = require("../config/prisma");

const authMiddleware = async (req, res, next) => {
  try {
    const authHeader = req.headers.authorization;

    if (!authHeader || !authHeader.startsWith("Bearer ") || authHeader.slice(7).includes(" ")) {
      return res.status(401).json({
        code: "UNAUTHENTICATED",
        message: "Vui lòng đăng nhập."
      });
    }

    if (!process.env.JWT_SECRET || process.env.JWT_SECRET.length < 32) {
      return res.status(503).json({ code: "AUTH_NOT_CONFIGURED", message: "Dịch vụ xác thực chưa được cấu hình." });
    }

    const token = authHeader.split(" ")[1];

    const decoded = jwt.verify(token, process.env.JWT_SECRET);

    const user = await prisma.user.findUnique({
      where: { id: decoded.userId },
      select: {
        id: true,
        username: true,
        email: true,
        displayName: true,
        avatarUrl: true,
        bio: true,
        phoneNumber: true,
        status: true
      }
    });

    if (!user) {
      return res.status(401).json({
        code: "UNAUTHENTICATED",
        message: "Tài khoản không tồn tại."
      });
    }

    req.user = user;
    next();
  } catch (error) {
    return res.status(401).json({
      code: "UNAUTHENTICATED",
      message: "Token không hợp lệ hoặc đã hết hạn."
    });
  }
};

module.exports = authMiddleware;
