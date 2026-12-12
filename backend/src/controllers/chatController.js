const prisma = require("../config/prisma");
const fs = require("node:fs");
const path = require("node:path");
const { uploadDir, verifySignature } = require("../middleware/upload");
const { createNotification } = require("../services/notifications");

async function createNewMessageNotification({ io, recipientId, actorId, conversationId, messageId }) {
  const notification = await createNotification({
    recipientId, actorId, conversationId, eventKey: `message:${messageId}:${recipientId}`,
    type: "NEW_MESSAGE", title: "Tin nhắn mới", body: "Bạn nhận được tin nhắn mới."
  });
  if (notification) io?.to(`user:${recipientId}`).emit("notification_new", notification);
}

// Tạo hoặc lấy cuộc trò chuyện cá nhân đã tồn tại
const getOrCreateDirectConversation = async (req, res) => {
  try {
    const userId = req.user.id;
    const { friendId } = req.body || {};

    if (typeof friendId !== "string" || !friendId || friendId === userId) {
      return res.status(400).json({ message: "Người nhận không hợp lệ." });
    }

    const userAId = [userId, friendId].sort()[0];
    const userBId = [userId, friendId].sort()[1];
    const pairKey = JSON.stringify([userAId, userBId]);
    const result = await prisma.$transaction(async tx => {
      // Serialize get-or-create for this pair; no direct-pair unique constraint exists in the schema.
      await tx.$queryRaw`SELECT 1 AS lock_acquired FROM (SELECT pg_advisory_xact_lock(hashtextextended(${pairKey}, 0))) AS pair_lock`;

      const friend = await tx.user.findUnique({ where: { id: friendId }, select: { id: true } });
      if (!friend) return { status: 404, message: "Không tìm thấy người dùng." };

      const friendship = await tx.friendship.findFirst({ where: { userAId, userBId } });
      if (!friendship) return { status: 403, message: "Chỉ có thể trò chuyện với bạn bè." };

      const include = {
        members: {
          include: {
            user: {
              select: { id: true, username: true, displayName: true, avatarUrl: true, status: true }
            }
          }
        }
      };
      const existing = await tx.conversation.findFirst({
        where: {
          type: "DIRECT",
          AND: [
            { members: { some: { userId } } },
            { members: { some: { userId: friendId } } }
          ]
        },
        include
      });

      if (existing) return { status: 200, message: "Cuộc trò chuyện đã tồn tại.", conversation: existing };

      const conversation = await tx.conversation.create({
        data: {
          type: "DIRECT",
          createdById: userId,
          members: {
            create: [
              { userId, role: "MEMBER" },
              { userId: friendId, role: "MEMBER" }
            ]
          }
        },
        include
      });
      return { status: 201, message: "Đã tạo cuộc trò chuyện.", conversation };
    });

    if (!result.conversation) return res.status(result.status).json({ message: result.message });
    return res.status(result.status).json({ message: result.message, conversation: result.conversation });
  } catch (error) {
    console.error("getOrCreateDirectConversation:", error?.code || "internal");
    return res.status(500).json({ message: "Lỗi máy chủ." });
  }
};

// Danh sách cuộc trò chuyện của người dùng
const getConversations = async (req, res) => {
  try {
    const limit = req.query.limit === undefined ? 30 : Number(req.query.limit);
    if (!Number.isInteger(limit) || limit < 1 || limit > 100) return res.status(400).json({ message: "limit phải từ 1 đến 100." });
    if (req.query.before) {
      const cursor = await prisma.conversation.findFirst({ where: { id: req.query.before, members: { some: { userId: req.user.id } } }, select: { id: true } });
      if (!cursor) return res.status(400).json({ message: "Cursor không hợp lệ." });
    }
    const conversations = await prisma.conversation.findMany({
      where: {
        members: { some: { userId: req.user.id } }
      },
      include: {
        members: {
          include: {
            user: {
              select: {
                id: true,
                username: true,
                displayName: true,
                avatarUrl: true,
                status: true,
                lastSeenAt: true
              }
            }
          }
        },
        messages: {
          orderBy: { createdAt: "desc" },
          take: 1,
          include: {
            sender: {
              select: {
                id: true,
                username: true,
                displayName: true
              }
            }
          }
        }
      },
      take: limit + 1,
      ...(req.query.before ? { cursor: { id: req.query.before }, skip: 1 } : {}),
      orderBy: [{ updatedAt: "desc" }, { id: "desc" }]
    });
    const hasMore = conversations.length > limit;
    if (hasMore) conversations.pop();
    return res.json({ conversations, nextCursor: hasMore ? conversations.at(-1).id : null });
  } catch (error) {
    console.error("getConversations:", error?.code || "internal");
    return res.status(500).json({ message: "Lỗi máy chủ." });
  }
};

// Lịch sử tin nhắn
const getMessages = async (req, res) => {
  try {
    const { conversationId } = req.params;
    const parsedLimit = req.query.limit === undefined ? 30 : Number(req.query.limit);
    if (!Number.isInteger(parsedLimit) || parsedLimit < 1 || parsedLimit > 100) {
      return res.status(400).json({ message: "limit phải là số nguyên từ 1 đến 100." });
    }
    const limit = parsedLimit;

    const membership = await prisma.conversationMember.findUnique({
      where: {
        conversationId_userId: {
          conversationId,
          userId: req.user.id
        }
      }
    });

    if (!membership) {
      return res.status(403).json({
        message: "Bạn không thuộc cuộc trò chuyện này."
      });
    }

    const where = {
      conversationId,
      ...(membership.clearedAt ? { createdAt: { gt: membership.clearedAt } } : {})
    };

    if (req.query.before) {
      const cursor = await prisma.message.findFirst({
        where: { id: req.query.before, ...where },
        select: { id: true }
      });
      if (!cursor) {
        return res.status(400).json({ message: "Cursor không hợp lệ." });
      }
    }

    const messages = await prisma.message.findMany({
      where,
      take: limit + 1,
      ...(req.query.before
        ? { cursor: { id: req.query.before }, skip: 1 }
        : {}),
      orderBy: [{ createdAt: "desc" }, { id: "desc" }],
      include: {
        sender: {
          select: {
            id: true,
            username: true,
            displayName: true,
            avatarUrl: true
          }
        },
        receipts: true,
        replyTo: {
          select: {
            id: true,
            content: true,
            senderId: true,
            status: true,
            deletedAt: true
          }
        }
      }
    });

    const hasMore = messages.length > limit;
    if (hasMore) messages.pop();
    const page = messages.reverse();
    return res.json({ messages: page, nextCursor: hasMore ? page[0].id : null });
  } catch (error) {
    console.error("getMessages:", error?.code || "internal");
    return res.status(500).json({ message: "Lỗi máy chủ." });
  }
};

// Gửi tin nhắn qua REST API
const sendMessage = async (req, res) => {
  try {
    const { conversationId } = req.params;
    const {
      content,
      attachmentUrl,
      attachmentType,
      replyToId,
      clientMessageId
    } = req.body || {};

    const cleanContent = typeof content === "string" ? content.trim() : "";

    if (attachmentUrl || attachmentType) {
      if (req.file) await fs.promises.unlink(req.file.path).catch(() => {});
      return res.status(400).json({ message: "Tệp phải được gửi trong trường multipart 'file'." });
    }
    if (clientMessageId !== undefined && (typeof clientMessageId !== "string" || !clientMessageId.trim() || clientMessageId.length > 128)) {
      if (req.file) await fs.promises.unlink(req.file.path).catch(() => {});
      return res.status(400).json({ message: "clientMessageId không hợp lệ." });
    }

    if (cleanContent.length > 10_000 || (replyToId !== undefined && typeof replyToId !== "string")) {
      if (req.file) await fs.promises.unlink(req.file.path).catch(() => {});
      return res.status(400).json({ message: "Nội dung hoặc replyToId không hợp lệ." });
    }

    if (!cleanContent && !req.file) {
      return res.status(400).json({
        message: "Tin nhắn không được để trống."
      });
    }

    if (req.file && !(await verifySignature(req.file))) {
      await fs.promises.unlink(req.file.path).catch(() => {});
      return res.status(400).json({
        message: "Nội dung tệp không khớp với định dạng khai báo."
      });
    }

    const membership = await prisma.conversationMember.findUnique({
      where: {
        conversationId_userId: {
          conversationId,
          userId: req.user.id
        }
      }
    });

    if (!membership) {
      if (req.file) await fs.promises.unlink(req.file.path).catch(() => {});
      return res.status(403).json({
        message: "Bạn không thuộc cuộc trò chuyện này."
      });
    }

    const convInfo = typeof prisma.conversation?.findUnique === "function"
      ? await prisma.conversation.findUnique({
          where: { id: conversationId },
          select: { type: true, members: { select: { userId: true } } }
        })
      : null;

    if (convInfo?.type === "DIRECT") {
      const other = convInfo.members?.find(m => m.userId !== req.user.id);
      if (other && typeof prisma.block?.findFirst === "function") {
        const isBlocked = await prisma.block.findFirst({
          where: {
            OR: [
              { blockerId: req.user.id, blockedId: other.userId },
              { blockerId: other.userId, blockedId: req.user.id }
            ]
          }
        });
        if (isBlocked) {
          if (req.file) await fs.promises.unlink(req.file.path).catch(() => {});
          return res.status(403).json({ message: "Không thể gửi tin nhắn do người dùng đã bị chặn.", code: "USER_BLOCKED" });
        }
      }
    }

    if (replyToId) {
      const parent = await prisma.message.findFirst({
        where: {
          id: replyToId,
          conversationId,
        }
      });

      if (!parent) {
        if (req.file) await fs.promises.unlink(req.file.path).catch(() => {});
        return res.status(400).json({
          message: "Tin nhắn trả lời không hợp lệ."
        });
      }
    }

    if (clientMessageId) {
      const previous = await prisma.message.findFirst({
        where: { senderId: req.user.id, conversationId, clientMessageId: clientMessageId.trim() },
        include: {
          sender: { select: { id: true, username: true, displayName: true, avatarUrl: true } },
          receipts: true,
          replyTo: { select: { id: true, content: true, senderId: true, status: true, deletedAt: true } }
        }
      });
      if (previous) {
        if (req.file) await fs.promises.unlink(req.file.path).catch(() => {});
        return res.status(200).json({ message: "Tin nhắn đã được xử lý trước đó.", data: previous, duplicate: true });
      }
    }

    const message = await prisma.$transaction(async tx => {
      const created = await tx.message.create({
        data: {
          conversationId,
          senderId: req.user.id,
          content: cleanContent,
          attachmentUrl: req.file ? req.file.filename : null,
          attachmentType: req.file ? req.file.mimetype : null,
          replyToId: replyToId || null,
          ...(clientMessageId ? { clientMessageId: clientMessageId.trim() } : {}),
          receipts: {
            create: await tx.conversationMember.findMany({
              where: {
                conversationId,
                userId: { not: req.user.id }
              },
              select: { userId: true }
            }).then(members =>
              members.map(member => ({
                userId: member.userId,
                status: "SENT",
                deliveredAt: null
              }))
            )
          }
        },
        include: {
          sender: {
            select: {
              id: true,
              username: true,
              displayName: true,
              avatarUrl: true
            }
          },
          receipts: true,
          replyTo: {
            select: {
              id: true,
              content: true,
              senderId: true,
              status: true,
              deletedAt: true
            }
          }
        }
      });
      await tx.conversation.update({
        where: { id: conversationId },
        data: { updatedAt: new Date() }
      });
      return created;
    });

    const io = req.app.get("io");
    if (io) {
      for (const receipt of message.receipts) io.in(`user:${receipt.userId}`).socketsJoin(`conversation:${conversationId}`);
      io.to(`conversation:${conversationId}`).emit("new_message", message);
    }
    const recipients = message.receipts.map(receipt => receipt.userId);
    await Promise.allSettled(recipients.map(recipientId => createNewMessageNotification({ io, recipientId, actorId: req.user.id, conversationId, messageId: message.id })));

    return res.status(201).json({
      message: "Đã gửi tin nhắn.",
      data: message
    });
  } catch (error) {
    if (req.file) await fs.promises.unlink(req.file.path).catch(() => {});
    if (error?.code === "P2002" && typeof req.body?.clientMessageId === "string") {
      const previous = await prisma.message.findFirst({
        where: { senderId: req.user.id, conversationId: req.params.conversationId, clientMessageId: req.body.clientMessageId.trim() },
        include: {
          sender: { select: { id: true, username: true, displayName: true, avatarUrl: true } },
          receipts: true,
          replyTo: { select: { id: true, content: true, senderId: true, status: true, deletedAt: true } }
        }
      }).catch(() => null);
      if (previous) return res.status(200).json({ message: "Tin nhắn đã được xử lý trước đó.", data: previous, duplicate: true });
    }
    console.error("sendMessage:", {
  name: error?.name,
  code: error?.code,
  message: error?.message,
  meta: error?.meta,
  stack: error?.stack
});console.error("sendMessage:", error?.code || "internal");
    return res.status(500).json({ message: "Lỗi máy chủ." });
  }
};


const extMimeMap = {
  ".jpg": "image/jpeg",
  ".jpeg": "image/jpeg",
  ".png": "image/png",
  ".gif": "image/gif",
  ".webp": "image/webp",
  ".pdf": "application/pdf",
  ".txt": "text/plain; charset=utf-8"
};

const downloadAttachment = async (req, res) => {
  try {
    const { filename } = req.params;
    if (
      typeof filename !== "string" ||
      path.basename(filename) !== filename ||
      filename.includes("..") ||
      filename.includes("/") ||
      filename.includes("\\") ||
      !/^[0-9a-f-]{36}\.(jpg|jpeg|png|gif|webp|pdf|txt)$/i.test(filename)
    ) {
      return res.status(404).json({ message: "Không tìm thấy tệp." });
    }
    const message = await prisma.message.findFirst({
      where: { attachmentUrl: filename, deletedAt: null },
      select: { id: true, conversationId: true, attachmentType: true }
    });
    if (!message) return res.status(404).json({ message: "Không tìm thấy tệp." });
    const member = await prisma.conversationMember.findUnique({
      where: { conversationId_userId: { conversationId: message.conversationId, userId: req.user.id } },
      select: { id: true }
    });
    if (!member) return res.status(403).json({ message: "Bạn không có quyền tải tệp này." });
    const filePath = path.join(uploadDir, filename);
    if (!fs.existsSync(filePath)) {
      return res.status(404).json({ message: "Không tìm thấy tệp trên máy chủ." });
    }
    const ext = path.extname(filename).toLowerCase();
    const mimeType = message.attachmentType || extMimeMap[ext] || "application/octet-stream";
    const dispositionType = req.query?.download === "true" || req.query?.download === "1" ? "attachment" : "inline";
    res.set("X-Content-Type-Options", "nosniff");
    res.set("Content-Disposition", `${dispositionType}; filename="${filename}"`);
    res.set("Cache-Control", "private, no-store");
    return res.type(mimeType).sendFile(filePath);
  } catch (error) {
    console.error("downloadAttachment:", error?.code || "internal");
    return res.status(500).json({ message: "Lỗi máy chủ." });
  }
};

const downloadMessageAttachment = async (req, res) => {
  try {
    const { messageId } = req.params;
    if (!messageId || typeof messageId !== "string") {
      return res.status(404).json({ message: "Không tìm thấy tệp." });
    }
    const message = await prisma.message.findFirst({
      where: { id: messageId, deletedAt: null },
      select: { id: true, conversationId: true, attachmentUrl: true, attachmentType: true }
    });
    if (!message || !message.attachmentUrl) {
      return res.status(404).json({ message: "Tin nhắn không có tệp đính kèm." });
    }
    req.params.filename = message.attachmentUrl;
    return downloadAttachment(req, res);
  } catch (error) {
    console.error("downloadMessageAttachment:", error?.code || "internal");
    return res.status(500).json({ message: "Lỗi máy chủ." });
  }
};


// Xác nhận các tin nhắn đã được thiết bị người nhận nhận
const markMessagesDelivered = async (req, res) => {
  try {
    const { conversationId } = req.params;
    const { messageIds } = req.body || {};
    const userId = req.user.id;

    if (!Array.isArray(messageIds) || messageIds.length === 0 ||
        messageIds.length > 100 || messageIds.some(id => typeof id !== "string" || !id)) {
      return res.status(400).json({ message: "Danh sách tin nhắn không hợp lệ." });
    }

    const membership = await prisma.conversationMember.findUnique({
      where: {
        conversationId_userId: { conversationId, userId }
      }
    });

    if (!membership) {
      return res.status(403).json({ message: "Bạn không thuộc cuộc trò chuyện này." });
    }

    const now = new Date();

    const result = await prisma.messageReceipt.updateMany({
      where: {
        userId,
        status: "SENT",
        messageId: { in: messageIds },
        message: {
          conversationId,
          senderId: { not: userId }
        }
      },
      data: {
        status: "DELIVERED",
        deliveredAt: now
      }
    });

    const receipts = await prisma.messageReceipt.findMany({
      where: {
        userId,
        messageId: { in: messageIds },
        message: { conversationId }
      }
    });

    const io = req.app.get("io");
    if (io) {
      io.to(`user:${userId}`).emit("message_delivery_updated", {
        conversationId,
        userId,
        receipts
      });

      const senderIds = await prisma.message.findMany({
        where: { id: { in: messageIds }, conversationId },
        select: { senderId: true },
        distinct: ["senderId"]
      });

      for (const sender of senderIds) {
        io.to(`user:${sender.senderId}`).emit("message_delivery_updated", {
          conversationId,
          userId,
          receipts
        });
      }
    }

    return res.json({
      message: "Đã cập nhật trạng thái nhận tin.",
      updatedCount: result.count,
      receipts
    });
  } catch (error) {
    console.error("markMessagesDelivered:", error?.code || "internal");
    return res.status(500).json({ message: "Lỗi máy chủ." });
  }
};

// Đánh dấu tin nhắn trong cuộc trò chuyện đã đọc
const markMessagesRead = async (req, res) => {
  try {
    const { conversationId } = req.params;
    const userId = req.user.id;
    const { messageIds } = req.body || {};
    const now = new Date();

    const membership = await prisma.conversationMember.findUnique({
      where: {
        conversationId_userId: { conversationId, userId }
      }
    });

    if (!membership) {
      return res.status(403).json({ message: "Bạn không thuộc cuộc trò chuyện này." });
    }

    if (messageIds !== undefined && (!Array.isArray(messageIds) ||
        messageIds.length > 100 || messageIds.some(id => typeof id !== "string" || !id))) {
      return res.status(400).json({ message: "Danh sách tin nhắn không hợp lệ." });
    }

    const where = {
      userId,
      status: { in: ["SENT", "DELIVERED"] },
      message: {
        conversationId,
        senderId: { not: userId },
        deletedAt: null
      }
    };

    if (Array.isArray(messageIds) && messageIds.length > 0) {
      where.messageId = { in: messageIds };
    }

    const result = await prisma.messageReceipt.updateMany({
      where,
      data: {
        status: "READ",
        readAt: now,
        deliveredAt: now
      }
    });

    await prisma.conversationMember.update({
      where: {
        conversationId_userId: { conversationId, userId }
      },
      data: { lastReadAt: now }
    });

    const receipts = await prisma.messageReceipt.findMany({
      where: { userId, status: "READ", readAt: now, message: { conversationId } },
      select: { messageId: true }
    });

    const io = req.app.get("io");
    if (io) {
      io.to(`conversation:${conversationId}`).emit("message_read", {
        conversationId,
        userId,
        messageIds: receipts.map(receipt => receipt.messageId),
        readAt: now
      });
    }

    return res.json({
      message: "Đã đánh dấu tin nhắn đã đọc.",
      updatedCount: result.count,
      lastReadAt: now
    });
  } catch (error) {
    console.error("markMessagesRead:", error?.code || "internal");
    return res.status(500).json({ message: "Lỗi máy chủ." });
  }
};


const editMessage = async (req, res) => {
  try {
    const { conversationId, messageId } = req.params;
    const { content } = req.body || {};
    const userId = req.user.id;

    if (typeof content !== "string" || !content.trim() || content.trim().length > 10_000) {
      return res.status(400).json({ message: "Nội dung không hợp lệ." });
    }

    const membership = await prisma.conversationMember.findUnique({
      where: {
        conversationId_userId: { conversationId, userId }
      }
    });

    if (!membership) {
      return res.status(403).json({ message: "Bạn không thuộc cuộc trò chuyện này." });
    }

    const message = await prisma.message.findFirst({
      where: {
        id: messageId,
        conversationId,
        senderId: userId,
        deletedAt: null
      }
    });

    if (!message) {
      return res.status(404).json({ message: "Không tìm thấy tin nhắn hoặc bạn không có quyền sửa." });
    }

    const updated = await prisma.message.update({
      where: { id: messageId },
      data: { content: content.trim() },
      include: {
        sender: {
          select: { id: true, username: true, displayName: true, avatarUrl: true }
        },
        receipts: true
      }
    });

    const io = req.app.get("io");
    io?.to(`conversation:${conversationId}`).emit("message_edited", {
      conversationId,
      message: updated
    });

    return res.json({ message: "Đã sửa tin nhắn.", data: updated });
  } catch (error) {
    console.error("editMessage:", error?.code || "internal");
    return res.status(500).json({ message: "Lỗi máy chủ." });
  }
};

const recallMessage = async (req, res) => {
  try {
    const { conversationId, messageId } = req.params;
    const userId = req.user.id;

    const membership = await prisma.conversationMember.findUnique({
      where: {
        conversationId_userId: { conversationId, userId }
      }
    });

    if (!membership) {
      return res.status(403).json({ message: "Bạn không thuộc cuộc trò chuyện này." });
    }

    const message = await prisma.message.findFirst({
      where: {
        id: messageId,
        conversationId,
        senderId: userId,
        deletedAt: null
      }
    });

    if (!message) {
      return res.status(404).json({ message: "Không tìm thấy tin nhắn hoặc bạn không có quyền thu hồi." });
    }

    const now = new Date();
    const updated = await prisma.message.update({
      where: { id: messageId },
      data: {
        content: "",
        attachmentUrl: null,
        attachmentType: null,
        status: "DELETED",
        deletedAt: now,
        pinnedAt: null,
      }
    });

    if (message.attachmentUrl && path.basename(message.attachmentUrl) === message.attachmentUrl) {
      await fs.promises.unlink(path.join(uploadDir, message.attachmentUrl)).catch(() => {});
    }

    const io = req.app.get("io");
    io?.to(`conversation:${conversationId}`).emit("message_recalled", {
      conversationId,
      messageId,
      senderId: userId,
      status: "DELETED",
      deletedAt: now
    });

    return res.json({ message: "Đã thu hồi tin nhắn.", data: updated });
  } catch (error) {
    console.error("recallMessage:", error?.code || "internal");
    return res.status(500).json({ message: "Lỗi máy chủ." });
  }
};

const getConversationDetail = async (req, res) => {
  try {
    const { conversationId } = req.params;
    const membership = await prisma.conversationMember.findUnique({
      where: {
        conversationId_userId: { conversationId, userId: req.user.id }
      }
    });

    if (!membership) {
      return res.status(403).json({ message: "Bạn không thuộc cuộc trò chuyện này." });
    }

    const conversation = await prisma.conversation.findUnique({
      where: { id: conversationId },
      include: {
        createdBy: {
          select: { id: true, username: true, displayName: true, avatarUrl: true }
        },
        members: {
          include: {
            user: {
              select: {
                id: true,
                username: true,
                displayName: true,
                avatarUrl: true,
                status: true,
                lastSeenAt: true
              }
            }
          },
          orderBy: [{ role: "asc" }, { joinedAt: "asc" }]
        }
      }
    });

    if (!conversation) {
      return res.status(404).json({ message: "Không tìm thấy cuộc trò chuyện." });
    }

    return res.json({ conversation, myMembership: membership });
  } catch (error) {
    console.error("getConversationDetail:", error?.code || "internal");
    return res.status(500).json({ message: "Lỗi máy chủ." });
  }
};

const getConversationMedia = async (req, res) => {
  try {
    const { conversationId } = req.params;
    const parsedLimit = req.query.limit === undefined ? 30 : Number(req.query.limit);
    if (!Number.isInteger(parsedLimit) || parsedLimit < 1 || parsedLimit > 100) {
      return res.status(400).json({ message: "limit phải từ 1 đến 100." });
    }
    const limit = parsedLimit;

    const membership = await prisma.conversationMember.findUnique({
      where: { conversationId_userId: { conversationId, userId: req.user.id } }
    });
    if (!membership) return res.status(403).json({ message: "Bạn không thuộc cuộc trò chuyện này." });

    const where = {
      conversationId,
      deletedAt: null,
      attachmentUrl: { not: null },
      OR: [
        { attachmentType: { startsWith: "image/" } },
        { attachmentType: { startsWith: "video/" } }
      ],
      ...(membership.clearedAt ? { createdAt: { gt: membership.clearedAt } } : {})
    };

    if (req.query.before) {
      const cursor = await prisma.message.findFirst({
        where: { id: req.query.before, ...where },
        select: { id: true }
      });
      if (!cursor) return res.status(400).json({ message: "Cursor không hợp lệ." });
    }

    const messages = await prisma.message.findMany({
      where,
      take: limit + 1,
      ...(req.query.before ? { cursor: { id: req.query.before }, skip: 1 } : {}),
      orderBy: [{ createdAt: "desc" }, { id: "desc" }],
      select: {
        id: true,
        conversationId: true,
        senderId: true,
        content: true,
        attachmentUrl: true,
        attachmentType: true,
        createdAt: true,
        sender: { select: { id: true, username: true, displayName: true, avatarUrl: true } }
      }
    });

    const hasMore = messages.length > limit;
    if (hasMore) messages.pop();

    return res.json({ media: messages, nextCursor: hasMore ? messages.at(-1).id : null });
  } catch (error) {
    console.error("getConversationMedia:", error?.code || "internal");
    return res.status(500).json({ message: "Lỗi máy chủ." });
  }
};

const getConversationFiles = async (req, res) => {
  try {
    const { conversationId } = req.params;
    const parsedLimit = req.query.limit === undefined ? 30 : Number(req.query.limit);
    if (!Number.isInteger(parsedLimit) || parsedLimit < 1 || parsedLimit > 100) {
      return res.status(400).json({ message: "limit phải từ 1 đến 100." });
    }
    const limit = parsedLimit;

    const membership = await prisma.conversationMember.findUnique({
      where: { conversationId_userId: { conversationId, userId: req.user.id } }
    });
    if (!membership) return res.status(403).json({ message: "Bạn không thuộc cuộc trò chuyện này." });

    const where = {
      conversationId,
      deletedAt: null,
      attachmentUrl: { not: null },
      NOT: [
        { attachmentType: { startsWith: "image/" } },
        { attachmentType: { startsWith: "video/" } }
      ],
      ...(membership.clearedAt ? { createdAt: { gt: membership.clearedAt } } : {})
    };

    if (req.query.before) {
      const cursor = await prisma.message.findFirst({
        where: { id: req.query.before, ...where },
        select: { id: true }
      });
      if (!cursor) return res.status(400).json({ message: "Cursor không hợp lệ." });
    }

    const messages = await prisma.message.findMany({
      where,
      take: limit + 1,
      ...(req.query.before ? { cursor: { id: req.query.before }, skip: 1 } : {}),
      orderBy: [{ createdAt: "desc" }, { id: "desc" }],
      select: {
        id: true,
        conversationId: true,
        senderId: true,
        content: true,
        attachmentUrl: true,
        attachmentType: true,
        createdAt: true,
        sender: { select: { id: true, username: true, displayName: true, avatarUrl: true } }
      }
    });

    const hasMore = messages.length > limit;
    if (hasMore) messages.pop();

    return res.json({ files: messages, nextCursor: hasMore ? messages.at(-1).id : null });
  } catch (error) {
    console.error("getConversationFiles:", error?.code || "internal");
    return res.status(500).json({ message: "Lỗi máy chủ." });
  }
};

const clearConversationHistory = async (req, res) => {
  try {
    const { conversationId } = req.params;
    const userId = req.user.id;

    const membership = await prisma.conversationMember.findUnique({
      where: { conversationId_userId: { conversationId, userId } }
    });
    if (!membership) return res.status(403).json({ message: "Bạn không thuộc cuộc trò chuyện này." });

    const now = new Date();
    await prisma.conversationMember.update({
      where: { conversationId_userId: { conversationId, userId } },
      data: { clearedAt: now }
    });

    req.app.get("io")?.to(`user:${userId}`).emit("conversation_history_cleared", {
      conversationId,
      clearedAt: now
    });

    return res.json({
      message: "Đã xóa lịch sử trò chuyện phía bạn.",
      clearedAt: now
    });
  } catch (error) {
    console.error("clearConversationHistory:", error?.code || "internal");
    return res.status(500).json({ message: "Lỗi máy chủ." });
  }
};

module.exports = {
  getOrCreateDirectConversation,
  getConversations,
  getConversationDetail,
  getConversationMedia,
  getConversationFiles,
  clearConversationHistory,
  getMessages,
  sendMessage,
  markMessagesDelivered,
  markMessagesRead,
  editMessage,
  recallMessage,
  downloadAttachment,
  downloadMessageAttachment
};
