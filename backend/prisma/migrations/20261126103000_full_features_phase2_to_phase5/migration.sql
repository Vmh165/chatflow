-- Phase 2 to Phase 5 Migration: Add MISSED_CALL, Call, Block, and clearedAt
ALTER TYPE "NotificationType" ADD VALUE IF NOT EXISTS 'MISSED_CALL';

DO $$
BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_type WHERE typname = 'CallType') THEN
    CREATE TYPE "CallType" AS ENUM ('AUDIO', 'VIDEO');
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_type WHERE typname = 'CallStatus') THEN
    CREATE TYPE "CallStatus" AS ENUM ('RINGING', 'ACCEPTED', 'REJECTED', 'MISSED', 'ENDED', 'TIMEOUT', 'BUSY', 'FAILED');
  END IF;
END $$;

ALTER TABLE "ConversationMember"
  ADD COLUMN IF NOT EXISTS "clearedAt" TIMESTAMP(3);

CREATE TABLE IF NOT EXISTS "Call" (
  "id" TEXT NOT NULL,
  "callerId" TEXT NOT NULL,
  "calleeId" TEXT NOT NULL,
  "callType" "CallType" NOT NULL DEFAULT 'AUDIO',
  "status" "CallStatus" NOT NULL DEFAULT 'RINGING',
  "startedAt" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  "acceptedAt" TIMESTAMP(3),
  "endedAt" TIMESTAMP(3),
  "duration" INTEGER NOT NULL DEFAULT 0,
  CONSTRAINT "Call_pkey" PRIMARY KEY ("id"),
  CONSTRAINT "Call_callerId_fkey" FOREIGN KEY ("callerId") REFERENCES "User"("id") ON DELETE CASCADE ON UPDATE CASCADE,
  CONSTRAINT "Call_calleeId_fkey" FOREIGN KEY ("calleeId") REFERENCES "User"("id") ON DELETE CASCADE ON UPDATE CASCADE
);

CREATE INDEX IF NOT EXISTS "Call_callerId_startedAt_idx" ON "Call"("callerId", "startedAt");
CREATE INDEX IF NOT EXISTS "Call_calleeId_startedAt_idx" ON "Call"("calleeId", "startedAt");
CREATE INDEX IF NOT EXISTS "Call_status_idx" ON "Call"("status");

CREATE TABLE IF NOT EXISTS "Block" (
  "id" TEXT NOT NULL,
  "blockerId" TEXT NOT NULL,
  "blockedId" TEXT NOT NULL,
  "createdAt" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT "Block_pkey" PRIMARY KEY ("id"),
  CONSTRAINT "Block_blockerId_fkey" FOREIGN KEY ("blockerId") REFERENCES "User"("id") ON DELETE CASCADE ON UPDATE CASCADE,
  CONSTRAINT "Block_blockedId_fkey" FOREIGN KEY ("blockedId") REFERENCES "User"("id") ON DELETE CASCADE ON UPDATE CASCADE
);

CREATE UNIQUE INDEX IF NOT EXISTS "Block_blockerId_blockedId_key" ON "Block"("blockerId", "blockedId");
CREATE INDEX IF NOT EXISTS "Block_blockedId_idx" ON "Block"("blockedId");
