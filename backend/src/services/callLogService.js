const defaultPrisma = require("../config/prisma");

const VALID_CALL_LOG_STATUSES = new Set([
  "COMPLETED",
  "MISSED",
  "REJECTED",
  "CANCELLED",
  "INTERRUPTED"
]);

function toDateOrNull(value) {
  if (!value) return null;
  if (value instanceof Date) return Number.isNaN(value.getTime()) ? null : value;
  const parsed = new Date(value);
  return Number.isNaN(parsed.getTime()) ? null : parsed;
}

function computeDurationSeconds(callStatus, answeredAt, endedAt) {
  if (callStatus !== "COMPLETED" && callStatus !== "INTERRUPTED") {
    return 0;
  }
  const answered = toDateOrNull(answeredAt);
  const ended = toDateOrNull(endedAt);
  if (!answered || !ended) return 0;
  const diffMs = ended.getTime() - answered.getTime();
  if (diffMs <= 0) return 0;
  return Math.floor(diffMs / 1000);
}

function formatCallLogForClient(record) {
  if (!record) return null;
  const participants = Array.isArray(record.participants) ? record.participants : [];
  return {
    id: record.id,
    callId: record.callId,
    conversationId: record.conversationId,
    callerId: record.callerId,
    calleeId: record.calleeId || null,
    participants,
    callType: record.callType === "VIDEO" ? "VIDEO" : "AUDIO",
    callStatus: record.callStatus,
    startedAt: toDateOrNull(record.startedAt)?.toISOString() || null,
    answeredAt: toDateOrNull(record.answeredAt)?.toISOString() || null,
    endedAt: toDateOrNull(record.endedAt)?.toISOString() || null,
    durationSeconds: Number.isFinite(record.durationSeconds)
      ? Math.max(0, Math.floor(record.durationSeconds))
      : 0,
    endedBy: record.endedBy || null,
    createdAt: toDateOrNull(record.createdAt)?.toISOString() || null
  };
}

async function resolveConversationId({ callerId, calleeId, providedConversationId, db = defaultPrisma }) {
  if (typeof providedConversationId === "string" && providedConversationId.trim()) {
    const cleanConvId = providedConversationId.trim();
    if (db.conversationMember?.findMany) {
      const members = await db.conversationMember.findMany({
        where: {
          conversationId: cleanConvId,
          userId: { in: [callerId, calleeId].filter(Boolean) }
        },
        select: { userId: true }
      });
      const memberIds = new Set(members.map(m => m.userId));
      if (memberIds.has(callerId) && (!calleeId || memberIds.has(calleeId))) {
        return cleanConvId;
      }
    }
  }

  if (!callerId || !calleeId || !db.conversation?.findFirst) {
    return null;
  }

  const existing = await db.conversation.findFirst({
    where: {
      type: "DIRECT",
      AND: [
        { members: { some: { userId: callerId } } },
        { members: { some: { userId: calleeId } } }
      ]
    },
    select: { id: true }
  });

  if (existing?.id) return existing.id;

  if (!db.conversation?.create) return null;

  const created = await db.conversation.create({
    data: {
      type: "DIRECT",
      createdById: callerId,
      members: {
        create: [
          { userId: callerId, role: "MEMBER" },
          { userId: calleeId, role: "MEMBER" }
        ]
      }
    },
    select: { id: true }
  });
  return created?.id || null;
}

async function buildParticipants({ callerId, calleeId, db = defaultPrisma }) {
  const userIds = [callerId, calleeId].filter(id => typeof id === "string" && id.trim());
  if (userIds.length === 0) return [];
  if (!db.user?.findMany) {
    return userIds.map(userId => ({ userId }));
  }
  const users = await db.user.findMany({
    where: { id: { in: userIds } },
    select: { id: true, username: true, displayName: true, avatarUrl: true }
  });
  const byId = new Map(users.map(u => [u.id, u]));
  return userIds.map(userId => {
    const u = byId.get(userId);
    return {
      userId,
      displayName: u?.displayName || u?.username || null,
      username: u?.username || null,
      avatarUrl: u?.avatarUrl || null
    };
  });
}

function emitCallLogEvent(io, eventName, formatted, participants = []) {
  if (!io || !formatted?.conversationId) return;
  let target = io.to(`conversation:${formatted.conversationId}`);
  const notifiedUsers = new Set();
  if (formatted.callerId) notifiedUsers.add(formatted.callerId);
  if (formatted.calleeId) notifiedUsers.add(formatted.calleeId);
  for (const p of participants) {
    if (p?.userId) notifiedUsers.add(p.userId);
  }
  for (const uid of notifiedUsers) {
    target = target.to(`user:${uid}`);
  }
  target.emit(eventName, {
    event: eventName,
    conversationId: formatted.conversationId,
    callLog: formatted
  });
}

async function recordTerminalCallLog({
  callId,
  conversationId = null,
  callerId,
  calleeId = null,
  callType = "AUDIO",
  callStatus,
  startedAt,
  answeredAt = null,
  endedAt = new Date(),
  endedBy = null,
  io = null,
  db = defaultPrisma
}) {
  if (!callId || !callerId || !VALID_CALL_LOG_STATUSES.has(callStatus)) {
    return { created: false, duplicate: false, callLog: null };
  }
  if (!db.callLog?.create) {
    return { created: false, duplicate: false, callLog: null };
  }

  const resolvedConversationId = await resolveConversationId({
    callerId,
    calleeId,
    providedConversationId: conversationId,
    db
  });
  if (!resolvedConversationId) {
    return { created: false, duplicate: false, callLog: null };
  }

  const normalizedType = callType === "VIDEO" ? "VIDEO" : "AUDIO";
  const startedDate = toDateOrNull(startedAt) || new Date();
  const endedDate = toDateOrNull(endedAt) || new Date();
  const answeredDate = (callStatus === "COMPLETED" || callStatus === "INTERRUPTED")
    ? toDateOrNull(answeredAt)
    : null;
  const durationSeconds = computeDurationSeconds(callStatus, answeredDate, endedDate);
  const participants = await buildParticipants({ callerId, calleeId, db });

  try {
    const created = await db.callLog.create({
      data: {
        callId,
        conversationId: resolvedConversationId,
        callerId,
        calleeId: calleeId || null,
        participants,
        callType: normalizedType,
        callStatus,
        startedAt: startedDate,
        answeredAt: answeredDate,
        endedAt: endedDate,
        durationSeconds,
        endedBy: endedBy || null,
        createdAt: endedDate
      }
    });

    const formatted = formatCallLogForClient(created);
    emitCallLogEvent(io, "call_log_created", formatted, participants);
    return { created: true, duplicate: false, callLog: formatted };
  } catch (error) {
    if (error?.code === "P2002") {
      return { created: false, duplicate: true, callLog: null };
    }
    throw error;
  }
}

async function updateCallLog({
  callId,
  callStatus = undefined,
  answeredAt = undefined,
  endedAt = undefined,
  endedBy = undefined,
  io = null,
  db = defaultPrisma
}) {
  if (!callId || !db.callLog?.findUnique || !db.callLog?.update) {
    return { updated: false, callLog: null };
  }

  const existing = await db.callLog.findUnique({ where: { callId } });
  if (!existing) {
    return { updated: false, callLog: null };
  }

  const nextStatus = (callStatus && VALID_CALL_LOG_STATUSES.has(callStatus))
    ? callStatus
    : existing.callStatus;
  const nextAnsweredAt = answeredAt !== undefined ? toDateOrNull(answeredAt) : existing.answeredAt;
  const nextEndedAt = endedAt !== undefined ? toDateOrNull(endedAt) : existing.endedAt;
  const nextDuration = computeDurationSeconds(nextStatus, nextAnsweredAt, nextEndedAt);

  const updated = await db.callLog.update({
    where: { callId },
    data: {
      callStatus: nextStatus,
      answeredAt: nextAnsweredAt,
      endedAt: nextEndedAt,
      durationSeconds: nextDuration,
      ...(endedBy !== undefined ? { endedBy: endedBy || null } : {})
    }
  });

  const formatted = formatCallLogForClient(updated);
  emitCallLogEvent(io, "call_log_updated", formatted, formatted.participants);
  return { updated: true, callLog: formatted };
}

module.exports = {
  VALID_CALL_LOG_STATUSES,
  computeDurationSeconds,
  formatCallLogForClient,
  resolveConversationId,
  buildParticipants,
  recordTerminalCallLog,
  updateCallLog
};
