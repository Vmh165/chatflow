const fs = require("node:fs/promises");
const { avatarUpload, verifySignature } = require("./upload");

function receiveAvatar(req, res, next) {
  avatarUpload.single("file")(req, res, async error => {
    if (error) {
      const status = error.code === "LIMIT_FILE_SIZE" ? 413 : 400;
      return res.status(status).json({
        code: status === 413 ? "FILE_TOO_LARGE" : "INVALID_FILE",
        message: error.message || "Ảnh đại diện không hợp lệ."
      });
    }
    if (!req.file) return res.status(400).json({ code: "VALIDATION_ERROR", message: "Cần gửi ảnh trong field file." });
    try {
      await fs.chmod(req.file.path, 0o600);
      if (!(await verifySignature(req.file))) {
        await fs.unlink(req.file.path).catch(() => {});
        return res.status(400).json({ code: "INVALID_FILE", message: "Nội dung ảnh không khớp định dạng." });
      }
      return next();
    } catch {
      await fs.unlink(req.file.path).catch(() => {});
      return res.status(500).json({ code: "INTERNAL_ERROR", message: "Không thể lưu ảnh an toàn." });
    }
  });
}

module.exports = { receiveAvatar };
