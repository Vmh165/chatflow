const assert = require("node:assert/strict");
const { beforeEach, test } = require("node:test");

let requestState;
let requests;
let friendships;
let transitions;
let userIds;
let pairLocked;
let pairWaiters;
const prisma = {
  friendRequest: {
    findFirst: async ({ where }) => {
      const candidates = Array.isArray(where.OR) ? requests : [requestState];
      return candidates.find(item => item.status === (where.status || "PENDING") &&
        (!where.id || item.id === where.id) &&
        (!where.senderId || item.senderId === where.senderId) &&
        (!where.receiverId || item.receiverId === where.receiverId) &&
        (!where.OR || where.OR.some(clause => item.senderId === clause.senderId && item.receiverId === clause.receiverId))) || null;
    },
    upsert: async ({ where, create, update }) => {
      const existing = requests.find(item => item &&
        item.senderId === where.senderId_receiverId.senderId &&
        item.receiverId === where.senderId_receiverId.receiverId);
      if (existing) Object.assign(existing, update);
      else {
        requestState = { id: `request-${requests.length + 1}`, ...create, status: "PENDING", updatedAt: new Date() };
        requests.push(requestState);
      }
      return { ...requestState };
    },
    updateMany: async ({ where, data }) => {
      transitions.push({ where, status: data.status });
      if (requestState.status !== "PENDING" || requestState.id !== where.id) return { count: 0 };
      if (where.senderId && requestState.senderId !== where.senderId) return { count: 0 };
      if (where.receiverId && requestState.receiverId !== where.receiverId) return { count: 0 };
      requestState.status = data.status;
      return { count: 1 };
    }
  },
  friendship: {
    findFirst: async () => null,
    upsert: async args => { friendships.push(args); return args.create; }
  },
  user: { findUnique: async ({ where }) => userIds.has(where.id) ? { id: where.id } : null },
  notification: { upsert: async args => args.create },
  $queryRaw: async () => [],
  $transaction: async callback => {
    let acquired = false;
    const tx = Object.create(prisma);
    tx.$queryRaw = async strings => {
      assert.match(strings.join(" "), /SELECT 1 AS lock_acquired FROM \(SELECT pg_advisory_xact_lock/);
      if (pairLocked) await new Promise(resolve => pairWaiters.push(resolve));
      else pairLocked = true;
      acquired = true;
    };
    try { return await callback(tx); }
    finally {
      if (acquired) {
        const next = pairWaiters.shift();
        if (next) next();
        else pairLocked = false;
      }
    }
  }
};

const prismaPath = require.resolve("../src/config/prisma");
require.cache[prismaPath] = { id: prismaPath, filename: prismaPath, loaded: true, exports: prisma };
const { acceptFriendRequest, rejectFriendRequest, cancelFriendRequest } = require("../src/controllers/friendController");

function makeRequest(userId) {
  return { params: { requestId: "request-1" }, user: { id: userId }, app: { get: () => null } };
}

function makeResponse() {
  return {
    statusCode: 200,
    body: null,
    status(code) { this.statusCode = code; return this; },
    json(body) { this.body = body; return this; }
  };
}

beforeEach(() => {
  requestState = { id: "request-1", senderId: "sender-1", receiverId: "receiver-1", status: "PENDING" };
  requests = [requestState];
  friendships = [];
  transitions = [];
  userIds = new Set(["sender-1", "receiver-1", "alice", "bob"]);
  pairLocked = false;
  pairWaiters = [];
});

test("only one concurrent friend request decision can transition PENDING", async () => {
  const accepted = makeResponse();
  const rejected = makeResponse();
  await Promise.all([
    acceptFriendRequest(makeRequest("receiver-1"), accepted),
    rejectFriendRequest(makeRequest("receiver-1"), rejected)
  ]);

  assert.deepEqual([accepted.statusCode, rejected.statusCode].sort(), [200, 404]);
  assert.equal(transitions.filter(item => item.status === "ACCEPTED" || item.status === "REJECTED").length, 2);
  assert.equal(friendships.length, requestState.status === "ACCEPTED" ? 1 : 0);
  assert.ok(["ACCEPTED", "REJECTED"].includes(requestState.status));
});

test("only the sender can cancel a pending friend request", async () => {
  const response = makeResponse();
  await cancelFriendRequest(makeRequest("sender-1"), response);
  assert.equal(response.statusCode, 200);
  assert.equal(requestState.status, "CANCELLED");
  assert.equal(transitions[0].where.senderId, "sender-1");
});

test("accepting a request creates the friendship in the same state transition", async () => {
  const response = makeResponse();
  await acceptFriendRequest(makeRequest("receiver-1"), response);
  assert.equal(response.statusCode, 200);
  assert.equal(requestState.status, "ACCEPTED");
  assert.equal(friendships.length, 1);
  assert.deepEqual(friendships[0].create, { userAId: "receiver-1", userBId: "sender-1" });
});

test("simultaneous reciprocal friend requests leave only one pending request", async () => {
  requests = [];
  requestState = null;
  const makeSendRequest = (senderId, receiverId) => ({
    body: { receiverId },
    user: { id: senderId },
    app: { get: () => null }
  });
  const first = makeResponse();
  const second = makeResponse();
  const { sendFriendRequest } = require("../src/controllers/friendController");

  await Promise.all([
    sendFriendRequest(makeSendRequest("alice", "bob"), first),
    sendFriendRequest(makeSendRequest("bob", "alice"), second)
  ]);

  assert.deepEqual([first.statusCode, second.statusCode].sort(), [201, 409]);
  assert.equal(requests.filter(request => request.status === "PENDING").length, 1);
});
