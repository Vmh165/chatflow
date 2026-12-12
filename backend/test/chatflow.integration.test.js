const assert = require("node:assert/strict");
const fs = require("node:fs/promises");
const path = require("node:path");
const { test } = require("node:test");
const {
  assertTestDatabasePair,
  assertConnectedTestDatabase
} = require("./helpers/testDatabaseGuard");
const { cleanupIntegrationFixtures } = require("./helpers/cleanupIntegrationFixtures");

const testUrl = process.env.CHATFLOW_TEST_DATABASE_URL;
const cleanupUrl = process.env.CHATFLOW_TEST_MIGRATOR_DATABASE_URL;
const skipReason = !testUrl
  ? "CHATFLOW_TEST_DATABASE_URL is not provisioned in the process environment"
  : !cleanupUrl
    ? "CHATFLOW_TEST_MIGRATOR_DATABASE_URL is not provisioned in the process environment"
    : false;

test("ChatFlow REST and Socket.IO end-to-end lifecycle", { skip: skipReason, timeout: 60_000 }, async () => {
  assertTestDatabasePair(testUrl, cleanupUrl);

  process.env.DATABASE_URL = testUrl;
  process.env.JWT_SECRET = process.env.CHATFLOW_TEST_JWT_SECRET || "chatflow-integration-test-secret-000000000000";
  const { httpServer: server, io: socketServer, getMissingSchemaRequirements } = require("../src/server");
  const prisma = require("../src/config/prisma");
  const { PrismaClient } = require("@prisma/client");
  const cleanupPrisma = new PrismaClient({ datasources: { db: { url: cleanupUrl } } });
  const { io: connectSocket } = require("socket.io-client");
  const createdUserIds = [];
  const createdConversationIds = [];
  const uploadedFiles = [];
  const sockets = [];
  let base;
  const request = async (route, { token, method = "GET", body, headers = {} } = {}) => {
    const response = await fetch(`${base}${route}`, {
      method,
      headers: { ...(token ? { authorization: `Bearer ${token}` } : {}), ...(body && !(body instanceof FormData) ? { "content-type": "application/json" } : {}), ...headers },
      body: body === undefined ? undefined : body instanceof FormData ? body : JSON.stringify(body)
    });
    let payload = {};
    if (response.headers.get("content-type")?.includes("application/json")) payload = await response.json();
    return { response, payload };
  };
  const createUser = async suffix => {
    const unique = `${Date.now()}-${Math.random().toString(36).slice(2, 9)}`;
    const data = { username: `cf${suffix}${unique}`.slice(0, 32), email: `cf-${suffix}-${unique}@example.test`, password: "integration-password-123" };
    const created = await request("/api/auth/register", { method: "POST", body: data });
    assert.equal(created.response.status, 201);
    createdUserIds.push(created.payload.user.id);
    const loggedIn = await request("/api/auth/login", { method: "POST", body: { login: data.username, password: data.password } });
    assert.equal(loggedIn.response.status, 200);
    return { ...created.payload.user, token: loggedIn.payload.token };
  };
  const socketFor = async token => {
    const socket = connectSocket(base, { auth: { token }, transports: ["websocket"] });
    sockets.push(socket);
    await new Promise((resolve, reject) => {
      socket.once("connect", resolve);
      socket.once("connect_error", reject);
      setTimeout(() => reject(new Error("Socket.IO connection timed out")), 8000).unref();
    });
    return socket;
  };
  const emitAck = (socket, event, data) => new Promise((resolve, reject) => {
    const timer = setTimeout(() => reject(new Error(`${event} acknowledgement timed out`)), 8000);
    socket.emit(event, data, result => { clearTimeout(timer); resolve(result); });
  });

  try {
    await assertConnectedTestDatabase(prisma, "chatflow_test");
    await assertConnectedTestDatabase(cleanupPrisma, "chatflow_test_migrator");
    assert.deepEqual(await getMissingSchemaRequirements(), []);

    server.listen(0, "127.0.0.1");
    await new Promise((resolve, reject) => { server.once("listening", resolve); server.once("error", reject); });
    base = `http://127.0.0.1:${server.address().port}`;

    const [alice, bob, carol] = await Promise.all([createUser("a"), createUser("b"), createUser("c")]);
    assert.equal(alice.bio, null);
    assert.equal(alice.phoneNumber, null);
    const initialProfile = await request("/api/users/me", { token: alice.token });
    assert.equal(initialProfile.response.status, 200);
    assert.equal(initialProfile.payload.user.id, alice.id);
    assert.equal(initialProfile.payload.user.bio, null);
    assert.equal(initialProfile.payload.user.phoneNumber, null);
    assert.equal((await request("/api/users/me")).response.status, 401);
    const profileUpdate = await request("/api/users/me", {
      token: alice.token,
      method: "PATCH",
      body: { bio: "  Android profile integration  ", phoneNumber: "+1 (555) 123-4567" }
    });
    assert.equal(profileUpdate.response.status, 200);
    assert.equal(profileUpdate.payload.user.bio, "Android profile integration");
    assert.equal(profileUpdate.payload.user.phoneNumber, "+15551234567");
    const profileReload = await request("/api/users/me", { token: alice.token });
    assert.equal(profileReload.payload.user.bio, "Android profile integration");
    assert.equal(profileReload.payload.user.phoneNumber, "+15551234567");
    const invalidProfile = await request("/api/users/me", { token: alice.token, method: "PATCH", body: { phoneNumber: "not-a-number" } });
    assert.equal(invalidProfile.response.status, 400);
    assert.equal(invalidProfile.payload.code, "VALIDATION_ERROR");
    const forbiddenProfileFields = await request("/api/users/me", { token: alice.token, method: "PATCH", body: { id: bob.id, role: "ADMIN", status: "BUSY" } });
    assert.equal(forbiddenProfileFields.response.status, 400);
    const avatarForm = new FormData();
    avatarForm.set("file", new Blob([Buffer.from([137, 80, 78, 71, 13, 10, 26, 10, 0])], { type: "image/png" }), "avatar.png");
    const avatar = await request("/api/users/me/avatar", { token: alice.token, method: "PATCH", body: avatarForm });
    assert.equal(avatar.response.status, 200);
    const avatarFilename = avatar.payload.user.avatarUrl.split("/").at(-1);
    uploadedFiles.push(avatarFilename);
    assert.equal((await request(avatar.payload.user.avatarUrl)).response.status, 401);
    assert.equal((await request(avatar.payload.user.avatarUrl, { token: bob.token })).response.status, 200);

    const spoofedAvatarForm = new FormData();
    spoofedAvatarForm.set("file", new Blob(["not a png"], { type: "image/png" }), "spoof.png");
    assert.equal((await request("/api/users/me/avatar", { token: alice.token, method: "PATCH", body: spoofedAvatarForm })).response.status, 400);

    const incoming = await request("/api/friends/requests", { token: alice.token, method: "POST", body: { receiverId: bob.id } });
    assert.equal(
      incoming.response.status,
      201,
      `POST /api/friends/requests returned ${incoming.response.status}: ${JSON.stringify({ code: incoming.payload.code, message: incoming.payload.message })}`
    );
    const friendship = await request(`/api/friends/requests/${incoming.payload.request.id}/accept`, { token: bob.token, method: "POST", body: {} });
    assert.equal(friendship.response.status, 200);
    assert.equal((await request("/api/friends", { token: alice.token })).response.status, 200);

    const [direct, concurrentDirect] = await Promise.all([
      request("/api/chat/direct", { token: alice.token, method: "POST", body: { friendId: bob.id } }),
      request("/api/chat/direct", { token: alice.token, method: "POST", body: { friendId: bob.id } })
    ]);
    assert.deepEqual([direct.response.status, concurrentDirect.response.status].sort(), [200, 201]);
    assert.equal(direct.payload.conversation.id, concurrentDirect.payload.conversation.id);
    const conversationId = direct.payload.conversation.id;
    createdConversationIds.push(conversationId);
    assert.equal((await request(`/api/chat/conversations/${conversationId}/messages`, { token: carol.token })).response.status, 403);
    assert.equal((await request(`/api/chat/conversations/${conversationId}/messages`, { token: carol.token, method: "POST", body: { content: "forbidden" } })).response.status, 403);
    const listed = await request("/api/chat/conversations?limit=10", { token: alice.token });
    assert.ok(listed.payload.conversations.some(item => item.id === conversationId));

    const first = await request(`/api/chat/conversations/${conversationId}/messages`, { token: alice.token, method: "POST", body: { content: "integration needle", clientMessageId: "rest-message-1" } });
    assert.equal(first.response.status, 201);
    const messageEventKey = `message:${first.payload.data.id}:${bob.id}`;
    assert.ok(await prisma.notification.findUnique({ where: { eventKey: messageEventKey }, select: { id: true } }));
    const duplicate = await request(`/api/chat/conversations/${conversationId}/messages`, { token: alice.token, method: "POST", body: { content: "integration needle", clientMessageId: "rest-message-1" } });
    assert.equal(duplicate.payload.duplicate, true);
    assert.equal(await prisma.notification.count({ where: { eventKey: messageEventKey } }), 1);
    const replyAsBob = await request(`/api/chat/conversations/${conversationId}/messages`, { token: bob.token, method: "POST", body: { content: "reply", replyToId: first.payload.data.id } });
    assert.equal(replyAsBob.response.status, 201);
    assert.equal(replyAsBob.payload.data.replyTo.status, "SENT");
    const newestPage = await request(`/api/chat/conversations/${conversationId}/messages?limit=1`, { token: alice.token });
    assert.equal(newestPage.payload.messages.length, 1);
    assert.ok(newestPage.payload.nextCursor);
    const olderPage = await request(`/api/chat/conversations/${conversationId}/messages?limit=1&before=${newestPage.payload.nextCursor}`, { token: alice.token });
    assert.equal(olderPage.payload.messages.length, 1);
    assert.notEqual(olderPage.payload.messages[0].id, newestPage.payload.messages[0].id);
    const bobCannotEditAlice = await request(`/api/chat/conversations/${conversationId}/messages/${first.payload.data.id}`, { token: bob.token, method: "PATCH", body: { content: "unauthorized" } });
    const bobCannotRecallAlice = await request(`/api/chat/conversations/${conversationId}/messages/${first.payload.data.id}`, { token: bob.token, method: "DELETE" });
    assert.equal(bobCannotEditAlice.response.status, 404);
    assert.equal(bobCannotRecallAlice.response.status, 404);
    const reply = await request(`/api/chat/conversations/${conversationId}/messages`, { token: bob.token, method: "POST", body: { content: "reply", replyToId: first.payload.data.id } });
    assert.equal(reply.payload.data.replyTo.status, "SENT");
    await request(`/api/chat/conversations/${conversationId}/messages/${first.payload.data.id}`, { token: alice.token, method: "DELETE" });
    let history = await request(`/api/chat/conversations/${conversationId}/messages?limit=20`, { token: bob.token });
    const recalled = history.payload.messages.find(message => message.id === first.payload.data.id);
    assert.equal(recalled.status, "DELETED");
    assert.equal(history.payload.messages.find(message => message.id === reply.payload.data.id).replyTo.status, "DELETED");
    const editedReply = await request(`/api/chat/conversations/${conversationId}/messages/${reply.payload.data.id}`, { token: bob.token, method: "PATCH", body: { content: "edited reply" } });
    assert.equal(editedReply.response.status, 200);
    await request(`/api/chat/conversations/${conversationId}/messages/${reply.payload.data.id}`, { token: bob.token, method: "DELETE" });

    const receiptMessage = await request(`/api/chat/conversations/${conversationId}/messages`, { token: alice.token, method: "POST", body: { content: "receipt target" } });
    const delivered = await request(`/api/chat/conversations/${conversationId}/delivered`, { token: bob.token, method: "POST", body: { messageIds: [receiptMessage.payload.data.id] } });
    assert.equal(delivered.response.status, 200);
    const read = await request(`/api/chat/conversations/${conversationId}/read`, { token: bob.token, method: "POST", body: { messageIds: [receiptMessage.payload.data.id] } });
    assert.equal(read.payload.updatedCount, 1);
    const pinned = await request(`/api/chat/conversations/${conversationId}/messages/${receiptMessage.payload.data.id}/pin`, { token: alice.token, method: "PATCH", body: {} });
    assert.ok(pinned.payload.message.pinnedAt);
    const search = await request(`/api/chat/conversations/${conversationId}/messages/search?q=receipt`, { token: alice.token });
    assert.ok(search.payload.messages.some(message => message.id === receiptMessage.payload.data.id));

    const form = new FormData();
    form.set("content", "private image");
    form.set("file", new Blob([Buffer.from([137, 80, 78, 71, 13, 10, 26, 10, 0])], { type: "image/png" }), "image.png");
    const attachment = await request(`/api/chat/conversations/${conversationId}/messages`, { token: alice.token, method: "POST", body: form });
    const attachmentFilename = attachment.payload.data?.attachmentUrl;
    if (attachmentFilename) uploadedFiles.push(attachmentFilename);
    assert.equal(attachment.response.status, 201);
    assert.ok(attachmentFilename);
    assert.equal((await fs.stat(path.resolve(__dirname, "../uploads", attachmentFilename))).mode & 0o777, 0o600);
    assert.equal((await request(`/api/chat/files/${attachmentFilename}`, { token: bob.token })).response.status, 200);
    assert.equal((await request(`/api/chat/files/${attachmentFilename}`, { token: carol.token })).response.status, 403);
    await request(`/api/chat/conversations/${conversationId}/messages/${attachment.payload.data.id}`, { token: alice.token, method: "DELETE" });
    assert.equal((await request(`/api/chat/files/${attachmentFilename}`, { token: alice.token })).response.status, 404);

    const spoofedForm = new FormData();
    spoofedForm.set("file", new Blob(["not a png"], { type: "image/png" }), "spoof.png");
    assert.equal((await request(`/api/chat/conversations/${conversationId}/messages`, { token: alice.token, method: "POST", body: spoofedForm })).response.status, 400);

    const conversationSearch = await request(`/api/chat/conversations/search?q=${encodeURIComponent(bob.username.slice(0, 5))}`, { token: alice.token });
    assert.equal(conversationSearch.response.status, 200);
    const userSearch = await request("/api/users/search?q=cf", { token: alice.token });
    assert.equal(userSearch.response.status, 200);

    const aliceSocket = await socketFor(alice.token);
    const aliceSecondSocket = await socketFor(alice.token);
    const bobSocket = await socketFor(bob.token);
    const realtimeMessagePromise = new Promise((resolve, reject) => {
      const timer = setTimeout(() => reject(new Error("new_message event timed out")), 8000);
      bobSocket.once("new_message", message => { clearTimeout(timer); resolve(message); });
    });
    const socketSend = await emitAck(aliceSocket, "send_message", { conversationId, content: "socket event", clientMessageId: "socket-message-1" });
    assert.equal(socketSend.success, true);
    const realtimeMessage = await realtimeMessagePromise;
    assert.equal(realtimeMessage.id, socketSend.message.id);
    const socketDuplicate = await emitAck(aliceSocket, "send_message", { conversationId, content: "socket event", clientMessageId: "socket-message-1" });
    assert.equal(socketDuplicate.duplicate, true);

    const concurrentClientMessageId = "socket-concurrent-retry";
    const concurrentResults = await Promise.all([
      emitAck(aliceSocket, "send_message", { conversationId, content: "concurrent retry", clientMessageId: concurrentClientMessageId }),
      emitAck(aliceSecondSocket, "send_message", { conversationId, content: "concurrent retry", clientMessageId: concurrentClientMessageId })
    ]);
    assert.ok(concurrentResults.every(result => result.success));
    assert.equal(concurrentResults[0].message.id, concurrentResults[1].message.id);
    assert.equal(await prisma.message.count({ where: { conversationId, senderId: alice.id, clientMessageId: concurrentClientMessageId } }), 1);

    assert.equal((await emitAck(bobSocket, "typing", { conversationId, isTyping: true })).success, true);
    assert.equal((await emitAck(bobSocket, "message_delivered", { conversationId, messageIds: [socketSend.message.id] })).success, true);
    assert.equal((await emitAck(bobSocket, "mark_messages_read", { conversationId, messageIds: [socketSend.message.id] })).success, true);
    bobSocket.disconnect();
    await new Promise(resolve => setTimeout(resolve, 100));
    const offlineMessage = await emitAck(aliceSocket, "send_message", { conversationId, content: "sent while recipient disconnected", clientMessageId: "offline-sync-message" });
    assert.equal(offlineMessage.success, true);
    const reconnectedBobSocket = await socketFor(bob.token);
    const resyncedHistory = await request(`/api/chat/conversations/${conversationId}/messages?limit=100`, { token: bob.token });
    assert.ok(resyncedHistory.payload.messages.some(message => message.id === offlineMessage.message.id));
    aliceSocket.disconnect();
    await new Promise(resolve => setTimeout(resolve, 200));
    assert.equal((await prisma.user.findUnique({ where: { id: alice.id }, select: { status: true } })).status, "ONLINE");
    assert.equal(aliceSecondSocket.connected, true);

    const group = await request("/api/chat/groups", { token: alice.token, method: "POST", body: { name: "Integration group", memberIds: [bob.id] } });
    assert.equal(group.response.status, 201);
    const groupId = group.payload.conversation.id;
    createdConversationIds.push(groupId);
    const groupImageForm = new FormData();
    groupImageForm.set("file", new Blob([Buffer.from([137, 80, 78, 71, 13, 10, 26, 10, 0])], { type: "image/png" }), "group.png");
    const groupImageUpdate = await request(`/api/chat/groups/${groupId}`, { token: alice.token, method: "PATCH", body: groupImageForm });
    assert.equal(groupImageUpdate.response.status, 200);
    uploadedFiles.push(groupImageUpdate.payload.conversation.imageUrl);
    assert.equal((await request(`/api/chat/group-images/${groupImageUpdate.payload.conversation.imageUrl}`, { token: carol.token })).response.status, 404);
    assert.equal((await request(`/api/chat/groups/${groupId}`, { token: alice.token, method: "PATCH", body: { name: "Renamed group" } })).response.status, 200);
    assert.equal((await request(`/api/chat/groups/${groupId}`, { token: alice.token, method: "PATCH", body: { allowMemberAdd: true } })).response.status, 200);
    const joinRequest = await request(`/api/chat/groups/${groupId}/members`, { token: bob.token, method: "POST", body: { userId: carol.id } });
    assert.equal(joinRequest.response.status, 202);
    const pendingRequests = await request(`/api/chat/groups/${groupId}/requests`, { token: alice.token });
    assert.ok(pendingRequests.payload.requests.some(item => item.id === joinRequest.payload.request.id));
    assert.equal((await request(`/api/chat/groups/${groupId}/requests/${joinRequest.payload.request.id}/approve`, { token: alice.token, method: "POST", body: {} })).response.status, 200);
    const groupFileForm = new FormData();
    groupFileForm.set("file", new Blob([Buffer.from([137, 80, 78, 71, 13, 10, 26, 10, 0])], { type: "image/png" }), "group-file.png");
    const groupFileMessage = await request(`/api/chat/conversations/${groupId}/messages`, { token: carol.token, method: "POST", body: groupFileForm });
    assert.equal(groupFileMessage.response.status, 201);
    uploadedFiles.push(groupFileMessage.payload.data.attachmentUrl);
    assert.equal((await request(`/api/chat/files/${groupFileMessage.payload.data.attachmentUrl}`, { token: alice.token })).response.status, 200);
    assert.equal((await request(`/api/chat/groups/${groupId}/members/${carol.id}`, { token: alice.token, method: "DELETE" })).response.status, 200);
    assert.equal((await request(`/api/chat/files/${groupFileMessage.payload.data.attachmentUrl}`, { token: carol.token })).response.status, 403);
    assert.equal((await request(`/api/chat/conversations/${groupId}/messages`, { token: carol.token })).response.status, 403);
    const groupMessage = await request(`/api/chat/conversations/${groupId}/messages`, { token: bob.token, method: "POST", body: { content: "group message" } });
    assert.equal(groupMessage.response.status, 201);
    assert.equal((await request("/api/notifications", { token: bob.token })).response.status, 200);
    const notifications = await request("/api/notifications", { token: bob.token });
    if (notifications.payload.notifications.length) {
      assert.equal((await request(`/api/notifications/${notifications.payload.notifications[0].id}/read`, { token: bob.token, method: "PATCH", body: {} })).response.status, 200);
    }
    assert.equal((await request(`/api/chat/groups/${groupId}/transfer-ownership`, { token: alice.token, method: "POST", body: { userId: bob.id } })).response.status, 200);
    assert.equal((await request(`/api/chat/groups/${groupId}`, { token: bob.token, method: "DELETE" })).response.status, 200);
  } finally {
    await Promise.all(sockets.map(socket => new Promise(resolve => {
      if (!socket.connected) return resolve();
      socket.once("disconnect", resolve);
      socket.close();
    })));
    try {
      if (server.listening) await new Promise(resolve => socketServer.close(resolve));
      if (createdUserIds.length || createdConversationIds.length || uploadedFiles.length) {
        await cleanupIntegrationFixtures({
          runtimePrisma: prisma,
          cleanupPrisma,
          createdUserIds,
          createdConversationIds,
          uploadedFiles,
          uploadsDir: path.resolve(__dirname, "../uploads")
        });
      }
    } finally {
      await Promise.all([prisma.$disconnect(), cleanupPrisma.$disconnect()]);
    }
  }
});
