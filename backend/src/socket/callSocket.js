const crypto = require("node:crypto");
const prisma = require("../config/prisma");
const { createNotification } = require("../services/notifications");
const { recordTerminalCallLog } = require("../services/callLogService");

// Map<callId, CallObject>
const activeCalls = new Map();

// Map<userId, callId> - tracks current active call per user (prevents concurrent calls)
const userActiveCall = new Map();

// Map<socketId, Set<callId>> - tracks calls associated with a socket for disconnect cleanup
const socketCalls = new Map();

const CALL_HEARTBEAT_STALE_MS = 45_000;
const CALL_DISCONNECT_GRACE_MS = 30_000;

function endInterruptedCall(io, call, disconnectedUserId) {
  if (!call || activeCalls.get(call.callId) !== call || call.status !== "ACCEPTED") return false;
  const endedAt = new Date();
  const duration = call.acceptedAt ? Math.max(0, Math.round((endedAt.getTime() - call.acceptedAt) / 1000)) : 0;
  call.status = "ENDED";
  if (prisma.call?.update) {
    prisma.call.update({ where: { id: call.callId }, data: { status: "ENDED", endedAt, duration } }).catch(() => {});
  }
  const reason = call.disconnectReasons?.get(disconnectedUserId) || "HEARTBEAT_TIMEOUT";
  io?.to(`call:${call.callId}`).emit("call_ended", {
    callId: call.callId,
    endedBy: reason === "HEARTBEAT_TIMEOUT" ? "SYSTEM" : disconnectedUserId,
    reason
  });
  persistCallLogSafely(io, call, {
    callStatus: "INTERRUPTED",
    endedAt,
    endedBy: reason === "HEARTBEAT_TIMEOUT" ? "SYSTEM" : disconnectedUserId
  });
  cleanupCall(io, call.callId);
  return true;
}

function scheduleCallRecoveryGrace(io, call, userId, reason) {
  if (!call || activeCalls.get(call.callId) !== call || call.status !== "ACCEPTED") return false;
  call.disconnectedUsers ||= new Set();
  call.disconnectTimers ||= new Map();
  call.disconnectReasons ||= new Map();
  if (call.disconnectedUsers.has(userId)) return false;
  call.disconnectedUsers.add(userId);
  call.disconnectReasons.set(userId, reason);
  const callId = call.callId;
  const timer = setTimeout(() => {
    if (activeCalls.get(callId) !== call || call.status !== "ACCEPTED" || !call.disconnectedUsers.has(userId)) return;
    call.disconnectTimers.delete(userId);
    endInterruptedCall(io, call, userId);
  }, CALL_DISCONNECT_GRACE_MS);
  call.disconnectTimers.set(userId, timer);
  io?.to(`call:${callId}`).emit("call_reconnecting", { callId, userId, reason, gracePeriodMs: CALL_DISCONNECT_GRACE_MS });
  return true;
}

function bindCallSocket(io, socket, call, userId) {
  if (!call || activeCalls.get(call.callId) !== call || call.status !== "ACCEPTED") return false;
  if (call.callerId !== userId && call.calleeId !== userId) return false;
  const timer = call.disconnectTimers?.get(userId);
  if (timer) clearTimeout(timer);
  call.disconnectTimers?.delete(userId);
  call.disconnectedUsers?.delete(userId);
  call.disconnectReasons?.delete(userId);
  if (userId === call.callerId) call.callerSocketId = socket.id;
  else call.calleeSocketId = socket.id;
  call.lastHeartbeatByUser ||= new Map();
  call.lastHeartbeatByUser.set(userId, Date.now());
  call.lastHeartbeatAt = Date.now();
  trackSocketCall(socket.id, call.callId);
  socket.join(`call:${call.callId}`);
  io?.to(`call:${call.callId}`).emit("call_peer_reconnected", { callId: call.callId, userId });
  return true;
}

// Heartbeat watchdog for active calls
let watchdogInterval = null;
function ensureWatchdog(io) {
  if (watchdogInterval) return;
  watchdogInterval = setInterval(() => {
    const now = Date.now();
    for (const call of activeCalls.values()) {
      if (call.status !== "ACCEPTED") continue;
      call.lastHeartbeatByUser ||= new Map();
      for (const participantId of [call.callerId, call.calleeId]) {
        const lastHeartbeatAt = call.lastHeartbeatByUser.get(participantId) || call.acceptedAt || now;
        if (now - lastHeartbeatAt > CALL_HEARTBEAT_STALE_MS) {
          scheduleCallRecoveryGrace(io, call, participantId, "HEARTBEAT_TIMEOUT");
        }
      }
    }
  }, 15_000);
  if (watchdogInterval.unref) watchdogInterval.unref();
}

const callRateBuckets = new Map();
function defaultRateLimited(userId, event, max, windowMs = 60_000) {
  let userBuckets = callRateBuckets.get(userId);
  if (!userBuckets) {
    userBuckets = new Map();
    callRateBuckets.set(userId, userBuckets);
  }
  const now = Date.now();
  let bucket = userBuckets.get(event);
  if (!bucket || now - bucket.startedAt >= windowMs) {
    bucket = { startedAt: now, count: 0 };
    userBuckets.set(event, bucket);
  }
  if (bucket.count >= max) return true;
  bucket.count += 1;
  return false;
}

function trackSocketCall(socketId, callId) {
  let calls = socketCalls.get(socketId);
  if (!calls) {
    calls = new Set();
    socketCalls.set(socketId, calls);
  }
  calls.add(callId);
}

function untrackSocketCall(socketId, callId) {
  const calls = socketCalls.get(socketId);
  if (calls) {
    calls.delete(callId);
    if (calls.size === 0) socketCalls.delete(socketId);
  }
}

function persistCallLogSafely(io, call, { callStatus, endedAt = new Date(), endedBy = null }) {
  if (!call || call.logRecorded) return;
  call.logRecorded = true;
  recordTerminalCallLog({
    callId: call.callId,
    conversationId: call.conversationId || null,
    callerId: call.callerId,
    calleeId: call.calleeId,
    callType: call.callType,
    callStatus,
    startedAt: new Date(call.createdAt),
    answeredAt: call.acceptedAt ? new Date(call.acceptedAt) : null,
    endedAt,
    endedBy,
    io
  }).catch(error => {
    console.error("recordTerminalCallLog:", error?.code || error?.message || "internal");
  });
}

function cleanupCall(io, callId) {
  const call = activeCalls.get(callId);
  if (!call) return null;

  if (call.timeoutTimer) {
    clearTimeout(call.timeoutTimer);
    call.timeoutTimer = null;
  }
  for (const timer of call.disconnectTimers?.values() || []) clearTimeout(timer);
  call.disconnectTimers?.clear();
  call.disconnectedUsers?.clear();

  userActiveCall.delete(call.callerId);
  userActiveCall.delete(call.calleeId);

  if (call.callerSocketId) untrackSocketCall(call.callerSocketId, callId);
  if (call.calleeSocketId) untrackSocketCall(call.calleeSocketId, callId);

  activeCalls.delete(callId);
  return call;
}

function handleCallTimeout(io, callId) {
  const call = activeCalls.get(callId);
  if (!call || call.status !== "RINGING") return;

  call.status = "TIMEOUT";
  const now = new Date();

  // Cập nhật DB
  if (prisma.call?.update) {
    prisma.call.update({
      where: { id: callId },
      data: { status: "TIMEOUT", endedAt: now }
    }).catch(() => {});
  }

  // Tạo persistent notification MISSED_CALL cho callee
  createNotification({
    recipientId: call.calleeId,
    actorId: call.callerId,
    type: "MISSED_CALL",
    title: "Cuộc gọi nhỡ",
    body: `Bạn có một cuộc gọi nhỡ ${call.callType === "VIDEO" ? "video" : "thoại"}.`,
    eventKey: `call-missed:${callId}:${call.calleeId}`
  }).then(notification => {
    if (notification) io.to(`user:${call.calleeId}`).emit("notification_new", notification);
  }).catch(() => {});

  // Thông báo caller: hết thời gian chờ
  io.to(`user:${call.callerId}`).emit("call_timeout", {
    callId,
    calleeId: call.calleeId,
    reason: "TIMEOUT",
    message: "Người nhận không trả lời cuộc gọi."
  });

  // Thông báo callee: cuộc gọi nhỡ
  io.to(`user:${call.calleeId}`).emit("call_missed", {
    callId,
    callerId: call.callerId,
    callType: call.callType,
    createdAt: new Date(call.createdAt).toISOString()
  });

  persistCallLogSafely(io, call, {
    callStatus: "MISSED",
    endedAt: now,
    endedBy: null
  });

  cleanupCall(io, callId);
}

function registerCallHandlers(io, socket, { onlineUsers, socketRateLimited } = {}) {
  const userId = socket.user?.id;
  if (!userId) return;
  ensureWatchdog(io);

  const isRateLimited = (event, max) => (socketRateLimited ? socketRateLimited(userId, event, max) : defaultRateLimited(userId, event, max));

  // 1. Khởi tạo cuộc gọi (Caller -> Server)
  socket.on("call_initiate", async (data = {}, callback) => {
		  console.log("[CALL INITIATE RECEIVED]", {
      userId,
      socketId: socket.id,
      data
    });
    try {
      if (isRateLimited("call_initiate", 15)) {
        return callback?.({
          success: false,
          code: "RATE_LIMITED",
          message: "Thao tác quá nhanh, vui lòng thử lại sau."
        });
      }

      const { calleeId, callType: requestedType, conversationId: requestedConversationId } = data || {};
      const callType = requestedType === "VIDEO" ? "VIDEO" : "AUDIO";
      const providedConversationId = typeof requestedConversationId === "string" && requestedConversationId.trim()
        ? requestedConversationId.trim()
        : null;


      if (typeof calleeId !== "string" || !calleeId.trim()) {
        return callback?.({
          success: false,
          code: "INVALID_PARAMS",
          message: "Thiếu ID người nhận cuộc gọi."
        });
      }

      const cleanCalleeId = calleeId.trim();

      if (cleanCalleeId === userId) {
        return callback?.({
          success: false,
          code: "SELF_CALL_NOT_ALLOWED",
          message: "Không thể tự gọi cho chính mình."
        });
      }

      // Kiểm tra caller có đang trong cuộc gọi khác không
      if (userActiveCall.has(userId)) {
        return callback?.({
          success: false,
          code: "CALLER_BUSY",
          message: "Bạn đang trong một cuộc gọi khác."
        });
      }

      // Kiểm tra callee có đang trong cuộc gọi khác không
      if (userActiveCall.has(cleanCalleeId)) {
        return callback?.({
          success: false,
          code: "CALLEE_BUSY",
          message: "Người nhận đang bận cuộc gọi khác."
        });
      }

      // Kiểm tra callee có tồn tại trong hệ thống
      const callee = await prisma.user.findUnique({
        where: { id: cleanCalleeId },
        select: { id: true, username: true, displayName: true, avatarUrl: true }
      });

      if (!callee) {
        return callback?.({
          success: false,
          code: "USER_NOT_FOUND",
          message: "Người dùng không tồn tại."
        });
      }

      // Kiểm tra quan hệ bạn bè giữa 2 user
      const userAId = [userId, cleanCalleeId].sort()[0];
      const userBId = [userId, cleanCalleeId].sort()[1];
      const friendship = await prisma.friendship.findFirst({
        where: { userAId, userBId }
      });

      if (!friendship) {
        return callback?.({
          success: false,
          code: "NOT_FRIENDS",
          message: "Chỉ có thể gọi cho người đã là bạn bè."
        });
      }

      // Kiểm tra quan hệ chặn (Block)
      if (prisma.block?.findFirst) {
        const isBlocked = await prisma.block.findFirst({
          where: {
            OR: [
              { blockerId: userId, blockedId: cleanCalleeId },
              { blockerId: cleanCalleeId, blockedId: userId }
            ]
          }
        });

        if (isBlocked) {
          return callback?.({
            success: false,
            code: "USER_BLOCKED",
            message: "Không thể gọi cho người dùng này do quan hệ đã bị chặn."
          });
        }
      }

      // Kiểm tra callee có online không
      const calleeOnlineCount = onlineUsers?.get(cleanCalleeId) || 0;
      if (calleeOnlineCount === 0) {
        const missedCallId = crypto.randomUUID();
        const now = new Date();
        if (prisma.call?.create) {
          prisma.call.create({
            data: {
              id: missedCallId,
              callerId: userId,
              calleeId: cleanCalleeId,
              callType,
              status: "MISSED",
              startedAt: now,
              endedAt: now
            }
          }).catch(() => {});
        }

        recordTerminalCallLog({
          callId: missedCallId,
          conversationId: providedConversationId,
          callerId: userId,
          calleeId: cleanCalleeId,
          callType,
          callStatus: "MISSED",
          startedAt: now,
          answeredAt: null,
          endedAt: now,
          endedBy: null,
          io
        }).catch(() => {});

        createNotification({
          recipientId: cleanCalleeId,
          actorId: userId,
          type: "MISSED_CALL",
          title: "Cuộc gọi nhỡ",
          body: `Bạn có một cuộc gọi nhỡ ${callType === "VIDEO" ? "video" : "thoại"}.`,
          eventKey: `call-offline:${missedCallId}:${cleanCalleeId}`
        }).then(n => {
          if (n) io.to(`user:${cleanCalleeId}`).emit("notification_new", n);
        }).catch(() => {});

        return callback?.({
          success: false,
          code: "USER_OFFLINE",
          message: "Người nhận hiện không trực tuyến."
        });
      }

      // Lấy thông tin caller để hiển thị trên màn hình chuông của callee
      const callerInfo = await prisma.user.findUnique({
        where: { id: userId },
        select: { id: true, username: true, displayName: true, avatarUrl: true }
      });

      const callId = crypto.randomUUID();
      const call = {
        callId,
        conversationId: providedConversationId,
        callerId: userId,
        calleeId: cleanCalleeId,
        callerSocketId: socket.id,
        calleeSocketId: null,
        callType,
        status: "RINGING",
        createdAt: Date.now(),
        acceptedAt: null,
        lastHeartbeatAt: Date.now(),
        lastHeartbeatByUser: new Map(),
        disconnectedUsers: new Set(),
        disconnectTimers: new Map(),
        disconnectReasons: new Map(),
        timeoutTimer: null,
        logRecorded: false
      };

      activeCalls.set(callId, call);
      userActiveCall.set(userId, callId);
      userActiveCall.set(cleanCalleeId, callId);
      trackSocketCall(socket.id, callId);
      socket.join(`call:${callId}`);

      // Lưu trạng thái RINGING vào DB
      if (prisma.call?.create) {
        prisma.call.create({
          data: {
            id: callId,
            callerId: userId,
            calleeId: cleanCalleeId,
            callType,
            status: "RINGING",
            startedAt: new Date(call.createdAt)
          }
        }).catch(() => {});
      }

      // Hẹn giờ timeout cuộc gọi (30s)
      call.timeoutTimer = setTimeout(() => {
        handleCallTimeout(io, callId);
      }, 30_000);

      // Gửi sự kiện đổ chuông tới tất cả socket của người nhận
      io.to(`user:${cleanCalleeId}`).emit("call_incoming", {
        callId,
        callerId: userId,
        caller: callerInfo,
        callType,
        createdAt: new Date(call.createdAt).toISOString()
      });

      // Nếu caller có các socket khác, thông báo đã bắt đầu gọi ở thiết bị này
      socket.to(`user:${userId}`).emit("call_initiated_elsewhere", {
        callId,
        calleeId: cleanCalleeId,
        callType
      });

      callback?.({
        success: true,
        callId,
        calleeId: cleanCalleeId,
        callType,
        status: "RINGING"
      });
    } catch (error) {
      console.error("call_initiate error:", error?.code || error?.message || "internal");
      callback?.({
        success: false,
        code: "INTERNAL_ERROR",
        message: "Lỗi máy chủ khi khởi tạo cuộc gọi."
      });
    }
  });

  // 2. Chấp nhận cuộc gọi (Callee -> Server)
  socket.on("call_accept", async (data = {}, callback) => {
    try {
      const { callId } = data || {};
      if (typeof callId !== "string" || !callId) {
        return callback?.({
          success: false,
          code: "INVALID_PARAMS",
          message: "Thiếu mã cuộc gọi (callId)."
        });
      }

      const call = activeCalls.get(callId);
      if (!call || call.status !== "RINGING") {
        return callback?.({
          success: false,
          code: "CALL_NOT_FOUND",
          message: "Cuộc gọi không tồn tại hoặc đã kết thúc."
        });
      }

      if (call.calleeId !== userId) {
        return callback?.({
          success: false,
          code: "UNAUTHORIZED",
          message: "Bạn không có quyền nhận cuộc gọi này."
        });
      }

      // Hủy timer timeout
      if (call.timeoutTimer) {
        clearTimeout(call.timeoutTimer);
        call.timeoutTimer = null;
      }

      call.status = "ACCEPTED";
      call.calleeSocketId = socket.id;
      call.acceptedAt = Date.now();
      call.lastHeartbeatAt = Date.now();
      call.lastHeartbeatByUser = new Map([
        [call.callerId, call.acceptedAt],
        [call.calleeId, call.acceptedAt]
      ]);
      trackSocketCall(socket.id, callId);
      socket.join(`call:${callId}`);

      if (prisma.call?.update) {
        prisma.call.update({
          where: { id: callId },
          data: { status: "ACCEPTED", acceptedAt: new Date(call.acceptedAt) }
        }).catch(() => {});
      }

      // Báo cho caller biết cuộc gọi đã được chấp nhận
      socket.to(`call:${callId}`).emit("call_accepted", {
        callId,
        calleeId: userId
      });

      // Báo cho các socket khác của callee dừng đổ chuông
      socket.to(`user:${userId}`).emit("call_handled_elsewhere", {
        callId,
        action: "ACCEPTED"
      });

      callback?.({
        success: true,
        callId,
        status: "ACCEPTED"
      });
    } catch (error) {
      console.error("call_accept error:", error?.code || error?.message || "internal");
      callback?.({
        success: false,
        code: "INTERNAL_ERROR",
        message: "Lỗi máy chủ khi chấp nhận cuộc gọi."
      });
    }
  });

  // 3. Từ chối cuộc gọi (Callee -> Server)
  socket.on("call_reject", async (data = {}, callback) => {
    try {
      const { callId, reason } = data || {};
      if (typeof callId !== "string" || !callId) {
        return callback?.({
          success: false,
          code: "INVALID_PARAMS",
          message: "Thiếu mã cuộc gọi (callId)."
        });
      }

      const call = activeCalls.get(callId);
      if (!call || call.status !== "RINGING") {
        return callback?.({
          success: false,
          code: "CALL_NOT_FOUND",
          message: "Cuộc gọi không tồn tại hoặc đã kết thúc."
        });
      }

      if (call.calleeId !== userId) {
        return callback?.({
          success: false,
          code: "UNAUTHORIZED",
          message: "Bạn không có quyền từ chối cuộc gọi này."
        });
      }

      call.status = "REJECTED";
      const rejectReason = reason === "BUSY" ? "BUSY" : "DECLINED";

      if (prisma.call?.update) {
        prisma.call.update({
          where: { id: callId },
          data: { status: "REJECTED", endedAt: new Date() }
        }).catch(() => {});
      }

      // Báo cho caller biết cuộc gọi bị từ chối
      io.to(`user:${call.callerId}`).emit("call_rejected", {
        callId,
        calleeId: userId,
        reason: rejectReason
      });

      // Báo cho các socket khác của callee đóng chuông
      socket.to(`user:${userId}`).emit("call_handled_elsewhere", {
        callId,
        action: "REJECTED"
      });

      persistCallLogSafely(io, call, {
        callStatus: "REJECTED",
        endedAt: new Date(),
        endedBy: userId
      });

      cleanupCall(io, callId);

      callback?.({
        success: true,
        callId,
        status: "REJECTED"
      });
    } catch (error) {
      console.error("call_reject error:", error?.code || error?.message || "internal");
      callback?.({
        success: false,
        code: "INTERNAL_ERROR",
        message: "Lỗi máy chủ khi từ chối cuộc gọi."
      });
    }
  });

  // 4. Trao đổi SDP Offer (WebRTC Peer -> Peer qua Server)
  socket.on("call_offer", (data = {}, callback) => {
    try {
      const { callId, sdp } = data || {};
      if (typeof callId !== "string" || !callId || !sdp || typeof sdp !== "object" || typeof sdp.sdp !== "string" || sdp.type !== "offer") {
        return callback?.({
          success: false,
          code: "INVALID_SDP",
          message: "SDP offer không hợp lệ."
        });
      }

      const call = activeCalls.get(callId);
      if (!call || (call.status !== "RINGING" && call.status !== "ACCEPTED")) {
        return callback?.({
          success: false,
          code: "CALL_NOT_FOUND",
          message: "Cuộc gọi không còn khả dụng."
        });
      }

      if (call.callerId !== userId && call.calleeId !== userId) {
        return callback?.({
          success: false,
          code: "UNAUTHORIZED",
          message: "Bạn không tham gia cuộc gọi này."
        });
      }

      socket.to(`call:${callId}`).emit("call_offer", {
        callId,
        from: userId,
        sdp
      });

      callback?.({ success: true });
    } catch (error) {
      console.error("call_offer error:", error?.code || error?.message || "internal");
      callback?.({
        success: false,
        code: "INTERNAL_ERROR",
        message: "Lỗi chuyển tiếp SDP offer."
      });
    }
  });

  // 5. Trao đổi SDP Answer (WebRTC Peer -> Peer qua Server)
  socket.on("call_answer", (data = {}, callback) => {
    try {
      const { callId, sdp } = data || {};
      if (typeof callId !== "string" || !callId || !sdp || typeof sdp !== "object" || typeof sdp.sdp !== "string" || sdp.type !== "answer") {
        return callback?.({
          success: false,
          code: "INVALID_SDP",
          message: "SDP answer không hợp lệ."
        });
      }

      const call = activeCalls.get(callId);
      if (!call || call.status !== "ACCEPTED") {
        return callback?.({
          success: false,
          code: "CALL_NOT_FOUND",
          message: "Cuộc gọi chưa được chấp nhận hoặc đã kết thúc."
        });
      }

      if (call.callerId !== userId && call.calleeId !== userId) {
        return callback?.({
          success: false,
          code: "UNAUTHORIZED",
          message: "Bạn không tham gia cuộc gọi này."
        });
      }

      socket.to(`call:${callId}`).emit("call_answer", {
        callId,
        from: userId,
        sdp
      });

      callback?.({ success: true });
    } catch (error) {
      console.error("call_answer error:", error?.code || error?.message || "internal");
      callback?.({
        success: false,
        code: "INTERNAL_ERROR",
        message: "Lỗi chuyển tiếp SDP answer."
      });
    }
  });

  // 6. Trao đổi ICE Candidate (WebRTC Candidate -> Peer qua Server)
  socket.on("call_ice_candidate", (data = {}, callback) => {
    try {
      if (isRateLimited("call_ice_candidate", 300)) {
        return callback?.({
          success: false,
          code: "RATE_LIMITED",
          message: "Quá nhiều ICE candidate."
        });
      }

      const { callId, candidate } = data || {};
      if (typeof callId !== "string" || !callId || !candidate || typeof candidate !== "object") {
        return callback?.({
          success: false,
          code: "INVALID_CANDIDATE",
          message: "Dữ liệu ICE candidate không hợp lệ."
        });
      }

      const call = activeCalls.get(callId);
      if (!call || (call.status !== "RINGING" && call.status !== "ACCEPTED")) {
        return callback?.({
          success: false,
          code: "CALL_NOT_FOUND",
          message: "Cuộc gọi không còn khả dụng."
        });
      }

      if (call.callerId !== userId && call.calleeId !== userId) {
        return callback?.({
          success: false,
          code: "UNAUTHORIZED",
          message: "Bạn không tham gia cuộc gọi này."
        });
      }

      socket.to(`call:${callId}`).emit("call_ice_candidate", {
        callId,
        from: userId,
        candidate
      });

      callback?.({ success: true });
    } catch (error) {
      console.error("call_ice_candidate error:", error?.code || error?.message || "internal");
      callback?.({
        success: false,
        code: "INTERNAL_ERROR",
        message: "Lỗi chuyển tiếp ICE candidate."
      });
    }
  });

  // 7. Kết thúc / Hủy cuộc gọi (Caller hoặc Callee -> Server)
  socket.on("call_end", (data = {}, callback) => {
    try {
      const { callId, reason } = data || {};
      if (typeof callId !== "string" || !callId) {
        return callback?.({
          success: false,
          code: "INVALID_PARAMS",
          message: "Thiếu mã cuộc gọi (callId)."
        });
      }

      const call = activeCalls.get(callId);
      if (!call) {
        return callback?.({
          success: false,
          code: "CALL_NOT_FOUND",
          message: "Cuộc gọi không tồn tại hoặc đã kết thúc trước đó."
        });
      }

      if (call.callerId !== userId && call.calleeId !== userId) {
        return callback?.({
          success: false,
          code: "UNAUTHORIZED",
          message: "Bạn không tham gia cuộc gọi này."
        });
      }

      const endReason = reason || "USER_HUNG_UP";
      const endedAt = new Date();
      const wasAnswered = Boolean(call.acceptedAt);
      const duration = wasAnswered ? Math.max(0, Math.round((endedAt.getTime() - call.acceptedAt) / 1000)) : 0;
      if (prisma.call?.update) {
        prisma.call.update({
          where: { id: callId },
          data: { status: "ENDED", endedAt, duration }
        }).catch(() => {});
      }

      // Nếu cuộc gọi đang ở phòng `call:${callId}`, emit tới phòng
      socket.to(`call:${callId}`).emit("call_ended", {
        callId,
        endedBy: userId,
        reason: endReason
      });

      // Nếu cuộc gọi còn đang ở trạng thái chuông (callee chưa join room call)
      if (call.status === "RINGING") {
        const targetUserId = userId === call.callerId ? call.calleeId : call.callerId;
        io.to(`user:${targetUserId}`).emit("call_ended", {
          callId,
          endedBy: userId,
          reason: userId === call.callerId ? "CALLER_CANCELLED" : "CALLEE_CANCELLED"
        });
      }

      const terminalStatus = wasAnswered ? "COMPLETED" : "CANCELLED";
      persistCallLogSafely(io, call, {
        callStatus: terminalStatus,
        endedAt,
        endedBy: userId
      });

      cleanupCall(io, callId);

      callback?.({
        success: true,
        callId,
        status: "ENDED"
      });
    } catch (error) {
      console.error("call_end error:", error?.code || error?.message || "internal");
      callback?.({
        success: false,
        code: "INTERNAL_ERROR",
        message: "Lỗi kết thúc cuộc gọi."
      });
    }
  });

  // 8. Heartbeat định kỳ duy trì kết nối cuộc gọi
  // Reattach a reconnected authenticated socket to the still-active call.
  socket.on("call_resume", (data = {}, callback) => {
    const callId = typeof data?.callId === "string" ? data.callId : "";
    const call = activeCalls.get(callId);
    if (!call || call.status !== "ACCEPTED" || !bindCallSocket(io, socket, call, userId)) {
      return callback?.({ success: false, code: "CALL_NOT_RESUMABLE" });
    }
    callback?.({ success: true, callId, status: "ACCEPTED" });
  });

  socket.on("call_ice_restart_request", (data = {}, callback) => {
    const callId = typeof data?.callId === "string" ? data.callId : "";
    const call = activeCalls.get(callId);
    if (!call || call.status !== "ACCEPTED" || (call.callerId !== userId && call.calleeId !== userId)) {
      return callback?.({ success: false, code: "CALL_NOT_FOUND" });
    }
    if (isRateLimited("call_ice_restart_request", 8)) {
      return callback?.({ success: false, code: "RATE_LIMITED" });
    }
    io.to(`user:${call.callerId}`).emit("call_ice_restart_requested", { callId, requestedBy: userId });
    callback?.({ success: true, callId });
  });

  socket.on('call_heartbeat', (data = {}, callback) => {
    try {
      const { callId } = data || {};
      if (typeof callId !== "string" || !callId) return callback?.({ success: false });
      const call = activeCalls.get(callId);
      if (!call || call.status !== "ACCEPTED") return callback?.({ success: false });
      if (call.callerId !== userId && call.calleeId !== userId) return callback?.({ success: false });
      const now = Date.now();
      if (call.disconnectedUsers?.has(userId)) {
        if (!bindCallSocket(io, socket, call, userId)) return callback?.({ success: false });
      } else {
        call.lastHeartbeatByUser ||= new Map();
        call.lastHeartbeatByUser.set(userId, now);
        call.lastHeartbeatAt = now;
      }
      callback?.({ success: true, timestamp: now });
    } catch {
      callback?.({ success: false });
    }
  });
}

function handleCallDisconnect(io, socket, { onlineUsers } = {}) {
  const userId = socket.user?.id;
  if (!userId) return;
  const userCalls = socketCalls.get(socket.id);
  if (!userCalls || userCalls.size === 0) return;

  for (const callId of [...userCalls]) {
    const call = activeCalls.get(callId);
    if (!call) continue;
    if (call.status === "RINGING") {
      const now = new Date();
      if (call.callerSocketId === socket.id) {
        if (prisma.call?.update) prisma.call.update({ where: { id: callId }, data: { status: "ENDED", endedAt: now } }).catch(() => {});
        io.to(`user:${call.calleeId}`).emit("call_ended", { callId, endedBy: userId, reason: "CALLER_DISCONNECTED" });
        persistCallLogSafely(io, call, { callStatus: "CANCELLED", endedAt: now, endedBy: userId });
        cleanupCall(io, callId);
      } else if (call.calleeId === userId) {
        const remainingCalleeSockets = (onlineUsers?.get(userId) || 1) - 1;
        if (remainingCalleeSockets <= 0) {
          if (prisma.call?.update) prisma.call.update({ where: { id: callId }, data: { status: "ENDED", endedAt: now } }).catch(() => {});
          io.to(`user:${call.callerId}`).emit("call_ended", { callId, endedBy: userId, reason: "CALLEE_DISCONNECTED" });
          persistCallLogSafely(io, call, { callStatus: "MISSED", endedAt: now, endedBy: null });
          cleanupCall(io, callId);
        }
      }
    } else if (call.status === "ACCEPTED" && (call.callerSocketId === socket.id || call.calleeSocketId === socket.id)) {
      // Transport loss is recoverable; end only after the participant misses the grace period.
      scheduleCallRecoveryGrace(io, call, userId, "PEER_DISCONNECTED");
    }
  }
  socketCalls.delete(socket.id);
}
function _resetCallStateForTests() {
  if (watchdogInterval) {
    clearInterval(watchdogInterval);
    watchdogInterval = null;
  }
  for (const [callId, call] of activeCalls.entries()) {
    if (call.timeoutTimer) clearTimeout(call.timeoutTimer);
    for (const timer of call.disconnectTimers?.values() || []) clearTimeout(timer);
  }
  activeCalls.clear();
  userActiveCall.clear();
  socketCalls.clear();
}

module.exports = {
  registerCallHandlers,
  handleCallDisconnect,
  cleanupCall,
  handleCallTimeout,
  activeCalls,
  userActiveCall,
  socketCalls,
  _resetCallStateForTests
};
