package com.chatflow.android.feature.demo

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.chatflow.android.ui.components.ChatFlowAvatar
import com.chatflow.android.ui.theme.ChatFlowTokens

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DemoScaffold(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    selectedTab: DemoTab? = null,
    onSelectTab: (DemoTab) -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        subtitle?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                },
                navigationIcon = {
                    if (onBack != null) IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Quay lại")
                    }
                },
                actions = actions,
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            if (selectedTab != null) DemoBottomBar(selectedTab, onSelectTab)
        },
        content = content,
    )
}

@Composable
fun DemoBottomBar(selected: DemoTab, onSelect: (DemoTab) -> Unit) {
    val tabs = listOf(
        Triple(DemoTab.CHATS, "Tin nhắn", Icons.Outlined.ChatBubbleOutline),
        Triple(DemoTab.FRIENDS, "Bạn bè", Icons.Outlined.Group),
        Triple(DemoTab.GROUPS, "Nhóm", Icons.Outlined.Group),
        Triple(DemoTab.NOTIFICATIONS, "Thông báo", Icons.Outlined.NotificationsNone),
        Triple(DemoTab.PROFILE, "Hồ sơ", Icons.Outlined.PersonOutline),
    )
    NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
        tabs.forEach { (tab, label, icon) ->
            NavigationBarItem(
                selected = selected == tab,
                onClick = { onSelect(tab) },
                icon = { Icon(icon, contentDescription = label, modifier = Modifier.size(ChatFlowTokens.iconMedium)) },
                label = { Text(label, maxLines = 1, style = MaterialTheme.typography.labelSmall) },
            )
        }
    }
}

@Composable
fun DemoCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = ChatFlowTokens.elevationCard,
    ) {
        Column(Modifier.fillMaxWidth().padding(ChatFlowTokens.space4), content = content)
    }
}

@Composable
fun DemoAvatar(label: String, size: Dp = 48.dp, online: Boolean = false, modifier: Modifier = Modifier) {
    ChatFlowAvatar(label = label, modifier = modifier.clip(CircleShape), size = size, online = online)
}

@Composable
fun DemoSearchField(value: String, onValueChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        placeholder = { Text(placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
        singleLine = true,
        shape = MaterialTheme.shapes.medium,
        textStyle = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
fun DemoSectionTitle(title: String, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        if (actionLabel != null && onAction != null) TextButton(onClick = onAction) { Text(actionLabel) }
    }
}

@Composable
fun DemoPrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Button(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shape = MaterialTheme.shapes.medium,
        contentPadding = PaddingValues(horizontal = ChatFlowTokens.space5, vertical = ChatFlowTokens.space3),
    ) { Text(text, fontWeight = FontWeight.SemiBold) }
}

@Composable
fun DemoOutlinedAction(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    TextButton(onClick = onClick, modifier = modifier, enabled = enabled) { Text(text) }
}

@Composable
fun DemoStatusPill(text: String, modifier: Modifier = Modifier) {
    Surface(modifier = modifier, shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
        Text(text, modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

@Composable
fun DemoNotice(text: String?, isError: Boolean = false) {
    if (text.isNullOrBlank()) return
    val color = if (isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceVariant
    val foreground = if (isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(shape = MaterialTheme.shapes.small, color = color, contentColor = foreground) {
        Text(text, modifier = Modifier.fillMaxWidth().padding(horizontal = ChatFlowTokens.space4, vertical = ChatFlowTokens.space3), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun DemoEmptyState(title: String, description: String, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(vertical = 36.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceVariant) {
            Icon(Icons.Outlined.ChatBubbleOutline, contentDescription = null, modifier = Modifier.padding(16.dp).size(ChatFlowTokens.iconLarge), tint = MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.height(ChatFlowTokens.space4))
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(ChatFlowTokens.space2))
        Text(description, modifier = Modifier.padding(horizontal = 22.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (actionLabel != null && onAction != null) DemoPrimaryButton(actionLabel, onAction, Modifier.padding(top = ChatFlowTokens.space4))
    }
}

@Composable
fun DemoRowAction(text: String, onClick: () -> Unit, destructive: Boolean = false) {
    TextButton(onClick = onClick, colors = ButtonDefaults.textButtonColors(contentColor = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)) {
        Text(text)
    }
}

@Composable
fun DemoInlineDivider() {
    HorizontalDivider(Modifier.padding(horizontal = ChatFlowTokens.space4), color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
fun DemoSpacer(height: Dp = ChatFlowTokens.space4) { Spacer(Modifier.height(height)) }

@Composable
fun DemoRowGap(width: Dp = ChatFlowTokens.space3) { Spacer(Modifier.width(width)) }
