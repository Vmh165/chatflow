const assert = require("node:assert/strict");
const { beforeEach, test } = require("node:test");

const prisma = {
  conversationMember: { findUnique: async () => null },
  conversation: { findFirst: async () => null },
  message: { findMany: async () => [] },
  notification: { updateMany: async () => ({ count: 0 }), findFirst: async () => null, findMany: async () => [], count: async () => 0, upsert: async args => args.create },
  user: { findUnique: async ({ where }) => ({ id: where.id }) },
  groupMemberRequest: { findFirst: async () => null, create: async args => ({ id: "request-1", ...args.data }) }
};
const modulePath = require.resolve("../src/config/prisma");
require.cache[modulePath] = { id: modulePath, filename: modulePath, loaded: true, exports: prisma };

const { searchMessages } = require("../src/controllers/searchController");
const { updateGroup, addGroupMember, dissolveGroup, removeGroupMember } = require("../src/controllers/groupController");
const { listNotifications, markNotificationRead } = require("../src/controllers/notificationController");

const response = () => ({ statusCode: 200, status(code) { this.statusCode = code; return this; }, json(body) { this.body = body; return this; } });
const request = () => ({ params: { conversationId: "private-conversation", notificationId: "notification-1" }, query: { q: "secret" }, body: { name: "new name", userId: "other-user" }, user: { id: "outsider" }, app: { get: () => null } });

beforeEach(() => {
  prisma.conversationMember.findUnique = async () => null;
  prisma.conversation.findFirst = async () => null;
  prisma.message.findMany = async () => [];
  prisma.notification.updateMany = async () => ({ count: 0 });
  prisma.notification.findFirst = async () => null;
  prisma.notification.findMany = async () => [];
  prisma.notification.count = async () => 0;
  prisma.notification.upsert = async args => args.create;
  prisma.groupMemberRequest.findFirst = async () => null;
  prisma.groupMemberRequest.create = async args => ({ id: "request-1", ...args.data });
});

test("message search never queries messages for a non-member", async () => {
  let queried = false;
  prisma.message.findMany = async () => { queried = true; return []; };
  const res = response();
  await searchMessages(request(), res);
  assert.equal(res.statusCode, 403);
  assert.equal(queried, false);
});

test("group management rejects non-members before mutation", async () => {
  let mutated = false;
  prisma.conversation.update = async () => { mutated = true; };
  prisma.user = { findUnique: async () => ({ id: "other-user" }) };
  prisma.conversationMember.create = async () => { mutated = true; };
  for (const handler of [updateGroup, addGroupMember, dissolveGroup]) {
    const res = response();
    await handler(request(), res);
    assert.ok([403, 404].includes(res.statusCode));
  }
  assert.equal(mutated, false);
});

test("notification read is scoped to the authenticated recipient", async () => {
  let where;
  prisma.notification.updateMany = async args => { where = args.where; return { count: 0 }; };
  const res = response();
  await markNotificationRead(request(), res);
  assert.equal(where.recipientId, "outsider");
  assert.equal(res.statusCode, 404);
});

test("notification listing is recipient scoped and returns a pagination cursor", async () => {
  let query;
  prisma.notification.findMany = async args => {
    query = args;
    return [{ id: "notification-1" }, { id: "notification-2" }, { id: "notification-3" }];
  };
  prisma.notification.count = async () => 2;
  const res = response();
  await listNotifications({ ...request(), query: { limit: "2" } }, res);
  assert.equal(query.where.recipientId, "outsider");
  assert.equal(query.take, 3);
  assert.equal(res.body.notifications.length, 2);
  assert.equal(res.body.nextCursor, "notification-2");
  assert.equal(res.body.unreadCount, 2);
});

test("member additions honor approval settings and queue a request", async () => {
  let membershipCreated = false;
  prisma.conversationMember.findUnique = async ({ where }) => {
    if (where.conversationId_userId.userId === "outsider") return {
      role: "MEMBER", canManageMembers: false, canApproveMembers: false,
      conversation: { id: "private-conversation", type: "GROUP", name: "Test", allowMemberAdd: true, requireMemberApproval: true }
    };
    return null;
  };
  prisma.conversationMember.create = async () => { membershipCreated = true; };
  prisma.conversationMember.findMany = async () => [{ userId: "owner" }];
  const req = { ...request(), body: { userId: "target-user" } };
  const res = response();
  await addGroupMember(req, res);
  assert.equal(res.statusCode, 202);
  assert.equal(res.body.request.id, "request-1");
  assert.equal(membershipCreated, false);
});

test("removed group members receive a removal event after their conversation room is revoked", async () => {
  prisma.conversationMember.findUnique = async ({ where }) => ({
    role: where.conversationId_userId.userId === "outsider" ? "OWNER" : "MEMBER",
    canManageMembers: false,
    conversation: { id: "private-conversation", type: "GROUP", allowMemberRemove: false }
  });
  prisma.conversationMember.delete = async () => ({ id: "membership" });
  prisma.notification.upsert = async args => args.create;
  const emitted = [];
  let revoked = false;
  const io = {
    in: () => ({ socketsLeave: () => { revoked = true; } }),
    to: room => ({ emit: (event, payload) => emitted.push({ room, event, payload }) })
  };
  const req = { ...request(), params: { conversationId: "private-conversation", userId: "removed-user" }, app: { get: () => io } };
  const res = response();
  await removeGroupMember(req, res);
  assert.equal(res.statusCode, 200);
  assert.equal(revoked, true);
  assert.ok(emitted.some(item => item.room === "user:removed-user" && item.event === "group_member_removed"));
  assert.ok(emitted.some(item => item.room === "conversation:private-conversation" && item.event === "group_member_removed"));
});

test("group dissolution emits only after the conversation delete succeeds", async () => {
  const events = [];
  prisma.conversationMember.findUnique = async () => ({ role: "OWNER", conversation: { type: "GROUP" } });
  prisma.message.findMany = async () => [];
  prisma.conversation.findUnique = async () => ({ imageUrl: null });
  prisma.conversation.delete = async () => { events.push("delete"); return {}; };
  const io = { to: room => ({ emit: event => events.push(["emit", room, event]) }) };
  const req = { ...request(), app: { get: () => io } };
  const res = response();

  await dissolveGroup(req, res);

  assert.equal(res.statusCode, 200);
  assert.deepEqual(events, ["delete", ["emit", "conversation:private-conversation", "group_dissolved"]]);
});

test("failed group deletion does not emit a group dissolution event", async () => {
  const events = [];
  prisma.conversationMember.findUnique = async () => ({ role: "OWNER", conversation: { type: "GROUP" } });
  prisma.message.findMany = async () => [];
  prisma.conversation.findUnique = async () => ({ imageUrl: null });
  prisma.conversation.delete = async () => { throw new Error("database delete failed"); };
  const io = { to: () => ({ emit: event => events.push(event) }) };
  const req = { ...request(), app: { get: () => io } };
  const res = response();

  await dissolveGroup(req, res);

  assert.equal(res.statusCode, 500);
  assert.deepEqual(events, []);
});
