const assert = require("node:assert/strict");
const { test, beforeEach, afterEach } = require("node:test");
const jwt = require("jsonwebtoken");

// Setup mock Prisma
const mockPrisma = {
  user: {
    findUnique: async ({ where }) => {
      const users = {
        "user-alice": { id: "user-alice", username: "alice", displayName: "Alice", avatarUrl: null },
        "user-bob": { id: "user-bob", username: "bob", displayName: "Bob", avatarUrl: null },
        "user-charlie": { id: "user-charlie", username: "charlie", displayName: "Charlie", avatarUrl: null }
      };
      return users[where.id] || null;
    },
    updateMany: async () => ({ count: 1 })
  },
  conversationMember: {
    findMany: async () => []
  },
  friendship: {
    findFirst: async ({ where }) => {
      const { userAId, userBId } = where;
      // Alice and Bob are friends; Charlie is not a friend
      if ((userAId === "user-alice" && userBId === "user-bob") ||
          (userAId === "user-bob" && userBId === "user-alice")) {
        return { id: "friendship-1", userAId, userBId };
      }
      return null;
    }
  }
};

const prismaModulePath = require.resolve("../src/config/prisma");
require.cache[prismaModulePath] = {
  id: prismaModulePath,
  filename: prismaModulePath,
  loaded: true,
  exports: mockPrisma
};

const initializeSocket = require("../src/socket/chatSocket");
const {
  activeCalls,
  userActiveCall,
  socketCalls,
  _resetCallStateForTests
} = require("../src/socket/callSocket");

const JWT_SECRET = "test-jwt-secret-for-webrtc-signaling-testing-32chars";
process.env.JWT_SECRET = JWT_SECRET;

// Socket.IO test harness
function createTestHarness() {
  const rooms = new Map(); // roomName -> Set<socketId>
  const socketInstances = new Map(); // socketId -> socket
  const emittedEvents = []; // log of all emissions: { target, event, payload }
  const middlewares = [];
  let connectionHandler = null;

  const io = {
    use: fn => middlewares.push(fn),
    on: (evt, handler) => {
      if (evt === "connection") connectionHandler = handler;
    },
    to: target => ({
      emit: (event, payload) => {
        emittedEvents.push({ target, event, payload });
        // Deliver to matching sockets
        if (target.startsWith("user:")) {
          const userId = target.replace("user:", "");
          for (const s of socketInstances.values()) {
            if (s.user?.id === userId) {
              s._triggerListener(event, payload);
            }
          }
        } else if (target.startsWith("call:")) {
          const members = rooms.get(target);
          if (members) {
            for (const sid of members) {
              const s = socketInstances.get(sid);
              if (s) s._triggerListener(event, payload);
            }
          }
        }
      }
    })
  };

  initializeSocket(io);

  async function connectUser(userId, socketId = `sock-${userId}-${Date.now()}-${Math.random().toString(36).slice(2, 6)}`) {
    const token = jwt.sign({ userId }, JWT_SECRET);
    const eventHandlers = {};
    const clientListeners = {}; // eventName -> Array<handler>
    const joinedRooms = new Set();

    const socket = {
      id: socketId,
      handshake: { auth: { token } },
      user: { id: userId, username: userId.replace("user-", "") },
      rooms: joinedRooms,
      join: room => {
        joinedRooms.add(room);
        let set = rooms.get(room);
        if (!set) {
          set = new Set();
          rooms.set(room, set);
        }
        set.add(socketId);
      },
      leave: room => {
        joinedRooms.delete(room);
        const set = rooms.get(room);
        if (set) {
          set.delete(socketId);
          if (set.size === 0) rooms.delete(room);
        }
      },
      to: target => ({
        emit: (event, payload) => {
          emittedEvents.push({ fromSocket: socketId, target, event, payload });
          if (target.startsWith("call:")) {
            const members = rooms.get(target);
            if (members) {
              for (const sid of members) {
                if (sid !== socketId) {
                  const s = socketInstances.get(sid);
                  if (s) s._triggerListener(event, payload);
                }
              }
            }
          } else if (target.startsWith("user:")) {
            const uid = target.replace("user:", "");
            for (const s of socketInstances.values()) {
              if (s.user?.id === uid && s.id !== socketId) {
                s._triggerListener(event, payload);
              }
            }
          }
        }
      }),
      on: (event, handler) => {
        eventHandlers[event] = handler;
      },
      onClient: (event, handler) => {
        if (!clientListeners[event]) clientListeners[event] = [];
        clientListeners[event].push(handler);
      },
      _triggerListener: (event, payload) => {
        const list = clientListeners[event] || [];
        for (const fn of list) fn(payload);
      },
      emitClient: async (event, data) => {
        const handler = eventHandlers[event];
        if (!handler) throw new Error(`Handler for ${event} not registered on socket.`);
        return new Promise(resolve => {
          handler(data, ack => resolve(ack));
        });
      },
      disconnectClient: async () => {
        socketInstances.delete(socketId);
        for (const r of joinedRooms) {
          const set = rooms.get(r);
          if (set) set.delete(socketId);
        }
        if (eventHandlers["disconnect"]) {
          await eventHandlers["disconnect"]();
        }
      }
    };

    // Run auth middleware
    await new Promise((resolve, reject) => {
      middlewares[0](socket, err => err ? reject(err) : resolve());
    });

    socketInstances.set(socketId, socket);
    await connectionHandler(socket);

    return socket;
  }

  return { io, connectUser, emittedEvents, socketInstances };
}

beforeEach(() => {
  _resetCallStateForTests();
});

afterEach(() => {
  _resetCallStateForTests();
});

test("WebRTC signaling: rejects unauthenticated socket connection", async () => {
  const middlewares = [];
  const io = { use: fn => middlewares.push(fn), on: () => {} };
  initializeSocket(io);

  const socketNoToken = { handshake: { auth: {} } };
  await assert.rejects(
    () => new Promise((resolve, reject) => middlewares[0](socketNoToken, err => err ? reject(err) : resolve())),
    /Chưa cung cấp token/
  );

  const socketBadToken = { handshake: { auth: { token: "bad.token" } } };
  await assert.rejects(
    () => new Promise((resolve, reject) => middlewares[0](socketBadToken, err => err ? reject(err) : resolve())),
    /Token không hợp lệ/
  );
});

test("WebRTC signaling: cannot initiate call to self or non-friend", async () => {
  const harness = createTestHarness();
  const alice = await harness.connectUser("user-alice");

  // Call self
  const selfRes = await alice.emitClient("call_initiate", { calleeId: "user-alice", callType: "AUDIO" });
  assert.equal(selfRes.success, false);
  assert.equal(selfRes.code, "SELF_CALL_NOT_ALLOWED");

  // Call non-friend (Charlie)
  const charlie = await harness.connectUser("user-charlie");
  const nonFriendRes = await alice.emitClient("call_initiate", { calleeId: "user-charlie", callType: "AUDIO" });
  assert.equal(nonFriendRes.success, false);
  assert.equal(nonFriendRes.code, "NOT_FRIENDS");

  await alice.disconnectClient();
  await charlie.disconnectClient();
});

test("WebRTC signaling: cannot initiate call to offline user", async () => {
  const harness = createTestHarness();
  const alice = await harness.connectUser("user-alice");

  // Bob is not connected
  const res = await alice.emitClient("call_initiate", { calleeId: "user-bob", callType: "AUDIO" });
  assert.equal(res.success, false);
  assert.equal(res.code, "USER_OFFLINE");

  await alice.disconnectClient();
});

test("WebRTC signaling: full 1-1 call flow (initiate -> ringing -> accept -> SDP offer/answer -> ICE -> end)", async () => {
  const harness = createTestHarness();
  const alice = await harness.connectUser("user-alice", "alice-sock-1");
  const bob = await harness.connectUser("user-bob", "bob-sock-1");

  let incomingCallPayload = null;
  bob.onClient("call_incoming", payload => {
    incomingCallPayload = payload;
  });

  let acceptedPayload = null;
  alice.onClient("call_accepted", payload => {
    acceptedPayload = payload;
  });

  let offerReceived = null;
  bob.onClient("call_offer", payload => {
    offerReceived = payload;
  });

  let answerReceived = null;
  alice.onClient("call_answer", payload => {
    answerReceived = payload;
  });

  let iceReceived = null;
  alice.onClient("call_ice_candidate", payload => {
    iceReceived = payload;
  });

  let endReceived = null;
  bob.onClient("call_ended", payload => {
    endReceived = payload;
  });

  // 1. Alice calls Bob
  const initRes = await alice.emitClient("call_initiate", { calleeId: "user-bob", callType: "VIDEO" });
  assert.equal(initRes.success, true);
  assert.equal(initRes.status, "RINGING");
  assert.equal(initRes.callType, "VIDEO");
  const callId = initRes.callId;

  // Bob receives call_incoming
  assert.ok(incomingCallPayload);
  assert.equal(incomingCallPayload.callId, callId);
  assert.equal(incomingCallPayload.callerId, "user-alice");
  assert.equal(incomingCallPayload.callType, "VIDEO");

  // Verify internal activeCalls state
  assert.equal(activeCalls.get(callId)?.status, "RINGING");
  assert.equal(userActiveCall.get("user-alice"), callId);
  assert.equal(userActiveCall.get("user-bob"), callId);

  // 2. Bob accepts call
  const acceptRes = await bob.emitClient("call_accept", { callId });
  assert.equal(acceptRes.success, true);
  assert.equal(acceptRes.status, "ACCEPTED");

  // Alice receives call_accepted
  assert.ok(acceptedPayload);
  assert.equal(acceptedPayload.callId, callId);
  assert.equal(acceptedPayload.calleeId, "user-bob");
  assert.equal(activeCalls.get(callId)?.status, "ACCEPTED");

  // 3. Alice sends SDP Offer
  const sdpOffer = { type: "offer", sdp: "v=0\r\no=alice-sdp-test" };
  const offerAck = await alice.emitClient("call_offer", { callId, sdp: sdpOffer });
  assert.equal(offerAck.success, true);
  assert.ok(offerReceived);
  assert.equal(offerReceived.callId, callId);
  assert.equal(offerReceived.from, "user-alice");
  assert.deepEqual(offerReceived.sdp, sdpOffer);

  // 4. Bob sends SDP Answer
  const sdpAnswer = { type: "answer", sdp: "v=0\r\no=bob-sdp-test" };
  const answerAck = await bob.emitClient("call_answer", { callId, sdp: sdpAnswer });
  assert.equal(answerAck.success, true);
  assert.ok(answerReceived);
  assert.equal(answerReceived.callId, callId);
  assert.equal(answerReceived.from, "user-bob");
  assert.deepEqual(answerReceived.sdp, sdpAnswer);

  // 5. Bob sends ICE Candidate to Alice
  const candidate = { candidate: "candidate:1 1 UDP 2130706431 203.0.113.50 54321 typ host", sdpMid: "0", sdpMLineIndex: 0 };
  const iceAck = await bob.emitClient("call_ice_candidate", { callId, candidate });
  assert.equal(iceAck.success, true);
  assert.ok(iceReceived);
  assert.equal(iceReceived.callId, callId);
  assert.equal(iceReceived.from, "user-bob");
  assert.deepEqual(iceReceived.candidate, candidate);

  // 6. Alice ends call
  const endAck = await alice.emitClient("call_end", { callId, reason: "USER_HUNG_UP" });
  assert.equal(endAck.success, true);
  assert.ok(endReceived);
  assert.equal(endReceived.callId, callId);
  assert.equal(endReceived.endedBy, "user-alice");
  assert.equal(endReceived.reason, "USER_HUNG_UP");

  // Verify state is completely cleaned up
  assert.equal(activeCalls.has(callId), false);
  assert.equal(userActiveCall.has("user-alice"), false);
  assert.equal(userActiveCall.has("user-bob"), false);

  await alice.disconnectClient();
  await bob.disconnectClient();
});

test("WebRTC signaling: reject call flow notifies caller and cleans up", async () => {
  const harness = createTestHarness();
  const alice = await harness.connectUser("user-alice");
  const bob = await harness.connectUser("user-bob");

  let rejectNotification = null;
  alice.onClient("call_rejected", payload => {
    rejectNotification = payload;
  });

  const initRes = await alice.emitClient("call_initiate", { calleeId: "user-bob", callType: "AUDIO" });
  assert.equal(initRes.success, true);
  const callId = initRes.callId;

  // Bob rejects
  const rejectRes = await bob.emitClient("call_reject", { callId, reason: "DECLINED" });
  assert.equal(rejectRes.success, true);
  assert.equal(rejectRes.status, "REJECTED");

  // Alice receives call_rejected
  assert.ok(rejectNotification);
  assert.equal(rejectNotification.callId, callId);
  assert.equal(rejectNotification.reason, "DECLINED");

  // State cleaned up
  assert.equal(activeCalls.has(callId), false);
  assert.equal(userActiveCall.has("user-alice"), false);
  assert.equal(userActiveCall.has("user-bob"), false);

  await alice.disconnectClient();
  await bob.disconnectClient();
});

test("WebRTC signaling: blocks concurrent calls (busy detection)", async () => {
  const harness = createTestHarness();
  const alice = await harness.connectUser("user-alice");
  const bob = await harness.connectUser("user-bob");

  const initRes = await alice.emitClient("call_initiate", { calleeId: "user-bob", callType: "AUDIO" });
  assert.equal(initRes.success, true);

  // Alice tries to initiate a second call while first is active
  const aliceBusyRes = await alice.emitClient("call_initiate", { calleeId: "user-bob", callType: "AUDIO" });
  assert.equal(aliceBusyRes.success, false);
  assert.equal(aliceBusyRes.code, "CALLER_BUSY");

  // Bob tries to initiate a call while receiving one
  const bobBusyRes = await bob.emitClient("call_initiate", { calleeId: "user-alice", callType: "AUDIO" });
  assert.equal(bobBusyRes.success, false);
  assert.equal(bobBusyRes.code, "CALLER_BUSY");

  await alice.disconnectClient();
  await bob.disconnectClient();
});

test("WebRTC signaling: multi-socket support (other sockets stop ringing when call is accepted/rejected)", async () => {
  const harness = createTestHarness();
  const alice = await harness.connectUser("user-alice", "alice-phone");
  const bobPhone = await harness.connectUser("user-bob", "bob-phone");
  const bobTablet = await harness.connectUser("user-bob", "bob-tablet");

  let phoneRinging = false;
  let tabletRinging = false;
  bobPhone.onClient("call_incoming", () => { phoneRinging = true; });
  bobTablet.onClient("call_incoming", () => { tabletRinging = true; });

  let tabletHandledAction = null;
  bobTablet.onClient("call_handled_elsewhere", payload => {
    tabletHandledAction = payload.action;
  });

  // Alice calls Bob
  const initRes = await alice.emitClient("call_initiate", { calleeId: "user-bob", callType: "AUDIO" });
  assert.equal(initRes.success, true);
  const callId = initRes.callId;

  // Both phone and tablet receive incoming call
  assert.equal(phoneRinging, true);
  assert.equal(tabletRinging, true);

  // Bob answers on Phone
  const acceptRes = await bobPhone.emitClient("call_accept", { callId });
  assert.equal(acceptRes.success, true);

  // Tablet receives call_handled_elsewhere
  assert.equal(tabletHandledAction, "ACCEPTED");

  await alice.disconnectClient();
  await bobPhone.disconnectClient();
  await bobTablet.disconnectClient();
});

test("WebRTC signaling: prevents third-party unauthorized signaling", async () => {
  const harness = createTestHarness();
  const alice = await harness.connectUser("user-alice");
  const bob = await harness.connectUser("user-bob");
  const charlie = await harness.connectUser("user-charlie");

  const initRes = await alice.emitClient("call_initiate", { calleeId: "user-bob", callType: "AUDIO" });
  const callId = initRes.callId;
  await bob.emitClient("call_accept", { callId });

  // Charlie tries to accept
  const charlieAccept = await charlie.emitClient("call_accept", { callId });
  assert.equal(charlieAccept.success, false);
  assert.equal(charlieAccept.code, "CALL_NOT_FOUND"); // not ringing anymore

  // Charlie tries to send SDP offer
  const charlieOffer = await charlie.emitClient("call_offer", { callId, sdp: { type: "offer", sdp: "hacker" } });
  assert.equal(charlieOffer.success, false);
  assert.equal(charlieOffer.code, "UNAUTHORIZED");

  // Charlie tries to send ICE candidate
  const charlieIce = await charlie.emitClient("call_ice_candidate", { callId, candidate: { candidate: "hacker" } });
  assert.equal(charlieIce.success, false);
  assert.equal(charlieIce.code, "UNAUTHORIZED");

  // Charlie tries to end call
  const charlieEnd = await charlie.emitClient("call_end", { callId });
  assert.equal(charlieEnd.success, false);
  assert.equal(charlieEnd.code, "UNAUTHORIZED");

  await alice.disconnectClient();
  await bob.disconnectClient();
  await charlie.disconnectClient();
});

test("WebRTC signaling: accepted call survives a brief disconnect and stale timer cannot end its successor", async t => {
  t.mock.timers.enable({ apis: ["setTimeout"] });
  const harness = createTestHarness();
  const alice = await harness.connectUser("user-alice", "alice-before-reconnect");
  const bob = await harness.connectUser("user-bob");
  let endedEvents = 0;
  const initRes = await alice.emitClient("call_initiate", { calleeId: "user-bob", callType: "AUDIO" });
  const callId = initRes.callId;
  await bob.emitClient("call_accept", { callId });
  await alice.disconnectClient();
  assert.equal(activeCalls.get(callId)?.status, "ACCEPTED");
  assert.equal(activeCalls.get(callId)?.disconnectedUsers.has("user-alice"), true);

  const reconnectedAlice = await harness.connectUser("user-alice", "alice-after-reconnect");
  reconnectedAlice.onClient("call_ended", () => { endedEvents += 1; });
  const resumed = await reconnectedAlice.emitClient("call_resume", { callId });
  assert.equal(resumed.success, true);
  assert.equal(activeCalls.get(callId)?.disconnectedUsers.has("user-alice"), false);
  assert.equal(activeCalls.get(callId)?.callerSocketId, "alice-after-reconnect");
  assert.equal(activeCalls.get(callId)?.disconnectTimers.has("user-alice"), false);
  assert.equal((await bob.emitClient("call_end", { callId })).success, true);
  assert.equal(endedEvents, 1);
  assert.equal(activeCalls.has(callId), false);

  const nextCall = await reconnectedAlice.emitClient("call_initiate", { calleeId: "user-bob", callType: "VIDEO" });
  await bob.emitClient("call_accept", { callId: nextCall.callId });
  t.mock.timers.tick(30_000);
  assert.equal(activeCalls.get(nextCall.callId)?.status, "ACCEPTED");
  await reconnectedAlice.emitClient("call_end", { callId: nextCall.callId });
  await reconnectedAlice.disconnectClient();
  await bob.disconnectClient();
});

test("WebRTC signaling: an unrecovered offline participant ends once after the grace period", async t => {
  t.mock.timers.enable({ apis: ["setTimeout"] });
  const harness = createTestHarness();
  const alice = await harness.connectUser("user-alice");
  const bob = await harness.connectUser("user-bob");
  let endedEvents = 0;
  bob.onClient("call_ended", () => { endedEvents += 1; });
  const initRes = await alice.emitClient("call_initiate", { calleeId: "user-bob", callType: "VIDEO" });
  const callId = initRes.callId;
  await bob.emitClient("call_accept", { callId });
  await alice.disconnectClient();
  assert.equal(activeCalls.has(callId), true);
  t.mock.timers.tick(30_000);
  assert.equal(activeCalls.has(callId), false);
  assert.equal(endedEvents, 1);
  assert.equal(userActiveCall.has("user-alice"), false);
  assert.equal(userActiveCall.has("user-bob"), false);
  await bob.disconnectClient();
});

test("WebRTC signaling: active participant can request an ICE restart", async () => {
  const harness = createTestHarness();
  const alice = await harness.connectUser("user-alice");
  const bob = await harness.connectUser("user-bob");
  const charlie = await harness.connectUser("user-charlie");
  let restartCallId = null;
  alice.onClient("call_ice_restart_requested", payload => { restartCallId = payload.callId; });
  const initRes = await alice.emitClient("call_initiate", { calleeId: "user-bob", callType: "AUDIO" });
  const callId = initRes.callId;
  await bob.emitClient("call_accept", { callId });
  assert.equal((await bob.emitClient("call_ice_restart_request", { callId })).success, true);
  assert.equal(restartCallId, callId);
  assert.equal((await charlie.emitClient("call_ice_restart_request", { callId })).success, false);
  await alice.emitClient("call_end", { callId });
  await alice.disconnectClient();
  await bob.disconnectClient();
  await charlie.disconnectClient();
});

test("WebRTC signaling: heartbeat updates only its participant liveness clock", async () => {
  const harness = createTestHarness();
  const alice = await harness.connectUser("user-alice");
  const bob = await harness.connectUser("user-bob");
  const initRes = await alice.emitClient("call_initiate", { calleeId: "user-bob", callType: "AUDIO" });
  const callId = initRes.callId;
  await bob.emitClient("call_accept", { callId });
  const call = activeCalls.get(callId);
  const bobHeartbeat = call.lastHeartbeatByUser.get("user-bob");
  assert.equal((await alice.emitClient("call_heartbeat", { callId })).success, true);
  assert.equal(call.lastHeartbeatByUser.get("user-bob"), bobHeartbeat);
  assert.ok(call.lastHeartbeatByUser.has("user-alice"));
  await alice.emitClient("call_end", { callId });
  await alice.disconnectClient();
  await bob.disconnectClient();
});

test("WebRTC signaling: call timeout notifies caller and callee then cleans up", async () => {
  const { handleCallTimeout } = require("../src/socket/callSocket");
  const harness = createTestHarness();
  const alice = await harness.connectUser("user-alice");
  const bob = await harness.connectUser("user-bob");

  let timeoutReceived = null;
  alice.onClient("call_timeout", payload => {
    timeoutReceived = payload;
  });

  let missedReceived = null;
  bob.onClient("call_missed", payload => {
    missedReceived = payload;
  });

  const initRes = await alice.emitClient("call_initiate", { calleeId: "user-bob", callType: "VIDEO" });
  assert.equal(initRes.success, true);
  const callId = initRes.callId;

  // Trigger timeout
  handleCallTimeout(harness.io, callId);

  assert.ok(timeoutReceived);
  assert.equal(timeoutReceived.callId, callId);
  assert.equal(timeoutReceived.reason, "TIMEOUT");

  assert.ok(missedReceived);
  assert.equal(missedReceived.callId, callId);
  assert.equal(missedReceived.callType, "VIDEO");

  // Verify cleanup
  assert.equal(activeCalls.has(callId), false);
  assert.equal(userActiveCall.has("user-alice"), false);
  assert.equal(userActiveCall.has("user-bob"), false);

  await alice.disconnectClient();
  await bob.disconnectClient();
});
