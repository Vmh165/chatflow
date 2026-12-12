const assert = require("node:assert/strict");
const { test } = require("node:test");
const {
  assertRuntimeTestDatabase,
  assertTestDatabasePair,
  assertConnectedTestDatabase
} = require("./helpers/testDatabaseGuard");

const runtimeUrl = "postgresql://chatflow_test@127.0.0.1:5433/chatflow_test?schema=public";
const cleanupUrl = "postgresql://chatflow_test_migrator@127.0.0.1:5433/chatflow_test?schema=public";

test("runtime and cleanup URLs are restricted to their exact test database roles", () => {
  assert.deepEqual(assertTestDatabasePair(runtimeUrl, cleanupUrl), {
    runtime: { host: "127.0.0.1", port: "5433", database: "chatflow_test", role: "chatflow_test" },
    cleanup: { host: "127.0.0.1", port: "5433", database: "chatflow_test", role: "chatflow_test_migrator" }
  });
  assert.equal(assertRuntimeTestDatabase(runtimeUrl).role, "chatflow_test");
});

test("guard rejects missing URLs, wrong roles, databases, hosts, ports, and target overrides", () => {
  assert.throws(() => assertRuntimeTestDatabase(undefined), /URL is required/);
  assert.throws(() => assertTestDatabasePair(runtimeUrl, undefined), /URL is required/);
  assert.throws(() => assertRuntimeTestDatabase("postgresql://chatflow_test@127.0.0.1:5432/chatflow_test"), /unexpected test database/);
  assert.throws(() => assertRuntimeTestDatabase("postgresql://chatflow_test@localhost:5433/chatflow_test"), /unexpected test database/);
  assert.throws(() => assertRuntimeTestDatabase("postgresql://chatflow_test@127.0.0.1:5433/chatflow_db"), /unexpected test database/);
  assert.throws(() => assertRuntimeTestDatabase("postgresql://chatflow_test_migrator@127.0.0.1:5433/chatflow_test"), /unexpected test database/);
  assert.throws(() => assertTestDatabasePair(runtimeUrl, "postgresql://chatflow_test@127.0.0.1:5433/chatflow_test"), /unexpected test database/);
  assert.throws(() => assertRuntimeTestDatabase("postgresql://chatflow_test@127.0.0.1:5433/chatflow_test?host=localhost"), /target overrides/);
  assert.throws(() => assertRuntimeTestDatabase("mysql://chatflow_test@127.0.0.1:5433/chatflow_test"), /require PostgreSQL/);
});

test("connected identity guard accepts the test host with or without its IPv4 CIDR suffix", async () => {
  const valid = { database: "chatflow_test", role: "chatflow_test", host: "127.0.0.1", port: 5433 };
  assert.equal(await assertConnectedTestDatabase({ $queryRaw: async () => [valid] }, "chatflow_test"), true);
  assert.equal(await assertConnectedTestDatabase({ $queryRaw: async () => [{ ...valid, host: "127.0.0.1/32" }] }, "chatflow_test"), true);
  for (const invalid of [
    { ...valid, database: "chatflow_db" },
    { ...valid, role: "chatflow_test_migrator" },
    { ...valid, host: "203.0.113.5" },
    { ...valid, host: "127.0.0.2" },
    { ...valid, host: "127.0.0.1/24" },
    { ...valid, port: 5432 }
  ]) {
    await assert.rejects(assertConnectedTestDatabase({ $queryRaw: async () => [invalid] }, "chatflow_test"), /does not match/);
  }
  await assert.rejects(assertConnectedTestDatabase({ $queryRaw: async () => { throw new Error("private connection detail"); } }, "chatflow_test"), /Could not verify/);
});
