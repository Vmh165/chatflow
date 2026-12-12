const assert = require("node:assert/strict");
const { test } = require("node:test");
const {
  computeDurationSeconds,
  formatCallLogForClient,
  recordTerminalCallLog,
  updateCallLog
} = require("../src/services/callLogService");
const { createCallLogController } = require("../src/controllers/callLogController");

function createMockIo() {
  const emitted = [];
  return {
    emitted,
    to(room) {
      const rooms = [room];
      const chain = {
        to(nextRoom) {
          rooms.push(nextRoom);
          return chain;
        },
        emit(event, payload) {
          emitted.push({ rooms: [...rooms], event, payload });
        }
      };
      return chain;
    }
  };
}

function createMockDb({ members = ["u1", "u2"], existingConvId = "conv_1" } = {}) {
  const store = new Map();
  return {
    store,
    conversationMember: {
      async findMany() {
        return members.map(userId => ({ userId }));
      },
      async findUnique({ where }) {
        const uid = where.conversationId_userId.userId;
        if (!members.includes(uid)) return null;
        return { id: `m_${uid}`, clearedAt: null };
      }
    },
    conversation: {
      async findFirst() {
        return existingConvId ? { id: existingConvId } : null;
      }
    },
    user: {
      async findMany({ where }) {
        return (where.id.in || []).map(id => ({
          id,
          username: id,
          displayName: id.toUpperCase(),
          avatarUrl: null
        }));
      }
    },
    callLog: {
      async create({ data }) {
        if (store.has(data.callId)) {
          const err = new Error("Unique constraint failed on the fields: (`callId`)");
          err.code = "P2002";
          throw err;
        }
        const record = {
          id: `cl_${data.callId}`,
          ...data
        };
        store.set(data.callId, record);
        return record;
      },
      async findUnique({ where }) {
        return store.get(where.callId) || null;
      },
      async update({ where, data }) {
        const current = store.get(where.callId);
        const updated = { ...current, ...data };
        store.set(where.callId, updated);
        return updated;
      },
      async findFirst({ where }) {
        for (const rec of store.values()) {
          if (rec.id === where.id && rec.conversationId === where.conversationId) {
            return { id: rec.id };
          }
        }
        return null;
      },
      async findMany({ where, take, cursor, skip }) {
        let items = [...store.values()].filter(r => r.conversationId === where.conversationId);
        items.sort((a, b) => new Date(b.createdAt) - new Date(a.createdAt) || b.id.localeCompare(a.id));
        if (cursor?.id) {
          const idx = items.findIndex(i => i.id === cursor.id);
          if (idx >= 0) items = items.slice(idx + (skip || 0));
        }
        return items.slice(0, take);
      }
    }
  };
}

test("computeDurationSeconds ignores ringing time and returns 0 when unanswered", () => {
  const started = new Date("2026-12-03T10:00:00.000Z");
  const answered = new Date("2026-12-03T10:00:10.000Z");
  const ended = new Date("2026-12-03T10:02:15.000Z");

  assert.equal(computeDurationSeconds("COMPLETED", answered, ended), 125);
  assert.equal(computeDurationSeconds("INTERRUPTED", answered, ended), 125);
  assert.equal(computeDurationSeconds("MISSED", answered, ended), 0);
  assert.equal(computeDurationSeconds("REJECTED", answered, ended), 0);
  assert.equal(computeDurationSeconds("CANCELLED", answered, ended), 0);
  assert.equal(computeDurationSeconds("COMPLETED", null, ended), 0);
  assert.ok(started < answered);
});

test("recordTerminalCallLog supports AUDIO/VIDEO and all 5 terminal statuses", async () => {
  const db = createMockDb();
  const io = createMockIo();

  const statuses = [
    { callId: "c1", callType: "AUDIO", callStatus: "COMPLETED", answeredAt: "2026-12-03T10:00:05.000Z", endedAt: "2026-12-03T10:01:05.000Z", expectedDuration: 60 },
    { callId: "c2", callType: "VIDEO", callStatus: "MISSED", answeredAt: null, endedAt: "2026-12-03T10:02:30.000Z", expectedDuration: 0 },
    { callId: "c3", callType: "AUDIO", callStatus: "REJECTED", answeredAt: null, endedAt: "2026-12-03T10:03:05.000Z", expectedDuration: 0 },
    { callId: "c4", callType: "VIDEO", callStatus: "CANCELLED", answeredAt: null, endedAt: "2026-12-03T10:04:05.000Z", expectedDuration: 0 },
    { callId: "c5", callType: "VIDEO", callStatus: "INTERRUPTED", answeredAt: "2026-12-03T10:05:05.000Z", endedAt: "2026-12-03T10:05:50.000Z", expectedDuration: 45 }
  ];

  for (const s of statuses) {
    const res = await recordTerminalCallLog({
      callId: s.callId,
      callerId: "u1",
      calleeId: "u2",
      callType: s.callType,
      callStatus: s.callStatus,
      startedAt: "2026-12-03T10:00:00.000Z",
      answeredAt: s.answeredAt,
      endedAt: s.endedAt,
      endedBy: "u1",
      io,
      db
    });
    assert.equal(res.created, true);
    assert.equal(res.duplicate, false);
    assert.equal(res.callLog.callType, s.callType);
    assert.equal(res.callLog.callStatus, s.callStatus);
    assert.equal(res.callLog.durationSeconds, s.expectedDuration);
  }

  assert.equal(io.emitted.length, 5);
  assert.equal(io.emitted[0].event, "call_log_created");
  assert.ok(io.emitted[0].rooms.includes("conversation:conv_1"));
});

test("recordTerminalCallLog is idempotent on duplicate callId and never emits twice", async () => {
  const db = createMockDb();
  const io = createMockIo();

  const payload = {
    callId: "call_dup_1",
    callerId: "u1",
    calleeId: "u2",
    callType: "AUDIO",
    callStatus: "COMPLETED",
    startedAt: "2026-12-03T11:00:00.000Z",
    answeredAt: "2026-12-03T11:00:04.000Z",
    endedAt: "2026-12-03T11:00:34.000Z",
    endedBy: "u1",
    io,
    db
  };

  const [first, second] = await Promise.all([
    recordTerminalCallLog(payload),
    recordTerminalCallLog(payload)
  ]);

  const createdCount = [first, second].filter(r => r.created).length;
  const duplicateCount = [first, second].filter(r => r.duplicate).length;
  assert.equal(createdCount, 1);
  assert.equal(duplicateCount, 1);
  assert.equal(io.emitted.length, 1);
});

test("updateCallLog emits call_log_updated after DB update", async () => {
  const db = createMockDb();
  const io = createMockIo();

  await recordTerminalCallLog({
    callId: "call_upd_1",
    callerId: "u1",
    calleeId: "u2",
    callType: "AUDIO",
    callStatus: "INTERRUPTED",
    startedAt: "2026-12-03T11:10:00.000Z",
    answeredAt: "2026-12-03T11:10:05.000Z",
    endedAt: "2026-12-03T11:10:25.000Z",
    io,
    db
  });

  const upd = await updateCallLog({
    callId: "call_upd_1",
    endedAt: "2026-12-03T11:10:35.000Z",
    io,
    db
  });

  assert.equal(upd.updated, true);
  assert.equal(upd.callLog.durationSeconds, 30);
  assert.equal(io.emitted.length, 2);
  assert.equal(io.emitted[1].event, "call_log_updated");
});

test("getConversationCallLogs checks membership and paginates with limit and before", async () => {
  const db = createMockDb({ members: ["u1", "u2"] });
  const controller = createCallLogController(db);

  for (let i = 1; i <= 3; i += 1) {
    await recordTerminalCallLog({
      callId: `call_p_${i}`,
      callerId: "u1",
      calleeId: "u2",
      callType: "AUDIO",
      callStatus: "COMPLETED",
      startedAt: `2026-12-03T12:0${i}:00.000Z`,
      answeredAt: `2026-12-03T12:0${i}:05.000Z`,
      endedAt: `2026-12-03T12:0${i}:25.000Z`,
      db
    });
  }

  function makeRes() {
    return {
      statusCode: 200,
      body: null,
      status(code) { this.statusCode = code; return this; },
      json(payload) { this.body = payload; return this; }
    };
  }

  // Non-member rejected with 403
  const forbiddenRes = makeRes();
  await controller.getConversationCallLogs(
    { user: { id: "u_outsider" }, params: { conversationId: "conv_1" }, query: {} },
    forbiddenRes
  );
  assert.equal(forbiddenRes.statusCode, 403);

  // Page 1 (limit=2)
  const page1Res = makeRes();
  await controller.getConversationCallLogs(
    { user: { id: "u1" }, params: { conversationId: "conv_1" }, query: { limit: "2" } },
    page1Res
  );
  assert.equal(page1Res.statusCode, 200);
  assert.equal(page1Res.body.callLogs.length, 2);
  assert.equal(page1Res.body.pagination.hasMore, true);
  assert.equal(page1Res.body.callLogs[0].callId, "call_p_3");
  assert.equal(page1Res.body.callLogs[1].callId, "call_p_2");

  // Page 2 using before cursor
  const page2Res = makeRes();
  await controller.getConversationCallLogs(
    {
      user: { id: "u1" },
      params: { conversationId: "conv_1" },
      query: { limit: "2", before: page1Res.body.pagination.nextCursor }
    },
    page2Res
  );
  assert.equal(page2Res.statusCode, 200);
  assert.equal(page2Res.body.callLogs.length, 1);
  assert.equal(page2Res.body.pagination.hasMore, false);
  assert.equal(page2Res.body.callLogs[0].callId, "call_p_1");
});

test("formatCallLogForClient returns ISO strings compatible with Android CallLogJsonParser", () => {
  const formatted = formatCallLogForClient({
    id: "cl_1",
    callId: "call_1",
    conversationId: "conv_1",
    callerId: "u1",
    calleeId: "u2",
    participants: [{ userId: "u1", displayName: "U1" }],
    callType: "VIDEO",
    callStatus: "MISSED",
    startedAt: new Date("2026-12-03T14:00:00.000Z"),
    answeredAt: null,
    endedAt: new Date("2026-12-03T14:00:30.000Z"),
    durationSeconds: 0,
    endedBy: null,
    createdAt: new Date("2026-12-03T14:00:30.000Z")
  });
  assert.equal(formatted.startedAt, "2026-12-03T14:00:00.000Z");
  assert.equal(formatted.answeredAt, null);
  assert.equal(formatted.endedAt, "2026-12-03T14:00:30.000Z");
  assert.equal(formatted.durationSeconds, 0);
});
