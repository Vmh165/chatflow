# Tráº¡ng thÃ¡i dá»± Ã¡n ChatFlow

Cáº­p nháº­t: 2026-10-30

## Tiáº¿p quáº£n gáº§n nháº¥t â€“ 2026-10-30

- Auth Emulator `demo-chatflow` Ä‘Æ°á»£c kiá»ƒm tra báº±ng endpoint local chá»‰ Ä‘á»c: 0 tÃ i khoáº£n, A/B khÃ´ng tá»“n táº¡i. KhÃ´ng tÃ¬m tháº¥y export trong `%LOCALAPPDATA%\ChatFlow\firebase-e2e-data`, dá»± Ã¡n, `.tmp`, logs/reports hoáº·c cÃ¡c backup/temp liÃªn quan Ä‘Ã£ kiá»ƒm tra. KhÃ´ng táº¡o tÃ i khoáº£n, import hay thá»­ login láº¡i.
- Giai Ä‘oáº¡n 1 account-switch E2E bá»‹ cháº·n bá»Ÿi thiáº¿u fixture Auth; full social/chat E2E chÆ°a cháº¡y trong lÆ°á»£t nÃ y.
- ÄÃ£ sá»­a account-scoped profile state vÃ  cancellation cho Auth/Social/Chat. `testDebugUnitTest`: 7/7 PASS.
- Firestore Rules Emulator: 26/26 PASS trÃªn instance riÃªng cá»•ng 8081; khÃ´ng dÃ¹ng database E2E cá»•ng 8080.
- `assembleRelease`: BUILD SUCCESSFUL. APK Release unsigned, project `chat-flow-443a3`, `FIREBASE_EMULATORS=false`; chÆ°a sáºµn sÃ ng phÃ¢n phá»‘i.

## ÄÃ£ triá»ƒn khai

- Android Native Kotlin/Jetpack Compose; `applicationId`/namespace `com.chatflow.android`.
- Firebase Authentication email/password: Ä‘Äƒng kÃ½, Ä‘Äƒng nháº­p, khÃ´i phá»¥c máº­t kháº©u, duy trÃ¬ phiÃªn vÃ  Ä‘Äƒng xuáº¥t.
- Há»“ sÆ¡ riÃªng `users/{uid}`; táº¡o/Ä‘á»c/cáº­p nháº­t tÃªn vÃ  bio vá»›i UID Auth, server timestamps vÃ  kiá»ƒm tra schema.
- Username duy nháº¥t qua `usernames/{username}` vÃ  profile tra cá»©u `publicProfiles/{uid}` chá»‰ chá»©a UID, username, displayName. TÃ¬m kiáº¿m lÃ  document lookup chÃ­nh xÃ¡c, khÃ´ng query toÃ n bá»™ collection.
- Friend requests cÃ³ ID xÃ¡c Ä‘á»‹nh cho cáº·p UID; ngÆ°á»i nháº­n má»›i cÃ³ thá»ƒ cháº¥p nháº­n/tá»« chá»‘i. Cháº¥p nháº­n lá»i má»i vÃ  ghi hai friendship edges thá»±c hiá»‡n trong má»™t batch.
- DM cÃ³ ID canonical theo cáº·p UID. Rules chá»‰ cho táº¡o khi friendship tá»“n táº¡i hai chiá»u; memberIds khÃ´ng thá»ƒ tá»± thÃªm ngÆ°á»i ngoÃ i. Má»™t cáº·p chá»‰ cÃ³ má»™t Ä‘Æ°á»ng dáº«n conversation há»£p lá»‡.
- UI Compose tiáº¿ng Viá»‡t: tab Chats, TÃ¬m báº¡n, Báº¡n bÃ¨ vÃ  Há»“ sÆ¡; loading, empty/error, retry listener; giao diá»‡n chat realtime vÃ  gá»­i text cÃ³ giá»›i háº¡n 5.000 kÃ½ tá»±. Gá»­i thÃ nh cÃ´ng chá»‰ Ä‘Æ°á»£c bÃ¡o sau khi batch Firestore Ä‘Æ°á»£c commit.
- `firestore.rules`, `firestore.indexes.json` vÃ  bá»™ kiá»ƒm thá»­ Emulator Ä‘Æ°á»£c cáº­p nháº­t. Láº§n kiá»ƒm tra má»›i nháº¥t Ä‘áº¡t 26/26 trÃªn project giáº£ láº­p `demo-chatflow` (cá»•ng riÃªng 8081).

## Kiá»ƒm tra gáº§n nháº¥t

- Láº§n Rules test ghi trong tÃ i liá»‡u lá»‹ch sá»­ trÆ°á»›c Ä‘Ã³ Ä‘áº¡t 18/18; káº¿t quáº£ hiá»‡n táº¡i ngÃ y 2026-10-30 lÃ  26/26 trÃªn instance riÃªng cá»•ng 8081.
- `.\gradlew.bat testDebugUnitTest assembleDebug`: `BUILD SUCCESSFUL`, unit test Android vÃ  APK debug thÃ nh cÃ´ng (45 tasks; 7 executed, 38 up-to-date trong lÆ°á»£t cuá»‘i).
- APK: `app/build/outputs/apk/debug/app-debug.apk`.
- ChÆ°a xÃ¡c nháº­n thao tÃ¡c social/chat end-to-end vá»›i Firebase tháº­t. Láº§n kiá»ƒm tra ngÃ y 2026-10-30 khÃ´ng cháº¡y trÃªn production.

## Cáº¥u trÃºc dá»¯ liá»‡u vÃ  Rules

- `users/{uid}`: há»“ sÆ¡ riÃªng; chá»§ UID duy nháº¥t Ä‘á»c/sá»­a, khÃ´ng list/delete; email vÃ  bio khÃ´ng public.
- `publicProfiles/{uid}`: UID, username, displayName; signed-in get, khÃ´ng list.
- `usernames/{username}`: UID sá»Ÿ há»¯u; signed-in get Ä‘á»ƒ tra username, khÃ´ng list; claim gáº¯n nguyÃªn tá»­ vá»›i public profile vÃ  khÃ´ng Ä‘á»•i/xÃ³a.
- `friendRequests/{canonicalUidPair}`: chá»‰ sender/recipient Ä‘á»c; ngÆ°á»i gá»­i táº¡o pending, ngÆ°á»i nháº­n chuyá»ƒn sang accepted/rejected.
- `users/{uid}/friends/{friendUid}`: read/list cá»§a chá»§ danh sÃ¡ch; chá»‰ táº¡o khi batch cháº¥p nháº­n Ä‘Ãºng request; update/delete bá»‹ cáº¥m.
- `conversations/{canonicalUidPair}`: Ä‘Ãºng hai UID lÃ  báº¡n bÃ¨ hai chiá»u má»›i táº¡o; member má»›i Ä‘á»c; chá»‰ update summary khi cÃ¹ng batch táº¡o message há»£p lá»‡.
- `conversations/{id}/messages/{messageId}`: member Ä‘á»c; táº¡o text chá»‰ khi senderId lÃ  UID Auth; khÃ´ng update/delete.

## CÃ¡c bÆ°á»›c Firebase cÃ²n cáº§n lÃ m thá»§ cÃ´ng

Firebase Console tá»«ng Ä‘Æ°á»£c chá»§ project xÃ¡c nháº­n deny-all trong láº§n kiá»ƒm tra trÆ°á»›c Ä‘Ã¢y. Tráº¡ng thÃ¡i hiá»‡n táº¡i chÆ°a Ä‘Æ°á»£c Ä‘á»c láº¡i. Chá»§ project cáº§n tá»± rÃ  soÃ¡t vÃ  quyáº¿t Ä‘á»‹nh viá»‡c publish Rules/indexes; khÃ´ng cÃ³ login/deploy hay thay Ä‘á»•i dá»¯ liá»‡u Firebase tháº­t trong láº§n tiáº¿p quáº£n má»›i nháº¥t.

KhÃ´ng cáº§n Cloud Functions cho luá»“ng DM cÆ¡ báº£n trong schema hiá»‡n táº¡i: Rules yÃªu cáº§u friendship hai chiá»u Ä‘Ã£ Ä‘Æ°á»£c ngÆ°á»i nháº­n cháº¥p thuáº­n vÃ  kiá»ƒm tra canonical UID pair. Backend tin cáº­y váº«n cáº§n náº¿u sau nÃ y cÃ³ moderation, abuse/rate limit, thu há»“i friendship cÃ³ cascade, push notification hoáº·c nghiá»‡p vá»¥ quáº£n trá»‹.

## BÆ°á»›c tiáº¿p theo

1. Chá»§ dá»± Ã¡n Ä‘á»c láº¡i Rules/indexes Ä‘ang cÃ³ trÃªn Firebase Console; láº§n xÃ¡c nháº­n deny-all cÅ© khÃ´ng chá»©ng minh tráº¡ng thÃ¡i hiá»‡n táº¡i.
2. TrÃªn Emulator, dÃ¹ng hai tÃ i khoáº£n Ä‘á»ƒ táº¡o username, tÃ¬m nhau, gá»­i lá»i má»i, cháº¥p nháº­n, má»Ÿ DM, gá»­i/nháº­n tin; xÃ¡c nháº­n lá»—i bá»‹ tá»« chá»‘i khÃ´ng lÃ m UI bÃ¡o thÃ nh cÃ´ng.
3. RÃ  soÃ¡t luá»“ng reciprocal friend request vÃ  retry/offline trÃªn hai thiáº¿t bá»‹ trÆ°á»›c khi phÃ¡t hÃ nh.
4. Sau khi kiá»ƒm thá»­ cÆ¡ báº£n má»›i xem xÃ©t unread/read receipts, cháº·n/bÃ¡o cÃ¡o, media vÃ  thÃ´ng bÃ¡o.

## Runtime verification â€” 2026-10-28

- Android SDK Ä‘Ã£ phÃ¡t hiá»‡n táº¡i local.properties; platform-tools/ADB, Emulator 37.2.12, API 37 x86_64 image vÃ  AVD Medium_Phone_API_37.0 cÃ³ sáºµn. ADB cáº§n ANDROID_USER_HOME trá» tá»›i thÆ° má»¥c .android trong há»“ sÆ¡ ngÆ°á»i dÃ¹ng; biáº¿n Ä‘Æ°á»£c Ä‘áº·t theo process, khÃ´ng ghi cáº¥u hÃ¬nh há»‡ thá»‘ng.
- UI hierarchy xÃ¡c nháº­n cÃ¡c tab Chats, TÃ¬m báº¡n, Báº¡n bÃ¨, Há»“ sÆ¡ vÃ  mÃ n hÃ¬nh tÃ¬m kiáº¿m/há»“ sÆ¡ hiá»ƒn thá»‹ Ä‘Æ°á»£c. Logcat cÃ³ FirebaseApp initialization successful, khÃ´ng cÃ³ FATAL EXCEPTION/AndroidRuntime crash.
- Trong láº§n runtime verification 2026-10-28, Firestore requests tráº£ PERMISSION_DENIED vÃ  app hiá»ƒn thá»‹ thÃ´ng bÃ¡o tiáº¿ng Viá»‡t. ÄÃ¢y lÃ  báº±ng chá»©ng lá»‹ch sá»­; chÆ°a xÃ¡c minh láº¡i production ngÃ y 2026-10-30.
- PowerShell execution policy cÃ¡c scope Ä‘á»u Undefined (máº·c Ä‘á»‹nh Restricted). Script Ä‘Ã£ Ä‘Æ°á»£c cháº¡y kiá»ƒm tra báº±ng process-scoped override; khÃ´ng thay Ä‘á»•i policy trong registry/há»‡ thá»‘ng.

## Tráº¡ng thÃ¡i tiáº¿p ná»‘i â€“ 30/10/2026

- **Fixture E2E:** A/B Ä‘Ã£ táº¡o trÃªn `demo-chatflow`; UIDs Ä‘Æ°á»£c lÆ°u táº¡i bÃ¡o cÃ¡o bÃ n giao/E2E. KhÃ´ng táº¡o tÃ i khoáº£n khÃ¡c.
- **KhÃ´i phá»¥c:** Firebase CLI 15.34.1 export/import Auth thÃ nh cÃ´ng; live emulator cÃ³ Ä‘Ãºng 2 accounts sau restart; REST sign-in A/B PASS.
- **Auth UI/account switching:** FAIL/BLOCKED. App ghi `ERROR_USER_NOT_FOUND` sau logout; chÆ°a xÃ¡c Ä‘á»‹nh nguyÃªn nhÃ¢n. AVD hiá»‡n khÃ´ng káº¿t ná»‘i ADB.
- **CÃ¡c flow Firestore/chat:** NOT TESTED trong lÆ°á»£t nÃ y do Auth UI chÆ°a qua; khÃ´ng Ä‘Ã¡nh dáº¥u PASS theo káº¿t quáº£ E2E cÅ©.
- **Production/build/release:** khÃ´ng thay Ä‘á»•i, khÃ´ng deploy, khÃ´ng build/Ä‘Ã³ng gÃ³i APK trong lÆ°á»£t nÃ y.
- **Tiáº¿p tá»¥c tá»«:** xá»­ lÃ½ vÃ  tÃ¡Ã¯ hiá»‡n lá»—i UI Auth trÃªn AVD vá»›i hai fixture hiá»‡n cÃ³; sau Ä‘Ã³ cháº¡y account switch rá»“i má»›i tiáº¿p tá»¥c profile, social, conversation vÃ  chat E2E.


## Tiến độ AVD/Auth UI – 30/10/2026

- AVD vẫn còn nguyên, không wipe/restart. Có thể truy cập qua ADB server cổng 5038; listener mặc định 5037 vẫn lỗi và không dừng được do `Access is denied`.
- APK E2E đang cài đúng package `.e2e`; startup log xác nhận demo project/Auth Emulator. DPAPI email A và UI field preflight khớp.
- UI Auth chưa PASS. Một lần runner dừng an toàn trước khi submit do Production package lên foreground. Không có Auth exception trong lượt mới; `ERROR_USER_NOT_FOUND` cũ chưa tái hiện/chưa xác định nguyên nhân.

## Tiến độ sửa lỗi Firestore – 30/10/2026

- Runtime được xác minh là app Production `com.chatflow.android`, project `chat-flow-443a3`, không phải emulator. Current Auth store UID: `NwboFNg8SfbkV3cHs50ATADP9ZP2`.
- Request document Production còn pending và có sender/recipient đúng; query incoming trả 1 trên read-only Firestore API, index READY, Rules Emulator query PASS. Tuy nhiên Production Friends tab vẫn hiện rỗng; source đã được sửa để phân biệt loading/error và không che lỗi listener. Chưa chạy APK mới trên Production app.
- Conversation error là `list` query `conversations where memberIds array-contains uid orderBy updatedAt DESC`; rule size==2 gây denial. Local fix và outsider protection được kiểm thử 27/27 trên Rules Emulator port 8081.
- Android `testDebugUnitTest assembleDebug` PASS. Local debug APK chưa cài.
- Không sửa dữ liệu Production, không accept lời mời, không tạo edges/conversation/messages, không deploy Production Rules. Production conversation tiếp tục lỗi cho tới khi Rules được publish.

## Cập nhật Production Rules và core flow – 30/10/2026 22:56 (Asia/Saigon)

Phần này là trạng thái mới nhất và thay thế các ghi chú lịch sử trước đó nói rằng Rules chưa deploy.

- **Production Rules:** trước deploy đã sao lưu Rules đang gắn với `chat-flow-443a3/releases/cloud.firestore` (Ruleset `ec73001b-7c6d-4e40-92b9-12223a006920`, release update `2026-10-28T11:30:01.267967Z`) cùng candidate. Backup không ghi đè: `.tmp/production-rules-backups/20261030-224737/`. SHA-256 Rules cũ `5D3A19D9A3841909096D67C5DB78FD2F047972CE9A6DA7835D24AA7A869DB1BE`; candidate `E01420AC53A4BF373A1AE8979A7D587014881B5904C5BB8DFE4B934A5270D490`.
- Chạy lại Firestore Rules Emulator trước deploy trên project giả lập `demo-chatflow`, cổng cô lập 8081: **27/27 PASS**. Test bao gồm member list conversation được phép, outsider list bị từ chối, quyền đọc document, friend-request sender/recipient và transaction tạo hai friendship edges.
- Đã chạy đúng phạm vi `firebase deploy --only firestore:rules --project chat-flow-443a3`; không deploy indexes hay dịch vụ khác. Release Production mới dùng Ruleset `5f81368b-9079-42a9-be0a-8f5ddef2b85a`, cập nhật `2026-10-30T15:48:44.165759Z` UTC. Đọc lại Ruleset sau deploy cho SHA-256 khớp candidate tuyệt đối.
- **APK dùng kiểm tra:** `app/build/outputs/apk/debug/app-debug.apk`, package `com.chatflow.android`, Firebase project trong APK `chat-flow-443a3`, `FIREBASE_EMULATORS=false`, không có host/network config E2E. Cùng signing certificate với app trên AVD; cập nhật bằng `adb install -r`, giữ data ứng dụng. Đây là cài local trên AVD, không phải phát hành APK. Release APK cục bộ vẫn unsigned; không phát hành.
- **Lời mời:** sau khi chạy build local trên AVD Production, listener ghi `incoming count=1`; UI hiển thị đúng `hanh2 / @hanh2` và nút chấp nhận/từ chối. Chấp nhận một request pending hiện có một lần. Log ghi batch commit thành công. Đọc Firestore xác nhận request `accepted` và hai edges `users/A/friends/B`, `users/B/friends/A` tồn tại với đúng UID.
- **Conversation và message:** từ bạn đã chấp nhận, mở DM trong app thành công. Conversation có canonical ID của A/B và đúng hai `memberIds`. Danh sách Chats sau đó render được conversation và summary; không thấy `PERMISSION_DENIED` trong log kiểm tra sau deploy. Gửi một tin nhắn có nhãn `ChatFlow e2e A-to-B 20261030` từ A; UI hiển thị, Firestore message và summary (`lastMessage`, `lastSenderId`, `lastMessageId`) khớp. Force-stop/relaunch ứng dụng rồi mở lại hội thoại vẫn thấy summary và lịch sử tin nhắn.
- UID dùng trong kiểm tra này: A/người nhận `NwboFNg8SfbkV3cHs50ATADP9ZP2`; B/người gửi `uD17pzwdLOhiPFciHlPPeUseSp93`. Production data đã thay đổi đúng phạm vi A/B: request pending chuyển accepted, hai friendship edges được tạo, một DM canonical và một tin nhắn A→B.
- **Chưa kiểm tra:** đăng nhập B trên UI, B nhận/đọc và trả lời B→A; gửi request mới qua tìm kiếm username; từ chối request; đăng ký/đăng xuất/account switch; cập nhật profile; offline/retry; kiểm thử production bằng outsider. Không có thông tin đăng nhập B khả dụng trong phiên, không trích xuất token hoặc tạo tài khoản mới.
- Emulator-only tests không thay thế kiểm thử quyền bằng user outsider trên Production. Không có Rules/indexes/data nào được deploy/thay đổi ngoài Rules đã nêu và các thao tác A/B được liệt kê.
## Tiếp tục account switching – 30/10/2026 23:01 (Asia/Saigon)

- Đã mở màn hình chính sách logout trong app Production cho A. Log xác nhận `auth_repository_signout_returned currentUserPresent=false` và `auth_state_listener state=signed_out`.
- Ứng dụng hiện đang ở màn hình đăng nhập; chưa nhập email/mật khẩu B và chưa gửi Auth request. Cần người dùng tự nhập credential B trực tiếp trên AVD, không gửi credential vào chat.
- Chưa xác nhận UID/profile B, listener cleanup sau logout, dữ liệu conversation của B, đọc tin A→B, trả lời B→A hoặc chuyển ngược về A. Không đánh dấu PASS cho account switching.
- Không có code, Rules, fixture hay dữ liệu Production nào khác được đổi trong bước account switching này.
## Account switching và nhắn tin hai chiều – cập nhật 30/10/2026 23:09 (Asia/Saigon)

- A đăng xuất qua UI: **PASS**. Log xác nhận `currentUserPresent=false` và FirebaseAuth `signed_out`.
- B đăng nhập thủ công qua UI: **PASS**. Auth state chuyển `signed_in`; tab Hồ sơ hiển thị `hanh2 / @hanh2`, khớp public profile B và UID `uD17pzwdLOhiPFciHlPPeUseSp93`. UID A là `NwboFNg8SfbkV3cHs50ATADP9ZP2`.
- Account isolation B: **PASS ở UI**. Danh sách Chats của B hiển thị đúng hội thoại A/B; mở hội thoại thấy tin `ChatFlow e2e A-to-B 20261030`.
- B trả lời B→A: **PASS ở UI và Firestore** với `ChatFlow e2e B-to-A 20261030`. Document senderId là UID B; summary lastMessage, lastSenderId, lastMessageId trỏ đúng message. Hai message A→B và B→A cùng tồn tại trong conversation canonical hiện có.
- B đăng xuất qua UI: **PASS**; log xác nhận `currentUserPresent=false` và `signed_out`. Không xóa dữ liệu, không reset app/AVD.
- **B→logout→A đang BLOCKED chờ thao tác người dùng:** app đang ở màn hình đăng nhập; chưa submit Auth cho A. Hãy tự nhập A trên AVD, không gửi mật khẩu vào chat. Sau khi A đăng nhập cần xác minh A thấy và mở được B→A.
- Sau logout, form đăng nhập vẫn điền sẵn email B nhưng mật khẩu trống; không thấy profile/conversation UI của B ở màn hình đăng nhập. Đây là trạng thái trường nhập, chưa đánh giá là rò rỉ dữ liệu phiên.
- Listener cleanup: Auth sign-out đã xác nhận; không có log trực tiếp chứng minh từng Firestore registration được detach. Chưa tuyên bố listener cleanup hoàn toàn PASS.
- Tìm username, request mới/từ chối, cập nhật profile, offline/retry chỉ được chạy sau khi B→A hoàn tất; hiện **NOT TESTED**. Không sửa code/Rules; không tạo thêm request, account, conversation hoặc dữ liệu ngoài hai message thử nghiệm đã nêu.
## Kết quả A quay lại sau B – 30/10/2026 23:11 (Asia/Saigon)

- A→logout→B đã xác minh: sau logout A Auth listener là `signed_out`; B đăng nhập qua UI, hồ sơ hiện `@hanh2` (UID B `uD17pzwdLOhiPFciHlPPeUseSp93`), B thấy conversation với A và đọc được tin A→B.
- B gửi phản hồi B→A: UI hiển thị; Firestore GET xác nhận có cả hai message. Summary Production hiện `lastMessage=ChatFlow e2e B-to-A 20261030`, `lastSenderId` là UID B và `lastMessageId` khớp message B→A.
- B logout: Auth listener ghi `currentUserPresent=false`, `signed_out`. A đăng nhập lại qua UI; hồ sơ A hiển thị `@hanh1` (UID A `NwboFNg8SfbkV3cHs50ATADP9ZP2`), nên đăng nhập/nhận diện profile A **PASS**.
- **A đọc phản hồi B→A: FAIL trên UI.** Sau khi A quay lại, danh sách Chats vẫn hiển thị summary cũ A→B. Mở hội thoại cho thấy spinner loading kéo dài và không hiện message, dù Firestore REST read-only xác nhận message/summary B→A đã lưu. Không có `PERMISSION_DENIED` trong log đã lọc; backend document tồn tại. Bằng chứng UI được giữ tại `.tmp/account-switch-a-open-current.png` và hierarchy trong `.tmp/account-switch-a-open-reply.xml`.
- **Nguyên nhân có khả năng cao – vòng đời ViewModel/listener:** `ChatViewModel.stopListening()` hủy `accountScope`; `SocialViewModel.stopListening()` cũng hủy scope. `ChatFlowApp` lấy ViewModel bằng key UID và gọi stop ở `DisposableEffect`; khi logout rồi đăng nhập lại cùng UID, Activity ViewModelStore có thể trả lại instance với scope đã bị cancel. Điều này phù hợp với summary cũ và thao tác mở hội thoại bị kẹt loading. Đây là kết luận từ code path + UI tái hiện; chưa sửa và chưa có regression test xác nhận.
- Account switching **chưa PASS tổng thể** vì phần B→logout→A không khôi phục được listener/conversation state; không thể khẳng định listener cleanup đầy đủ. Ứng dụng đang giữ A đăng nhập, ở màn hình hội thoại với spinner. Dừng các bài bổ sung theo giới hạn khi gặp lỗi; username search, request mới/từ chối, profile update và offline/retry chưa chạy.
- Không sửa code, Rules hay dữ liệu ngoài phản hồi B→A; không tạo tài khoản/request/conversation mới.
## Sửa và xác minh ViewModel/listener account lifecycle – 30/10/2026 23:29 (Asia/Saigon)

### Nguyên nhân gốc

- Xác nhận từ source và lần tái hiện Production trước đó: `ChatFlowApp` lấy `SocialViewModel`/`ChatViewModel` từ Activity `ViewModelStore` với key theo UID. Logout làm composable authenticated rời composition; `DisposableEffect.onDispose` gọi `stopListening()`. Trước sửa, hai ViewModel hủy `accountScope` vĩnh viễn, nhưng cùng UID đăng nhập lại thì key cũ có thể trả lại cùng ViewModel. Conversation listener chỉ được khởi chạy trong `init`; `openExisting()` ghi `loading=true` rồi launch vào scope đã cancel. Vì vậy state summary cũ còn lại và message listener không phát snapshot, gây spinner vô hạn. `SocialViewModel` có cùng kiểu vòng đời. Bằng chứng Production trước sửa: A có summary A→B cũ, mở DM spinner dù Rules không báo deny và Firestore đã có B→A.

### Sửa kiến trúc

- `ChatViewModel` và `SocialViewModel` nay có lifecycle tường minh `startListening()`/`stopListening()`. `DisposableEffect` gọi start khi phiên authenticated được tạo và stop khi rời phiên.
- Mỗi lần start tạo child `SupervisorJob`/scope mới từ `viewModelScope`; start khi scope đang hoạt động là idempotent, tránh listener trùng. Stop hủy job của phiên, bỏ tham chiếu scope/jobs/subscriptions và reset UI state. Đăng nhập lại cùng UID tạo scope/listener mới; đổi UID vẫn tạo ViewModel keyed riêng và listener của UID cũ bị hủy.
- Dừng phiên đặt loading về false và xóa conversation/message/profile/request state; start đặt state mới, loading kết thúc ở snapshot hoặc lỗi như trước. `onCleared()` vẫn gọi cleanup. Không thêm session registry, schema hay thay đổi Firebase Rules.

### File thay đổi và regression test

- Đã sửa `app/src/main/java/com/chatflow/android/feature/chat/ChatViewModel.kt`, `app/src/main/java/com/chatflow/android/feature/social/SocialViewModel.kt`, `app/src/main/java/com/chatflow/android/ui/ChatFlowApp.kt`.
- Thêm `app/src/test/java/com/chatflow/android/feature/chat/AccountSessionViewModelTest.kt`, dùng chính hai ViewModel với Flow repository giả có đếm listener subscribe/cancel. Test đổi A→B, logout cleanup, A login lại cùng instance/UID, snapshot summary mới, mở message B→A, reset loading khi cancel, lỗi conversation/message kết thúc loading và được hiển thị, listener không trùng, và 10 chu kỳ cùng UID; có kiểm tra cả Social request/friend listeners.
- `testDebugUnitTest`: **11 tests, 0 failures/errors/skipped**. `assembleDebug`: **BUILD SUCCESSFUL**.

### Kiểm tra APK và UI thực tế sau sửa

- Build/cài local `app/build/outputs/apk/debug/app-debug.apk` (package `com.chatflow.android`, project `chat-flow-443a3`, `FIREBASE_EMULATORS=false`) bằng `adb install -r`; chữ ký trùng APK đã cài. AVD `emulator-5554` vẫn `device`; dữ liệu app không bị xóa. Không phát hành APK.
- Trên bản đã cài, chạy lại A→logout→B→logout→A bằng đăng nhập UI do người dùng nhập. Auth sign-out/sign-in được ghi nhận; profile B là `@hanh2`, profile A là `@hanh1`.
- B thấy conversation hiện có với summary B→A và mở được cả hai message. Sau logout B và đăng nhập A, Chats hiển thị ngay summary `ChatFlow e2e B-to-A 20261030`; mở hội thoại thấy cả A→B lẫn B→A. Không gửi message mới để kích hoạt listener. Đây là **PASS trên UI sau account switch**.
- Không thấy `PERMISSION_DENIED` trong các log được kiểm tra. Không tạo account/request/conversation; không thay Rules, schema hoặc Production data trong lượt sửa và xác minh này.
- Evidence UI sau sửa: `.tmp/post-patch-settled-ui.xml`, `.tmp/patched-b-history.xml`, `.tmp/patched-a-history-ui.xml`. App cuối cùng đang đăng nhập A và ở hội thoại đã xác minh.
## Core feature verification continuation – 2026-10-30 (read-only Production checks)

| Area | Result | Evidence and limits |
|---|---|---|
| Username exact lookup (`hanh2`) | PASS (UI) | Signed-in A searched `hanh2`; result card showed `hanh2 / @hanh2`. No friend action was tapped. |
| Username not found | PASS (UI) | A syntactically valid mixed string that is not an existing username produced “Không tìm thấy tên người dùng này.” |
| Username case normalization | NOT TESTED (UI) | Source uses trim, optional leading `@` removal and lowercase in `FirebaseSocialRepository.findByUsername`; an attempted UI replacement appended to existing text, so it is not valid uppercase-input evidence. |
| Self-search / privacy | PARTIAL | Source hides a result whose UID equals the signed-in UID. Public lookup reads only `usernames/{normalized}` and `publicProfiles/{uid}`; Rules permit signed-in get but deny list and public profile documents are limited to uid/username/displayName. Self-search was not confirmed in UI. |
| New/duplicate/already-friends/rejected friend request | NOT TESTED | Existing A/B are already friends and their canonical request is accepted. Creating a fresh pending/rejected case would require another account or destructive mutation of existing Production data; neither was done. No request button was tapped. |
| Profile read | PASS (UI) | Profile tab showed A username `@hanh1` and display name `hanh`; UID/username were retained. |
| Profile update + logout/login persistence | NOT TESTED | No profile fields were changed. |
| Offline conversation listener / recovery | NOT TESTED | Network was not toggled. |
| Offline message send / retry de-duplication | NOT TESTED | No message was sent during this continuation; source creates a new message document per send attempt, so ambiguous-ack retry de-duplication needs a focused test before claiming protection. |
| Auth registration and negative sign-in cases | NOT TESTED | No account was created and no bad credential was submitted. |
| Existing A/B login, logout, same-UID re-login and state isolation | PASS (prior UI evidence) | See preceding lifecycle report: A→logout→B→logout→A, correct profiles, latest summary and both messages visible after re-login. |
| Existing unit tests | PASS | `testDebugUnitTest` BUILD SUCCESSFUL; 11 tests, 0 failures/errors/skipped (verified Gradle XML: 2 cancellation, 3 validator, 2 auth-state, 4 ViewModel lifecycle). |

No source, Rules, APK, fixture, or Production data was changed in this continuation. Current screen remains A Profile. No new account/request/conversation/message was created.

### Profile update + session persistence – 2026-10-30

- A profile UI before update: display name `hanh`, username `@hanh1`, bio empty.
- Saved temporary display name `Hanh_E2E`; UI confirmed “Đã lưu hồ sơ lên Firestore.” Username remained `@hanh1`.
- Saved original display name `hanh` back; UI again confirmed successful Firestore save.
- Logged A out through UI. User entered A credentials on the AVD without sharing them. After login, Profile showed `hanh / @hanh1`; UID/username remained unchanged. **Profile read/update/restore/re-login persistence: PASS (UI).**
- No source, Rules, schema, APK, credentials or other Production data changed. The temporary profile value was restored before session verification.
## Username search UI verification – 2026-10-30

AVD `emulator-5554`, foreground `com.chatflow.android`, signed in as A (`@hanh1`). Before every case the full field was selected with Ctrl+A and deleted; the hierarchy was checked for the exact query before tapping Search. Each query was allowed to settle before reading the result. No result card action was activated.

| Query entered | UI result | Status |
|---|---|---|
| `hanh2` | Result card `hanh2 / @hanh2` | PASS |
| `HANH2` | Result card `hanh2 / @hanh2` | PASS; case-insensitive behavior confirmed on UI |
| `@hanh2` | Result card `hanh2 / @hanh2` | PASS; leading `@` accepted on UI |
| `  hanh2  ` | Result card `hanh2 / @hanh2` | PASS; surrounding whitespace trimmed on UI |
| `no_such_user_2026` | “Không tìm thấy tên người dùng này.”; no result card | PASS |
| `hanh1` | “Bạn không thể tìm hoặc kết bạn với chính mình.”; no result card | PASS |
| `@hanh1` | “Bạn không thể tìm hoặc kết bạn với chính mình.”; no result card | PASS |

Source cross-check: `FirebaseSocialRepository.findByUsername` applies trim, removes one leading `@`, and lowercases before exact document lookup. `SocialViewModel.search` suppresses a result when its UID matches the signed-in user. The UI evidence above confirms these behaviors for the tested values. No source changes or builds were made. No Production data, Rules, friendship edges, conversations or messages changed. No credentials/tokens were read or logged.
## Stage B – friend request lifecycle on Firebase Emulator – 2026-10-31 (Asia/Saigon)

### Environment and fixture safety

- Existing Auth export metadata is Firebase CLI `15.34.1`; `auth_export/accounts.json` contains exactly two users: A `chatflow.e2e.fixed.a@example.com` UID `6LdWznEUPbC8Dx13uwQr25aJbvkg`, B `chatflow.e2e.fixed.b@example.com` UID `Z22Y0jsvhxVY16x6MDTGZe9Jv61m`. No passwords, hashes, tokens or credentials were included in the test report.
- Used a fresh Firestore Emulator process for `demo-chatflow` at `127.0.0.1:8181`, configured with the checked-in local `firestore.rules`. Its temporary database began with no A/B request or friendship edges and stopped after the test. The pre-existing Auth/Firestore ports 9099/8080 remained running; no data was read or written on 8080. No Auth account was created.
- A/B Firestore fixture profiles were seeded only in the temporary emulator. A/B request ID: `friendRequests/6LdWznEUPbC8Dx13uwQr25aJbvkg_Z22Y0jsvhxVY16m`.
- Existing-friends case used Firestore-only authenticated rule contexts C/D (not Auth accounts): request `friendRequests/stage_b_friend_recipient_stage_b_friend_sender`, with edges `users/stage_b_friend_sender/friends/stage_b_friend_recipient` and the reverse. These fixtures existed only in the temporary emulator.

### Results

| Scenario | Firestore Emulator result | UI result |
|---|---|---|
| New request + incoming query | PASS. Near-simultaneous opposite-direction A/B sends produced exactly one success, one blocked attempt and one canonical pending document. Fields matched the winning sender and other recipient; server timestamps were present. Recipient incoming query returned 1, sender outgoing pending query returned 1. Friendship edges were 0 before and after send. | BLOCKED. `adb devices` showed `emulator-5554 device`, but `adb shell` did not return even a read-only echo within 30 seconds. No app UI action was attempted. |
| Duplicate same-direction send | PASS. Second transaction was denied; request count for A/B stayed 1 and status stayed `pending`. | BLOCKED (same ADB shell limitation). |
| Opposite-direction near-simultaneous send | PASS. One writer won; the other was blocked by canonical document/rules. No duplicate request document was created. | BLOCKED (same limitation). |
| Already friends | PASS. Seeded accepted request and two edges were present. Repository-equivalent transaction detected an existing outgoing edge and refused a new request; total request count stayed 2 and both edges stayed present. | BLOCKED (same limitation). |
| Reject pending invite | PASS. Recipient batch update changed status to `rejected`; A/B request document count remained 1, both pending queries returned 0, friendship edges remained 0, and sender could read terminal status `rejected`. | BLOCKED (same limitation). |
| Sender-visible rejected state | Firestore direct read by sender is allowed. Current app outgoing listener filters to `status == pending`, so it does not retain/show terminal rejected requests in the outgoing list. | NOT TESTED; no UI run. |

The focused harness uses Firebase JS SDK authenticated contexts against the actual local Rules and follows the Android repository transaction/batch operations. It is Firestore/Rules integration evidence, **not** an Android UI test or execution of the Kotlin repository.

### Test command and changes

- Firebase CLI `15.34.1`, cached JDK `25.0.3`, `firebase emulators:exec --config firebase.stage-b.json --project demo-chatflow --only firestore --non-interactive --log-verbosity QUIET "node firestore-rules-tests/stage-b-friend-requests.mjs"`: **5/5 focused scenarios PASS**, exit code 0.
- Result artifact: `.tmp/friend-request-stage-b-results.json`.
- Added reusable test harness `firestore-rules-tests/stage-b-friend-requests.mjs` and isolated emulator config `firebase.stage-b.json` (port 8181; project remains `demo-chatflow`). No Android source or Firestore Rules were changed. No Production data or Rules changed/deployed. No APK was built or installed; AVD was not wiped/reset.
## ADB transport diagnosis – 2026-10-31 (Asia/Saigon)

- ADB binary: `C:\Users\asus\AppData\Local\Android\Sdk\platform-tools\adb.exe`, version `1.0.41`, platform-tools `37.0.1-15733141`.
- Used `ADB_SERVER_SOCKET=tcp:localhost:5038`; `adb devices -l` completed in 28 ms and listed `emulator-5554 device`, transport_id 1. Server `get-state` returned `device` in 86 ms; `forward --list` returned in 82 ms; `server-status` returned in 102 ms. Server PID 4592, listener `127.0.0.1:5038`, started 2026-10-30 21:02 local. Port 5037 also had a listener (PID 24900 in Services); it was not touched.
- Shell probes `getprop ro.build.version.sdk`, `id`, and `echo` each timed out at ~10 s. An initial `echo` remained pending for ~30 s and only its ADB client was interrupted. `logcat -d -t 20` and `adb emu avd name` timed out at 5 s. No shell output was received.
- Emulator console ports 5554/5555 belong to QEMU PID 12772. The console TCP connection succeeded but returned no greeting within 1.5 s. QEMU remained present (started 2026-10-30 20:52 local, ~3.4 GB working set). This points to an unresponsive emulator/QEMU control or Android guest path rather than an unresponsive ADB server, but the exact stuck component is **not proven**. Host ADB log was checked for transport/shell/error lines; no matching diagnostic entries were found. ADB process count was 742; process ownership was not fully classified, so none were killed.
- Result: **BLOCKED** for UI control. Device enumeration alone is not a successful ADB validation. No AVD restart/cold boot, ADB server restart, wipe, app operation, app-data change, source/Rules change, APK build, or Production Firebase operation occurred. AVD/app data remain untouched by this diagnostic session.
- Next safe action: inspect the AVD/QEMU health in Android Studio or collect its emulator log before considering a normal AVD restart. Do not mass-kill ADB clients or restart the AVD based only on this diagnosis; preserving any unsaved guest state cannot currently be guaranteed.
## Session checkpoint – 2026-10-31

Standalone continuation guide created: `CHATFLOW_SESSION_HANDOFF.md`. It records the roadmap, evidence-based PASS/BLOCKED/NOT TESTED statuses, completed fixes not to redo, current ADB/AVD diagnosis, safety limits, next steps, and a ready-to-copy prompt for another ChatGPT/Codex session. Latest stop remains ADB/AVD control **BLOCKED**: host server 5038 and device enumeration respond, but shell/logcat/emulator-console probes time out; exact root cause is unconfirmed. No AVD restart/wipe, source/Rules/APK change, or Production operation occurred in the ADB diagnosis.
## Status update — ADB/AVD read-only diagnosis, 2026-10-31

**ADB/AVD: BLOCKED.** Metadata verifies `Medium Phone API 37.0` (`Medium_Phone_API_37.0`) at `C:\Users\asus\.android\avd\Medium_Phone.avd`. No AVD log file was found outside userdata/snapshot. Android Studio's 2026-10-28 log contains an older unauthorized-device / unset ADB vendor-key warning. Current diagnostic ADB calls failed locally due to inability to create `\\.android`; the shell probe returned no output. The attempted clients could not bind 5037 (10048); the existing listener was not contacted or changed. QEMU/emulator remained present and QEMU owned 5554/5555; that does not verify the guest is responsive. Exact cause remains unknown. No E2E or UI hierarchy read was run; no restart, kill, wipe, app/Production action or project source/config change occurred.

## Environment diagnosis update — ADB path resolution, 2026-10-31

**Result: PARTIAL / root cause unconfirmed.** The native Process `HOME` environment variable is empty; `USERPROFILE`, `HOMEDRIVE`, and `HOMEPATH` identify `C:\Users\asus`. Android home/SDK variables are unset. PowerShell `$HOME` is an automatic variable, and Windows UserProfile special-folder lookup returned empty. Current identity is sandbox account `VMH\CodexSandboxOffline`; it cannot enumerate `C:\Users\asus`, and `.android` permits sandbox read/execute only. These facts support the theory that a missing native home base yielded `\\.android` and that the sandbox cannot create there, but do not prove ADB's exact lookup path. SDK path is consistent across workspace and Android Studio; absolute adb.exe exists but is not on PATH. No ADB command was launched; no ports or protected AVD data were accessed, and no state was modified.

## ADB execution-context assessment — 2026-10-31

**Feasibility: conditional.** Target account `VMH\asus` exists, is enabled, and has Administrators membership. Current Codex identity `VMH\CodexSandboxOffline` cannot enumerate `C:\Users\asus`; it has read-only access to `.android` and `avd`, whereas the `asus` ACL entry has FullControl. ADB executable path exists/readable. Running as `asus` is possible if the user opens a terminal in that account; `runas.exe` would require interactive credentials. Codex's explicit-approval out-of-sandbox path is available but its effective identity/access is unverified. No ADB command ran and no ports were contacted. Future ADB may write host key/state files under `.android`; minimal status/getprop/id probes are not expected to modify ChatFlow data but can do ADB host authentication/transport bookkeeping.

## ADB outside-sandbox feasibility confirmed — 2026-10-31

**Identity/access: PASS. ADB: NOT TESTED.** With explicit approval, a read-only external process returned `vmh\asus` and could enumerate the profile, `.android`, and AVD directories; the account ACL grants FullControl. No ADB command, port access, or write test occurred. Codex can run a process outside sandbox only through explicit approval in this environment.

Updated cause assessment: `HOME` is empty under both sandbox and `asus`. AOSP Windows ADB code uses the Windows profile API (`SHGetFolderPathW(CSIDL_PROFILE)`) and appends `.android`; the sandbox's failed profile lookup and restricted token best explain `\\.android`. `ANDROID_USER_HOME` does not control ADB path resolution in the cited implementation. The installed binary was not run/source-matched. Future ADB may write host keys/state and `%TEMP%\\adb.log`; no AVD/app-data mutation is expected from minimal status/getprop/id probes, though host transport/auth bookkeeping may occur.

## Approved single ADB check — 2026-10-31

Exactly one ADB command was launched for this phase. The parent/child Windows token identity was `VMH\asus`. Executable: `C:\Users\asus\AppData\Local\Android\Sdk\platform-tools\adb.exe`. Arguments: `server-status`. The child-process-only `ADB_SERVER_SOCKET` was `tcp:localhost:5038`; no User/Machine environment setting was changed. No other ADB command was run, and no retry occurred.

Raw stdout:
```text
usb_backend: LIBADBUSB
mdns_backend: LIBADBMDNS
version: "37.0.1"
build: "15733141"
executable_absolute_path: "C:\\Users\\asus\\AppData\\Local\\Android\\Sdk\\platform-tools\\adb.exe"
log_absolute_path: "C:\\Users\\asus\\AppData\\Local\\Temp\\adb.log"
os: "Windows 10.0.26300"
trace_level: ""
burst_mode: false
mdns_enabled: true
keystore_path: "C:\\Users\\asus\\.android\\adbkey"
known_hosts_path: "C:\\Users\\asus\\.android\\adb_known_hosts.pb"
```

Raw stderr: empty. Exit code: `0`. No permission or connection error was reported. This confirms the ADB status query succeeded with the requested socket environment; no independent port trace was taken. The output identifies host log/key/known-host paths; their contents were not inspected. No restart, kill, AVD/QEMU/userdata/snapshot action, project/Firebase/Rules/APK change, or additional ADB command occurred. Await explicit approval before any further diagnostic command.

## Approved single ADB device enumeration — 2026-10-31

Exactly one ADB command was run. Windows identity: `VMH\asus`. Executable: `C:\Users\asus\AppData\Local\Android\Sdk\platform-tools\adb.exe`. Arguments: `devices -l`. Child-process-only socket: `ADB_SERVER_SOCKET=tcp:localhost:5038`.

Raw stdout:
```text
List of devices attached
emulator-5554          device product:sdk_gphone64_x86_64 model:sdk_gphone64_x86_64 device:emu64xa transport_id:1
```

Raw stderr: empty. Exit code: `0`. The ADB server enumerates `emulator-5554` with state `device`, product/model `sdk_gphone64_x86_64`, device `emu64xa`, transport ID 1. This confirms enumeration only; it does not establish that `adb shell`, UI hierarchy, or guest services respond. No other ADB command was run; no restart/kill, AVD/QEMU/userdata/snapshot operation, ACL/environment scope change, source/Firebase/Rules/APK change occurred. Stop here pending the user's next approval.

## Approved single shell/getprop probe — 2026-10-31

Exactly one ADB command was launched. Verified Windows identity: `VMH\asus`. Executable: `C:\Users\asus\AppData\Local\Android\Sdk\platform-tools\adb.exe`. Arguments: `shell getprop ro.build.version.sdk`. Child-process-only socket: `ADB_SERVER_SOCKET=tcp:localhost:5038`.

The ADB child did not exit within the 20,000 ms wait limit; observed elapsed time: `20,024 ms`. The ADB client remained running as PID `41328` and was left untouched. No retry or additional ADB command was run.

Raw stdout: no output was received before timeout; final stdout is unavailable because the child did not exit.

Raw stderr: no output was received before timeout; final stderr is unavailable because the child did not exit.

ADB child exit code: unavailable (still running at observation). The PowerShell wrapper returned timeout status `124`; this is not the ADB child's exit code. Conclusion: **Android guest shell response NOT CONFIRMED / BLOCKED**. No API-level 37 claim can be made. This result does not establish emulator UI status. Stop and await user approval; do not retry or run another diagnostic.

## Read-only process/socket diagnosis after shell probe timeout — 2026-10-31 (Asia/Saigon)

Observed externally under `VMH\asus` at 06:55:31–06:56:09 +07:00. No ADB command was executed and no socket was opened by this diagnostic; process and socket tables were queried only.

- PID 41328 **still existed** at both samples. It is `adb.exe`, created 2026-10-31 06:53:39, parent PID 40688 (parent absent from current process table), command line exactly `"C:\Users\asus\AppData\Local\Android\Sdk\platform-tools\adb.exe" shell getprop ro.build.version.sdk`. One thread; CPU time 0.031 s at both samples, delta 0 over 3.081 s. Its thread state was `Wait`, wait reason `UserRequest`. This is direct evidence it was waiting rather than consuming CPU during the sample; it does not identify what it was waiting for.
- ADB server PID 4592 was present, created 2026-10-30 21:02:11, command line `adb -L tcp:5038 fork-server server --reply-fd 696`, parent PID 31424 absent. CPU 2.812 s at both samples (delta 0 over 3.081 s), 11 threads, working set ~14.1 MB. It owned LISTEN on 127.0.0.1:5038 and four ESTABLISHED server-side connections, one paired with client PID 41328 (client local port 58133). This confirms the client established a TCP connection to the ADB server; it does not prove the server completed the shell request.
- Emulator PID 21728 was present, created 2026-10-30 20:52:01, command line `emulator.exe -avd Medium_Phone_API_37.0`, parent PID 14408 absent. QEMU PID 12772 was present, same creation time, parent PID 21728, command line `qemu-system-x86_64.exe -avd Medium_Phone_API_37.0`. QEMU owned LISTEN sockets 5554 and 5555 (IPv4 and IPv6). Server PID 4592 had an ESTABLISHED connection to QEMU's 5555 endpoint; another client PID 24900 also had an established connection to 5555 (left untouched). Emulator/QEMU `Get-Process.Responding` reported True, but that is host-process metadata, not guest-shell/UI evidence.
- QEMU CPU time increased from 65,338.250 s to 65,345.203 s over ~3.081 s wall time (~6.953 CPU seconds); it was actively consuming CPU during this sample. ADB client/server CPU did not increase. This weighs against a CPU-saturated ADB server, but QEMU CPU activity alone cannot establish guest health or rule out a guest/adbd/transport stall.
- The process table contained 913 `adb.exe` processes, 1 emulator process, and 1 QEMU process. No process was stopped, restarted, or modified. Port 5037 was not queried. No AVD/userdata/snapshot content was read.

**Assessment:** PID 41328 is still blocked in a wait. The ADB client-to-server TCP connection is established and ADB server is listening; the server is not using CPU during the sample. The emulator/QEMU process chain is present, and QEMU is active. Evidence narrows the failure beyond host enumeration but cannot distinguish conclusively between the ADB server waiting on the emulator transport and Android guest/adbd not replying. Guest/UI responsiveness remains unverified. Least-risk next step: inspect only the existing `%TEMP%\\adb.log` entries around 06:53–06:56 +07:00, redacting sensitive data; do not retry ADB or alter any process before approval.

## Read-only ADB log inspection for shell timeout — 2026-10-31 (Asia/Saigon)

- Read as `VMH\asus`; path `%TEMP%\adb.log` resolved to `C:\Users\asus\AppData\Local\Temp\adb.log`. File exists; size `158,908` bytes. LastWriteTime was `2026-10-31 06:49:25.818 +07:00` both before and after the read; size also remained unchanged.
- First read-only open was refused because another process had the log open. A second open with `FileAccess.Read` and `FileShare.ReadWrite` succeeded without changing or locking out the writer. No ADB command or port connection was made.
- Scanned only lines timestamped `10-31 06:53:xx` through `10-31 06:56:xx` and matching `5038`, `emulator-5554`, shell/transport, timeout/disconnect/offline/error/connect/wait/device terms. Result: **0 matching lines**; therefore no original log lines to quote. There were no timestamped context lines to include in that interval.
- The log timestamp syntax contains month/day and time but no year or timezone offset. The file's Windows LastWriteTime is local `+07:00` and predates the target interval by about 3m34s at its end (06:56); the log itself shows no writes during the timeout window. Exact timestamp-zone alignment cannot be verified from the log text.

**Direct evidence:** no target-window entries in this file; its metadata was unchanged and its last write preceded the shell command timeout. **Inference/limit:** this log cannot show whether the ADB server waited on emulator transport or the Android guest/adbd failed to answer; it may simply not have logged the relevant event. No cause is confirmed and no layer is isolated further.

No log was edited, renamed, moved, or deleted. No ADB, network, process, AVD, QEMU, userdata, snapshot, source, Firebase, Rules, APK, ACL, or environment action was performed. Proposed next step: with approval, collect a read-only Windows wait-chain snapshot for PID 41328 and ADB server PID 4592; do not retry ADB based on this empty log window.

## Windows Wait Chain Traversal results — 2026-10-31

Read-only WCT was run under `VMH\asus` after verifying PID/name. No ADB command, port access, debugger attach, injection, privilege adjustment, process/thread action, or AVD operation occurred. Each target PID was verified as `adb.exe` before WCT; PID 41328 had TID 45296, and PID 4592 had 11 TIDs listed below.

**Method correction:** an initial WCT pass used flags `3` and emitted only partial output. That result is superseded by a second query using `WCTP_GETINFO_ALL_FLAGS=7` and a correctly sized `WAITCHAIN_NODE_INFO` buffer. No privilege was enabled or bypassed. Microsoft documents that WCT can return a single node when a thread is blocked on an unsupported synchronization element or is not blocked; WCT nodes alternate threads and supported synchronization objects ([GetThreadWaitChain](https://learn.microsoft.com/en-us/windows/win32/api/wct/nf-wct-getthreadwaitchain), [WAITCHAIN_NODE_INFO](https://learn.microsoft.com/en-us/windows/win32/api/wct/ns-wct-waitchain_node_info)).

**PID 41328 (ADB client):** TID 45296 returned `CYCLE=False`, `NODES=1`: `Thread / Blocked`, PID 41328, TID 45296, raw `WaitTime=15223822`, `ContextSwitches=21`. No synchronization object, owner thread, or downstream PID was returned. WaitTime is recorded as the raw API field and is not interpreted here.

**PID 4592 (ADB server):**

| TID | WCT status | Nodes | Cycle | Raw WaitTime | Context switches |
|---:|---|---:|---|---:|---:|
| 21536 | Blocked | 1 | False | 15223822 | 9551 |
| 16492 | Blocked | 1 | False | 12952536 | 1 |
| 14292 | Blocked | 1 | False | 12952536 | 2 |
| 7068 | Blocked | 1 | False | 12952538 | 29 |
| 21996 | Running | 1 | False | 15257749 | 4124 |
| 25916 | Blocked | 1 | False | 15249871 | 1143 |
| 25568 | Blocked | 1 | False | 12954501 | 19 |
| 2416 | Blocked | 1 | False | 13607138 | 26181 |
| 18016 | Blocked | 1 | False | 15223822 | 4007 |
| 27520 | Blocked | 1 | False | 15256186 | 702 |
| 32240 | Running | 1 | False | 15256186 | 686 |

Each server result was a single `Thread` node for that same PID/TID; no lock, process, socket, or downstream thread node was supplied. Thus WCT did not identify a server thread waiting on the client or emulator, and reported no cycle.

**Assessment:** directly observed WCT states show the client thread blocked, most server threads blocked, and two server threads running. Because each result contains only its own thread node, WCT does not identify the awaited object or prove whether the client is waiting on ADB server work, emulator transport, or Android guest/adbd. It narrows no layer conclusively. Least-risk next step: stop here and wait for explicit approval before any operation on the still-running client or any new ADB diagnostic.

## Automated Android device-test retirement — 2026-10-31
The dedicated automated Android device-test workflow has been removed. Older dated entries describing prior runs are historical records only; they are not current setup or run instructions. Regular Debug/Release builds and Firestore Rules Emulator tests remain separate workflows.

