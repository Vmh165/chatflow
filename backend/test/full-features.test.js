const assert = require("node:assert/strict");
const { beforeEach, test } = require("node:test");

const prisma = {
  conversationMember: {
    findUnique: async () => null,
    findMany: async () => [],
    count: async () => 2,
    delete: async () => ({}),
    create: async args => args.data,
    update: async () => ({})
  },
  conversation: {
    findUnique: async () => null,
    delete: async () => ({})
  },
  message: {
    findMany: async () => []
  },
  notification: {
    updateMany: async () => ({ count: 1 }),
    count: async () => 0,
    findMany: async () => [],
    upsert: async args => args.create
  },
  user: {
    findUnique: async () => ({ id: "target-user" })
  },
  block: {
    upsert: async args => args.create,
    deleteMany: async () => ({ count: 1 }),
    findMany: async () => [],
    findUnique: async () => null,
    findFirst: async () => null
  },
  call: {
    findFirst: async () => null,
    findMany: async () => []
  }
};
prisma.$transaction = async callback => callback(prisma);

const modulePath = require.resolve("../src/config/prisma");
require.cache[modulePath] = { id: modulePath, filename: modulePath, loaded: true, exports: prisma };

const {
  removeGroupMember,
  changeMemberRole
} = require("../src/controllers/groupController");

const {
  markAllNotificationsRead
} = require("../src/controllers/notificationController");

const {
  getConversationDetail,
  getConversationMedia,
  getConversationFiles,
  clearConversationHistory
} = require("../src/controllers/chatController");

const {
  blockUser,
  unblockUser,
  getBlockStatus
} = require("../src/controllers/blockController");

const {
  getIceServers
} = require("../src/controllers/callController");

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

beforeEach(() => {
  prisma.conversationMember.findUnique = async () => null;
  prisma.conversationMember.findMany = async () => [];
  prisma.conversationMember.count = async () => 2;
  prisma.conversationMember.delete = async () => ({});
  prisma.conversationMember.update = async () => ({});
  prisma.conversation.findUnique = async () => null;
  prisma.conversation.delete = async () => ({});
  prisma.message.findMany = async () => [];
  prisma.notification.updateMany = async () => ({ count: 1 });
  prisma.notification.count = async () => 0;
  prisma.notification.findMany = async () => [];
  prisma.notification.upsert = async args => args.create;
  prisma.user.findUnique = async () => ({ id: "target-user" });
  prisma.block.upsert = async args => args.create;
  prisma.block.deleteMany = async () => ({ count: 1 });
  prisma.block.findMany = async () => [];
  prisma.block.findUnique = async () => null;
  prisma.block.findFirst = async () => null;
  prisma.$transaction = async callback => callback(prisma);
});

// 1. Group Role Hierarchy & Auto-Dissolution
test("removeGroupMember: Deputy cannot remove another Deputy (returns 403)", async () => {
  prisma.conversationMember.findUnique = async ({ where }) => {
    const uid = where.conversationId_userId.userId;
    if (uid === "actor-deputy") return { role: "DEPUTY", conversation: { id: "c-1", type: "GROUP", allowMemberRemove: true } };
    if (uid === "target-deputy") return { role: "DEPUTY", conversation: { id: "c-1", type: "GROUP" } };
    return null;
  };

  const req = {
    params: { conversationId: "c-1", userId: "target-deputy" },
    user: { id: "actor-deputy" },
    app: { get: () => null }
  };
  const res = makeResponse();
  await removeGroupMember(req, res);
  assert.equal(res.statusCode, 403);
  assert.match(res.body.message, /cao hơn hoặc bằng/);
});

test("removeGroupMember: Member cannot remove Deputy even if allowMemberRemove is true (returns 403)", async () => {
  prisma.conversationMember.findUnique = async ({ where }) => {
    const uid = where.conversationId_userId.userId;
    if (uid === "actor-member") return { role: "MEMBER", conversation: { id: "c-1", type: "GROUP", allowMemberRemove: true } };
    if (uid === "target-deputy") return { role: "DEPUTY", conversation: { id: "c-1", type: "GROUP" } };
    return null;
  };

  const req = {
    params: { conversationId: "c-1", userId: "target-deputy" },
    user: { id: "actor-member" },
    app: { get: () => null }
  };
  const res = makeResponse();
  await removeGroupMember(req, res);
  assert.equal(res.statusCode, 403);
  assert.match(res.body.message, /cao hơn hoặc bằng/);
});

test("removeGroupMember: Owner can remove Deputy (returns 200)", async () => {
  let deleted = false;
  prisma.conversationMember.findUnique = async ({ where }) => {
    const uid = where.conversationId_userId.userId;
    if (uid === "actor-owner") return { role: "OWNER", conversation: { id: "c-1", type: "GROUP" } };
    if (uid === "target-deputy") return { role: "DEPUTY", conversation: { id: "c-1", type: "GROUP" } };
    return null;
  };
  prisma.conversationMember.delete = async () => { deleted = true; return {}; };

  const req = {
    params: { conversationId: "c-1", userId: "target-deputy" },
    user: { id: "actor-owner" },
    app: { get: () => null }
  };
  const res = makeResponse();
  await removeGroupMember(req, res);
  assert.equal(res.statusCode, 200);
  assert.equal(deleted, true);
});

test("removeGroupMember: Owner cannot leave if group has other members without transfer (returns 403)", async () => {
  prisma.conversationMember.count = async () => 3;
  prisma.conversationMember.findUnique = async ({ where }) => ({
    role: "OWNER",
    conversation: { id: "c-1", type: "GROUP" }
  });

  const req = {
    params: { conversationId: "c-1", userId: "actor-owner" },
    user: { id: "actor-owner" },
    app: { get: () => null }
  };
  const res = makeResponse();
  await removeGroupMember(req, res);
  assert.equal(res.statusCode, 403);
  assert.match(res.body.message, /chuyển quyền trước khi rời nhóm/);
});

test("removeGroupMember: Last member (Owner) leaving automatically dissolves the group", async () => {
  prisma.conversationMember.count = async () => 1;
  prisma.conversationMember.findUnique = async () => ({
    role: "OWNER",
    conversation: { id: "c-1", type: "GROUP" }
  });
  let convDeleted = false;
  prisma.conversation.delete = async () => { convDeleted = true; return {}; };
  const emitted = [];
  const io = {
    in: () => ({ socketsLeave: () => {} }),
    to: room => ({ emit: (event, payload) => emitted.push({ room, event, payload }) })
  };

  const req = {
    params: { conversationId: "c-1", userId: "actor-owner" },
    user: { id: "actor-owner" },
    app: { get: () => io }
  };
  const res = makeResponse();
  await removeGroupMember(req, res);
  assert.equal(res.statusCode, 200);
  assert.equal(convDeleted, true);
  assert.ok(emitted.some(e => e.event === "group_dissolved"));
});

test("changeMemberRole: Owner can promote Member to DEPUTY", async () => {
  let updatedRole = null;
  prisma.conversationMember.findUnique = async ({ where }) => {
    const uid = where.conversationId_userId.userId;
    if (uid === "actor-owner") return { role: "OWNER", conversation: { id: "c-1", type: "GROUP" } };
    if (uid === "target-member") return { role: "MEMBER", conversation: { id: "c-1", type: "GROUP" } };
    return null;
  };
  prisma.conversationMember.update = async ({ data }) => {
    updatedRole = data.role;
    return { role: data.role };
  };

  const req = {
    params: { conversationId: "c-1", userId: "target-member" },
    body: { role: "DEPUTY" },
    user: { id: "actor-owner" },
    app: { get: () => null }
  };
  const res = makeResponse();
  await changeMemberRole(req, res);
  assert.equal(res.statusCode, 200);
  assert.equal(updatedRole, "DEPUTY");
});

test("changeMemberRole: Non-owner cannot change member role (returns 403)", async () => {
  prisma.conversationMember.findUnique = async ({ where }) => {
    const uid = where.conversationId_userId.userId;
    if (uid === "actor-deputy") return { role: "DEPUTY", conversation: { id: "c-1", type: "GROUP" } };
    if (uid === "target-member") return { role: "MEMBER", conversation: { id: "c-1", type: "GROUP" } };
    return null;
  };

  const req = {
    params: { conversationId: "c-1", userId: "target-member" },
    body: { role: "DEPUTY" },
    user: { id: "actor-deputy" },
    app: { get: () => null }
  };
  const res = makeResponse();
  await changeMemberRole(req, res);
  assert.equal(res.statusCode, 403);
});

// 2. Notifications: markAllNotificationsRead
test("markAllNotificationsRead: updates unread notifications and emits socket event", async () => {
  let updateWhere;
  prisma.notification.updateMany = async ({ where }) => {
    updateWhere = where;
    return { count: 3 };
  };
  prisma.notification.count = async () => 0;
  const emitted = [];
  const io = {
    to: room => ({ emit: (event, payload) => emitted.push({ room, event, payload }) })
  };

  const req = {
    user: { id: "user-1" },
    app: { get: () => io }
  };
  const res = makeResponse();
  await markAllNotificationsRead(req, res);
  assert.equal(res.statusCode, 200);
  assert.equal(res.body.updatedCount, 3);
  assert.equal(updateWhere.recipientId, "user-1");
  assert.equal(updateWhere.isRead, false);
  assert.ok(emitted.some(e => e.room === "user:user-1" && e.event === "notification_read_all"));
});

// 3. Chat Information: detail, media, files, clear history
test("getConversationDetail: returns details for a valid member", async () => {
  prisma.conversationMember.findUnique = async () => ({ id: "mem-1" });
  prisma.conversation.findUnique = async () => ({
    id: "c-1",
    name: "Nhóm Chat",
    type: "GROUP",
    members: []
  });

  const req = {
    params: { conversationId: "c-1" },
    user: { id: "user-1" }
  };
  const res = makeResponse();
  await getConversationDetail(req, res);
  assert.equal(res.statusCode, 200);
  assert.equal(res.body.conversation.name, "Nhóm Chat");
});

test("getConversationDetail: returns 403 for outsider", async () => {
  prisma.conversationMember.findUnique = async () => null;

  const req = {
    params: { conversationId: "c-1" },
    user: { id: "outsider" }
  };
  const res = makeResponse();
  await getConversationDetail(req, res);
  assert.equal(res.statusCode, 403);
});

test("getConversationMedia: queries image and video attachments with cursor pagination", async () => {
  prisma.conversationMember.findUnique = async () => ({ id: "mem-1" });
  let findArgs;
  prisma.message.findMany = async args => {
    findArgs = args;
    return [{ id: "m-1", attachmentType: "image/png" }];
  };

  const req = {
    params: { conversationId: "c-1" },
    query: { limit: "10" },
    user: { id: "user-1" }
  };
  const res = makeResponse();
  await getConversationMedia(req, res);
  assert.equal(res.statusCode, 200);
  assert.equal(res.body.media.length, 1);
  assert.ok(findArgs.where.OR);
});

test("getConversationFiles: queries non-media attachments with cursor pagination", async () => {
  prisma.conversationMember.findUnique = async () => ({ id: "mem-1" });
  let findArgs;
  prisma.message.findMany = async args => {
    findArgs = args;
    return [{ id: "m-2", attachmentType: "application/pdf" }];
  };

  const req = {
    params: { conversationId: "c-1" },
    query: { limit: "10" },
    user: { id: "user-1" }
  };
  const res = makeResponse();
  await getConversationFiles(req, res);
  assert.equal(res.statusCode, 200);
  assert.equal(res.body.files.length, 1);
  assert.ok(findArgs.where.attachmentUrl);
});

test("clearConversationHistory: updates member clearedAt and returns timestamp", async () => {
  let updatedData;
  prisma.conversationMember.findUnique = async () => ({ id: "mem-1" });
  prisma.conversationMember.update = async ({ data }) => {
    updatedData = data;
    return {};
  };

  const req = {
    params: { conversationId: "c-1" },
    user: { id: "user-1" },
    app: { get: () => null }
  };
  const res = makeResponse();
  await clearConversationHistory(req, res);
  assert.equal(res.statusCode, 200);
  assert.ok(updatedData.clearedAt instanceof Date);
});

// 4. Block Controller
test("blockUser: cannot block self (returns 400)", async () => {
  const req = {
    params: { targetUserId: "self-id" },
    user: { id: "self-id" },
    app: { get: () => null }
  };
  const res = makeResponse();
  await blockUser(req, res);
  assert.equal(res.statusCode, 400);
});

test("blockUser: blocks another user (returns 201)", async () => {
  let upsertData;
  prisma.block.upsert = async args => {
    upsertData = args;
    return { id: "b-1" };
  };

  const req = {
    params: { targetUserId: "other-user" },
    user: { id: "user-1" },
    app: { get: () => null }
  };
  const res = makeResponse();
  await blockUser(req, res);
  assert.equal(res.statusCode, 201);
  assert.equal(upsertData.create.blockerId, "user-1");
  assert.equal(upsertData.create.blockedId, "other-user");
});

test("unblockUser: unblocks target user (returns 200)", async () => {
  let deleteWhere;
  prisma.block.deleteMany = async ({ where }) => {
    deleteWhere = where;
    return { count: 1 };
  };

  const req = {
    params: { targetUserId: "other-user" },
    user: { id: "user-1" },
    app: { get: () => null }
  };
  const res = makeResponse();
  await unblockUser(req, res);
  assert.equal(res.statusCode, 200);
  assert.equal(deleteWhere.blockerId, "user-1");
  assert.equal(deleteWhere.blockedId, "other-user");
});

test("getBlockStatus: reports active block relation", async () => {
  prisma.block.findUnique = async ({ where }) => {
    if (where.blockerId_blockedId.blockerId === "user-1") return { id: "b-1" };
    return null;
  };

  const req = {
    params: { targetUserId: "other-user" },
    user: { id: "user-1" }
  };
  const res = makeResponse();
  await getBlockStatus(req, res);
  assert.equal(res.statusCode, 200);
  assert.equal(res.body.isBlockedByMe, true);
  assert.equal(res.body.isBlockedByThem, false);
  assert.equal(res.body.isBlocked, true);
});

// 5. Call Controller: ICE Servers
test("getIceServers: returns STUN/TURN servers list", async () => {
  const req = { user: { id: "user-1" } };
  const res = makeResponse();
  await getIceServers(req, res);
  assert.equal(res.statusCode, 200);
  assert.ok(Array.isArray(res.body.iceServers));
  assert.ok(res.body.iceServers.length > 0);
  assert.ok(res.body.iceServers.some(s => s.urls.some(u => u.includes("stun:"))));
});
