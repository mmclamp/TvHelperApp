package com.tvhelper.app.ui.remote

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import android.os.Build
import android.os.SystemClock
import android.os.Vibrator
import android.content.Context
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangedIgnoreConsumed
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import androidx.core.content.ContextCompat
import com.tvhelper.app.data.ConnectionState
import com.tvhelper.app.data.PowerTapResult
import com.tvhelper.app.data.TvRepository
import com.tvhelper.app.protocol.rc.TvKey
import com.tvhelper.app.ui.common.PillButton
import com.tvhelper.app.ui.common.RoundButton
import com.tvhelper.app.ui.common.StatusDot
import com.tvhelper.app.ui.common.TvCard
import com.tvhelper.app.ui.common.glassBorderColor
import com.tvhelper.app.data.SettingsStore
import com.tvhelper.app.ui.theme.LocalSkin
import com.tvhelper.app.ui.theme.LocalTvDarkTheme
import com.tvhelper.app.ui.theme.TvColors
import com.tvhelper.app.vm.TvViewModel
import kotlin.math.abs
import kotlin.math.ceil
import kotlinx.coroutines.delay

/** 触控板映射到的虚拟电视分辨率（AirKan 触摸是绝对坐标） */
private const val GESTURE_THRESHOLD_RATIO = 0.16f

/**
 * 遥控界面本地调色板：对标小米/Redmi 极简暗色遥控——纯黑画布、悬浮深灰面板、
 * 中性灰圆形按键、唯一的红（电源/危险）与品牌蓝（播放键）点缀。
 * 明暗跟随 App 主题设置（设置项优先，SYSTEM 时才取系统值），与其余页面保持同步。
 */
private data class RemotePalette(
    val bg: Color,
    val panel: Color,
    val keyFill: Color,
    val keyFillPressed: Color,
    val keyGlyph: Color,
    val okFill: Color,
    val okGlyph: Color,
    val label: Color,
    val sub: Color,
    val hairline: Color,
)

@Composable
private fun remotePalette(): RemotePalette {
    val dark = LocalTvDarkTheme.current
    val skin = LocalSkin.current
    val base = if (dark) RemotePalette(
        bg = Color(0xFF000000),
        panel = Color(0xFF161618),
        keyFill = Color(0xFF2A2A2E),
        keyFillPressed = Color(0xFF3C3C42),
        keyGlyph = Color(0xFFD8D8DC),
        okFill = Color(0xFF3C3C42),
        okGlyph = Color(0xFFF4F4F6),
        label = Color(0xFF8A8A90),
        // HIG accessibility：原 #5A5A60 on #161618 仅 2.64:1（文字需 4.5:1）。
        // 提到 #9A9AA0 后为 6.46:1，仍保持次要层级（低于 keyGlyph 12.71:1）。
        sub = Color(0xFF9A9AA0),
        hairline = Color(0xFF3A3A40),
    ) else RemotePalette(
        bg = Color(0xFFF1F1F4),
        panel = Color(0xFFFFFFFF),
        keyFill = Color(0xFFE4E4E9),
        keyFillPressed = Color(0xFFD2D2D8),
        keyGlyph = Color(0xFF2A2A2E),
        okFill = Color(0xFFD2D2D8),
        okGlyph = Color(0xFF161618),
        label = Color(0xFF6A6A70),
        // 原 #9A9AA0 on 白仅 2.80:1；#6A6A70 为 5.37:1。
        sub = Color(0xFF6A6A70),
        hairline = Color(0xFFD8D8DD),
    )
    // 玻璃风格联动：画布透明（透出 TvBackdrop 光斑景深），面板/按键半透明化；
    // 字形（keyGlyph/okGlyph）与文字色（label/sub）保持不透明，对比度不受透底影响。
    return when (skin) {
        SettingsStore.Skin.CLASSIC -> base
        SettingsStore.Skin.MIUIX -> base.copy(
            bg = Color.Transparent,
            panel = (if (dark) Color(0xFF2C3038) else Color.White).copy(alpha = 0.62f),
            keyFill = base.keyFill.copy(alpha = if (dark) 0.55f else 0.70f),
            keyFillPressed = base.keyFillPressed.copy(alpha = if (dark) 0.74f else 0.86f),
            okFill = base.okFill.copy(alpha = if (dark) 0.74f else 0.86f),
        )
        SettingsStore.Skin.LIQUID_GLASS -> base.copy(
            bg = Color.Transparent,
            panel = (if (dark) Color(0xFF23262C) else Color.White).copy(alpha = 0.42f),
            keyFill = base.keyFill.copy(alpha = if (dark) 0.38f else 0.55f),
            keyFillPressed = base.keyFillPressed.copy(alpha = if (dark) 0.58f else 0.72f),
            okFill = base.okFill.copy(alpha = if (dark) 0.55f else 0.70f),
        )
    }
}

@Composable
fun RemoteScreen(vm: TvViewModel, onGoConnect: () -> Unit = {}) {
    val connection by vm.connection.collectAsState()
    val tvVolume by vm.tvVolume.collectAsState()
    val tvVolumeMax by vm.tvVolumeMax.collectAsState()
    val tvMuted by vm.tvMuted.collectAsState()
    val connected = connection.isConnected
    // 单电源按钮不依赖连接/屏幕状态：分流下沉到仓库层 power()，按钮始终可用（对齐原版）
    val palette = remotePalette()
    val skin = LocalSkin.current
    val liquid = skin == SettingsStore.Skin.LIQUID_GLASS
    val glass = skin != SettingsStore.Skin.CLASSIC
    var trackpadMode by remember { mutableStateOf(false) }

    // 电源键冷却状态收敛在 PowerButton 内部：倒计时遮罩只盖按钮本身，不再弹窗 / 全屏压暗。

    // 单屏布局：所有控件一页放完、不再滚动；方向键/触控板区用 weight 吃掉剩余高度并自适应尺寸
    Box(Modifier.fillMaxSize().background(palette.bg)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            RemoteHeader(connection, palette, onGoConnect = if (connected) null else onGoConnect)

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                shape = RoundedCornerShape(if (liquid) 28.dp else 24.dp),
                color = palette.panel,
                border = if (glass) BorderStroke(
                    if (liquid) 1.dp else 0.5.dp,
                    if (LocalTvDarkTheme.current) Color.White.copy(alpha = if (liquid) 0.22f else 0.14f)
                    else Color(0xFF1F2937).copy(alpha = if (liquid) 0.18f else 0.12f),
                ) else null,
            ) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ModeToggle(
                        trackpadMode = trackpadMode,
                        onKey = { trackpadMode = false },
                        onPad = { trackpadMode = true },
                        palette = palette,
                    )
                    QuickRow(vm = vm, enabled = connected, muted = tvMuted, palette = palette)
                    VolumeBar(vol = tvVolume, max = tvVolumeMax, muted = tvMuted, enabled = connected, palette = palette)

                    BoxWithConstraints(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        val dpadSize = minOf(maxWidth, maxHeight, 216.dp)
                        val padHeight = minOf(maxWidth * 9f / 16f, maxHeight, 216.dp)
                        if (trackpadMode) {
                            Trackpad(enabled = connected, vm = vm, palette = palette, height = padHeight)
                        } else {
                            DPad(vm = vm, enabled = connected, palette = palette, diameter = dpadSize)
                        }
                    }

                    BottomRow(vm = vm, enabled = connected, palette = palette)
                    VoiceBar(vm = vm, enabled = connected, palette = palette)
                }
            }
        }

    }
}

/**
 * 电源按钮「本体」上的倒计时遮罩：只盖住 48dp 圆钮，不弹窗、不压暗整页、不挡其它按键。
 * 圆环是剩余时间进度，中央是秒数；冷却中点击遮罩仍走 vm.power() → COOLDOWN → 抖动提示。
 */
@Composable
private fun PowerCooldownMask(remainingMs: Long, onClick: () -> Unit) {
    val seconds = ceil(remainingMs / 1000f).toInt().coerceAtLeast(1)
    val progress = (remainingMs.toFloat() / TvRepository.IR_COOLDOWN_MS).coerceIn(0f, 1f)
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(Color(0xC4101012))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            val stroke = 3.dp.toPx()
            val inset = stroke / 2f
            val arcSize = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke)
            val topLeft = Offset(inset, inset)
            val arcStyle = androidx.compose.ui.graphics.drawscope.Stroke(width = stroke)
            drawArc(
                color = Color.White.copy(alpha = 0.18f), startAngle = -90f, sweepAngle = 360f,
                useCenter = false, topLeft = topLeft, size = arcSize, style = arcStyle,
            )
            drawArc(
                color = TvColors.danger, startAngle = -90f, sweepAngle = 360f * progress,
                useCenter = false, topLeft = topLeft, size = arcSize, style = arcStyle,
            )
        }
        Text(
            "$seconds",
            style = MaterialTheme.typography.titleMedium,
            color = Color.White,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun RemoteHeader(connection: ConnectionState, palette: RemotePalette, onGoConnect: (() -> Unit)? = null) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
    ) {
        StatusDot(connection.isConnected)
        Spacer(Modifier.width(8.dp))
        Text(
            connection.device?.displayName ?: "未连接",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = if (connection.isConnected) palette.okGlyph else palette.label,
            modifier = Modifier.weight(1f),
        )
        // 未连接时的行动指引收进标题栏，不再占独立一行（单屏布局）
        if (onGoConnect != null) {
            Box(
                modifier = Modifier
                    // HIG accessibility：可点目标至少 44×44pt。原来文字+小 padding 只有约 22dp 高。
                    .height(44.dp)
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onGoConnect)
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "去连接",
                    style = MaterialTheme.typography.labelMedium,
                    color = TvColors.dangerText(),
                )
            }
            Spacer(Modifier.width(8.dp))
        }
        // 连接状态胶囊：在线绿 / 离线灰
        val chipBg = if (connection.isConnected) TvColors.online else palette.keyFill
        val chipFg = if (connection.isConnected) Color.White else palette.label
        Box(
            Modifier
                .clip(RoundedCornerShape(50))
                .background(chipBg.copy(alpha = if (connection.isConnected) 1f else 0.6f))
                .padding(horizontal = 10.dp, vertical = 4.dp),
        ) {
            Text(
                if (connection.isConnected) "已连接" else "离线",
                style = MaterialTheme.typography.labelSmall,
                color = chipFg,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun ModeToggle(
    trackpadMode: Boolean,
    onKey: () -> Unit,
    onPad: () -> Unit,
    palette: RemotePalette,
) {
    val glass = LocalSkin.current != SettingsStore.Skin.CLASSIC
    val dark = LocalTvDarkTheme.current
    val density = LocalDensity.current
    // 滑动高亮：底色胶囊随选中项 spring 平移（宽度也按实测动画，与底部导航同语言）。
    // chip 保持 wrap-content 自适应宽度，不能等宽 weight（会把切换区拉满整行）
    var keyW by remember { mutableStateOf(0f) }
    var padW by remember { mutableStateOf(0f) }
    var rowH by remember { mutableStateOf(0f) }
    val gapPx = with(density) { 4.dp.toPx() }
    val offPx by animateFloatAsState(
        targetValue = if (trackpadMode) keyW + gapPx else 0f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 340f),
        label = "modeSlideOff",
    )
    val hiW by animateFloatAsState(
        targetValue = if (trackpadMode) padW else keyW,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 340f),
        label = "modeSlideW",
    )
    Surface(
        shape = RoundedCornerShape(50),
        color = palette.keyFill.copy(alpha = if (glass) 0.42f else 0.55f),
        border = if (glass) BorderStroke(0.5.dp, glassBorderColor()) else null,
    ) {
        Box(Modifier.padding(4.dp)) {
            if (keyW > 0f && padW > 0f && rowH > 0f) {
                Box(
                    Modifier
                        .align(Alignment.CenterStart)
                        .offset { IntOffset(offPx.roundToInt(), 0) }
                        .width(with(density) { hiW.toDp() })
                        .height(with(density) { rowH.toDp() })
                        .clip(RoundedCornerShape(50))
                        .background(
                            when {
                                glass -> MaterialTheme.colorScheme.primary
                                    .copy(alpha = if (dark) 0.30f else 0.20f)
                                else -> palette.okFill
                            }
                        )
                        .then(
                            if (glass) Modifier.border(
                                0.5.dp, glassBorderColor(), RoundedCornerShape(50)
                            ) else Modifier
                        )
                )
            }
            Row(
                Modifier.onGloballyPositioned {
                    rowH = it.size.height.toFloat()
                },
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                ModeChip(
                    "按键",
                    selected = !trackpadMode,
                    onClick = onKey,
                    fg = if (!trackpadMode && glass) MaterialTheme.colorScheme.primary else
                        if (!trackpadMode) palette.okGlyph else palette.label,
                    onWidth = { keyW = it },
                )
                ModeChip(
                    "触控板",
                    selected = trackpadMode,
                    onClick = onPad,
                    fg = if (trackpadMode && glass) MaterialTheme.colorScheme.primary else
                        if (trackpadMode) palette.okGlyph else palette.label,
                    onWidth = { padW = it },
                )
            }
        }
    }
}

@Composable
private fun ModeChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    fg: Color,
    onWidth: (Float) -> Unit,
) {
    // 选中底色由 ModeToggle 的滑动高亮承担，chip 本身只管文字、点击区与宽度上报
    Box(
        Modifier
            .onGloballyPositioned { onWidth(it.size.width.toFloat()) }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            // HIG accessibility：原 vertical 5dp + labelMedium 约 26dp，低于 44pt 目标。
            .padding(horizontal = 20.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelMedium, color = fg, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun QuickRow(
    vm: TvViewModel,
    enabled: Boolean,
    muted: Boolean?,
    palette: RemotePalette,
) {
    val muteActive = muted == true
    val muteUnknown = muted == null
    val muteContainer = when {
        muteActive -> TvColors.danger.copy(alpha = 0.18f)
        muteUnknown -> palette.keyFill.copy(alpha = 0.45f)
        else -> palette.keyFill
    }
    val muteContent = when {
        muteActive -> TvColors.danger
        muteUnknown -> palette.keyGlyph.copy(alpha = 0.5f)
        else -> palette.keyGlyph
    }
    val muteLabel = when {
        muteActive -> "已静音"
        muteUnknown -> "静音?"
        else -> "静音"
    }
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        PowerButton(vm = vm, palette = palette)
        LabeledKey(
            label = muteLabel, enabled = enabled, palette = palette,
            container = muteContainer,
            contentColor = muteContent,
            pressColor = if (muteActive) TvColors.danger else palette.keyFillPressed,
            onPress = { vm.toggleMute() },
        ) { MuteIcon(muted = muteActive, tint = muteContent, modifier = Modifier.size(24.dp)) }
        LabeledKey(
            label = "音量−", enabled = enabled, palette = palette,
            pressColor = palette.keyFillPressed,
            onPress = { vm.adjustVolume(up = false) },
            contentColor = palette.keyGlyph,
        ) { Text("−", style = MaterialTheme.typography.headlineSmall, color = palette.keyGlyph) }
        LabeledKey(
            label = "音量＋", enabled = enabled, palette = palette,
            pressColor = palette.keyFillPressed,
            onPress = { vm.adjustVolume(up = true) },
            contentColor = palette.keyGlyph,
        ) { Text("＋", style = MaterialTheme.typography.headlineSmall, color = palette.keyGlyph) }
    }
}

@Composable
private fun VolumeBar(
    vol: Int?,
    max: Int?,
    muted: Boolean?,
    enabled: Boolean,
    palette: RemotePalette,
) {
    var trackW by remember { mutableStateOf(1) }
    val ratio = if (vol != null && max != null && max > 0) (vol.toFloat() / max).coerceIn(0f, 1f) else 0f
    val thumbAlpha = if (enabled) 1f else 0.4f

    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            vol?.toString() ?: "--",
            style = MaterialTheme.typography.labelMedium,
            color = palette.sub,
            textAlign = TextAlign.End,
            modifier = Modifier.width(30.dp),
        )
        Spacer(Modifier.width(12.dp))
        Box(
            Modifier
                .weight(1f)
                .height(28.dp)
                .onSizeChanged { trackW = it.width },
            contentAlignment = Alignment.CenterStart,
        ) {
            // 轨道
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(palette.keyFill),
            )
            // 已填充
            Box(
                Modifier
                    .width((trackW * ratio).dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(palette.keyGlyph.copy(alpha = 0.45f * thumbAlpha)),
            )
            // 滑块圆点（对标参考图白色圆点）
            Box(
                Modifier
                    .offset { IntOffset(((trackW - 12) * ratio).toInt(), 0) }
                    .size(12.dp)
                    .clip(CircleShape)
                    .background((if (muted == true) TvColors.danger else palette.keyGlyph).copy(alpha = thumbAlpha)),
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(
            max?.toString() ?: "--",
            style = MaterialTheme.typography.labelMedium,
            color = palette.sub,
            modifier = Modifier.width(30.dp),
        )
    }
}

/**
 * 方向键盘：对标参考图的大圆方向盘，但方向键放大为带方向箭头的完整热区。
 * - 外圈仅一道极淡描边，与面板融为一体；中央 OK 略亮；
 * - 上/下/左/右为放大的圆形热区 + 自绘方向箭头（清晰且易点），各自仍是完整可点区域。
 */
@Composable
private fun DPad(vm: TvViewModel, enabled: Boolean, palette: RemotePalette, diameter: Dp = 216.dp) {
    // 单屏布局：整盘随可用高度缩放，内部热区按直径比例同步缩小
    val keySize = (diameter.value * 0.24f).toInt()
    val okSize = (diameter.value * 0.32f).toInt()
    val arrowSize = diameter * 0.10f
    Box(
        Modifier
            .size(diameter)
            .clip(CircleShape)
            .background(palette.panel)
            .border(1.dp, palette.hairline, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        // 上
        Box(Modifier.align(Alignment.TopCenter).padding(top = 8.dp)) {
            RepeatKeyButton(
                vm, TvKey.DPAD_UP, enabled, palette, size = keySize,
                container = Color.Transparent, contentColor = palette.keyGlyph,
            ) { ArrowGlyph(Direction.UP, palette.keyGlyph, Modifier.size(arrowSize)) }
        }
        // 下
        Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp)) {
            RepeatKeyButton(
                vm, TvKey.DPAD_DOWN, enabled, palette, size = keySize,
                container = Color.Transparent, contentColor = palette.keyGlyph,
            ) { ArrowGlyph(Direction.DOWN, palette.keyGlyph, Modifier.size(arrowSize)) }
        }
        // 左
        Box(Modifier.align(Alignment.CenterStart).padding(start = 8.dp)) {
            RepeatKeyButton(
                vm, TvKey.DPAD_LEFT, enabled, palette, size = keySize,
                container = Color.Transparent, contentColor = palette.keyGlyph,
            ) { ArrowGlyph(Direction.LEFT, palette.keyGlyph, Modifier.size(arrowSize)) }
        }
        // 右
        Box(Modifier.align(Alignment.CenterEnd).padding(end = 8.dp)) {
            RepeatKeyButton(
                vm, TvKey.DPAD_RIGHT, enabled, palette, size = keySize,
                container = Color.Transparent, contentColor = palette.keyGlyph,
            ) { ArrowGlyph(Direction.RIGHT, palette.keyGlyph, Modifier.size(arrowSize)) }
        }
        // 中央 OK
        RoundButton(
            onPress = { vm.sendKey(TvKey.DPAD_CENTER) },
            enabled = enabled,
            size = okSize,
            container = palette.okFill,
            contentColor = palette.okGlyph,
            pressColor = palette.keyFillPressed,
        ) {
            Text("OK", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
    }
}

private enum class Direction { UP, DOWN, LEFT, RIGHT }

/** 自绘方向箭头（三角形）：icons-core 无 Navigation 箭头系列，Canvas 自绘，可随方向键放大 */
@Composable
private fun ArrowGlyph(direction: Direction, tint: Color, modifier: Modifier = Modifier) {
    androidx.compose.foundation.Canvas(modifier = modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val s = size.minDimension
        val p = androidx.compose.ui.graphics.Path()
        when (direction) {
            Direction.UP -> { p.moveTo(cx, cy - s * 0.34f); p.lineTo(cx - s * 0.32f, cy + s * 0.20f); p.lineTo(cx + s * 0.32f, cy + s * 0.20f) }
            Direction.DOWN -> { p.moveTo(cx, cy + s * 0.34f); p.lineTo(cx - s * 0.32f, cy - s * 0.20f); p.lineTo(cx + s * 0.32f, cy - s * 0.20f) }
            Direction.LEFT -> { p.moveTo(cx - s * 0.34f, cy); p.lineTo(cx + s * 0.20f, cy - s * 0.32f); p.lineTo(cx + s * 0.20f, cy + s * 0.32f) }
            Direction.RIGHT -> { p.moveTo(cx + s * 0.34f, cy); p.lineTo(cx - s * 0.20f, cy - s * 0.32f); p.lineTo(cx - s * 0.20f, cy + s * 0.32f) }
        }
        p.close()
        drawPath(p, tint)
    }
}

@Composable
private fun BottomRow(vm: TvViewModel, enabled: Boolean, palette: RemotePalette) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // 主页（圆）
        RoundButton(
            onPress = { vm.sendKey(TvKey.HOME) },
            enabled = enabled,
            size = 48,
            container = palette.keyFill,
            contentColor = palette.keyGlyph,
            pressColor = palette.keyFillPressed,
        ) { Icon(Icons.Default.Home, "主页", tint = palette.keyGlyph, modifier = Modifier.size(24.dp)) }
        // 返回（宽胶囊，对标参考图长条返回键）
        PillButton(
            text = "返回",
            onClick = { vm.sendKey(TvKey.BACK) },
            enabled = enabled,
            modifier = Modifier.weight(1f),
        )
        // 菜单（圆）
        RoundButton(
            onPress = { vm.sendKey(TvKey.MENU) },
            enabled = enabled,
            size = 48,
            container = palette.keyFill,
            contentColor = palette.keyGlyph,
            pressColor = palette.keyFillPressed,
        ) { Icon(Icons.Default.Menu, "菜单", tint = palette.keyGlyph, modifier = Modifier.size(24.dp)) }
    }
}

/**
 * 底部语音长条（对标原版遥控页最底「长按说出你想看」通栏按钮）。
 *
 * 完整复刻原版语音链路（t8.a VoiceManager）：
 * 按住 → 申请 RECORD_AUDIO 权限 → 经 TCP:6093 把手机麦克风 16k/stereo/PCM16 实时推给电视
 * → 电视端小爱识别执行；松手停止。不依赖小米私有 UDT 库（已逆向确认 6093 实为 TCP+私有包头）。
 */
@Composable
private fun VoiceBar(vm: TvViewModel, enabled: Boolean, palette: RemotePalette) {
    val context = LocalContext.current
    val vibrator = remember { context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator }
    fun buzz() = runCatching { vibrator?.vibrate(35) }

    val conn by vm.connection.collectAsState()
    val host = conn.device?.host

    var hasRecord by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED,
        )
    }
    val recordLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        // 权限弹窗是异步的，用户此刻并不在「按住」状态，故此处仅记录授权结果，
        // 真正开始录音由用户下一次长按触发（避免无人松手导致录音停不下来）。
        hasRecord = granted
    }

    var pressing by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(if (pressing) palette.keyFillPressed else palette.keyFill)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    if (!enabled || host.isNullOrBlank()) return@awaitEachGesture
                    if (!hasRecord) {
                        recordLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        return@awaitEachGesture
                    }
                    vm.startVoice()
                    pressing = true
                    buzz()
                    var released = false
                    while (!released) {
                        val e = awaitPointerEvent()
                        if (e.changes.firstOrNull { it.id == down.id }?.pressed != true) released = true
                    }
                    pressing = false
                    vm.stopVoice()
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            Modifier.padding(start = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 小爱三色标志（橙/蓝/青）近似
            Row(Modifier.width(34.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(16.dp).clip(CircleShape).background(Color(0xFFFF6700)))
                Box(Modifier.size(16.dp).offset(x = (-6).dp).clip(CircleShape).background(Color(0xFF2E9BFF)))
                Box(Modifier.size(16.dp).offset(x = (-12).dp).clip(CircleShape).background(Color(0xFF1AD0B3)))
            }
            Text(
                if (!hasRecord) "长按授权麦克风后说话" else "长按说出你想看",
                color = palette.label,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
/** 支持长按连发的按键（中性按压态） */
private fun RepeatKeyButton(
    vm: TvViewModel,
    keyCode: Int,
    enabled: Boolean,
    palette: RemotePalette,
    size: Int = 62,
    container: Color,
    contentColor: Color,
    content: @Composable () -> Unit,
) {
    RoundButton(
        onPress = { vm.startKeyRepeat(keyCode) },
        onRelease = { vm.stopKeyRepeat() },
        enabled = enabled,
        size = size,
        container = container,
        contentColor = contentColor,
        pressColor = palette.keyFillPressed,
        content = content,
    )
}

/** 圆形按键 + 下方细微文字标签 */
@Composable
private fun LabeledKey(
    label: String,
    enabled: Boolean,
    palette: RemotePalette,
    onPress: () -> Unit,
    pressColor: Color = MaterialTheme.colorScheme.primary,
    contentColor: Color,
    container: Color = palette.keyFill,
    content: @Composable () -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        RoundButton(
            onPress = onPress,
            enabled = enabled,
            size = 50,
            container = container,
            contentColor = contentColor,
            pressColor = pressColor,
        ) { content() }
        Spacer(Modifier.height(2.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = palette.label)
    }
}

/**
 * 单电源按钮（对齐原版 `MiboxRCActivity.java:621` 唯一按钮绑定 + `class m` 内部分流）。
 *
 * 原版只有一个电源键：未连接 → powerOn() 四路唤醒（红外第一）+ 后台 reconnectDevice(30)；
 * 已连接 → p(26) 注入 POWER 切换屏。按钮本身没有状态文案、没有「开机中」中间态、不禁用。
 *
 * 分流下沉到仓库层 power()，由 :6095 主控服务探活实时决定：通 → UDT 注入 POWER 关机；
 * 不通 → 红外开机码唤醒（v1.8.26 真机实证唯一生效路径），红外不可用才兜底 WOL/BLE/SPP。
 *
 * 按钮本体直接显示这个状态：已开机=亮红实心、未开机=中性灰。状态由电视端维护、低频探活跟随，
 * 不用本地记账、不显示「开机中」中间态、不禁用、不要求用户等待。3s 遮罩仅防连点「开了又关」；
 * 唤醒没生效时只给「没对准？」轻提示，用户对准后随时可以再按。
 */
@Composable
private fun PowerButton(vm: TvViewModel, palette: RemotePalette) {
    val context = LocalContext.current
    // 蓝牙权限只影响红外失败后的 BLE/SPP 兜底；红外（主力）无需任何运行时权限。
    // 非阻塞申请：不得用权限弹窗挡住电源键。
    val btPerms = if (Build.VERSION.SDK_INT >= 31) listOf(
        Manifest.permission.BLUETOOTH_ADVERTISE,
        Manifest.permission.BLUETOOTH_CONNECT,
        Manifest.permission.BLUETOOTH_SCAN,
    ) else emptyList()
    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { /* 权限结果仅影响后续兜底路径；本轮电源键已发出，不重复发送 */ }

    fun firePower() {
        // 单按钮：按下瞬间由仓库层分流（注入 POWER / 红外切换 / 兜底唤醒）
        vm.power()
        if (btPerms.isNotEmpty() && btPerms.any {
                ContextCompat.checkSelfPermission(context, it) != android.content.pm.PackageManager.PERMISSION_GRANTED
            }
        ) {
            permLauncher.launch(btPerms.toTypedArray())
        }
    }

    // 按钮颜色由 :6095 实时状态驱动：亮红=已开机（点按关机）、中性灰=未开机（点按唤醒）。
    // 刻意不用 online 绿，避免与 RemoteHeader 的「连接在线」混淆 —— 连接不等于开机。
    val alive by vm.controlAlive.collectAsState()
    var hintText by remember { mutableStateOf<String?>(null) }

    // 冷却状态只服务这一枚按钮：倒计时遮罩就地盖在圆钮上，不弹窗、不压暗整页。
    val cooldownUntil by vm.powerCooldownUntil.collectAsState()
    var remainingMs by remember { mutableStateOf(0L) }
    var shakeKey by remember { mutableStateOf(0) }
    var shakeHint by remember { mutableStateOf(false) }
    val shakeX = remember { Animatable(0f) }

    LaunchedEffect(cooldownUntil) {
        while (cooldownUntil > System.currentTimeMillis()) {
            remainingMs = cooldownUntil - System.currentTimeMillis()
            delay(80L)
        }
        remainingMs = 0L
        shakeHint = false
    }
    LaunchedEffect(shakeKey) {
        if (shakeKey == 0) return@LaunchedEffect
        repeat(3) { i ->
            shakeX.animateTo(if (i % 2 == 0) 8f else -8f, tween(45))
            shakeX.animateTo(0f, tween(45))
        }
    }
    LaunchedEffect(Unit) {
        vm.powerTapEvent.collect { result ->
            when (result) {
                PowerTapResult.COOLDOWN -> {
                    shakeHint = true
                    shakeKey++
                }
                PowerTapResult.FIRED, PowerTapResult.FAILED -> shakeHint = false
            }
        }
    }
    // 唤醒没生效：只在标签位给一句短提示，5s 后自动消失。按钮全程可点、不锁、不等待。
    LaunchedEffect(Unit) {
        vm.powerHint.collect {
            hintText = it
            delay(5_000L)
            hintText = null
        }
    }

    // 三态配色：true=已开机（亮红实心）/ false=未开机（中性灰）/ null=尚未探到（沿用淡红）
    val container = when (alive) {
        true -> TvColors.danger
        false -> palette.keyFill
        null -> TvColors.danger.copy(alpha = 0.16f)
    }
    val glyph = when (alive) {
        true -> Color.White
        false -> TvColors.danger.copy(alpha = 0.8f)
        null -> TvColors.danger
    }
    val border = when (alive) {
        true -> TvColors.danger
        false -> palette.hairline
        null -> TvColors.danger.copy(alpha = 0.4f)
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(48.dp)
                .offset(x = shakeX.value.dp),
            contentAlignment = Alignment.Center,
        ) {
            RoundButton(
                onPress = {},
                onRelease = { firePower() },
                enabled = true,
                size = 48,
                container = container,
                contentColor = glyph,
                borderColor = border,
                pressColor = TvColors.danger,
            ) { PowerIcon(tint = glyph, modifier = Modifier.size(24.dp)) }

            if (remainingMs > 0L) {
                PowerCooldownMask(remainingMs = remainingMs, onClick = { firePower() })
            }
        }
        Spacer(Modifier.height(2.dp))
        // 冷却/忽略提示直接占用原来的「电源」标签位，不额外弹层
        Text(
            text = when {
                shakeHint -> "3s 内忽略"
                remainingMs > 0L -> "已发送 ${ceil(remainingMs / 1000f).toInt().coerceAtLeast(1)}s"
                hintText != null -> hintText!!
                else -> "电源"
            },
            style = MaterialTheme.typography.labelSmall,
            color = if (shakeHint || hintText != null) TvColors.danger else palette.label,
        )
    }
}

/** 自绘静音图标：喇叭 + 声波（未静音）/ 喇叭 + 叉（已静音）。icons-core 无 Volume 系列，Canvas 自绘 */
@Composable
private fun MuteIcon(muted: Boolean, tint: Color, modifier: Modifier = Modifier) {
    androidx.compose.foundation.Canvas(modifier = modifier) {
        val u = size.minDimension / 24f
        fun o(x: Float, y: Float) = androidx.compose.ui.geometry.Offset(x * u, y * u)
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(
            width = 1.9f * u,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
            join = androidx.compose.ui.graphics.StrokeJoin.Round,
        )
        val body = androidx.compose.ui.graphics.Path().apply {
            moveTo(o(4f, 9.6f).x, o(4f, 9.6f).y)
            lineTo(o(7.5f, 9.6f).x, o(7.5f, 9.6f).y)
            lineTo(o(12f, 5.4f).x, o(12f, 5.4f).y)
            lineTo(o(12f, 18.6f).x, o(12f, 18.6f).y)
            lineTo(o(7.5f, 14.4f).x, o(7.5f, 14.4f).y)
            lineTo(o(4f, 14.4f).x, o(4f, 14.4f).y)
            close()
        }
        drawPath(body, tint)
        if (!muted) {
            listOf(3.2f, 5.8f).forEach { r ->
                drawArc(
                    color = tint,
                    startAngle = -48f,
                    sweepAngle = 96f,
                    useCenter = false,
                    topLeft = o(12.4f - r, 12f - r),
                    size = androidx.compose.ui.geometry.Size(2f * r * u, 2f * r * u),
                    style = stroke,
                )
            }
        } else {
            drawLine(tint, o(15.2f, 9.4f), o(20.2f, 14.6f), strokeWidth = 1.9f * u, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            drawLine(tint, o(20.2f, 9.4f), o(15.2f, 14.6f), strokeWidth = 1.9f * u, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        }
    }
}

/** 自绘电源图标：顶部缺口圆环 + 竖线（icons-core 无 PowerSettingsNew） */
@Composable
private fun PowerIcon(tint: Color, modifier: Modifier = Modifier) {
    androidx.compose.foundation.Canvas(modifier = modifier) {
        val stroke = size.minDimension * 0.115f
        val cx = size.width / 2f
        val r = (size.minDimension - stroke) / 2f
        val arcStyle = androidx.compose.ui.graphics.drawscope.Stroke(
            width = stroke,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
        drawArc(
            color = tint,
            startAngle = -50f,
            sweepAngle = 280f,
            useCenter = false,
            topLeft = androidx.compose.ui.geometry.Offset(cx - r, size.height / 2f - r),
            size = androidx.compose.ui.geometry.Size(r * 2f, r * 2f),
            style = arcStyle,
        )
        drawLine(
            color = tint,
            start = androidx.compose.ui.geometry.Offset(cx, stroke * 0.4f),
            end = androidx.compose.ui.geometry.Offset(cx, size.height * 0.52f),
            strokeWidth = stroke,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
    }
}

/**
 * 触控板（手势模式，对齐原版 TrackPad / GesturePad 默认行为，而非绝对坐标指针）：
 * - 手指滑动超过阈值 → 发对应方向键（DPAD_LEFT/RIGHT/UP/DOWN）；每越过一次阈值再补发一次，
 *   于是「滑得越远方向键发得越多」，与物理遥控方向键一致。
 * - 轻点（未越过阈值即抬起） → 发确认键 DPAD_CENTER。
 * - 每次手势都触发手机震动反馈（原版全局按键震动；触控板每滑一下都发方向键，于是每次都有震动提示）。
 *
 * 为什么不用绝对坐标指针：原版小米电视助手主遥控页的触控板默认就是「手势→方向键」，
 * 电视端按 DPAD 导航，侧边栏/焦点天然联动；绝对坐标指针会令电视进入 touch mode、清掉焦点高亮，
 * 表现为「不知焦点在哪、侧边栏不联动」。这也是此前触摸「能滑动但焦点对不上」的根因。
 *
 * 注：原版还有可切换的「鼠标模式」（UDT dxdy 相对位移，Mousepad），属进阶模式，本期不做。
 */
@Composable
private fun Trackpad(enabled: Boolean, vm: TvViewModel, palette: RemotePalette, height: Dp = 200.dp) {
    val context = LocalContext.current
    val vibrator = remember { context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator }
    // 触控板手势震动反馈（对齐原版：每滑一下/轻点都有震动）。
    // 即便已声明 VIBRATE 权限，个别 ROM 仍可能抛异常，这里兜底吞掉避免闪退。
    fun buzz() = runCatching { vibrator?.vibrate(35) }
    var boxSize by remember { mutableStateOf(Offset(1f, 1f)) }
    // 用 updated state 而非 pointerInput(enabled) 作 key：连接态变化不会打断进行中的手势
    val enabledNow by rememberUpdatedState(enabled)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(16.dp))
            .background(palette.keyFill)
            .onSizeChanged { boxSize = Offset(it.width.toFloat(), it.height.toFloat()) }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    if (!enabledNow) return@awaitEachGesture

                    var refX = down.position.x
                    var refY = down.position.y
                    var firedDir = false
                    // 一次手势只震动一次：首次识别到方向或轻点时 buzz，之后不再嗡嗡
                    var buzzed = false
                    val thrX = boxSize.x.coerceAtLeast(1f) * GESTURE_THRESHOLD_RATIO
                    val thrY = boxSize.y.coerceAtLeast(1f) * GESTURE_THRESHOLD_RATIO

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            change.consume()
                            break
                        }
                        val dx = change.position.x - refX
                        val dy = change.position.y - refY
                        if (abs(dx) > thrX || abs(dy) > thrY) {
                            val key = if (abs(dx) > abs(dy)) {
                                if (dx > 0) TvKey.DPAD_RIGHT else TvKey.DPAD_LEFT
                            } else {
                                if (dy > 0) TvKey.DPAD_DOWN else TvKey.DPAD_UP
                            }
                            vm.sendKey(key)
                            if (!buzzed) { buzz(); buzzed = true }
                            // 越过阈值后重置基准点，继续滑动可连续发方向键
                            refX = change.position.x
                            refY = change.position.y
                            firedDir = true
                        }
                        change.consume()
                    }

                    // 全程未越过阈值 = 轻点，发确认键
                    if (!firedDir) {
                        vm.sendKey(TvKey.DPAD_CENTER)
                        buzz()
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(palette.keyGlyph.copy(alpha = 0.6f))
            )
            Spacer(Modifier.height(8.dp))
            Text(
                if (enabled) "滑动操控 · 轻点确认" else "未连接",
                style = MaterialTheme.typography.bodySmall,
                color = palette.label,
            )
        }
    }
}
