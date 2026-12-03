package com.chatflow.android.feature.demo

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class DemoScreen { LOGIN, REGISTER, HOME, FRIENDS, SEARCH, CHAT, GROUPS, GROUP_DETAIL, PERSON_PROFILE, NOTIFICATIONS, PROFILE, SETTINGS }
enum class DemoTab { CHATS, FRIENDS, GROUPS, NOTIFICATIONS, PROFILE }
enum class DemoDialog { ATTACHMENT, MESSAGE_MENU, EDIT_MESSAGE, DELETE_MESSAGE, GROUP_MENU, EDIT_GROUP, SIGN_OUT }

data class DemoMessage(
    val id: String,
    val text: String,
    val fromMe: Boolean,
    val sentAt: Long,
    val attachment: Boolean = false,
    val edited: Boolean = false,
)

data class DemoConversation(
    val id: String,
    val title: String,
    val username: String,
    val online: Boolean,
    val unread: Int,
    val updatedAt: Long,
    val messages: List<DemoMessage>,
    val groupId: String? = null,
) {
    val lastMessage: String get() = messages.lastOrNull()?.text ?: "Bắt đầu cuộc trò chuyện"
}

data class DemoPerson(val id: String, val name: String, val username: String, val online: Boolean)
data class DemoRequest(val id: String, val person: DemoPerson, val sentByMe: Boolean)
data class DemoGroupMember(val person: DemoPerson, val role: String)
data class DemoGroup(val id: String, val name: String, val description: String, val members: List<DemoGroupMember>)
data class DemoNotification(val id: String, val title: String, val detail: String, val kind: String, val unread: Boolean, val conversationId: String? = null)

data class DemoUiState(
    val screen: DemoScreen = DemoScreen.LOGIN,
    val backStack: List<DemoScreen> = emptyList(),
    val demoSession: Boolean = false,
    val authName: String = "",
    val authUsername: String = "",
    val authEmail: String = "",
    val authPassword: String = "",
    val authPasswordConfirm: String = "",
    val authError: String? = null,
    val notice: String? = null,
    val profileName: String = "Minh Anh",
    val profileUsername: String = "minhanh",
    val profileEmail: String = "minhanh@example.test",
    val profileBio: String = "Thích những cuộc trò chuyện chân thành.",
    val profilePhone: String = "+84 900 000 001",
    val profileAvatarUri: String? = null,
    val editAvatarUri: String? = null,
    val editingProfile: Boolean = false,
    val editName: String = "Minh Anh",
    val editBio: String = "Thích những cuộc trò chuyện chân thành.",
    val editPhone: String = "+84 900 000 001",
    val profileError: String? = null,
    val query: String = "",
    val friendQuery: String = "",
    val messageDraft: String = "",
    val selectedConversationId: String? = null,
    val selectedPersonId: String? = null,
    val selectedGroupId: String? = null,
    val selectedMessageId: String? = null,
    val editMessageDraft: String = "",
    val groupNameDraft: String = "",
    val dialog: DemoDialog? = null,
    val conversations: List<DemoConversation> = demoConversations(),
    val people: List<DemoPerson> = demoPeople(),
    val friends: List<DemoPerson> = demoPeople().take(3),
    val incomingRequests: List<DemoRequest> = demoIncomingRequests(),
    val sentRequests: List<DemoRequest> = demoSentRequests(),
    val groups: List<DemoGroup> = demoGroups(),
    val notifications: List<DemoNotification> = demoNotifications(),
    val notificationsEnabled: Boolean = true,
    val readReceiptsEnabled: Boolean = true,
    val onlineStatusEnabled: Boolean = true,
)

class DemoViewModel : ViewModel() {
    private val _state = MutableStateFlow(DemoUiState())
    val state = _state.asStateFlow()

    fun setAuthName(value: String) = _state.update { it.copy(authName = value, authError = null) }
    fun setAuthUsername(value: String) = _state.update { it.copy(authUsername = value, authError = null) }
    fun setAuthEmail(value: String) = _state.update { it.copy(authEmail = value, authError = null) }
    fun setAuthPassword(value: String) = _state.update { it.copy(authPassword = value, authError = null) }
    fun setAuthPasswordConfirm(value: String) = _state.update { it.copy(authPasswordConfirm = value, authError = null) }

    fun showRegister() = _state.update { it.copy(screen = DemoScreen.REGISTER, authError = null, backStack = emptyList()) }
    fun showLogin() = _state.update { it.copy(screen = DemoScreen.LOGIN, authError = null, backStack = emptyList()) }

    fun submitAuth() {
        val current = _state.value
        val email = current.authEmail.trim()
        val error = when {
            !email.matches(Regex("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")) -> "Nhập email hợp lệ để tiếp tục demo."
            current.authPassword.length < 6 -> "Mật khẩu demo cần ít nhất 6 ký tự."
            current.screen == DemoScreen.REGISTER && current.authName.isBlank() -> "Nhập tên hiển thị."
            current.screen == DemoScreen.REGISTER && !current.authUsername.matches(Regex("^[A-Za-z0-9_.-]{3,24}$")) -> "Tên người dùng cần 3–24 ký tự, chỉ gồm chữ, số, dấu chấm, gạch dưới hoặc gạch ngang."
            current.screen == DemoScreen.REGISTER && current.authPassword != current.authPasswordConfirm -> "Mật khẩu xác nhận chưa khớp."
            else -> null
        }
        if (error != null) {
            _state.update { it.copy(authError = error) }
            return
        }
        _state.update {
            it.copy(
                screen = DemoScreen.HOME,
                backStack = emptyList(),
                demoSession = true,
                profileName = if (it.screen == DemoScreen.REGISTER) it.authName.trim() else it.profileName,
                profileUsername = if (it.screen == DemoScreen.REGISTER) it.authUsername.trim() else it.profileUsername,
                profileEmail = email,
                notice = "Phiên xem trước — dữ liệu chỉ nằm trong demo, không gửi lên máy chủ.",
                authPassword = "",
                authPasswordConfirm = "",
            )
        }
    }

    fun navigate(screen: DemoScreen) {
        _state.update { current ->
            if (current.screen == screen) current
            else current.copy(screen = screen, backStack = current.backStack + current.screen, notice = null)
        }
    }

    fun selectTab(tab: DemoTab) {
        val destination = when (tab) {
            DemoTab.CHATS -> DemoScreen.HOME
            DemoTab.FRIENDS -> DemoScreen.FRIENDS
            DemoTab.GROUPS -> DemoScreen.GROUPS
            DemoTab.NOTIFICATIONS -> DemoScreen.NOTIFICATIONS
            DemoTab.PROFILE -> DemoScreen.PROFILE
        }
        _state.update { it.copy(screen = destination, backStack = emptyList(), dialog = null, notice = null) }
    }

    fun back() {
        _state.update { current ->
            if (current.dialog != null) current.copy(dialog = null, selectedMessageId = null)
            else if (current.editingProfile) current.copy(editingProfile = false, profileError = null)
            else if (current.backStack.isNotEmpty()) current.copy(screen = current.backStack.last(), backStack = current.backStack.dropLast(1))
            else if (current.screen !in setOf(DemoScreen.LOGIN, DemoScreen.REGISTER)) current.copy(screen = DemoScreen.HOME, backStack = emptyList())
            else current
        }
    }

    fun setQuery(value: String) = _state.update { it.copy(query = value) }
    fun setFriendQuery(value: String) = _state.update { it.copy(friendQuery = value) }
    fun setMessageDraft(value: String) = _state.update { it.copy(messageDraft = value) }
    fun dismissNotice() = _state.update { it.copy(notice = null) }

    fun openConversation(id: String) {
        _state.update { it.copy(selectedConversationId = id, screen = DemoScreen.CHAT, backStack = it.backStack + it.screen, notice = null) }
        _state.update { current -> current.copy(conversations = current.conversations.map { if (it.id == id) it.copy(unread = 0) else it }) }
    }

    fun openPerson(personId: String) = _state.update {
        it.copy(selectedPersonId = personId, screen = DemoScreen.PERSON_PROFILE, backStack = it.backStack + it.screen)
    }

    fun openPersonByUsername(username: String) {
        val person = knownPeople().firstOrNull { it.username == username } ?: return
        openPerson(person.id)
    }

    fun showNotice(value: String) = _state.update { it.copy(notice = value) }

    fun startChat(personId: String) {
        val person = knownPeople().firstOrNull { it.id == personId } ?: return
        var conversationId = ""
        _state.update { current ->
            val existing = current.conversations.firstOrNull { it.username == person.username }
            conversationId = existing?.id ?: "direct-${person.id}"
            val rows = if (existing != null) current.conversations else current.conversations + DemoConversation(
                id = conversationId,
                title = person.name,
                username = person.username,
                online = person.online,
                unread = 0,
                updatedAt = System.currentTimeMillis(),
                messages = emptyList(),
            )
            current.copy(conversations = rows)
        }
        openConversation(conversationId)
    }

    fun sendMessage() {
        val text = _state.value.messageDraft.trim()
        val id = _state.value.selectedConversationId ?: return
        if (text.isBlank()) return
        val message = DemoMessage("msg-${System.nanoTime()}", text, true, System.currentTimeMillis())
        _state.update { current ->
            current.copy(
                messageDraft = "",
                conversations = current.conversations.map { row ->
                    if (row.id == id) row.copy(messages = row.messages + message, updatedAt = message.sentAt) else row
                },
                notice = "Đã thêm tin nhắn vào dữ liệu demo.",
            )
        }
    }

    fun openAttachmentMenu() = _state.update { it.copy(dialog = DemoDialog.ATTACHMENT) }
    fun attachDemoItem(label: String) {
        val id = _state.value.selectedConversationId ?: return
        val text = "$label · demo"
        val message = DemoMessage("att-${System.nanoTime()}", text, true, System.currentTimeMillis(), attachment = true)
        _state.update { current -> current.copy(dialog = null, conversations = current.conversations.map { if (it.id == id) it.copy(messages = it.messages + message, updatedAt = message.sentAt) else it }, notice = "$label đã thêm vào đoạn chat demo.") }
    }

    fun openMessageMenu(conversationId: String, messageId: String) = _state.update {
        it.copy(selectedConversationId = conversationId, selectedMessageId = messageId, dialog = DemoDialog.MESSAGE_MENU)
    }

    fun prepareEditMessage() {
        val selected = selectedMessage() ?: return
        _state.update { it.copy(editMessageDraft = selected.text, dialog = DemoDialog.EDIT_MESSAGE) }
    }

    fun setEditMessageDraft(value: String) = _state.update { it.copy(editMessageDraft = value) }

    fun saveEditedMessage() {
        val messageId = _state.value.selectedMessageId ?: return
        val text = _state.value.editMessageDraft.trim()
        if (text.isBlank()) {
            _state.update { it.copy(notice = "Tin nhắn không thể để trống.") }
            return
        }
        _state.update { current ->
            current.copy(
                dialog = null,
                selectedMessageId = null,
                conversations = current.conversations.map { c -> c.copy(messages = c.messages.map { if (it.id == messageId) it.copy(text = text, edited = true) else it }) },
                notice = "Tin nhắn đã sửa trong demo.",
            )
        }
    }

    fun confirmDeleteMessage() = _state.update { it.copy(dialog = DemoDialog.DELETE_MESSAGE) }
    fun deleteSelectedMessage() {
        val messageId = _state.value.selectedMessageId ?: return
        _state.update { current -> current.copy(dialog = null, selectedMessageId = null, conversations = current.conversations.map { c -> c.copy(messages = c.messages.filterNot { it.id == messageId }) }, notice = "Tin nhắn đã thu hồi trong demo.") }
    }

    fun closeDialog() = _state.update { it.copy(dialog = null, selectedMessageId = null) }

    fun sendFriendRequest(personId: String) {
        val person = knownPeople().firstOrNull { it.id == personId } ?: return
        if (_state.value.sentRequests.any { it.person.id == personId } || _state.value.friends.any { it.id == personId }) return
        _state.update { it.copy(sentRequests = it.sentRequests + DemoRequest("out-${person.id}", person, true), notice = "Lời mời đã được thêm vào demo.") }
    }

    fun acceptRequest(requestId: String) {
        _state.update { current ->
            val request = current.incomingRequests.firstOrNull { it.id == requestId } ?: return@update current
            current.copy(
                incomingRequests = current.incomingRequests.filterNot { it.id == requestId },
                friends = (current.friends + request.person).distinctBy { it.id },
                notifications = current.notifications + DemoNotification("accepted-$requestId", "Đã kết nối", "Bạn và ${request.person.name} đã là bạn trong demo.", "friend", true),
                notice = "Đã chấp nhận lời mời trong demo.",
            )
        }
    }

    fun rejectRequest(requestId: String) = _state.update { it.copy(incomingRequests = it.incomingRequests.filterNot { request -> request.id == requestId }, notice = "Đã từ chối lời mời trong demo.") }
    fun cancelRequest(requestId: String) = _state.update { it.copy(sentRequests = it.sentRequests.filterNot { request -> request.id == requestId }, notice = "Đã thu hồi lời mời trong demo.") }

    fun markNotificationRead(notificationId: String) = _state.update { current ->
        val notification = current.notifications.firstOrNull { it.id == notificationId }
        val notifications = current.notifications.map { if (it.id == notificationId) it.copy(unread = false) else it }
        when {
            notification?.conversationId != null -> current.copy(notifications = notifications, selectedConversationId = notification.conversationId, screen = DemoScreen.CHAT, backStack = current.backStack + current.screen)
            notification?.kind == "friend" -> current.copy(notifications = notifications, screen = DemoScreen.FRIENDS, backStack = current.backStack + current.screen)
            notification?.kind == "group" -> current.copy(notifications = notifications, selectedGroupId = current.groups.firstOrNull()?.id, screen = DemoScreen.GROUP_DETAIL, backStack = current.backStack + current.screen, notice = "Mở nhóm từ thông báo.")
            else -> current.copy(notifications = notifications, notice = "Thông báo đã đánh dấu đã đọc.")
        }
    }

    fun markAllNotificationsRead() = _state.update { it.copy(notifications = it.notifications.map { notification -> notification.copy(unread = false) }, notice = "Đã đánh dấu tất cả thông báo là đã đọc.") }

    fun openGroup(groupId: String) = _state.update { it.copy(selectedGroupId = groupId, screen = DemoScreen.GROUP_DETAIL, backStack = it.backStack + it.screen) }
    fun createDemoGroup() {
        val id = "g-${System.nanoTime()}"
        val group = DemoGroup(id, "Nhóm mới", "Nhóm do bạn tạo trong UI preview.", listOf(
            DemoGroupMember(DemoPerson("me", _state.value.profileName, _state.value.profileUsername, true), "Quản trị viên"),
            DemoGroupMember(_state.value.friends.first(), "Thành viên"),
        ))
        _state.update { it.copy(groups = listOf(group) + it.groups, selectedGroupId = id, screen = DemoScreen.GROUP_DETAIL, backStack = it.backStack + it.screen, notice = "Nhóm mới chỉ được tạo trong demo.") }
    }
    fun openGroupChat(groupId: String) {
        val group = _state.value.groups.firstOrNull { it.id == groupId } ?: return
        var conversationId = "group-$groupId"
        _state.update { current ->
            val existing = current.conversations.firstOrNull { it.groupId == groupId }
            conversationId = existing?.id ?: conversationId
            val rows = if (existing != null) current.conversations else current.conversations + DemoConversation(
                id = conversationId,
                title = group.name,
                username = "${group.members.size} thành viên",
                online = true,
                unread = 0,
                updatedAt = System.currentTimeMillis(),
                messages = emptyList(),
                groupId = groupId,
            )
            current.copy(conversations = rows)
        }
        openConversation(conversationId)
    }

    fun openGroupMenu() = _state.update { it.copy(dialog = DemoDialog.GROUP_MENU) }
    fun prepareEditGroup() {
        val group = selectedGroup() ?: return
        _state.update { it.copy(groupNameDraft = group.name, dialog = DemoDialog.EDIT_GROUP) }
    }
    fun setGroupNameDraft(value: String) = _state.update { it.copy(groupNameDraft = value) }
    fun saveGroupName() {
        val id = _state.value.selectedGroupId ?: return
        val name = _state.value.groupNameDraft.trim()
        if (name.isBlank()) {
            _state.update { it.copy(notice = "Tên nhóm không được để trống.") }
            return
        }
        _state.update { current ->
            val oldName = current.groups.firstOrNull { it.id == id }?.name
            current.copy(
                dialog = null,
                groups = current.groups.map { if (it.id == id) it.copy(name = name) else it },
                conversations = current.conversations.map { if (it.groupId == id) it.copy(title = name) else it },
                notice = "Đã đổi tên nhóm demo${oldName?.let { ": $it → $name" }.orEmpty()}.",
            )
        }
    }

    fun beginEditProfile() = _state.update { it.copy(editingProfile = true, editName = it.profileName, editBio = it.profileBio, editPhone = it.profilePhone, editAvatarUri = it.profileAvatarUri, profileError = null, notice = null) }
    fun setEditName(value: String) = _state.update { it.copy(editName = value, profileError = null) }
    fun setEditBio(value: String) = _state.update { it.copy(editBio = value, profileError = null) }
    fun setEditPhone(value: String) = _state.update { it.copy(editPhone = value, profileError = null) }
    fun saveProfile() {
        val name = _state.value.editName.trim()
        if (name.isBlank()) {
            _state.update { it.copy(profileError = "Tên hiển thị không được để trống.") }
            return
        }
        _state.update { it.copy(profileName = name, profileBio = it.editBio, profilePhone = it.editPhone, profileAvatarUri = it.editAvatarUri, editingProfile = false, profileError = null, notice = "Hồ sơ đã cập nhật trong demo; chưa lưu lên máy chủ.") }
    }
    fun cancelProfileEdit() = _state.update { it.copy(editingProfile = false, editName = it.profileName, editBio = it.profileBio, editPhone = it.profilePhone, editAvatarUri = it.profileAvatarUri, profileError = null) }
    fun setAvatarUri(uri: String?) = _state.update { it.copy(editAvatarUri = uri, notice = "Ảnh sẽ được lưu vào hồ sơ demo khi bạn nhấn Lưu.") }

    fun setNotificationsEnabled(enabled: Boolean) = _state.update { it.copy(notificationsEnabled = enabled, notice = "Cài đặt thông báo đã đổi trong demo.") }
    fun setReadReceiptsEnabled(enabled: Boolean) = _state.update { it.copy(readReceiptsEnabled = enabled, notice = "Cài đặt xác nhận đã đọc đã đổi trong demo.") }
    fun setOnlineStatusEnabled(enabled: Boolean) = _state.update { it.copy(onlineStatusEnabled = enabled, notice = "Cài đặt trạng thái online đã đổi trong demo.") }
    fun showSignOutConfirmation() = _state.update { it.copy(dialog = DemoDialog.SIGN_OUT) }
    fun signOutDemo() { _state.value = DemoUiState() }

    fun selectedConversation(): DemoConversation? = _state.value.conversations.firstOrNull { it.id == _state.value.selectedConversationId }
    fun selectedGroup(): DemoGroup? = _state.value.groups.firstOrNull { it.id == _state.value.selectedGroupId }
    fun selectedPerson(): DemoPerson? = knownPeople().firstOrNull { it.id == _state.value.selectedPersonId }
    fun selectedMessage(): DemoMessage? = selectedConversation()?.messages?.firstOrNull { it.id == _state.value.selectedMessageId }

    private fun knownPeople(): List<DemoPerson> = buildList {
        addAll(_state.value.people)
        addAll(_state.value.friends)
        addAll(_state.value.incomingRequests.map { it.person })
        addAll(_state.value.sentRequests.map { it.person })
    }.distinctBy { it.id }
}

private fun demoPeople() = listOf(
    DemoPerson("p-lan", "Linh An", "linhan", true),
    DemoPerson("p-khoa", "Minh Khoa", "minhkhoa", true),
    DemoPerson("p-thao", "Bảo Thảo", "baothao", false),
    DemoPerson("p-nam", "Gia Nam", "gianam", true),
    DemoPerson("p-yen", "Khánh Yến", "khanhyen", false),
)

private fun demoIncomingRequests() = listOf(
    DemoRequest("in-1", DemoPerson("p-huy", "Quốc Huy", "quochuy", true), false),
    DemoRequest("in-2", DemoPerson("p-vy", "Tú Vy", "tuvy", false), false),
)

private fun demoSentRequests() = listOf(DemoRequest("out-1", DemoPerson("p-phuc", "Thanh Phúc", "thanhphuc", false), true))

private fun demoGroups(): List<DemoGroup> {
    val people = demoPeople()
    return listOf(
        DemoGroup("g-design", "Design circle", "Chia sẻ ý tưởng và cảm hứng thiết kế.", listOf(DemoGroupMember(DemoPerson("me", "Minh Anh", "minhanh", true), "Quản trị viên"), DemoGroupMember(people[0], "Thành viên"), DemoGroupMember(people[1], "Điều phối viên"))),
        DemoGroup("g-weekend", "Kế hoạch cuối tuần", "Hẹn nhau cho những chuyến đi ngắn.", listOf(DemoGroupMember(DemoPerson("me", "Minh Anh", "minhanh", true), "Thành viên"), DemoGroupMember(people[2], "Quản trị viên"), DemoGroupMember(people[3], "Thành viên"))),
    )
}

private fun demoConversations(): List<DemoConversation> {
    val now = System.currentTimeMillis()
    return listOf(
        DemoConversation("c-lan", "Linh An", "linhan", true, 2, now - 90_000, listOf(
            DemoMessage("m1", "Tối nay mình gửi bản phác thảo nhé.", false, now - 32 * 60_000),
            DemoMessage("m2", "Tuyệt, mình sẽ xem ngay khi nhận được.", true, now - 18 * 60_000),
            DemoMessage("m3", "Mình đã thêm vài ý tưởng mới vào đó ✨", false, now - 90_000),
        )),
        DemoConversation("c-khoa", "Minh Khoa", "minhkhoa", true, 0, now - 3_600_000, listOf(
            DemoMessage("m4", "Cảm ơn nhé, hẹn gặp bạn ngày mai!", false, now - 3_600_000),
            DemoMessage("m5", "Hẹn gặp lại 👋", true, now - 5_400_000),
        )),
        DemoConversation("group-g-design", "Design circle", "3 thành viên", true, 0, now - 7_200_000, listOf(
            DemoMessage("m6", "Mọi người thấy bảng màu này thế nào?", false, now - 7_200_000),
        ), groupId = "g-design"),
    )
}

private fun demoNotifications() = listOf(
    DemoNotification("n1", "Lời mời kết bạn mới", "Quốc Huy muốn kết nối với bạn.", "friend", true),
    DemoNotification("n2", "Tin nhắn mới", "Linh An: Mình đã thêm vài ý tưởng mới vào đó.", "message", true, "c-lan"),
    DemoNotification("n3", "Nhóm Design circle", "Minh Khoa đã chia sẻ một cập nhật.", "group", false, "group-g-design"),
    DemoNotification("n4", "Chào mừng đến ChatFlow", "Không gian trò chuyện demo của bạn đã sẵn sàng.", "system", false),
)
