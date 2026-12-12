const assert = require("node:assert/strict");
const { test } = require("node:test");
const bcrypt = require("bcrypt");
const jwt = require("jsonwebtoken");

const users = new Map();
const prisma = {
  conversationMember: {
    async findMany({ where }) {
      return [{ conversationId: `conversation-for-${where.userId}` }];
    }
  },
  user: {
    async findFirst({ where }) {
      const choices = where.OR || [];
      return [...users.values()].find(user => choices.some(choice => {
        const [field, condition] = Object.entries(choice)[0];
        const target = typeof condition === "object" ? condition.equals : condition;
        return user[field].toLowerCase() === target.toLowerCase();
      })) || null;
    },
    async create({ data, select }) {
      const user = { id: "backend-user-1", ...data, avatarUrl: null, bio: null, phoneNumber: null, status: "OFFLINE", createdAt: new Date(), updatedAt: new Date() };
      users.set(user.id, user);
      return Object.fromEntries(Object.keys(select).map(key => [key, user[key]]));
    },
    async findUnique({ where, select }) {
      const user = users.get(where.id);
      return user ? Object.fromEntries(Object.keys(select).map(key => [key, user[key]])) : null;
    },
    async update({ where, data, select }) {
      const user = users.get(where.id);
      if (!user) throw Object.assign(new Error("missing"), { code: "P2025" });
      Object.assign(user, data, { updatedAt: new Date() });
      return Object.fromEntries(Object.keys(select).map(key => [key, user[key]]));
    }
  }
};
const prismaPath = require.resolve("../src/config/prisma");
require.cache[prismaPath] = { id: prismaPath, filename: prismaPath, loaded: true, exports: prisma };
const { register, login } = require("../src/controllers/authController");
const { getMe, updateMe, setAvatar, downloadAvatar, setMyStatus } = require("../src/controllers/userController");
const authMiddleware = require("../src/middleware/authMiddleware");

const response = () => ({
  statusCode: 200,
  status(code) { this.statusCode = code; return this; },
  json(body) { this.body = body; return this; }
});

test("register returns normalized user and usable JWT without password hash", async () => {
  process.env.JWT_SECRET = "chatflow-test-secret-long-enough-for-unit-test";
  users.clear();
  const res = response();
  await register({ body: { username: " New.User ", email: " Test@Example.com ", password: "password123", displayName: " Test User " } }, res);
  assert.equal(res.statusCode, 201);
  assert.equal(res.body.user.username, "new.user");
  assert.equal(res.body.user.email, "test@example.com");
  assert.equal(res.body.user.bio, null);
  assert.equal(res.body.user.phoneNumber, null);
  assert.ok(res.body.token);
  assert.equal(jwt.verify(res.body.token, process.env.JWT_SECRET).userId, res.body.user.id);
  assert.equal(res.body.expiresIn, 604800);
  assert.equal(Object.hasOwn(res.body.user, "passwordHash"), false);
  assert.equal(Object.hasOwn(res.body, "passwordHash"), false);
});

test("register rejects duplicates and invalid input with stable error codes", async () => {
  const duplicate = response();
  await register({ body: { username: "NEW.USER", email: "another@example.com", password: "password123" } }, duplicate);
  assert.equal(duplicate.statusCode, 409);
  assert.equal(duplicate.body.code, "IDENTIFIER_UNAVAILABLE");
  const duplicateEmail = response();
  await register({ body: { username: "another.user", email: "TEST@example.com", password: "password123" } }, duplicateEmail);
  assert.equal(duplicateEmail.statusCode, 409);
  assert.equal(duplicateEmail.body.code, "IDENTIFIER_UNAVAILABLE");
  const invalid = response();
  await register({ body: { username: "x", email: "bad", password: "short" } }, invalid);
  assert.equal(invalid.statusCode, 400);
  assert.equal(invalid.body.code, "VALIDATION_ERROR");
});

test("login accepts username or email and does not reveal which credential is wrong", async () => {
  const user = users.get("backend-user-1");
  user.passwordHash = await bcrypt.hash("password123", 4);
  for (const loginValue of ["NEW.USER", "TEST@EXAMPLE.COM"]) {
    const res = response();
    await login({ body: { login: loginValue, password: "password123" } }, res);
    assert.equal(res.statusCode, 200);
    assert.equal(jwt.verify(res.body.token, process.env.JWT_SECRET).userId, user.id);
    assert.equal(res.body.user.bio, null);
    assert.equal(res.body.user.phoneNumber, null);
    assert.equal(Object.hasOwn(res.body.user, "passwordHash"), false);
  }
  for (const body of [{ login: "missing@example.com", password: "password123" }, { login: "test@example.com", password: "wrong-password" }]) {
    const res = response();
    await login({ body }, res);
    assert.equal(res.statusCode, 401);
    assert.equal(res.body.code, "INVALID_CREDENTIALS");
    assert.equal(res.body.message, "Tài khoản hoặc mật khẩu không chính xác.");
  }
});

test("protected profile routes authenticate JWT and only update profile allowlist", async () => {
  process.env.JWT_SECRET = "chatflow-test-secret-long-enough-for-unit-test";
  const token = jwt.sign({ userId: "backend-user-1" }, process.env.JWT_SECRET, { expiresIn: "5m" });
  const req = { headers: { authorization: `Bearer ${token}` } };
  const authRes = response();
  let next = false;
  await authMiddleware(req, authRes, () => { next = true; });
  assert.equal(next, true);
  assert.equal(req.user.id, "backend-user-1");
  const me = response();
  await getMe(req, me);
  assert.equal(me.statusCode, 200);
  assert.equal(me.body.user.id, "backend-user-1");
  assert.equal(me.body.user.bio, null);
  assert.equal(me.body.user.phoneNumber, null);
  const changed = response();
  await updateMe({ ...req, body: { displayName: "Updated", avatarUrl: "https://example.com/avatar.png" } }, changed);
  assert.equal(changed.statusCode, 200);
  assert.equal(changed.body.user.displayName, "Updated");
  const profile = response();
  await updateMe({ ...req, body: { bio: "  ChatFlow user  ", phoneNumber: "+84 (912) 345-678" } }, profile);
  assert.equal(profile.statusCode, 200);
  assert.equal(profile.body.user.bio, "ChatFlow user");
  assert.equal(profile.body.user.phoneNumber, "+84912345678");
  const cleared = response();
  await updateMe({ ...req, body: { bio: "   ", phoneNumber: null } }, cleared);
  assert.equal(cleared.statusCode, 200);
  assert.equal(cleared.body.user.bio, null);
  assert.equal(cleared.body.user.phoneNumber, null);
  for (const body of [
    { bio: "x".repeat(501) },
    { bio: 3 },
    { phoneNumber: "123-abcd" },
    { phoneNumber: "123456" },
    { phoneNumber: "1".repeat(16) },
    { phoneNumber: 123456789 }
  ]) {
    const invalidProfile = response();
    await updateMe({ ...req, body }, invalidProfile);
    assert.equal(invalidProfile.statusCode, 400);
    assert.equal(invalidProfile.body.code, "VALIDATION_ERROR");
  }
  const forbiddenField = response();
  await updateMe({ ...req, body: { status: "BUSY", id: "other-user", role: "ADMIN", createdAt: "spoofed" } }, forbiddenField);
  assert.equal(forbiddenField.statusCode, 400);
  const statusEvents = [];
  const changedStatus = response();
  await setMyStatus({
    ...req,
    body: { status: "BUSY" },
    app: { get: () => ({ to: room => ({ emit: (event, payload) => statusEvents.push({ room, event, payload }) }) }) }
  }, changedStatus);
  assert.equal(changedStatus.statusCode, 200);
  assert.equal(changedStatus.body.user.status, "BUSY");
  assert.equal(statusEvents[0].event, "user_status");
  assert.equal(statusEvents[0].payload.status, "BUSY");
  const invalidStatus = response();
  await setMyStatus({ ...req, body: { status: "ADMIN" }, app: { get: () => null } }, invalidStatus);
  assert.equal(invalidStatus.statusCode, 400);
  const invalid = response();
  await authMiddleware({ headers: { authorization: "Bearer invalid" } }, invalid, () => {});
  assert.equal(invalid.statusCode, 401);
  assert.equal(invalid.body.code, "UNAUTHENTICATED");
  const expired = response();
  const expiredToken = jwt.sign({ userId: "backend-user-1" }, process.env.JWT_SECRET, { expiresIn: -1 });
  await authMiddleware({ headers: { authorization: `Bearer ${expiredToken}` } }, expired, () => {});
  assert.equal(expired.statusCode, 401);
  assert.equal(expired.body.code, "UNAUTHENTICATED");
});

test("avatar upload stores an authenticated private route and download requires the current matching avatar", async () => {
  const req = {
    user: { id: "backend-user-1" },
    file: { filename: "12345678-1234-1234-1234-123456789abc.png", path: "/unused/avatar.png" }
  };
  const stored = response();
  await setAvatar(req, stored);
  assert.equal(stored.statusCode, 200);
  assert.equal(stored.body.user.avatarUrl, `/api/users/${req.user.id}/avatar/${req.file.filename}`);

  const unauthorized = response();
  await downloadAvatar({ params: { userId: "someone-else", filename: req.file.filename } }, unauthorized);
  assert.equal(unauthorized.statusCode, 404);

  const download = {
    statusCode: 200,
    headers: {},
    status(code) { this.statusCode = code; return this; },
    json(body) { this.body = body; return this; },
    set(headers) { Object.assign(this.headers, headers); return this; },
    type(contentType) { this.contentType = contentType; return this; },
    sendFile(filePath) { this.filePath = filePath; return this; }
  };
  await downloadAvatar({ params: { userId: req.user.id, filename: req.file.filename } }, download);
  assert.equal(download.contentType, "image/png");
  assert.equal(download.headers["Cache-Control"], "private, no-store");
  assert.ok(download.filePath.endsWith(req.file.filename));
});
