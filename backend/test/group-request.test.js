const assert = require("node:assert/strict");
const { beforeEach, test } = require("node:test");

let requestState;
let memberCreations;
const prisma = {
  conversationMember: {
    findUnique: async () => ({ role: "OWNER", canApproveMembers: true, conversation: { type: "GROUP" } }),
    create: async args => { memberCreations.push(args); return args.data; }
  },
  groupMemberRequest: {
    findFirst: async ({ where }) => requestState.status === where.status && requestState.id === where.id && requestState.conversationId === where.conversationId
      ? { ...requestState }
      : null,
    updateMany: async ({ where, data }) => {
      if (requestState.status !== where.status || requestState.id !== where.id || requestState.conversationId !== where.conversationId) return { count: 0 };
      Object.assign(requestState, data);
      return { count: 1 };
    }
  },
  notification: { upsert: async args => args.create },
  $transaction: async callback => callback(prisma)
};

const prismaPath = require.resolve("../src/config/prisma");
require.cache[prismaPath] = { id: prismaPath, filename: prismaPath, loaded: true, exports: prisma };
const { decideGroupRequest } = require("../src/controllers/groupController");

function makeRequest(decision) {
  return {
    params: { conversationId: "group-1", requestId: "request-1", decision },
    user: { id: "owner-1" },
    app: { get: () => null }
  };
}

function makeResponse() {
  return {
    statusCode: 200,
    status(code) { this.statusCode = code; return this; },
    json(body) { this.body = body; return this; }
  };
}

beforeEach(() => {
  requestState = { id: "request-1", conversationId: "group-1", requestedById: "member-1", targetUserId: "target-1", status: "PENDING" };
  memberCreations = [];
});

test("only one concurrent group request decision can transition PENDING", async () => {
  const approved = makeResponse();
  const rejected = makeResponse();
  await Promise.all([
    decideGroupRequest(makeRequest("approve"), approved),
    decideGroupRequest(makeRequest("reject"), rejected)
  ]);

  assert.deepEqual([approved.statusCode, rejected.statusCode].sort(), [200, 404]);
  assert.ok(["APPROVED", "REJECTED"].includes(requestState.status));
  assert.equal(memberCreations.length, requestState.status === "APPROVED" ? 1 : 0);
});
