const fs = require("node:fs/promises");
const path = require("node:path");
const { assertConnectedTestDatabase } = require("./testDatabaseGuard");

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;
const UPLOAD_FILENAME = /^[0-9a-f-]{36}\.(jpg|jpeg|png|gif|webp|pdf|txt)$/i;

function checkedFixtureIds(values, label) {
  const ids = [...new Set(values)];
  if (ids.some(id => typeof id !== "string" || !UUID.test(id))) {
    throw new Error(`Refusing cleanup with invalid ${label} fixture IDs.`);
  }
  return ids;
}

async function cleanupIntegrationFixtures({
  runtimePrisma,
  cleanupPrisma,
  createdUserIds,
  createdConversationIds,
  uploadedFiles,
  uploadsDir = path.resolve(__dirname, "../../uploads")
}) {
  const userIds = checkedFixtureIds(createdUserIds, "user");
  const explicitConversationIds = checkedFixtureIds(createdConversationIds, "conversation");

  // Recheck both actual sessions immediately before any cleanup query or write.
  await assertConnectedTestDatabase(runtimePrisma, "chatflow_test");
  await assertConnectedTestDatabase(cleanupPrisma, "chatflow_test_migrator");

  const ownedConversations = userIds.length
    ? await cleanupPrisma.conversation.findMany({
      where: { members: { some: { userId: { in: userIds } } } },
      select: { id: true }
    })
    : [];
  const conversationIds = [...new Set([
    ...explicitConversationIds,
    ...ownedConversations.map(conversation => conversation.id)
  ])];

  if (conversationIds.some(id => typeof id !== "string" || !UUID.test(id))) {
    throw new Error("Refusing cleanup with invalid conversation IDs from the test database.");
  }

  await cleanupPrisma.$transaction(async tx => {
    if (conversationIds.length) {
      await tx.conversation.deleteMany({ where: { id: { in: conversationIds } } });
    }
    if (userIds.length) {
      await tx.user.deleteMany({ where: { id: { in: userIds } } });
    }
  });

  for (const filename of new Set(uploadedFiles)) {
    if (typeof filename !== "string" || !UPLOAD_FILENAME.test(filename)) continue;
    await fs.unlink(path.resolve(uploadsDir, filename)).catch(error => {
      if (error.code !== "ENOENT") throw error;
    });
  }
}

module.exports = { cleanupIntegrationFixtures };
