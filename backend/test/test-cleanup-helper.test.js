const assert = require("node:assert/strict");
const { test } = require("node:test");
const { cleanupIntegrationFixtures } = require("./helpers/cleanupIntegrationFixtures");

const userId = "11111111-1111-4111-8111-111111111111";
const conversationId = "22222222-2222-4222-8222-222222222222";

function identity(role) {
  return { database: "chatflow_test", role, host: "127.0.0.1", port: 5433 };
}

test("cleanup verifies both database sessions and deletes only fixture conversations then users via cleanup client", async () => {
  const events = [];
  const runtimePrisma = {
    $queryRaw: async () => { events.push("verify-runtime"); return [identity("chatflow_test")]; },
    user: { deleteMany: async () => { throw new Error("runtime client must never delete users"); } }
  };
  const tx = {
    conversation: { deleteMany: async args => { events.push(["delete-conversations", args.where.id.in]); } },
    user: { deleteMany: async args => { events.push(["delete-users", args.where.id.in]); } }
  };
  const cleanupPrisma = {
    $queryRaw: async () => { events.push("verify-cleanup"); return [identity("chatflow_test_migrator")]; },
    conversation: { findMany: async args => {
      events.push(["find-owned-conversations", args.where.members.some.userId.in]);
      return [{ id: conversationId }];
    } },
    $transaction: async callback => { events.push("transaction"); return callback(tx); }
  };

  await cleanupIntegrationFixtures({
    runtimePrisma,
    cleanupPrisma,
    createdUserIds: [userId],
    createdConversationIds: [],
    uploadedFiles: []
  });

  assert.deepEqual(events, [
    "verify-runtime",
    "verify-cleanup",
    ["find-owned-conversations", [userId]],
    "transaction",
    ["delete-conversations", [conversationId]],
    ["delete-users", [userId]]
  ]);
});

test("cleanup stops before any database write if either live connection has the wrong identity", async () => {
  let cleanupCalls = 0;
  const runtimePrisma = { $queryRaw: async () => [identity("chatflow_test")] };
  const cleanupPrisma = {
    $queryRaw: async () => [identity("chatflow_test")],
    conversation: { findMany: async () => { cleanupCalls++; return []; } },
    $transaction: async () => { cleanupCalls++; }
  };

  await assert.rejects(cleanupIntegrationFixtures({
    runtimePrisma,
    cleanupPrisma,
    createdUserIds: [userId],
    createdConversationIds: [],
    uploadedFiles: []
  }), /does not match/);
  assert.equal(cleanupCalls, 0);
});

test("cleanup rejects invalid fixture identifiers before connecting to either database", async () => {
  let connections = 0;
  const prisma = { $queryRaw: async () => { connections++; return [identity("chatflow_test")]; } };
  await assert.rejects(cleanupIntegrationFixtures({
    runtimePrisma: prisma,
    cleanupPrisma: prisma,
    createdUserIds: ["not-a-uuid"],
    createdConversationIds: [],
    uploadedFiles: []
  }), /invalid user fixture IDs/);
  assert.equal(connections, 0);
});
