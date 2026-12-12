const prisma = require("../config/prisma");

async function createNotification({ recipientId, actorId, conversationId, type, title, body, eventKey }) {
  const data = { recipientId, actorId: actorId || null, conversationId: conversationId || null, type, title, body: body || null, eventKey };
  try {
    return await prisma.notification.upsert({ where: { eventKey }, update: {}, create: data });
  } catch (error) {
    console.error("notification persistence:", error?.code || "internal");
    return null;
  }
}

module.exports = { createNotification };
