const assert = require("node:assert/strict");
const { test } = require("node:test");
const express = require("express");
const { Readable } = require("node:stream");
const rateLimit = require("../src/middleware/rateLimit");
const { app, io, isAllowedSocketOrigin, getMissingSchemaRequirements } = require("../src/server");
const { socketRateLimited, acknowledgeSocketMessageConflict } = require("../src/socket/chatSocket");
const prisma = require("../src/config/prisma");

test("rate limiter blocks requests after the configured allowance", () => {
  const middleware = rateLimit({ windowMs: 60_000, max: 1 });
  const makeCall = () => {
    const response = {
      headers: {}, statusCode: 200,
      set(name, value) { this.headers[name] = value; return this; },
      status(code) { this.statusCode = code; return this; },
      json(body) { this.body = body; return this; }
    };
    let nextCalled = false;
    middleware({ ip: `test-${Math.random()}`, baseUrl: "/security", path: "/rate" }, response, () => { nextCalled = true; });
    return { response, nextCalled };
  };

  const first = makeCall();
  assert.equal(first.nextCalled, true);
  assert.equal(first.response.headers["RateLimit-Remaining"], "0");
  const second = makeCall();
  assert.equal(second.nextCalled, true);
});

test("rate limiter returns 429 for repeated requests from the same client", () => {
  const middleware = rateLimit({ windowMs: 60_000, max: 1 });
  const req = { ip: "security-test-fixed", baseUrl: "/security", path: "/repeat" };
  const call = () => {
    const res = { statusCode: 200, set() { return this; }, status(code) { this.statusCode = code; return this; }, json(body) { this.body = body; return this; } };
    let nextCalled = false;
    middleware(req, res, () => { nextCalled = true; });
    return { res, nextCalled };
  };
  assert.equal(call().nextCalled, true);
  const blocked = call();
  assert.equal(blocked.nextCalled, false);
  assert.equal(blocked.res.statusCode, 429);
});

test("Socket.IO origin policy permits native clients and rejects unlisted browser origins", () => {
  assert.equal(isAllowedSocketOrigin(undefined), true);
  assert.equal(isAllowedSocketOrigin("https://origin-not-configured.invalid"), false);
  io.engine.opts.allowRequest({ headers: { origin: "https://origin-not-configured.invalid" } }, (_error, allowed) => {
    assert.equal(allowed, false);
  });
});

test("Socket.IO mutation limits are shared by sockets for the same user", () => {
  const userId = `socket-limit-${Math.random()}`;
  assert.equal(socketRateLimited(userId, "send_message", 2), false);
  assert.equal(socketRateLimited(userId, "send_message", 2), false);
  assert.equal(socketRateLimited(userId, "send_message", 2), true);
});

test("Socket.IO acknowledges a concurrent idempotent message retry after a unique conflict", async () => {
  const originalFindFirst = prisma.message.findFirst;
  const storedMessage = { id: "stored-message", clientMessageId: "retry-1" };
  let lookup;
  prisma.message.findFirst = async query => { lookup = query; return storedMessage; };
  let acknowledgement;
  try {
    const handled = await acknowledgeSocketMessageConflict(
      { code: "P2002" },
      { userId: "user-1", conversationId: "conversation-1", clientMessageId: " retry-1 ", callback: value => { acknowledgement = value; } }
    );
    assert.equal(handled, true);
    assert.deepEqual(lookup.where, { senderId: "user-1", conversationId: "conversation-1", clientMessageId: "retry-1" });
    assert.deepEqual(acknowledgement, { success: true, message: storedMessage, duplicate: true });
  } finally {
    prisma.message.findFirst = originalFindFirst;
  }
});

test("liveness and malformed JSON handlers work without binding a network port", async () => {
  const livezLayer = app.router.stack.find(layer => layer.route?.path === "/livez");
  let livezBody;
  livezLayer.route.stack[0].handle({}, { json(body) { livezBody = body; } });
  assert.deepEqual(livezBody, { status: "OK" });

  const req = Readable.from(["{"]);
  req.method = "POST";
  req.url = "/api/auth/register";
  req.originalUrl = req.url;
  req.headers = { "content-type": "application/json", "content-length": "1" };
  const parseError = await new Promise(resolve => express.json({ limit: "1mb" })(req, {}, resolve));
  assert.equal(parseError.type, "entity.parse.failed");

  const errorHandler = app.router.stack.at(-1).handle;
  const response = {
    statusCode: 200,
    status(code) { this.statusCode = code; return this; },
    json(body) { this.body = body; return this; }
  };
  errorHandler(parseError, req, response, error => { throw error; });
  assert.equal(response.statusCode, 400);
  assert.deepEqual(response.body, { message: "JSON yêu cầu không hợp lệ." });
});

test("readiness checks every Prisma enum value used by the backend", async () => {
  const originalQueryRaw = prisma.$queryRaw;
  const statements = [];
  prisma.$queryRaw = async strings => {
    statements.push(strings.join(" "));
    return [];
  };

  try {
    assert.deepEqual(await getMissingSchemaRequirements(), []);
    const enumQuery = statements[1];
    for (const requirement of [
      "('UserStatus', 'BUSY')",
      "('FriendRequestStatus', 'CANCELLED')",
      "('ConversationType', 'GROUP')",
      "('MemberRole', 'DEPUTY')",
      "('GroupRequestStatus', 'APPROVED')",
      "('MessageStatus', 'DELETED')",
      "('ReceiptStatus', 'READ')",
      "('NotificationType', 'GROUP_ROLE_CHANGED')"
    ]) {
      assert.ok(enumQuery.includes(requirement), `Missing readiness requirement ${requirement}`);
    }
  } finally {
    prisma.$queryRaw = originalQueryRaw;
  }
});
