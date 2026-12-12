package com.leixiaoli.gamehall

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * 触屏手柄。
 *
 * 布局（横屏，4:3 画面居中）：
 *   - 左下：固定底座的虚拟摇杆（悟饭 / 小鸡那种样式），松手回中
 *   - 右下：2×2 等比四键。下排是单发 A/B，上排是连发 A连 / B连
 *   - 底部中间：SELECT / START
 *
 * 按键语义（和 NesEngine 的位定义一致）：
 *   A = 单发射击（FC 的 B 键）
 *   B = 单发跳跃（FC 的 A 键）
 *   C = 连发射击
 *   D = 连发跳跃
 * 连发由引擎的 turboMask 实现，只有 C/D 会打开它 —— 单发键永远不连发。
 *
 * 控件位置/大小全部来自 PlayerScreen 的设置（offset / scale），
 * 编辑模式下可以拖动调整，和旧版行为保持一致。
 */
@Composable
fun TouchGamePad(
    opacity: Float,
    editMode: Boolean,
    eightDirectionMode: Boolean,
    abSwap: Boolean = false,
    offsets: Map<String, Offset>,
    scales: Map<String, Float>,
    onMove: (String, Offset) -> Unit,
    onDirection: (String, Boolean) -> Unit,
    onButton: (String, Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        // 不能按 4:3 去算"黑边宽度"：视频一旦是拉伸/铺满，画面顶到屏幕边缘，
        // 算出来的黑边会把控件推进画面中间（第一版就是这个 bug）。
        // 所以始终贴着屏幕边缘放，只留固定边距；画面有没有黑边由「画面布局」决定。
        val sidePad: Dp = 14.dp

        val joySize = 132.dp * (scales["JOYSTICK"] ?: 1f)
        val aSize = 64.dp * (scales["A"] ?: 1f)
        val bSize = 64.dp * (scales["B"] ?: 1f)
        val cSize = 64.dp * (scales["C"] ?: 1f)
        val dSize = 64.dp * (scales["D"] ?: 1f)

        // A/B 互换时，颜色和文字也要跟着换，否则按钮写着 A 却在跳
        val aColor = if (abSwap) Color(0xFFD9A93E) else Color(0xFFB53A34)
        val bColor = if (abSwap) Color(0xFFB53A34) else Color(0xFFD9A93E)
        val aHint = if (abSwap) "跳跃" else "射击"
        val bHint = if (abSwap) "射击" else "跳跃"

        Box(Modifier.fillMaxSize()) {
            VirtualJoystick(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = sidePad + 6.dp, bottom = 18.dp)
                    .offset(
                        x = (offsets["JOYSTICK"] ?: Offset.Zero).x.dp,
                        y = (offsets["JOYSTICK"] ?: Offset.Zero).y.dp,
                    )
                    .size(joySize),
                opacity = opacity,
                editMode = editMode,
                eightDirectionMode = eightDirectionMode,
                onMove = { onMove("JOYSTICK", it) },
                onDirection = onDirection,
            )

            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = sidePad + 6.dp, bottom = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PadButton(
                        key = "D", label = "B", turbo = true,
                        hint = bHint, color = bColor, size = dSize,
                        opacity = opacity, editMode = editMode,
                        offset = offsets["D"] ?: Offset.Zero,
                        onMove = { onMove("D", it) },
                        onPress = { onButton("D", it) },
                    )
                    PadButton(
                        key = "C", label = "A", turbo = true,
                        hint = aHint, color = aColor, size = cSize,
                        opacity = opacity, editMode = editMode,
                        offset = offsets["C"] ?: Offset.Zero,
                        onMove = { onMove("C", it) },
                        onPress = { onButton("C", it) },
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PadButton(
                        key = "B", label = "B", turbo = false,
                        hint = bHint, color = bColor, size = bSize,
                        opacity = opacity, editMode = editMode,
                        offset = offsets["B"] ?: Offset.Zero,
                        onMove = { onMove("B", it) },
                        onPress = { onButton("B", it) },
                    )
                    PadButton(
                        key = "A", label = "A", turbo = false,
                        hint = aHint, color = aColor, size = aSize,
                        opacity = opacity, editMode = editMode,
                        offset = offsets["A"] ?: Offset.Zero,
                        onMove = { onMove("A", it) },
                        onPress = { onButton("A", it) },
                    )
                }
            }

            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                PadPill(
                    key = "SELECT", label = "SELECT", opacity = opacity,
                    editMode = editMode, offset = offsets["SELECT"] ?: Offset.Zero,
                    onMove = { onMove("SELECT", it) }, onPress = { onButton("SELECT", it) },
                )
                PadPill(
                    key = "START", label = "START", opacity = opacity,
                    editMode = editMode, offset = offsets["START"] ?: Offset.Zero,
                    onMove = { onMove("START", it) }, onPress = { onButton("START", it) },
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 摇杆
// ---------------------------------------------------------------------------

@Composable
private fun VirtualJoystick(
    modifier: Modifier,
    opacity: Float,
    editMode: Boolean,
    eightDirectionMode: Boolean,
    onMove: (Offset) -> Unit,
    onDirection: (String, Boolean) -> Unit,
) {
    val density = LocalDensity.current
    var knob by remember { mutableStateOf(Offset.Zero) }
    var active by remember { mutableStateOf(false) }

    Canvas(
        modifier = modifier.pointerInput(editMode, eightDirectionMode) {
            if (editMode) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    onMove(Offset(dragAmount.x / density.density, dragAmount.y / density.density))
                }
            } else {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val id = down.id
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val travel = size.width / 2f * 0.58f
                    var previous = emptySet<String>()

                    fun publish(next: Set<String>) {
                        (previous - next).forEach { onDirection(it, false) }
                        (next - previous).forEach { onDirection(it, true) }
                        previous = next
                    }

                    fun knobFor(point: Offset): Offset {
                        val v = point - center
                        val len = hypot(v.x, v.y)
                        return if (len > travel) v * (travel / len) else v
                    }

                    active = true
                    knob = knobFor(down.position)
                    publish(directionFor(knob, travel, previous, eightDirectionMode))
                    down.consume()
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == id } ?: break
                            if (!change.pressed) break
                            knob = knobFor(change.position)
                            publish(directionFor(knob, travel, previous, eightDirectionMode))
                            change.consume()
                        }
                    } finally {
                        knob = Offset.Zero
                        active = false
                        publish(emptySet())
                    }
                }
            }
        },
    ) {
        val r = size.minDimension / 2f
        val c = Offset(size.width / 2f, size.height / 2f)
        val a = opacity.coerceIn(0.15f, 1f)

        drawCircle(Color.White.copy(alpha = 0.05f * a), r, c)
        drawCircle(Color.White.copy(alpha = (if (active) 0.26f else 0.16f) * a), r, c,
            style = Stroke(width = 2.dp.toPx()))
        drawCircle(Color.White.copy(alpha = 0.08f * a), r * 0.66f, c,
            style = Stroke(width = 1.dp.toPx()))

        // 四个方向刻度
        for (i in 0 until 4) {
            val dx = if (i == 0) 0f else if (i == 1) 0f else if (i == 2) -1f else 1f
            val dy = if (i == 0) -1f else if (i == 1) 1f else 0f
            drawCircle(
                color = Color.White.copy(alpha = 0.28f * a),
                radius = r * 0.045f,
                center = c + Offset(dx * r * 0.8f, dy * r * 0.8f),
            )
        }

        val knobR = r * 0.40f
        val kc = c + knob
        drawCircle(Color.White.copy(alpha = 0.18f * a), knobR, kc)
        drawCircle(Color.White.copy(alpha = (if (active) 0.75f else 0.5f) * a), knobR, kc,
            style = Stroke(width = 2.dp.toPx()))
        drawCircle(Color.White.copy(alpha = 0.35f * a), knobR * 0.34f, kc)
    }
}

/** 摇杆位移 -> 方向集合。八方向模式带轻微滞回，四方向模式按主轴锁定。 */
private fun directionFor(
    vector: Offset,
    travel: Float,
    previous: Set<String>,
    eightDirectionMode: Boolean,
): Set<String> {
    val dead = travel * 0.30f
    if (hypot(vector.x, vector.y) < dead) return emptySet()

    val ax = abs(vector.x)
    val ay = abs(vector.y)

    if (!eightDirectionMode) {
        val wasHorizontal = previous.contains("LEFT") || previous.contains("RIGHT")
        val horizontal = if (wasHorizontal) ax >= ay * 0.8f else ax >= ay
        return when {
            horizontal && vector.x < 0f -> setOf("LEFT")
            horizontal && vector.x > 0f -> setOf("RIGHT")
            !horizontal && vector.y < 0f -> setOf("UP")
            !horizontal && vector.y > 0f -> setOf("DOWN")
            else -> emptySet()
        }
    }

    val major = max(ax, ay)
    val minor = min(ax, ay)
    val ratio = if (major <= 0f) 0f else minor / major
    val wasDiagonal = previous.size == 2
    val diagonal = ratio >= (if (wasDiagonal) 0.42f else 0.62f)

    val out = mutableSetOf<String>()
    if (diagonal || ax >= ay) {
        if (vector.x < 0f) out.add("LEFT") else if (vector.x > 0f) out.add("RIGHT")
    }
    if (diagonal || ay > ax) {
        if (vector.y < 0f) out.add("UP") else if (vector.y > 0f) out.add("DOWN")
    }
    return out
}

// ---------------------------------------------------------------------------
// 按键
// ---------------------------------------------------------------------------

@Composable
private fun PadButton(
    key: String,
    label: String,
    turbo: Boolean,
    hint: String? = null,
    color: Color,
    size: Dp,
    opacity: Float,
    editMode: Boolean,
    offset: Offset,
    onMove: (Offset) -> Unit,
    onPress: (Boolean) -> Unit,
) {
    val density = LocalDensity.current
    var pressed by remember(key) { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .size(size * 1.14f)
            .offset(x = offset.x.dp, y = offset.y.dp)
            .pointerInput(key, editMode) {
                if (editMode) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        onMove(Offset(dragAmount.x / density.density, dragAmount.y / density.density))
                    }
                } else {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val id = down.id
                        pressed = true
                        onPress(true)
                        down.consume()
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == id } ?: break
                                if (!change.pressed) break
                                change.consume()
                            }
                        } finally {
                            pressed = false
                            onPress(false)
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .background(
                    Brush.radialGradient(
                        listOf(
                            color.copy(alpha = (if (pressed) 1f else 0.92f) * opacity),
                            color.copy(alpha = (if (pressed) 0.9f else 0.72f) * opacity),
                        ),
                    ),
                    CircleShape,
                )
                .border(
                    width = if (pressed) 3.dp else 1.5.dp,
                    color = Color.White.copy(alpha = (if (pressed) 0.95f else 0.62f) * opacity),
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = label,
                    color = Color.White.copy(alpha = opacity),
                    fontSize = (size.value * 0.31f).sp,
                    fontWeight = FontWeight.Bold,
                )
                if (hint != null) {
                    Text(
                        text = hint,
                        color = Color.White.copy(alpha = opacity * 0.85f),
                        fontSize = 9.sp,
                    )
                }
            }
        }

        if (turbo) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 2.dp, y = (-2).dp)
                    .background(Color(0xCC000000), RoundedCornerShape(10.dp))
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            ) {
                Text(
                    text = "连",
                    color = Color(0xFF8FD2FF).copy(alpha = opacity),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
private fun PadPill(
    key: String,
    label: String,
    opacity: Float,
    editMode: Boolean,
    offset: Offset,
    onMove: (Offset) -> Unit,
    onPress: (Boolean) -> Unit,
) {
    val density = LocalDensity.current
    var pressed by remember(key) { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .width(86.dp)
            .height(40.dp)
            .offset(x = offset.x.dp, y = offset.y.dp)
            .pointerInput(key, editMode) {
                if (editMode) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        onMove(Offset(dragAmount.x / density.density, dragAmount.y / density.density))
                    }
                } else {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val id = down.id
                        pressed = true
                        onPress(true)
                        down.consume()
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == id } ?: break
                                if (!change.pressed) break
                                change.consume()
                            }
                        } finally {
                            pressed = false
                            onPress(false)
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .width(78.dp)
                .height(32.dp)
                .background(
                    Color(0xFF3A3F46).copy(alpha = (if (pressed) 0.95f else 0.8f) * opacity),
                    RoundedCornerShape(16.dp),
                )
                .border(1.dp, Color.White.copy(alpha = 0.28f * opacity), RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                color = Color.White.copy(alpha = opacity),
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}
