const prisma = require("../config/prisma");
const bcrypt = require("bcrypt");
const jwt = require("jsonwebtoken");

const publicUserSelect = {
  id: true,
  username: true,
  email: true,
  displayName: true,
  avatarUrl: true,
  bio: true,
  phoneNumber: true,
  status: true,
  createdAt: true
};

const authError = (res, status, code, message) => res.status(status).json({ code, message });

function issueSession(user) {
  if (!process.env.JWT_SECRET || process.env.JWT_SECRET.length < 32) return null;
  return jwt.sign({ userId: user.id }, process.env.JWT_SECRET, { expiresIn: "7d" });
}

const register = async (req, res) => {
  try {
    const { username, email, password, displayName } = req.body || {};

    if (typeof username !== "string" || typeof email !== "string" || typeof password !== "string" || !username.trim() || !email.trim() || !password) {
      return authError(res, 400, "VALIDATION_ERROR", "Vui lòng nhập username, email và mật khẩu.");
    }

    if (password.length < 8 || password.length > 128 || !/^[a-zA-Z0-9_.-]{3,32}$/.test(username.trim()) || email.trim().length > 254 || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email.trim()) || (displayName !== undefined && displayName !== null && (typeof displayName !== "string" || displayName.trim().length > 80))) {
      return authError(res, 400, "VALIDATION_ERROR", "Thông tin đăng ký hoặc mật khẩu không hợp lệ.");
    }

    const usernameNormalized = username.trim().toLowerCase();
    const emailNormalized = email.trim().toLowerCase();
    const displayNameNormalized = typeof displayName === "string" && displayName.trim()
      ? displayName.trim().slice(0, 80)
      : username.trim().slice(0, 80);

    const existingUser = await prisma.user.findFirst({
      where: {
        OR: [
          { username: { equals: usernameNormalized, mode: "insensitive" } },
          { email: { equals: emailNormalized, mode: "insensitive" } }
        ]
      }
    });

    if (existingUser) {
      return authError(res, 409, "IDENTIFIER_UNAVAILABLE", "Username hoặc email đã được sử dụng.");
    }

    if (!process.env.JWT_SECRET || process.env.JWT_SECRET.length < 32) {
      return authError(res, 503, "AUTH_NOT_CONFIGURED", "Dịch vụ xác thực chưa được cấu hình.");
    }

    const passwordHash = await bcrypt.hash(password, 12);

    const user = await prisma.user.create({
      data: {
        username: usernameNormalized,
        email: emailNormalized,
        passwordHash,
        displayName: displayNameNormalized
      },
      select: publicUserSelect
    });
    const token = issueSession(user);

    return res.status(201).json({
      message: "Đăng ký thành công.",
      token,
      expiresIn: 7 * 24 * 60 * 60,
      user
    });
  } catch (error) {
    if (error?.code === "P2002") return authError(res, 409, "IDENTIFIER_UNAVAILABLE", "Username hoặc email đã được sử dụng.");
    console.error("Register error:", error?.code || "internal");
    return authError(res, 500, "INTERNAL_ERROR", "Lỗi máy chủ.");
  }
};

const login = async (req, res) => {
  try {
    const { login, password } = req.body || {};

    if (typeof login !== "string" || typeof password !== "string" || !login.trim() || login.trim().length > 254 || !password || password.length > 128) {
      return authError(res, 400, "VALIDATION_ERROR", "Vui lòng nhập tài khoản và mật khẩu.");
    }

    const user = await prisma.user.findFirst({
      where: {
        OR: [
          { username: { equals: login.trim().toLowerCase(), mode: "insensitive" } },
          { email: { equals: login.trim().toLowerCase(), mode: "insensitive" } }
        ]
      }
    });

    if (!user || !(await bcrypt.compare(password, user.passwordHash))) {
      return res.status(401).json({
        code: "INVALID_CREDENTIALS",
        message: "Tài khoản hoặc mật khẩu không chính xác."
      });
    }

    if (!process.env.JWT_SECRET || process.env.JWT_SECRET.length < 32) {
      return authError(res, 503, "AUTH_NOT_CONFIGURED", "Dịch vụ xác thực chưa được cấu hình.");
    }
    const token = issueSession(user);

    return res.status(200).json({
      message: "Đăng nhập thành công.",
      token,
      expiresIn: 7 * 24 * 60 * 60,
      user: Object.fromEntries(Object.entries(user).filter(([key]) => key !== "passwordHash"))
    });
  } catch (error) {
    console.error("Login error:", error?.code || "internal");
    return authError(res, 500, "INTERNAL_ERROR", "Lỗi máy chủ.");
  }
};

module.exports = { register, login };
