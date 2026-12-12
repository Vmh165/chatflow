const { io } = require("socket.io-client");
const fs = require("fs");

const token1 = JSON.parse(
  fs.readFileSync("/tmp/chatflow-user1.json", "utf8")
).token;

const token2 = JSON.parse(
  fs.readFileSync("/tmp/chatflow-user2.json", "utf8")
).token;

const conversationId = "4a36cf21-a35c-4b13-9399-60ad5bea06db";

const client1 = io("http://localhost:3000", {
  auth: { token: token1 }
});

const client2 = io("http://localhost:3000", {
  auth: { token: token2 }
});

let connected = 0;
let sent = false;

function checkReady() {
  connected++;

  console.log(`Đã kết nối ${connected}/2 tài khoản`);

  if (connected === 2 && !sent) {
    sent = true;

    client1.emit(
      "join_conversation",
      { conversationId },
      (result) => console.log("User 1 vào phòng:", result)
    );

    client2.emit(
      "join_conversation",
      { conversationId },
      (result) => console.log("User 2 vào phòng:", result)
    );

    setTimeout(() => {
      console.log("User 1 đang gửi tin nhắn qua Socket.IO...");

      client1.emit("send_message", {
        conversationId,
        content: "Tin nhắn thời gian thực từ Socket.IO!"
      }, (result) => {
        console.log("Kết quả gửi:", result);
      });
    }, 500);
  }
}

client1.on("connect", () => {
  console.log("testuser01 đã kết nối:", client1.id);
  checkReady();
});

client2.on("connect", () => {
  console.log("testuser02 đã kết nối:", client2.id);
  checkReady();
});

client2.on("new_message", (message) => {
  console.log("\nĐÃ NHẬN TIN NHẮN THỜI GIAN THỰC!");
  console.log("Người gửi:", message.sender.username);
  console.log("Nội dung:", message.content);

  client1.disconnect();
  client2.disconnect();
  process.exit(0);
});

client1.on("connect_error", (error) => {
  console.error("Lỗi kết nối user 1:", error.message);
});

client2.on("connect_error", (error) => {
  console.error("Lỗi kết nối user 2:", error.message);
});

setTimeout(() => {
  console.error("Hết thời gian chờ kiểm thử Socket.IO.");
  client1.disconnect();
  client2.disconnect();
  process.exit(1);
}, 10000);
