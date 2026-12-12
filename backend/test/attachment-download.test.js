const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const { test, beforeEach, afterEach } = require("node:test");

const testUploadDir = path.resolve(__dirname, "../uploads");
const sampleFile = "11111111-2222-3333-4444-555555555555.png";
const sampleFilePath = path.join(testUploadDir, sampleFile);

const mockPrisma = {
  message: {
    findFirst: async () => null
  },
  conversationMember: {
    findUnique: async () => null
  }
};

const prismaModulePath = require.resolve("../src/config/prisma");
require.cache[prismaModulePath] = {
  id: prismaModulePath,
  filename: prismaModulePath,
  loaded: true,
  exports: mockPrisma
};

const {
  downloadAttachment,
  downloadMessageAttachment
} = require("../src/controllers/chatController");

const makeResponse = () => {
  const headers = {};
  const res = {
    statusCode: 200,
    headers,
    status(code) {
      this.statusCode = code;
      return this;
    },
    json(body) {
      this.body = body;
      return this;
    },
    set(key, val) {
      if (typeof key === "object") {
        Object.assign(headers, key);
      } else {
        headers[key.toLowerCase()] = val;
      }
      return this;
    },
    type(t) {
      headers["content-type"] = t;
      return this;
    },
    sendFile(filePath) {
      this.sentFilePath = filePath;
      return this;
    }
  };
  return res;
};

beforeEach(() => {
  // Create a temporary sample file in uploads for testing
  fs.mkdirSync(testUploadDir, { recursive: true });
  fs.writeFileSync(sampleFilePath, Buffer.from("fake-png-content"));
});

afterEach(() => {
  if (fs.existsSync(sampleFilePath)) {
    fs.unlinkSync(sampleFilePath);
  }
});

test("downloadAttachment: valid download returns 200 and inline content headers", async () => {
  mockPrisma.message.findFirst = async () => ({
    id: "msg-1",
    conversationId: "conv-1",
    attachmentUrl: sampleFile,
    attachmentType: "image/png"
  });
  mockPrisma.conversationMember.findUnique = async () => ({ id: "member-1" });

  const res = makeResponse();
  const req = {
    params: { filename: sampleFile },
    user: { id: "user-1" },
    query: {}
  };

  await downloadAttachment(req, res);

  assert.equal(res.statusCode, 200);
  assert.equal(res.headers["content-type"], "image/png");
  assert.equal(res.headers["content-disposition"], `inline; filename="${sampleFile}"`);
  assert.equal(res.headers["cache-control"], "private, no-store");
  assert.equal(res.headers["x-content-type-options"], "nosniff");
  assert.equal(res.sentFilePath, sampleFilePath);
});

test("downloadAttachment: query ?download=true sets Content-Disposition to attachment", async () => {
  mockPrisma.message.findFirst = async () => ({
    id: "msg-1",
    conversationId: "conv-1",
    attachmentUrl: sampleFile,
    attachmentType: "image/png"
  });
  mockPrisma.conversationMember.findUnique = async () => ({ id: "member-1" });

  const res = makeResponse();
  const req = {
    params: { filename: sampleFile },
    user: { id: "user-1" },
    query: { download: "true" }
  };

  await downloadAttachment(req, res);

  assert.equal(res.statusCode, 200);
  assert.equal(res.headers["content-disposition"], `attachment; filename="${sampleFile}"`);
});

test("downloadAttachment: rejects non-member of conversation with 403", async () => {
  mockPrisma.message.findFirst = async () => ({
    id: "msg-1",
    conversationId: "conv-secret",
    attachmentUrl: sampleFile,
    attachmentType: "image/png"
  });
  mockPrisma.conversationMember.findUnique = async () => null; // not a member

  const res = makeResponse();
  const req = {
    params: { filename: sampleFile },
    user: { id: "user-outsider" }
  };

  await downloadAttachment(req, res);

  assert.equal(res.statusCode, 403);
  assert.equal(res.body.message, "Bạn không có quyền tải tệp này.");
  assert.equal(res.sentFilePath, undefined);
});

test("downloadAttachment: returns 404 when message or attachment record not found in DB", async () => {
  mockPrisma.message.findFirst = async () => null;

  const res = makeResponse();
  const req = {
    params: { filename: sampleFile },
    user: { id: "user-1" }
  };

  await downloadAttachment(req, res);

  assert.equal(res.statusCode, 404);
  assert.equal(res.body.message, "Không tìm thấy tệp.");
});

test("downloadAttachment: returns 404 when physical file is missing from disk", async () => {
  const missingFilename = "22222222-3333-4444-5555-666666666666.jpg";
  mockPrisma.message.findFirst = async () => ({
    id: "msg-missing-disk",
    conversationId: "conv-1",
    attachmentUrl: missingFilename,
    attachmentType: "image/jpeg"
  });
  mockPrisma.conversationMember.findUnique = async () => ({ id: "member-1" });

  const res = makeResponse();
  const req = {
    params: { filename: missingFilename },
    user: { id: "user-1" }
  };

  await downloadAttachment(req, res);

  assert.equal(res.statusCode, 404);
  assert.equal(res.body.message, "Không tìm thấy tệp trên máy chủ.");
});

test("downloadAttachment: path traversal and invalid filename regex rejected with 404", async () => {
  const traversalAttacks = [
    "../../etc/passwd",
    "../uploads/sample.png",
    "/root/.ssh/id_rsa",
    "invalid-filename.sh",
    "11111111-2222-3333-4444-555555555555.exe"
  ];

  for (const filename of traversalAttacks) {
    const res = makeResponse();
    const req = {
      params: { filename },
      user: { id: "user-1" }
    };

    await downloadAttachment(req, res);
    assert.equal(res.statusCode, 404, `Attack ${filename} must return 404`);
    assert.equal(res.body.message, "Không tìm thấy tệp.");
  }
});

test("downloadMessageAttachment: loads attachment via messageId", async () => {
  mockPrisma.message.findFirst = async ({ where }) => {
    if (where.id === "msg-valid-id") {
      return {
        id: "msg-valid-id",
        conversationId: "conv-1",
        attachmentUrl: sampleFile,
        attachmentType: "image/png"
      };
    }
    if (where.attachmentUrl === sampleFile) {
      return {
        id: "msg-valid-id",
        conversationId: "conv-1",
        attachmentUrl: sampleFile,
        attachmentType: "image/png"
      };
    }
    return null;
  };
  mockPrisma.conversationMember.findUnique = async () => ({ id: "member-1" });

  const res = makeResponse();
  const req = {
    params: { messageId: "msg-valid-id" },
    user: { id: "user-1" },
    query: {}
  };

  await downloadMessageAttachment(req, res);

  assert.equal(res.statusCode, 200);
  assert.equal(res.sentFilePath, sampleFilePath);
});

test("downloadMessageAttachment: returns 404 when message has no attachment", async () => {
  mockPrisma.message.findFirst = async () => ({
    id: "msg-text-only",
    conversationId: "conv-1",
    attachmentUrl: null,
    attachmentType: null
  });

  const res = makeResponse();
  const req = {
    params: { messageId: "msg-text-only" },
    user: { id: "user-1" }
  };

  await downloadMessageAttachment(req, res);

  assert.equal(res.statusCode, 404);
  assert.equal(res.body.message, "Tin nhắn không có tệp đính kèm.");
});
