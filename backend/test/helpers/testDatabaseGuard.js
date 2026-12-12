const TEST_DATABASE = Object.freeze({
  host: "127.0.0.1",
  port: "5433",
  database: "chatflow_test"
});

function parseTestDatabaseUrl(connectionString, expectedRole) {
  if (typeof connectionString !== "string" || !connectionString) {
    throw new Error("A dedicated test database URL is required.");
  }

  let url;
  try {
    url = new URL(connectionString);
  } catch {
    throw new Error("The test database URL is invalid.");
  }

  if (!["postgres:", "postgresql:"].includes(url.protocol.toLowerCase())) {
    throw new Error("Integration tests require PostgreSQL.");
  }

  const identity = {
    host: url.hostname.toLowerCase(),
    port: url.port || "5432",
    database: decodeURIComponent(url.pathname.replace(/^\//, "")),
    role: decodeURIComponent(url.username)
  };

  const targetOverrides = ["host", "hostaddr", "port", "dbname", "database", "service"];
  if (targetOverrides.some(key => url.searchParams.has(key))) {
    throw new Error("Test database URL target overrides are not permitted.");
  }

  if (identity.host !== TEST_DATABASE.host ||
      identity.port !== TEST_DATABASE.port ||
      identity.database !== TEST_DATABASE.database ||
      identity.role !== expectedRole) {
    throw new Error(`Refusing unexpected test database target or role; expected ${TEST_DATABASE.database} on ${TEST_DATABASE.host}:${TEST_DATABASE.port} as ${expectedRole}.`);
  }

  return identity;
}

function assertRuntimeTestDatabase(runtimeUrl) {
  return parseTestDatabaseUrl(runtimeUrl, "chatflow_test");
}

function assertTestDatabasePair(runtimeUrl, cleanupUrl) {
  return {
    runtime: assertRuntimeTestDatabase(runtimeUrl),
    cleanup: parseTestDatabaseUrl(cleanupUrl, "chatflow_test_migrator")
  };
}

async function assertConnectedTestDatabase(prisma, expectedRole) {
  let rows;
  try {
    rows = await prisma.$queryRaw`SELECT
      current_database() AS database,
      current_user AS role,
      host(inet_server_addr()) AS host,
      inet_server_port() AS port`;
  } catch {
    throw new Error("Could not verify the connected test database identity.");
  }

  const identity = rows?.[0];
  if (!identity ||
      identity.database !== TEST_DATABASE.database ||
      identity.role !== expectedRole ||
      ![TEST_DATABASE.host, `${TEST_DATABASE.host}/32`].includes(identity.host) ||
      Number(identity.port) !== Number(TEST_DATABASE.port)) {
    throw new Error("Connected database identity does not match the isolated ChatFlow test database.");
  }

  return true;
}

module.exports = {
  TEST_DATABASE,
  assertRuntimeTestDatabase,
  assertTestDatabasePair,
  assertConnectedTestDatabase
};
