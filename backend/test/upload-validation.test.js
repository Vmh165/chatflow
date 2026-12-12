const assert = require("node:assert/strict");
const fs = require("node:fs/promises");
const os = require("node:os");
const path = require("node:path");
const { test } = require("node:test");
const { verifySignature } = require("../src/middleware/upload");

test("upload signature checker accepts declared PNG bytes and rejects mismatches", async () => {
  const dir = await fs.mkdtemp(path.join(os.tmpdir(), "chatflow-upload-test-"));
  try {
    const validPath = path.join(dir, "valid.bin");
    const invalidPath = path.join(dir, "invalid.bin");
    const textPath = path.join(dir, "valid.txt");
    const binaryTextPath = path.join(dir, "binary.txt");
    await fs.writeFile(validPath, Buffer.from([137, 80, 78, 71, 13, 10, 26, 10, 0]));
    await fs.writeFile(invalidPath, Buffer.from("not a png"));
    await fs.writeFile(textPath, "ChatFlow text file\n");
    await fs.writeFile(binaryTextPath, Buffer.concat([Buffer.from("this prefix is long enough"), Buffer.from([0]), Buffer.from("binary") ]));
    assert.equal(await verifySignature({ path: validPath, mimetype: "image/png" }), true);
    assert.equal(await verifySignature({ path: invalidPath, mimetype: "image/png" }), false);
    assert.equal(await verifySignature({ path: textPath, mimetype: "text/plain" }), true);
    assert.equal(await verifySignature({ path: binaryTextPath, mimetype: "text/plain" }), false);
  } finally {
    await fs.rm(dir, { recursive: true, force: true });
  }
});
