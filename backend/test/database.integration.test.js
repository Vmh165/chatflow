const assert = require("node:assert/strict");
const { test } = require("node:test");
const {
  assertRuntimeTestDatabase,
  assertConnectedTestDatabase
} = require("./helpers/testDatabaseGuard");

const configuredTestUrl = process.env.CHATFLOW_TEST_DATABASE_URL;
const skipReason = configuredTestUrl
  ? false
  : "CHATFLOW_TEST_DATABASE_URL is not provisioned in the process environment";

test("test database health and HTTP auth guards", { skip: skipReason }, async () => {
  assertRuntimeTestDatabase(configuredTestUrl);
  process.env.DATABASE_URL = configuredTestUrl;
  const { app } = require("../src/server");
  const prisma = require("../src/config/prisma");
  let server;
  try {
    await assertConnectedTestDatabase(prisma, "chatflow_test");
    server = app.listen(0, "127.0.0.1");
    await new Promise((resolve, reject) => {
      server.once("listening", resolve);
      server.once("error", reject);
    });
    const base = `http://127.0.0.1:${server.address().port}`;

    const health = await fetch(`${base}/health`);
    assert.equal(health.status, 200);
    assert.deepEqual(await health.json(), { status: "OK", database: "Connected", schema: "Ready" });
    assert.deepEqual(await (await fetch(`${base}/livez`)).json(), { status: "OK" });
    assert.equal((await fetch(`${base}/readyz`)).status, 200);

    const protectedResponse = await fetch(`${base}/api/notifications`);
    assert.equal(protectedResponse.status, 401);

    const invalidRegistration = await fetch(`${base}/api/auth/register`, {
      method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ username: {}, email: "", password: "" })
    });
    assert.equal(invalidRegistration.status, 400);
  } finally {
    if (server?.listening) await new Promise(resolve => server.close(resolve));
    await prisma.$disconnect();
  }
});
