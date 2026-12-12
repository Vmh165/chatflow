const multer = require("multer");
const fs = require("node:fs");
const path = require("node:path");
const crypto = require("node:crypto");

const uploadDir = path.resolve(__dirname, "../../uploads");
fs.mkdirSync(uploadDir, { recursive: true, mode: 0o700 });
fs.chmodSync(uploadDir, 0o700);

const allowed = new Map([
  ["image/jpeg", new Set([".jpg", ".jpeg"])],
  ["image/png", new Set([".png"])],
  ["image/gif", new Set([".gif"])],
  ["image/webp", new Set([".webp"])],
  ["application/pdf", new Set([".pdf"])],
  ["text/plain", new Set([".txt"]) ]
]);
const allowedImages = new Map([
  ["image/jpeg", new Set([".jpg", ".jpeg"])],
  ["image/png", new Set([".png"])],
  ["image/gif", new Set([".gif"])],
  ["image/webp", new Set([".webp"])]
]);

const storage = multer.diskStorage({
  destination: (_req, _file, callback) => callback(null, uploadDir),
  filename: (_req, file, callback) => {
    const ext = path.extname(file.originalname).toLowerCase();
    callback(null, `${crypto.randomUUID()}${ext}`);
  }
});

const upload = multer({
  storage,
  limits: { fileSize: 10 * 1024 * 1024, files: 1, fields: 10 },
  fileFilter: (_req, file, callback) => {
    const ext = path.extname(file.originalname).toLowerCase();
    if (!allowed.get(file.mimetype)?.has(ext)) {
      return callback(new Error("Loại tệp không được hỗ trợ."));
    }
    return callback(null, true);
  }
});

const avatarUpload = multer({
  storage,
  limits: { fileSize: 5 * 1024 * 1024, files: 1, fields: 0 },
  fileFilter: (_req, file, callback) => {
    const ext = path.extname(file.originalname).toLowerCase();
    if (!allowedImages.get(file.mimetype)?.has(ext)) {
      return callback(new Error("Ảnh đại diện chỉ hỗ trợ JPEG, PNG, GIF hoặc WebP."));
    }
    return callback(null, true);
  }
});

async function verifySignature(file) {
  if (file.mimetype === "text/plain") {
    try {
      const decoder = new TextDecoder("utf-8", { fatal: true });
      for await (const chunk of fs.createReadStream(file.path)) {
        if (chunk.includes(0)) return false;
        decoder.decode(chunk, { stream: true });
      }
      decoder.decode();
      return true;
    } catch {
      return false;
    }
  }
  const handle = await fs.promises.open(file.path, "r");
  try {
    const buffer = Buffer.alloc(16);
    const { bytesRead } = await handle.read(buffer, 0, buffer.length, 0);
    const head = buffer.subarray(0, bytesRead);
    const signatures = {
      "image/jpeg": () => head[0] === 0xff && head[1] === 0xd8 && head[2] === 0xff,
      "image/png": () => head.subarray(0, 8).equals(Buffer.from([137, 80, 78, 71, 13, 10, 26, 10])),
      "image/gif": () => ["GIF87a", "GIF89a"].includes(head.toString("ascii", 0, 6)),
      "image/webp": () => head.toString("ascii", 0, 4) === "RIFF" && head.toString("ascii", 8, 12) === "WEBP",
      "application/pdf": () => head.toString("ascii", 0, 5) === "%PDF-"
    };
    return Boolean(signatures[file.mimetype]?.());
  } finally {
    await handle.close();
  }
}

module.exports = { upload, avatarUpload, uploadDir, verifySignature };
