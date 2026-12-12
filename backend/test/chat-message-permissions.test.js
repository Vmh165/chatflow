const assert = require("node:assert/strict");
const { beforeEach, test } = require("node:test");

const prisma = {
  user: { findUnique: async () => ({ id: "user-1", username: "user-1" }), update: async () => {} },
  conversationMember: { findUnique: async () => null },
  message: { findFirst: async () => null, update: async () => null },
  conversation: { update: async () => {} },
  messageReceipt: { updateMany: async () => ({ count: 0 }), findMany: async () => [] }
};
prisma.$transaction = async callback => callback(prisma);

const prismaModulePath = require.resolve("../src/config/prisma");
require.cache[prismaModulePath] = {
  id: prismaModulePath,
  filename: prismaModulePath,
  loaded: true,
  exports: prisma
};

const { editMessage, recallMessage, getMessages, sendMessage, markMessagesDelivered, markMessagesRead, downloadAttachment } = require("../src/controllers/chatController");
const initializeSocket = require("../src/socket/chatSocket");

const makeResponse = () => ({
  statusCode: 200,
  status(code) {
    this.statusCode = code;
    return this;
  },
  json(body) {
    this.body = body;
    return this;
  }
});

const makeRequest = (io = null) => ({
  params: { conversationId: "conversation-1", messageId: "message-1" },
  body: { content: "updated content" },
  user: { id: "user-1" },
  app: { get: () => io }
});

beforeEach(() => {
  prisma.user.findUnique = async () => ({ id: "user-1", username: "user-1" });
  prisma.user.update = async () => {};
  prisma.conversationMember.findUnique = async () => null;
  prisma.conversationMember.findMany = async () => [];
  prisma.message.findFirst = async () => null;
  prisma.message.findMany = async () => [];
  prisma.message.create = async args => args;
  prisma.conversation.update = async () => {};
  prisma.messageReceipt.updateMany = async () => ({ count: 0 });
  prisma.messageReceipt.findMany = async () => [];
  prisma.message.update = async () => null;
  prisma.$transaction = async callback => callback(prisma);
});

const makeSocketHandlers = async () => {
  process.env.JWT_SECRET = "unit-test-secret";
  const jwt = require("jsonwebtoken");
  const middleware = [];
  const emitted = [];
  let connectionHandler;
  const io = {
    use: handler => middleware.push(handler),
    on: (event, handler) => {
      if (event === "connection") connectionHandler = handler;
    },
    to: () => ({ emit: (event, payload) => emitted.push({ event, payload }) })
  };
  initializeSocket(io);

  const handlers = {};
  const socket = {
    handshake: { auth: { token: jwt.sign({ userId: "user-1" }, process.env.JWT_SECRET) } },
    broadcast: { emit: () => {} },
    to: room => ({ emit: (event, payload) => emitted.push({ room, event, payload }) }),
    join: () => {},
    leave: () => {},
    on: (event, handler) => { handlers[event] = handler; }
  };
  await new Promise((resolve, reject) => {
    middleware[0](socket, error => error ? reject(error) : resolve());
  });
  await connectionHandler(socket);
  return { handlers, emitted };
};

test("REST edit rejects a user who is not a conversation member", async () => {
  let messageLookupCalled = false;
  prisma.message.findFirst = async () => {
    messageLookupCalled = true;
    return { id: "message-1" };
  };

  const response = makeResponse();
  await editMessage(makeRequest(), response);

  assert.equal(response.statusCode, 403);
  assert.equal(messageLookupCalled, false);
});

test("REST recall rejects a user who is not a conversation member", async () => {
  let messageLookupCalled = false;
  prisma.message.findFirst = async () => {
    messageLookupCalled = true;
    return { id: "message-1" };
  };

  const response = makeResponse();
  await recallMessage(makeRequest(), response);

  assert.equal(response.statusCode, 403);
  assert.equal(messageLookupCalled, false);
});

test("REST edit still requires the message to belong to the requesting sender", async () => {
  prisma.conversationMember.findUnique = async () => ({ userId: "user-1" });
  let updateCalled = false;
  prisma.message.findFirst = async ({ where }) => {
    assert.equal(where.senderId, "user-1");
    return null;
  };
  prisma.message.update = async () => {
    updateCalled = true;
  };

  const response = makeResponse();
  await editMessage(makeRequest(), response);

  assert.equal(response.statusCode, 404);
  assert.equal(updateCalled, false);
});

test("REST recall stores DELETED and exposes it in history and realtime payload", async () => {
  prisma.conversationMember.findUnique = async () => ({ userId: "user-1" });
  prisma.message.findFirst = async () => ({ id: "message-1" });
  let updateArgs;
  prisma.message.update = async (args) => {
    updateArgs = args;
    return { id: "message-1", status: args.data.status, deletedAt: args.data.deletedAt };
  };
  let emitted;
  const io = { to: () => ({ emit: (event, payload) => { emitted = { event, payload }; } }) };

  const response = makeResponse();
  await recallMessage(makeRequest(io), response);

  assert.equal(updateArgs.data.status, "DELETED");
  assert.equal(response.body.data.status, "DELETED");
  assert.ok(response.body.data.deletedAt);
  assert.equal(emitted.event, "message_recalled");
  assert.equal(emitted.payload.status, "DELETED");
  assert.ok(emitted.payload.deletedAt);
});

test("Socket.IO edit and recall reject non-members before looking up a message", async () => {
  let messageLookupCalled = false;
  prisma.message.findFirst = async () => {
    messageLookupCalled = true;
    return { id: "message-1" };
  };
  const { handlers } = await makeSocketHandlers();

  const editResult = await new Promise(resolve => handlers.edit_message({
    conversationId: "conversation-1", messageId: "message-1", content: "updated"
  }, resolve));
  const recallResult = await new Promise(resolve => handlers.recall_message({
    conversationId: "conversation-1", messageId: "message-1"
  }, resolve));

  assert.equal(editResult.success, false);
  assert.equal(recallResult.success, false);
  assert.equal(messageLookupCalled, false);
});

test("Socket.IO recall stores and emits DELETED status", async () => {
  prisma.conversationMember.findUnique = async () => ({ userId: "user-1" });
  prisma.message.findFirst = async () => ({ id: "message-1" });
  let updateArgs;
  prisma.message.update = async args => { updateArgs = args; };
  const { handlers, emitted } = await makeSocketHandlers();

  const result = await new Promise(resolve => handlers.recall_message({
    conversationId: "conversation-1", messageId: "message-1"
  }, resolve));

  assert.equal(updateArgs.data.status, "DELETED");
  assert.equal(result.status, "DELETED");
  assert.ok(result.deletedAt);
  assert.equal(emitted[0].event, "message_recalled");
  assert.equal(emitted[0].payload.status, "DELETED");
});

test("history rejects malformed limits and cursors outside the conversation", async () => {
  prisma.conversationMember.findUnique = async () => ({ userId: "user-1" });
  const invalidLimit = makeResponse();
  await getMessages({ ...makeRequest(), query: { limit: "nope" } }, invalidLimit);
  assert.equal(invalidLimit.statusCode, 400);

  prisma.message.findFirst = async () => null;
  const foreignCursor = makeResponse();
  await getMessages({ ...makeRequest(), query: { before: "message-from-other-chat" } }, foreignCursor);
  assert.equal(foreignCursor.statusCode, 400);
});

test("REST reply accepts a recalled parent and requests its deletion state", async () => {
  prisma.conversationMember.findUnique = async () => ({ userId: "user-1" });
  let transactionUsed = false;
  let conversationUpdated = false;
  prisma.$transaction = async callback => { transactionUsed = true; return callback(prisma); };
  prisma.conversation.update = async () => { conversationUpdated = true; };
  let createArgs;
  prisma.message.findFirst = async () => ({ id: "parent-1", status: "DELETED", deletedAt: new Date() });
  prisma.message.create = async args => { createArgs = args; return { id: "reply-1", ...args.data, receipts: [] }; };
  const request = {
    params: { conversationId: "conversation-1" },
    body: { content: "reply", replyToId: "parent-1" },
    user: { id: "user-1" },
    app: { get: () => null }
  };
  const response = makeResponse();
  await sendMessage(request, response);
  assert.equal(response.statusCode, 201);
  assert.equal(createArgs.data.replyToId, "parent-1");
  assert.equal(createArgs.include.replyTo.select.status, true);
  assert.equal(createArgs.include.replyTo.select.deletedAt, true);
  assert.equal(transactionUsed, true);
  assert.equal(conversationUpdated, true);
});

test("REST receipts reject non-members before updating receipt rows", async () => {
  let writes = 0;
  prisma.conversationMember.findUnique = async () => null;
  prisma.messageReceipt.updateMany = async () => { writes += 1; return { count: 0 }; };
  const delivered = makeResponse();
  await markMessagesDelivered({ ...makeRequest(), body: { messageIds: ["message-1"] } }, delivered);
  const read = makeResponse();
  await markMessagesRead({ ...makeRequest(), body: {} }, read);
  assert.equal(delivered.statusCode, 403);
  assert.equal(read.statusCode, 403);
  assert.equal(writes, 0);
});

test("Socket.IO receipt and typing events reject non-members", async () => {
  let writes = 0;
  prisma.conversationMember.findUnique = async () => null;
  prisma.messageReceipt.updateMany = async () => { writes += 1; return { count: 0 }; };
  const { handlers } = await makeSocketHandlers();
  const delivered = await new Promise(resolve => handlers.message_delivered({ conversationId: "conversation-1", messageIds: ["message-1"] }, resolve));
  const read = await new Promise(resolve => handlers.mark_messages_read({ conversationId: "conversation-1" }, resolve));
  const typing = await new Promise(resolve => handlers.typing({ conversationId: "conversation-1", isTyping: true }, resolve));
  assert.equal(delivered.success, false);
  assert.equal(read.success, false);
  assert.equal(typing.success, false);
  assert.equal(writes, 0);
});

test("Socket.IO rejects client supplied attachment metadata", async () => {
  const { handlers } = await makeSocketHandlers();
  const result = await new Promise(resolve => handlers.send_message({
    conversationId: "conversation-1", content: "hello", attachmentType: "image/png"
  }, resolve));
  assert.equal(result.success, false);
});

test("Socket.IO idempotent replies retain recalled parent state", async () => {
  prisma.conversationMember.findUnique = async () => ({ id: "membership-1" });
  let previousQuery;
  prisma.message.findFirst = async args => { previousQuery = args; return { id: "message-1", replyTo: { status: "DELETED" } }; };
  const { handlers } = await makeSocketHandlers();
  const result = await new Promise(resolve => handlers.send_message({
    conversationId: "conversation-1", content: "retry", clientMessageId: "stable-id"
  }, resolve));
  assert.equal(result.duplicate, true);
  assert.equal(previousQuery.include.replyTo.select.status, true);
  assert.equal(previousQuery.include.replyTo.select.deletedAt, true);
});

test("Socket.IO retries return the winning message after a concurrent unique conflict", async () => {
  prisma.conversationMember.findUnique = async () => ({ id: "membership-1" });
  let lookupCount = 0;
  const storedMessage = { id: "winning-message", clientMessageId: "stable-race-id" };
  prisma.message.findFirst = async () => (++lookupCount === 1 ? null : storedMessage);
  prisma.message.create = async () => { throw { code: "P2002" }; };
  const { handlers } = await makeSocketHandlers();

  const result = await new Promise(resolve => handlers.send_message({
    conversationId: "conversation-1", content: "retry", clientMessageId: "stable-race-id"
  }, resolve));

  assert.deepEqual(result, { success: true, message: storedMessage, duplicate: true });
  assert.equal(lookupCount, 2);
});

test("leaving a conversation clears the user's typing indicator", async () => {
  prisma.conversationMember.findUnique = async () => ({ id: "membership-1" });
  const { handlers, emitted } = await makeSocketHandlers();
  await new Promise(resolve => handlers.typing({ conversationId: "conversation-1", isTyping: true }, resolve));
  const result = await new Promise(resolve => handlers.leave_conversation({ conversationId: "conversation-1" }, resolve));
  assert.equal(result.success, true);
  assert.ok(emitted.some(item => item.event === "typing" && item.payload.isTyping === false));
});

test("attachment download checks conversation membership", async () => {
  prisma.message.findFirst = async () => ({ id: "message-1", conversationId: "conversation-1", attachmentType: "image/png" });
  prisma.conversationMember.findUnique = async () => null;
  const response = makeResponse();
  response.set = () => response;
  response.type = () => response;
  response.sendFile = () => { throw new Error("must not send unauthorized file"); };
  await downloadAttachment({ params: { filename: "123e4567-e89b-12d3-a456-426614174000.png" }, user: { id: "outsider" } }, response);
  assert.equal(response.statusCode, 403);
});
