const assert = require("node:assert/strict");
const { test } = require("node:test");

const prisma = { user: { findFirst: async () => null } };
const modulePath = require.resolve("../src/config/prisma");
require.cache[modulePath] = { id: modulePath, filename: modulePath, loaded: true, exports: prisma };
const { register, login } = require("../src/controllers/authController");
const { sendFriendRequest } = require("../src/controllers/friendController");

const makeResponse = () => ({ statusCode: 200, status(code) { this.statusCode = code; return this; }, json(body) { this.body = body; return this; } });

test("registration rejects non-string and malformed user input without database writes", async () => {
  let writes = 0;
  prisma.user.create = async () => { writes += 1; };
  for (const body of [undefined, { username: {}, email: "a@b.com", password: "password123" }, { username: "x", email: "bad", password: "password123" }]) {
    const res = makeResponse();
    await register({ body }, res);
    assert.equal(res.statusCode, 400);
  }
  assert.equal(writes, 0);
});

test("login rejects malformed credentials and friend requests reject self-targets", async () => {
  const invalidLogin = makeResponse();
  await login({ body: { login: {}, password: "password123" } }, invalidLogin);
  assert.equal(invalidLogin.statusCode, 400);

  const selfRequest = makeResponse();
  await sendFriendRequest({ body: { receiverId: "same-user" }, user: { id: "same-user" } }, selfRequest);
  assert.equal(selfRequest.statusCode, 400);
});
