#!/usr/bin/env node

const fs = require("node:fs");
const net = require("node:net");
const os = require("node:os");
const path = require("node:path");
const { spawnSync } = require("node:child_process");
const { assertTestDatabasePair } = require("../test/helpers/testDatabaseGuard");

const root = path.resolve(__dirname, "..");
const testDirectory = path.join(root, "test");
const integrationFiles = ["chatflow.integration.test.js", "database.integration.test.js"]
  .map(name => path.join(testDirectory, name));

function collectJavaScript(directory) {
  return fs.readdirSync(directory, { withFileTypes: true }).flatMap(entry => {
    const fullPath = path.join(directory, entry.name);
    if (entry.isDirectory()) return collectJavaScript(fullPath);
    if (!entry.isFile() || !entry.name.endsWith(".js")) return [];
    if (/\.backup\.js$|\.before-[^.]+$/.test(entry.name)) return [];
    return [fullPath];
  });
}

function childEnvironment() {
  const env = {};
  for (const name of Object.keys(process.env)) {
    if (name === "DATABASE_URL" || name === "JWT_SECRET") continue;
    env[name] = process.env[name];
  }
  return env;
}

function runNode(args, { cwd, env }) {
  const result = spawnSync(process.execPath, args, {
    cwd,
    env,
    encoding: "utf8",
    maxBuffer: 8 * 1024 * 1024
  });
  if (result.stdout) process.stdout.write(result.stdout);
  if (result.stderr) process.stderr.write(result.stderr);
  if (result.error) {
    console.error(`Could not start Node.js verification command (${result.error.code || "spawn error"}).`);
    return 1;
  }
  return result.status ?? 1;
}

function checkTestDatabaseTcp() {
  return new Promise(resolve => {
    const socket = net.createConnection({ host: "127.0.0.1", port: 5433 });
    let finished = false;
    const finish = result => {
      if (finished) return;
      finished = true;
      socket.destroy();
      resolve(result);
    };
    socket.setTimeout(5000);
    socket.once("connect", () => finish({ connected: true }));
    socket.once("timeout", () => finish({ connected: false, reason: "5-second timeout" }));
    socket.once("error", error => finish({ connected: false, reason: error.code || "socket error" }));
  });
}

async function main() {
  let failures = 0;
  const javascriptFiles = [
    path.join(root, "test-edit-recall.js"),
    ...["src", "test", "scripts"].flatMap(directory => collectJavaScript(path.join(root, directory)))
  ].filter(file => fs.existsSync(file)).sort();

  for (const file of javascriptFiles) {
    const status = runNode(["--check", file], { cwd: root, env: childEnvironment() });
    if (status !== 0) {
      failures += 1;
      console.error(`Syntax check failed: ${path.relative(root, file)}`);
    }
  }
  console.log(`JavaScript syntax checks: ${javascriptFiles.length - failures}/${javascriptFiles.length} PASS`);

  const isolatedCwd = fs.mkdtempSync(path.join(os.tmpdir(), "chatflow-verify-backend-"));
  try {
    const env = childEnvironment();
    const unitFiles = fs.readdirSync(testDirectory)
      .filter(name => name.endsWith(".test.js") && !name.endsWith(".integration.test.js"))
      .sort()
      .map(name => path.join(testDirectory, name));
    console.log("Running non-database unit, helper, and security tests...");
    const unitStatus = runNode(["--test", ...unitFiles], { cwd: isolatedCwd, env });
    if (unitStatus !== 0) failures += 1;

    if (process.env.CHATFLOW_VERIFY_INTEGRATION !== "1") {
      console.log("Integration tests: SKIP (set CHATFLOW_VERIFY_INTEGRATION=1 on the verified test host)");
    } else {
      let databaseTargetValid = true;
      try {
        assertTestDatabasePair(
          process.env.CHATFLOW_TEST_DATABASE_URL,
          process.env.CHATFLOW_TEST_MIGRATOR_DATABASE_URL
        );
      } catch (error) {
        console.error(`Integration tests: BLOCKED (${error.message})`);
        failures += 1;
        databaseTargetValid = false;
      }

      if (databaseTargetValid) {
        const tcp = await checkTestDatabaseTcp();
        if (!tcp.connected) {
          console.error(`Integration tests: BLOCKED (127.0.0.1:5433 unavailable: ${tcp.reason})`);
          failures += 1;
          databaseTargetValid = false;
        }
      }

      if (databaseTargetValid) {
        console.log("Test database target guard: PASS; TCP 127.0.0.1:5433: PASS");
        console.log("Running guarded integration tests (no migrations or seed command)...");
        const integrationStatus = runNode(["--test", ...integrationFiles], {
          cwd: isolatedCwd,
          env: childEnvironment()
        });
        if (integrationStatus !== 0) failures += 1;
      }
    }
  } finally {
    fs.rmSync(isolatedCwd, { recursive: true, force: true });
  }

  if (failures) {
    console.error(`Backend verification: FAIL (${failures} failing check(s))`);
    process.exitCode = 1;
  } else {
    console.log("Backend verification: PASS (integration status is reported separately above)");
  }
}

main().catch(error => {
  console.error(`Backend verification failed (${error?.code || "internal error"}).`);
  process.exitCode = 1;
});
