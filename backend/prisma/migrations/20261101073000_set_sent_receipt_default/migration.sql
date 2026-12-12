-- Set this default only after the ReceiptStatus.SENT enum label was committed
-- by the preceding migration.
ALTER TABLE "MessageReceipt" ALTER COLUMN "status" SET DEFAULT 'SENT';
