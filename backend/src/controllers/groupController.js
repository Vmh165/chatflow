const prisma = require("../config/prisma");
const fs = require("node:fs");
const path = require("node:path");
const { uploadDir, verifySignature } = require("../middleware/upload");
const { createNotification } = require("../services/notifications");

const emit = (req, room, event, data) => req.app.get("io")?.to(room).emit(event, data);
const memberWhere = (conversationId, userId) => ({ conversationId_userId: { conversationId, userId } });

async function getGroupMembership(conversationId, userId) {
  return prisma.conversationMember.findUnique({
    where: memberWhere(conversationId, userId),
    include: {
      user: { select: { id: true, username: true, displayName: true } },
      conversation: { select: { id: true, type: true, name: true, requireMemberApproval: true, allowMemberAdd: true, allowMemberRemove: true, allowMemberPin: true, allowMemberEditImage: true } }
    }
  });
}

const createGroup = async (req, res) => {
  try {
    const body = req.body || {};
    const name = typeof body.name === "string" ? body.name.trim() : "";
    const memberIds = [...new Set(Array.isArray(body.memberIds) ? body.memberIds : [])]
      .filter(id => typeof id === "string" && id && id !== req.user.id);
    if (!name || name.length > 100 || !Array.isArray(body.memberIds) || memberIds.length !== body.memberIds.length || !memberIds.length || memberIds.length > 99) {
      return res.status(400).json({ message: "Tên nhóm hoặc danh sách thành viên không hợp lệ." });
    }
    const users = await prisma.user.findMany({ where: { id: { in: memberIds } }, select: { id: true } });
    if (users.length !== memberIds.length) return res.status(400).json({ message: "Danh sách có người dùng không tồn tại." });
    const conversation = await prisma.conversation.create({
      data: {
        type: "GROUP", name, createdById: req.user.id,
        members: { create: [
          { userId: req.user.id, role: "OWNER", canManageMembers: true, canApproveMembers: true },
          ...memberIds.map(userId => ({ userId, role: "MEMBER" }))
        ] }
      },
      include: { members: { include: { user: { select: { id: true, username: true, displayName: true, avatarUrl: true } } } } }
    });
    const io = req.app.get("io");
    for (const id of memberIds) {
      io?.in(`user:${id}`).socketsJoin(`conversation:${conversation.id}`);
      const notification = await createNotification({ recipientId: id, actorId: req.user.id, conversationId: conversation.id, type: "GROUP_MEMBER_ADDED", title: "Bạn đã được thêm vào nhóm", body: name, eventKey: `group-added:${conversation.id}:${id}` });
      if (notification) emit(req, `user:${id}`, "notification_new", notification);
    }
    io?.in(`user:${req.user.id}`).socketsJoin(`conversation:${conversation.id}`);
    emit(req, `conversation:${conversation.id}`, "group_created", { conversation });
    return res.status(201).json({ conversation });
  } catch (error) {
    console.error("createGroup:", error?.code || "internal");
    return res.status(500).json({ message: "Lỗi máy chủ." });
  }
};

const updateGroup = async (req, res) => {
  try {
    const { conversationId } = req.params;
    req.body = req.body || {};
    const membership = await getGroupMembership(conversationId, req.user.id);
    if (!membership || membership.conversation.type !== "GROUP") {
      if (req.file) await fs.promises.unlink(req.file.path).catch(() => {});
      return res.status(404).json({ message: "Không tìm thấy nhóm." });
    }
    if (membership.role !== "OWNER" && membership.role !== "DEPUTY") {
      if (req.file) await fs.promises.unlink(req.file.path).catch(() => {});
      return res.status(403).json({ message: "Không đủ quyền quản lý nhóm." });
    }
    const data = {};
    if (req.body.name !== undefined) {
      if (typeof req.body.name !== "string" || !req.body.name.trim() || req.body.name.trim().length > 100) {
        if (req.file) await fs.promises.unlink(req.file.path).catch(() => {});
        return res.status(400).json({ message: "Tên nhóm không hợp lệ." });
      }
      data.name = req.body.name.trim();
    }
    for (const setting of ["requireMemberApproval", "allowMemberAdd", "allowMemberRemove", "allowMemberPin", "allowMemberEditImage"]) {
      if (req.body[setting] !== undefined) {
        if (membership.role !== "OWNER" || typeof req.body[setting] !== "boolean") {
          if (req.file) await fs.promises.unlink(req.file.path).catch(() => {});
          return res.status(403).json({ message: "Không thể thay đổi quyền nhóm." });
        }
        data[setting] = req.body[setting];
      }
    }
    if (req.file) {
      if (membership.role !== "OWNER" && !membership.conversation.allowMemberEditImage) {
        await fs.promises.unlink(req.file.path).catch(() => {});
        return res.status(403).json({ message: "Không có quyền đổi ảnh nhóm." });
      }
      if (!req.file.mimetype.startsWith("image/") || !(await verifySignature(req.file))) {
        await fs.promises.unlink(req.file.path).catch(() => {});
        return res.status(400).json({ message: "Ảnh nhóm không hợp lệ." });
      }
      data.imageUrl = req.file.filename;
    }
    if (!Object.keys(data).length) {
      if (req.file) await fs.promises.unlink(req.file.path).catch(() => {});
      return res.status(400).json({ message: "Không có thay đổi hợp lệ." });
    }
    const previous = membership.conversation;
    const group = await prisma.conversation.update({ where: { id: conversationId }, data });
    if (req.file && previous.imageUrl && previous.imageUrl !== group.imageUrl && path.basename(previous.imageUrl) === previous.imageUrl) await fs.promises.unlink(path.join(uploadDir, previous.imageUrl)).catch(() => {});
    emit(req, `conversation:${conversationId}`, "group_updated", { conversationId, group });
    return res.json({ conversation: group });
  } catch (error) {
    if (req.file) await fs.promises.unlink(req.file.path).catch(() => {});
    console.error("updateGroup:", error?.code || "internal");
    return res.status(500).json({ message: "Lỗi máy chủ." });
  }
};

const addGroupMember = async (req, res) => {
  try {
    const { conversationId } = req.params;
    const targetUserId = (req.body || {}).userId;
    const actor = await getGroupMembership(conversationId, req.user.id);
    if (!actor || actor.conversation.type !== "GROUP") return res.status(404).json({ message: "Không tìm thấy nhóm." });
    if (actor.role !== "OWNER" && actor.role !== "DEPUTY" && !actor.conversation.allowMemberAdd) return res.status(403).json({ message: "Không đủ quyền thêm thành viên." });
    if (typeof targetUserId !== "string" || targetUserId === req.user.id) return res.status(400).json({ message: "Thành viên không hợp lệ." });
    const target = await prisma.user.findUnique({ where: { id: targetUserId }, select: { id: true } });
    if (!target) return res.status(404).json({ message: "Không tìm thấy người dùng." });
    const existing = await prisma.conversationMember.findUnique({ where: memberWhere(conversationId, targetUserId), select: { id: true } });
    if (existing) return res.status(409).json({ message: "Người dùng đã ở trong nhóm." });

    if (actor.role === "MEMBER" && actor.conversation.requireMemberApproval) {
      const pending = await prisma.groupMemberRequest.findFirst({ where: { conversationId, requestedById: req.user.id, targetUserId, status: "PENDING" } });
      if (pending) return res.status(202).json({ request: pending, duplicate: true, message: "Yêu cầu đang chờ duyệt." });
      const groupRequest = await prisma.groupMemberRequest.create({ data: { conversationId, requestedById: req.user.id, targetUserId } });
      const approvers = await prisma.conversationMember.findMany({
        where: { conversationId, OR: [{ role: { in: ["OWNER", "DEPUTY"] } }, { canApproveMembers: true }] },
        select: { userId: true }
      });
      await Promise.allSettled(approvers.map(async approver => {
        const notification = await createNotification({ recipientId: approver.userId, actorId: req.user.id, conversationId, type: "GROUP_JOIN_REQUEST", title: "Yêu cầu thêm thành viên", body: targetUserId, eventKey: `group-request:${groupRequest.id}:${approver.userId}` });
        if (notification) emit(req, `user:${approver.userId}`, "notification_new", notification);
      }));
      emit(req, `conversation:${conversationId}`, "group_join_request", { conversationId, requestId: groupRequest.id, requestedById: req.user.id, targetUserId });
      return res.status(202).json({ request: groupRequest, message: "Yêu cầu đang chờ duyệt." });
    }
    await prisma.conversationMember.create({ data: { conversationId, userId: targetUserId } });
    const eventKey = `group-added:${conversationId}:${targetUserId}:${Date.now()}`;
    const notification = await createNotification({ recipientId: targetUserId, actorId: req.user.id, conversationId, type: "GROUP_MEMBER_ADDED", title: "Bạn đã được thêm vào nhóm", eventKey });
    const io = req.app.get("io");
    io?.in(`user:${targetUserId}`).socketsJoin(`conversation:${conversationId}`);
    emit(req, `conversation:${conversationId}`, "group_member_added", { conversationId, userId: targetUserId, actorId: req.user.id });
    if (notification) emit(req, `user:${targetUserId}`, "notification_new", notification);
    return res.status(201).json({ message: "Đã thêm thành viên." });
  } catch (error) {
    if (error.code === "P2002") return res.status(409).json({ message: "Người dùng đã ở trong nhóm." });
    console.error("addGroupMember:", error?.code || "internal");
    return res.status(500).json({ message: "Lỗi máy chủ." });
  }
};

const listGroupRequests = async (req, res) => {
  try {
    const { conversationId } = req.params;
    const member = await getGroupMembership(conversationId, req.user.id);
    if (!member || member.conversation.type !== "GROUP") return res.status(404).json({ message: "Không tìm thấy nhóm." });
    if (member.role !== "OWNER" && member.role !== "DEPUTY" && !member.canApproveMembers) return res.status(403).json({ message: "Không đủ quyền xem yêu cầu." });
    const requests = await prisma.groupMemberRequest.findMany({
      where: { conversationId, status: "PENDING" }, orderBy: { createdAt: "asc" },
      include: {
        requestedBy: { select: { id: true, username: true, displayName: true } },
        targetUser: { select: { id: true, username: true, displayName: true } }
      }
    });
    return res.json({ requests });
  } catch (error) {
    console.error("listGroupRequests:", error?.code || "internal");
    return res.status(500).json({ message: "Lỗi máy chủ." });
  }
};

const decideGroupRequest = async (req, res) => {
  try {
    const { conversationId, requestId } = req.params;
    if (!["approve", "reject"].includes(req.params.decision)) return res.status(400).json({ message: "Quyết định không hợp lệ." });
    const approve = req.params.decision === "approve";
    const member = await getGroupMembership(conversationId, req.user.id);
    if (!member || member.conversation.type !== "GROUP") return res.status(404).json({ message: "Không tìm thấy nhóm." });
    if (member.role !== "OWNER" && member.role !== "DEPUTY" && !member.canApproveMembers) return res.status(403).json({ message: "Không đủ quyền duyệt yêu cầu." });
    const groupRequest = await prisma.$transaction(async tx => {
      const pending = await tx.groupMemberRequest.findFirst({ where: { id: requestId, conversationId, status: "PENDING" } });
      if (!pending) return null;
      const status = approve ? "APPROVED" : "REJECTED";
      const transitioned = await tx.groupMemberRequest.updateMany({
        where: { id: requestId, conversationId, status: "PENDING" },
        data: { status, approvedById: req.user.id }
      });
      if (!transitioned.count) return null;
      if (approve) await tx.conversationMember.create({ data: { conversationId, userId: pending.targetUserId } });
      return pending;
    });
    if (!groupRequest) return res.status(404).json({ message: "Không tìm thấy yêu cầu đang chờ." });
    if (approve) {
      req.app.get("io")?.in(`user:${groupRequest.targetUserId}`).socketsJoin(`conversation:${conversationId}`);
      emit(req, `conversation:${conversationId}`, "group_member_added", { conversationId, userId: groupRequest.targetUserId, actorId: req.user.id });
      const notification = await createNotification({ recipientId: groupRequest.targetUserId, actorId: req.user.id, conversationId, type: "GROUP_MEMBER_ADDED", title: "Yêu cầu tham gia nhóm được chấp nhận", eventKey: `group-request-approved:${requestId}:${groupRequest.targetUserId}` });
      if (notification) emit(req, `user:${groupRequest.targetUserId}`, "notification_new", notification);
    } else {
      const notification = await createNotification({ recipientId: groupRequest.requestedById, actorId: req.user.id, conversationId, type: "GROUP_JOIN_REQUEST", title: "Yêu cầu thêm thành viên bị từ chối", body: groupRequest.targetUserId, eventKey: `group-request-rejected:${requestId}:${groupRequest.requestedById}` });
      if (notification) emit(req, `user:${groupRequest.requestedById}`, "notification_new", notification);
    }
    emit(req, `conversation:${conversationId}`, "group_request_decided", { conversationId, requestId, decision: approve ? "APPROVED" : "REJECTED" });
    return res.json({ requestId, status: approve ? "APPROVED" : "REJECTED" });
  } catch (error) {
    if (error?.code === "P2002") return res.status(409).json({ message: "Người dùng đã ở trong nhóm." });
    console.error("decideGroupRequest:", error?.code || "internal");
    return res.status(500).json({ message: "Lỗi máy chủ." });
  }
};

const ROLE_WEIGHT = {
  OWNER: 3,
  DEPUTY: 2,
  MEMBER: 1
};

const removeGroupMember = async (req, res) => {
  try {
    const { conversationId, userId } = req.params;
    const actor = await getGroupMembership(conversationId, req.user.id);
    const target = await getGroupMembership(conversationId, userId);
    if (!actor || actor.conversation.type !== "GROUP" || !target) return res.status(404).json({ message: "Không tìm thấy thành viên." });

    const selfLeave = userId === req.user.id;
    const memberCount = typeof prisma.conversationMember.count === "function"
      ? await prisma.conversationMember.count({ where: { conversationId } })
      : 2;

    if (selfLeave) {
      if (target.role === "OWNER") {
        if (memberCount > 1) {
          return res.status(403).json({ message: "Chủ nhóm cần chuyển quyền trước khi rời nhóm." });
        }
        // Chủ nhóm là thành viên duy nhất rời nhóm -> Tự động giải tán nhóm trong transaction
        const [attachments, group] = await Promise.all([
          prisma.message.findMany({ where: { conversationId }, select: { attachmentUrl: true } }),
          prisma.conversation.findUnique({ where: { id: conversationId }, select: { imageUrl: true } })
        ]);
        await prisma.$transaction(async tx => {
          await tx.conversationMember.delete({ where: memberWhere(conversationId, userId) });
          await tx.conversation.delete({ where: { id: conversationId } });
        });
        const io = req.app.get("io");
        io?.in(`user:${userId}`).socketsLeave(`conversation:${conversationId}`);
        emit(req, `conversation:${conversationId}`, "group_dissolved", { conversationId });
        emit(req, `user:${userId}`, "group_left", { conversationId });
        const files = [...attachments.map(item => item.attachmentUrl), group?.imageUrl].filter(name => name && path.basename(name) === name);
        await Promise.allSettled(files.map(name => fs.promises.unlink(path.join(uploadDir, name))));
        return res.json({ message: "Đã rời nhóm và giải tán nhóm do không còn thành viên." });
      }

      // Member / Deputy tự rời:
      if (memberCount <= 1) {
        // Thành viên cuối cùng rời nhóm -> Tự động giải tán nhóm trong transaction
        const [attachments, group] = await Promise.all([
          prisma.message.findMany({ where: { conversationId }, select: { attachmentUrl: true } }),
          prisma.conversation.findUnique({ where: { id: conversationId }, select: { imageUrl: true } })
        ]);
        await prisma.$transaction(async tx => {
          await tx.conversationMember.delete({ where: memberWhere(conversationId, userId) });
          await tx.conversation.delete({ where: { id: conversationId } });
        });
        const io = req.app.get("io");
        io?.in(`user:${userId}`).socketsLeave(`conversation:${conversationId}`);
        emit(req, `conversation:${conversationId}`, "group_dissolved", { conversationId });
        emit(req, `user:${userId}`, "group_left", { conversationId });
        const files = [...attachments.map(item => item.attachmentUrl), group?.imageUrl].filter(name => name && path.basename(name) === name);
        await Promise.allSettled(files.map(name => fs.promises.unlink(path.join(uploadDir, name))));
        return res.json({ message: "Đã rời nhóm và giải tán nhóm do không còn thành viên." });
      }

      await prisma.conversationMember.delete({ where: memberWhere(conversationId, userId) });
      const io = req.app.get("io");
      io?.in(`user:${userId}`).socketsLeave(`conversation:${conversationId}`);
      emit(req, `conversation:${conversationId}`, "group_member_removed", { conversationId, userId, actorId: req.user.id });
      emit(req, `user:${userId}`, "group_left", { conversationId });

      // Báo cho chủ nhóm/phó nhóm biết có thành viên tự rời
      const admins = await prisma.conversationMember.findMany({
        where: { conversationId, role: { in: ["OWNER", "DEPUTY"] } },
        select: { userId: true }
      });
      await Promise.allSettled(admins.map(async admin => {
        const notification = await createNotification({
          recipientId: admin.userId,
          actorId: req.user.id,
          conversationId,
          type: "GROUP_MEMBER_REMOVED",
          title: "Thành viên đã rời nhóm",
          body: `${actor.user?.displayName || actor.user?.username || "Một thành viên"} đã rời nhóm.`,
          eventKey: `group-self-left:${conversationId}:${userId}:${Date.now()}`
        });
        if (notification) emit(req, `user:${admin.userId}`, "notification_new", notification);
      }));

      return res.json({ message: "Đã rời nhóm." });
    }

    // Xóa thành viên khác (Admin kick):
    const canManage = actor.role === "OWNER" || actor.role === "DEPUTY" || actor.canManageMembers || actor.conversation.allowMemberRemove;
    if (!canManage) return res.status(403).json({ message: "Không đủ quyền xóa thành viên." });
    if (target.role === "OWNER") return res.status(403).json({ message: "Không thể xóa chủ nhóm." });

    const actorWeight = ROLE_WEIGHT[actor.role] || 1;
    const targetWeight = ROLE_WEIGHT[target.role] || 1;
    if (actorWeight <= targetWeight) {
      return res.status(403).json({ message: "Không thể xóa thành viên có vai trò cao hơn hoặc bằng bạn." });
    }

    await prisma.conversationMember.delete({ where: memberWhere(conversationId, userId) });
    const io = req.app.get("io");
    io?.in(`user:${userId}`).socketsLeave(`conversation:${conversationId}`);
    emit(req, `user:${userId}`, "group_member_removed", { conversationId, userId, actorId: req.user.id });
    emit(req, `conversation:${conversationId}`, "group_member_removed", { conversationId, userId, actorId: req.user.id });

    const eventKey = `group-removed:${conversationId}:${userId}:${Date.now()}`;
    const notification = await createNotification({
      recipientId: userId,
      actorId: req.user.id,
      conversationId,
      type: "GROUP_MEMBER_REMOVED",
      title: "Bạn đã bị xóa khỏi nhóm",
      body: "Bạn đã bị quản trị viên xóa khỏi nhóm.",
      eventKey
    });
    if (notification) emit(req, `user:${userId}`, "notification_new", notification);

    return res.json({ message: "Đã xóa thành viên." });
  } catch (error) {
    console.error("removeGroupMember:", error?.code || "internal");
    return res.status(500).json({ message: "Lỗi máy chủ." });
  }
};

const changeMemberRole = async (req, res) => {
  try {
    const { conversationId, userId: targetUserId } = req.params;
    const { role } = req.body || {};

    if (!["DEPUTY", "MEMBER"].includes(role)) {
      return res.status(400).json({ message: "Vai trò không hợp lệ. Chỉ chấp nhận DEPUTY hoặc MEMBER." });
    }

    const actor = await getGroupMembership(conversationId, req.user.id);
    const target = await getGroupMembership(conversationId, targetUserId);

    if (!actor || actor.conversation.type !== "GROUP" || !target) {
      return res.status(404).json({ message: "Không tìm thấy thành viên trong nhóm." });
    }

    if (actor.role !== "OWNER") {
      return res.status(403).json({ message: "Chỉ chủ nhóm mới có quyền thay đổi vai trò phó nhóm." });
    }

    if (target.role === "OWNER") {
      return res.status(400).json({ message: "Không thể thay đổi vai trò của chủ nhóm qua API này. Hãy dùng chuyển quyền." });
    }

    const isDeputy = role === "DEPUTY";
    const updated = await prisma.conversationMember.update({
      where: memberWhere(conversationId, targetUserId),
      data: {
        role,
        canManageMembers: isDeputy,
        canApproveMembers: isDeputy
      },
      include: {
        user: { select: { id: true, username: true, displayName: true, avatarUrl: true } }
      }
    });

    const eventKey = `group-role:${conversationId}:${targetUserId}:${role}:${Date.now()}`;
    const title = isDeputy ? "Bạn đã được bổ nhiệm làm Phó nhóm" : "Vai trò của bạn đã đổi thành Thành viên";
    const body = isDeputy ? "Bạn hiện có quyền quản lý thành viên và duyệt yêu cầu vào nhóm." : "Quyền phó nhóm của bạn đã được thu hồi.";

    const notification = await createNotification({
      recipientId: targetUserId,
      actorId: req.user.id,
      conversationId,
      type: "GROUP_ROLE_CHANGED",
      title,
      body,
      eventKey
    });

    if (notification) emit(req, `user:${targetUserId}`, "notification_new", notification);
    emit(req, `conversation:${conversationId}`, "group_role_changed", {
      conversationId,
      userId: targetUserId,
      newRole: role,
      updatedBy: req.user.id
    });

    return res.json({ message: "Đã cập nhật vai trò thành viên.", member: updated });
  } catch (error) {
    console.error("changeMemberRole:", error?.code || "internal");
    return res.status(500).json({ message: "Lỗi máy chủ." });
  }
};

const transferOwnership = async (req, res) => {
  try {
    const { conversationId } = req.params;
    const newOwnerId = (req.body || {}).userId;
    if (typeof newOwnerId !== "string" || newOwnerId === req.user.id) return res.status(400).json({ message: "Thành viên mới không hợp lệ." });
    const current = await getGroupMembership(conversationId, req.user.id);
    const target = await getGroupMembership(conversationId, newOwnerId);
    if (!current || current.role !== "OWNER" || !target) return res.status(403).json({ message: "Chỉ chủ nhóm được chuyển quyền cho thành viên." });
    await prisma.$transaction([
      prisma.conversationMember.update({ where: memberWhere(conversationId, newOwnerId), data: { role: "OWNER", canManageMembers: true, canApproveMembers: true } }),
      prisma.conversationMember.update({ where: memberWhere(conversationId, req.user.id), data: { role: "DEPUTY" } })
    ]);
    const notificationNewOwner = await createNotification({ recipientId: newOwnerId, actorId: req.user.id, conversationId, type: "GROUP_ROLE_CHANGED", title: "Bạn là chủ nhóm mới", body: "Bạn đã được chuyển giao quyền chủ nhóm.", eventKey: `group-owner:${conversationId}:${newOwnerId}:${Date.now()}` });
    const notificationOldOwner = await createNotification({ recipientId: req.user.id, actorId: req.user.id, conversationId, type: "GROUP_ROLE_CHANGED", title: "Bạn đã chuyển quyền chủ nhóm", body: "Bạn hiện là Phó nhóm.", eventKey: `group-deputy:${conversationId}:${req.user.id}:${Date.now()}` });
    if (notificationNewOwner) emit(req, `user:${newOwnerId}`, "notification_new", notificationNewOwner);
    if (notificationOldOwner) emit(req, `user:${req.user.id}`, "notification_new", notificationOldOwner);
    emit(req, `conversation:${conversationId}`, "group_role_changed", { conversationId, ownerId: newOwnerId, previousOwnerId: req.user.id });
    return res.json({ message: "Đã chuyển quyền chủ nhóm." });
  } catch (error) {
    console.error("transferOwnership:", error?.code || "internal");
    return res.status(500).json({ message: "Lỗi máy chủ." });
  }
};

const dissolveGroup = async (req, res) => {
  try {
    const { conversationId } = req.params;
    const actor = await getGroupMembership(conversationId, req.user.id);
    if (!actor || actor.conversation.type !== "GROUP") return res.status(404).json({ message: "Không tìm thấy nhóm." });
    if (actor.role !== "OWNER") return res.status(403).json({ message: "Chỉ chủ nhóm được giải tán nhóm." });

    const [attachments, group] = await Promise.all([
      prisma.message.findMany({ where: { conversationId }, select: { attachmentUrl: true } }),
      prisma.conversation.findUnique({ where: { id: conversationId }, select: { imageUrl: true } })
    ]);

    await prisma.conversation.delete({ where: { id: conversationId } });
    emit(req, `conversation:${conversationId}`, "group_dissolved", { conversationId });

    const files = [...attachments.map(item => item.attachmentUrl), group?.imageUrl].filter(name => name && path.basename(name) === name);
    await Promise.allSettled(files.map(name => fs.promises.unlink(path.join(uploadDir, name))));
    return res.json({ message: "Đã giải tán nhóm." });
  } catch (error) {
    console.error("dissolveGroup:", error?.code || "internal");
    return res.status(500).json({ message: "Lỗi máy chủ." });
  }
};

const downloadGroupImage = async (req, res) => {
  try {
    const filename = req.params.filename;
    if (path.basename(filename) !== filename || !/^[0-9a-f-]{36}\.(jpg|jpeg|png|gif|webp)$/.test(filename)) return res.status(404).json({ message: "Không tìm thấy ảnh." });
    const group = await prisma.conversation.findFirst({ where: { type: "GROUP", imageUrl: filename, members: { some: { userId: req.user.id } } }, select: { id: true } });
    if (!group) return res.status(404).json({ message: "Không tìm thấy ảnh." });
    res.set("X-Content-Type-Options", "nosniff");
    res.set("Content-Disposition", "inline");
    res.set("Cache-Control", "private, no-store");
    return res.sendFile(path.join(uploadDir, filename));
  } catch (error) {
    console.error("downloadGroupImage:", error?.code || "internal");
    return res.status(500).json({ message: "Lỗi máy chủ." });
  }
};

module.exports = { createGroup, updateGroup, addGroupMember, listGroupRequests, decideGroupRequest, removeGroupMember, changeMemberRole, transferOwnership, dissolveGroup, downloadGroupImage };
