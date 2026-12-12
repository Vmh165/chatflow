const assert = require("node:assert/strict");
const { test } = require("node:test");

let storedConversation;
let creates;
let lockQueries;
let locked;
let waiters;

function releaseLock() {
  const next = waiters.shift();
  if (next) next();
  else locked = false;
}

const prisma = {
  $transaction: async callback => {
    let acquired = false;
    const tx = {
      $queryRaw: async (strings, pairKey) => {
        assert.match(strings.join(" "), /SELECT 1 AS lock_acquired FROM \(SELECT pg_advisory_xact_lock/);
        assert.equal(pairKey, JSON.stringify(["alice", "bob"]));
        lockQueries += 1;
        if (locked) await new Promise(resolve => waiters.push(resolve));
        else locked = true;
        acquired = true;
      },
      user: { findUnique: async ({ where }) => where.id === "bob" ? { id: "bob" } : null },
      friendship: { findFirst: async () => ({ userAId: "alice", userBId: "bob" }) },
      conversation: {
        findFirst: async () => storedConversation,
        create: async ({ data }) => {
          creates += 1;
          storedConversation = { id: "direct-conversation-1", type: data.type };
          return storedConversation;
        }
      }
    };
    try {
      return await callback(tx);
    } finally {
      if (acquired) releaseLock();
    }
  }
};

const prismaPath = require.resolve("../src/config/prisma");
require.cache[prismaPath] = { id: prismaPath, filename: prismaPath, loaded: true, exports: prisma };
const { getOrCreateDirectConversation } = require("../src/controllers/chatController");

function makeResponse() {
  return {
    statusCode: 200,
    body: null,
    status(code) { this.statusCode = code; return this; },
    json(body) { this.body = body; return this; }
  };
}

test("concurrent direct conversation requests for a pair create only one conversation", async () => {
  storedConversation = null;
  creates = 0;
  lockQueries = 0;
  locked = false;
  waiters = [];

  const makeRequest = () => ({ user: { id: "alice" }, body: { friendId: "bob" } });
  const firstResponse = makeResponse();
  const secondResponse = makeResponse();
  await Promise.all([
    getOrCreateDirectConversation(makeRequest(), firstResponse),
    getOrCreateDirectConversation(makeRequest(), secondResponse)
  ]);

  assert.equal(lockQueries, 2);
  assert.equal(creates, 1);
  assert.deepEqual([firstResponse.statusCode, secondResponse.statusCode].sort(), [200, 201]);
  assert.equal(firstResponse.body.conversation.id, secondResponse.body.conversation.id);
});
