-- Add optional profile fields without changing existing user records.
ALTER TABLE "User"
  ADD COLUMN "bio" TEXT,
  ADD COLUMN "phoneNumber" TEXT;
