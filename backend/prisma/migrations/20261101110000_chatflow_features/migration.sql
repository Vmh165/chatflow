-- Safe additive changes for feature support. No existing rows are deleted.
ALTER TYPE "NotificationType" ADD VALUE 'FRIEND_REQUEST_REJECTED' BEFORE 'NEW_MESSAGE';
ALTER TYPE "NotificationType" ADD VALUE 'FRIEND_REQUEST_CANCELLED' BEFORE 'NEW_MESSAGE';
ALTER TABLE "Message" ADD COLUMN "pinnedAt" TIMESTAMP(3);
ALTER TABLE "Message" ADD COLUMN "clientMessageId" TEXT;
CREATE UNIQUE INDEX "Message_senderId_conversationId_clientMessageId_key" ON "Message"("senderId", "conversationId", "clientMessageId");
ALTER TABLE "Notification" ADD COLUMN "eventKey" TEXT;
CREATE UNIQUE INDEX "Notification_eventKey_key" ON "Notification"("eventKey");
