require("dotenv").config();
const { assertDedicatedTestDatabase } = require("../test/helpers/testDatabaseGuard");

try {
  assertDedicatedTestDatabase(process.env.CHATFLOW_TEST_DATABASE_URL, process.env.DATABASE_URL);
  console.log("Dedicated PostgreSQL test database configuration verified; connection details were not printed.");
} catch (error) {
  console.error(error.message);
  process.exitCode = 1;
}
