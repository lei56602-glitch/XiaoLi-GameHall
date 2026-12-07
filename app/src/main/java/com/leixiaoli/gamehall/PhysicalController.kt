package com.leixiaoli.gamehall

import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Text
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** Raised, tactile cross-shaped directional pad for the physical-button mode. */
@Composable
fun PhysicalDpad(modifier: Modifier = Modifier, opacity: Float = 0.9f, scale: Float = 1f, onDirection: (String, Boolean) -> Unit) {
    Box(modifier.size(164.dp).graphicsLayer { scaleX = scale; scaleY = scale }, contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(60.dp).shadow(12.dp, CircleShape)
                .background(Color(0xFF101722).copy(alpha = opacity), CircleShape)
                .border(1.dp, Color(0xFF8DA5BE).copy(alpha = opacity * 0.55f), CircleShape)
        )
        PhysicalDirectionKey("↑", "UP", Modifier.align(Alignment.TopCenter).offset(y = 1.dp), opacity, onDirection)
        PhysicalDirectionKey("↓", "DOWN", Modifier.align(Alignment.BottomCenter).offset(y = (-1).dp), opacity, onDirection)
        PhysicalDirectionKey("←", "LEFT", Modifier.align(Alignment.CenterStart).offset(x = 1.dp), opacity, onDirection)
        PhysicalDirectionKey("→", "RIGHT", Modifier.align(Alignment.CenterEnd).offset(x = (-1).dp), opacity, onDirection)
    }
}

@Composable
private fun PhysicalDirectionKey(
    glyph: String,
    key: String,
    modifier: Modifier,
    opacity: Float,
    onDirection: (String, Boolean) -> Unit
) {
    var pressed by remember(key) { mutableStateOf(false) }
    val view = LocalView.current
    Box(
        modifier.size(56.dp).graphicsLayer {
            translationY = if (pressed) 3.dp.toPx() else 0f
            scaleX = if (pressed) 0.96f else 1f
            scaleY = if (pressed) 0.96f else 1f
        }.shadow(if (pressed) 2.dp else 8.dp, RoundedCornerShape(12.dp))
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(0xFF697D91).copy(alpha = opacity),
                        Color(0xFF263547).copy(alpha = opacity),
                        Color(0xFF111B29).copy(alpha = opacity)
                    )
                ),
                RoundedCornerShape(12.dp)
            )
            .border(1.dp, Color(0xFFC7D8E8).copy(alpha = opacity * 0.65f), RoundedCornerShape(12.dp))
            .pointerInput(key) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    pressed = true
                    view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    onDirection(key, true)
                    down.consume()
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val pointer = event.changes.firstOrNull { it.id == down.id }
                            if (pointer == null || !pointer.pressed) break
                            pointer.consume()
                        }
                    } finally {
                        onDirection(key, false)
                        pressed = false
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Text(glyph, color = Color(0xFFE8F3FF), fontSize = 25.sp, fontWeight = FontWeight.Bold)
    }
}

/** Convex action key with press-in feedback. C/D are short pulse buttons. */
@Composable
fun PhysicalActionButton(
    label: String,
    color: Color,
    opacity: Float = 0.9f,
    tap: Boolean = false,
    scale: Float = 1f,
    onPress: (Boolean) -> Unit
) {
    var pressed by remember(label) { mutableStateOf(false) }
    val view = LocalView.current
    val handler = remember(label) { Handler(Looper.getMainLooper()) }
    var pendingRelease by remember(label) { mutableStateOf<Runnable?>(null) }
    DisposableEffect(label) {
        onDispose {
            pendingRelease?.let(handler::removeCallbacks)
            pendingRelease = null
            onPress(false)
        }
    }
    Box(
        Modifier.size(68.dp * scale).graphicsLayer {
            translationY = if (pressed) 4.dp.toPx() else 0f
            scaleX = if (pressed) 0.94f else 1f
            scaleY = if (pressed) 0.94f else 1f
        }.shadow(if (pressed) 2.dp else 10.dp, CircleShape)
            .background(
                Brush.verticalGradient(
                    listOf(color.copy(alpha = opacity), color.copy(alpha = opacity * 0.82f), color.copy(alpha = opacity * 0.58f))
                ), CircleShape
            )
            .border(
                if (pressed) 2.dp else 1.5.dp,
                Color.White.copy(alpha = opacity * if (pressed) 0.98f else 0.72f),
                CircleShape
            )
            .pointerInput(label, tap) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    pressed = true
                    view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    pendingRelease?.let(handler::removeCallbacks)
                    onPress(true)
                    if (tap) {
                        val release = Runnable {
                            onPress(false)
                            pendingRelease = null
                        }
                        pendingRelease = release
                        handler.postDelayed(release, 90L)
                    }
                    down.consume()
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val pointer = event.changes.firstOrNull { it.id == down.id }
                            if (pointer == null || !pointer.pressed) break
                            pointer.consume()
                        }
                    } finally {
                        pressed = false
                        if (!tap) onPress(false)
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(label, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Black)
            if (tap) Text(if (label == "C") "单发射击" else "单次跳跃", color = Color.White.copy(alpha = 0.9f), fontSize = 8.sp)
        }
    }
}
