package com.chatflow.android.ui.theme

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

// Modern Dark Messaging App Palette (Charcoal / Dark Navy with Electric Blue & Indigo Accent)
private val ChatFlowDarkPalette = darkColorScheme(
    primary = Color(0xFF3B82F6),               // Electric Blue
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF1E3A8A),      // Deep Blue
    onPrimaryContainer = Color(0xFFDBEAFE),
    secondary = Color(0xFF6366F1),             // Indigo Accent
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFF312E81),
    onSecondaryContainer = Color(0xFFE0E7FF),
    tertiary = Color(0xFF10B981),              // Emerald (Online / Success)
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFF064E3B),
    onTertiaryContainer = Color(0xFFD1FAE5),
    background = Color(0xFF0B0E14),            // Deep Charcoal / Navy
    onBackground = Color(0xFFF8FAFC),          // High contrast off-white
    surface = Color(0xFF141A24),               // Surface Level 1 (Cards, Bars)
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF1E2638),        // Surface Level 2 (Inputs, secondary cards)
    onSurfaceVariant = Color(0xFF94A3B8),      // Slate Grey secondary text
    surfaceTint = Color(0xFF3B82F6),
    inverseSurface = Color(0xFFF1F5F9),
    inverseOnSurface = Color(0xFF0F172A),
    outline = Color(0xFF334155),               // Subtle Slate border
    outlineVariant = Color(0xFF1E293B),
    error = Color(0xFFEF4444),                 // Vibrant Red
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFF7F1D1D),
    onErrorContainer = Color(0xFFFEE2E2),
)

object ChatFlowTokens {
    // Spacing
    val space1 = 4.dp
    val space2 = 8.dp
    val space3 = 12.dp
    val space4 = 16.dp
    val space5 = 20.dp
    val space6 = 24.dp
    val space8 = 32.dp

    // Corner Radii
    val radiusSmall = 10.dp
    val radiusMedium = 16.dp
    val radiusLarge = 24.dp
    val radiusPill = 999.dp

    // Icon Sizes
    val iconSmall = 16.dp
    val iconMedium = 22.dp
    val iconLarge = 28.dp
    val elevationCard = 2.dp

    // Specific Status Colors
    val statusOnline = Color(0xFF10B981)   // Emerald Green
    val statusBusy = Color(0xFFF59E0B)     // Amber / Orange
    val statusOffline = Color(0xFF64748B)  // Slate Grey

    // Message Bubble Colors
    val bubbleOutgoing = Color(0xFF2563EB) // Electric Royal Blue
    val bubbleIncoming = Color(0xFF1E293B) // Dark Slate
    val bubbleIncomingText = Color(0xFFF8FAFC)
    val bubbleOutgoingText = Color(0xFFFFFFFF)
}

private val ChatFlowShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(ChatFlowTokens.radiusSmall),
    medium = RoundedCornerShape(ChatFlowTokens.radiusMedium),
    large = RoundedCornerShape(ChatFlowTokens.radiusLarge),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun ChatFlowTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ChatFlowDarkPalette,
        shapes = ChatFlowShapes,
        content = {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = ChatFlowDarkPalette.background,
                contentColor = ChatFlowDarkPalette.onBackground,
            ) { content() }
        },
    )
}
