package com.tvhelper.app.ui.common

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tvhelper.app.data.SettingsStore
import com.tvhelper.app.ui.theme.LocalSkin
import com.tvhelper.app.ui.theme.LocalTvDarkTheme
import com.tvhelper.app.ui.theme.TvColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 统一卡片容器：经典 = Material Surface；玻璃风格 = 半透明 + 高光 + 描边 */
@Composable
fun TvCard(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable () -> Unit,
) {
    when (LocalSkin.current) {
        SettingsStore.Skin.CLASSIC -> Surface(
            modifier = modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
        ) {
            Box(Modifier.padding(contentPadding)) { content() }
        }
        else -> GlassCardContainer(
            modifier = modifier,
            contentPadding = contentPadding,
            content = content,
        )
    }
}

/**
 * 玻璃卡片容器（澎湃玻璃 / 液态玻璃共用，参数按风格区分）。
 *
 * 结构：clip(圆角) → 半透明底色 → 斜向高光渐变 → 细亮描边 → 内容。
 * 刻意不在这里挂 graphicsLayer.renderEffect：Compose 的 RenderEffect 作用于
 * 本层全部绘制内容，会把文字一起模糊；背景景深由 TvBackdrop 承担。
 */
@Composable
private fun GlassCardContainer(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues,
    content: @Composable () -> Unit,
) {
    val skin = LocalSkin.current
    val dark = LocalTvDarkTheme.current
    val liquid = skin == SettingsStore.Skin.LIQUID_GLASS

    // 澎湃玻璃 = 柔和磨砂：底色更实、白描边、高光弱（HyperOS 卡片观感）；
    // 液态玻璃 = 彩色玻璃：底色掺入强调色（lerp）、强调色 rim 描边、高光强（iOS 26 观感）
    val shape = RoundedCornerShape(if (liquid) 28.dp else 22.dp)
    val primary = MaterialTheme.colorScheme.primary
    val base = when {
        liquid && dark -> lerp(Color(0xFF1B2028), primary, 0.30f).copy(alpha = 0.42f)
        liquid -> lerp(Color.White, primary, 0.16f).copy(alpha = 0.44f)
        dark -> Color(0xFF2C3038).copy(alpha = 0.80f)
        else -> Color.White.copy(alpha = 0.82f)
    }
    // 斜向高光：模拟玻璃反光；液态玻璃明显更亮
    val highlightAlpha = if (liquid) (if (dark) 0.22f else 0.50f) else (if (dark) 0.08f else 0.20f)
    val highlight = Brush.linearGradient(
        0f to Color.White.copy(alpha = highlightAlpha),
        0.55f to Color.White.copy(alpha = highlightAlpha * 0.25f),
        1f to Color.Transparent,
    )
    // 描边：液态玻璃用强调色 rim（彩色边缘是它最标志性的特征）；
    // 澎湃玻璃保持白/outline 细描边
    val borderColor = when {
        liquid -> primary.copy(alpha = if (dark) 0.55f else 0.40f)
        dark -> Color.White.copy(alpha = 0.14f)
        else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
    }
    val borderWidth = if (liquid) 1.dp else 0.5.dp

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(base, shape)
            .background(highlight, shape)
            .border(borderWidth, borderColor, shape)
            .padding(contentPadding)
    ) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
            content()
        }
    }
}

/**
 * 玻璃风格下列表容器（应用行 / 快捷块 / 设备卡）的半透明底色。
 * 经典模式返回 null，调用方回落到不透明 surface。
 */
@Composable
fun glassSurfaceColor(): Color? {
    val skin = LocalSkin.current
    if (skin == SettingsStore.Skin.CLASSIC) return null
    val dark = LocalTvDarkTheme.current
    val liquid = skin == SettingsStore.Skin.LIQUID_GLASS
    return when {
        liquid && dark -> Color(0xFF23262C).copy(alpha = 0.40f)
        liquid -> Color.White.copy(alpha = 0.55f)
        dark -> Color(0xFF2C3038).copy(alpha = 0.68f)
        else -> Color.White.copy(alpha = 0.72f)
    }
}

/** 玻璃容器的细亮描边色（与 GlassCardContainer 同源） */
@Composable
fun glassBorderColor(): Color {
    val dark = LocalTvDarkTheme.current
    val liquid = LocalSkin.current == SettingsStore.Skin.LIQUID_GLASS
    return if (dark) Color.White.copy(alpha = if (liquid) 0.22f else 0.14f)
    else MaterialTheme.colorScheme.outline.copy(alpha = if (liquid) 0.32f else 0.25f)
}

/** 页面根背景：玻璃模式透明（透出 TvBackdrop 光斑），经典模式实色 */
@Composable
fun pageBackground(): Color =
    if (LocalSkin.current == SettingsStore.Skin.CLASSIC) MaterialTheme.colorScheme.background
    else Color.Transparent

@Composable
fun SectionTitle(text: String, trailing: (@Composable () -> Unit)? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f),
        )
        trailing?.invoke()
    }
}

@Composable
fun StatusDot(online: Boolean, size: Int = 9) {
    val color by animateColorAsState(
        targetValue = if (online) TvColors.online else TvColors.offline,
        label = "statusDot",
    )
    Box(
        Modifier
            .size(size.dp)
            .clip(CircleShape)
            .background(color)
    )
}

@Composable
fun LabeledValue(
    label: String,
    value: String,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(84.dp),
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            color = valueColor,
        )
    }
}

/**
 * 圆形遥控按键。
 *
 * 标准 Android 按钮语义：**手指滑出按钮区域即取消**。
 * - 短按：抬起时手指仍在区域内才回调 [onPress]，随后回调 [onRelease]（普通按钮无操作）
 * - 长按（系统长按阈值后）：提前回调 [onPress] 启动连发（方向键场景首键+连发），
 *   手势结束时回调 [onRelease] 停止连发（含滑出取消的情形）
 * - 按住后未达长按阈值就滑出：什么都不发，完全取消
 */
@Composable
fun RoundButton(
    onPress: () -> Unit,
    onRelease: () -> Unit = {},
    size: Int = 62,
    container: Color = MaterialTheme.colorScheme.surfaceVariant,
    contentColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    borderColor: Color? = null,
    enabled: Boolean = true,
    pressColor: Color = MaterialTheme.colorScheme.primary,
    content: @Composable () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val bg by animateColorAsState(
        targetValue = when {
            !enabled -> container.copy(alpha = 0.4f)
            pressed -> pressColor.copy(alpha = 0.26f)
            else -> container
        },
        label = "roundBg",
    )
    // 按压缩放反馈：按下去明显缩小 + 变色，松手回弹
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.88f else 1f,
        label = "roundScale",
    )
    Box(
        modifier = Modifier
            .size(size.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(bg)
            .then(
                if (borderColor != null) Modifier.border(1.dp, borderColor, CircleShape) else Modifier
            )
            // 触摸波纹：跟随手指落点，在圆形边界内扩散
            .indication(interaction, ripple(bounded = true))
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures(
                    onPress = {
                        // 按下即震：实测 ColorOS 对抬起后才触发的震动不可靠（快迷点击感觉不到）。
                        // 这里只承担「摸到键」的手感；动作本身仍是滑出取消、抬起在区内才响应。
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        val press = PressInteraction.Press(it)
                        scope.launch { interaction.emit(press) }
                        // 长按定时器：到系统长按阈值仍未松手则启动连发（onPress=发首键+连发）
                        var longPressStarted = false
                        val repeatJob = scope.launch {
                            delay(viewConfiguration.longPressTimeoutMillis)
                            longPressStarted = true
                            onPress()
                        }
                        // tryAwaitRelease：区内正常抬起返回 true；手指滑出/手势被取消返回 false
                        val released = tryAwaitRelease()
                        repeatJob.cancel()
                        scope.launch { interaction.emit(PressInteraction.Release(press)) }
                        when {
                            // 连发已启动：停连发（区内抬起和滑出都要停）
                            longPressStarted -> onRelease()
                            // 短按且在区域内：响应一次；对连发按钮=发一键立即停
                            released -> { onPress(); onRelease() }
                            // else：滑出取消，不响应
                        }
                    }
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(
            LocalContentColor provides if (enabled) contentColor else contentColor.copy(alpha = 0.4f)
        ) { content() }
    }
}

/** 胶囊型文字按键（带按压缩放 + 变色反馈） */
@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val bg = when {
        !enabled -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        pressed -> MaterialTheme.colorScheme.primary.copy(alpha = 0.26f)
        selected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val fg = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
        pressed || selected -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val scale by animateFloatAsState(if (pressed) 0.94f else 1f, label = "pillScale")
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)  // Material 最低触控目标，一处修复全 App 胶囊按钮
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(50))
            .background(bg)
            .clickable(
                interactionSource = interaction,
                indication = ripple(bounded = true),
                enabled = enabled,
            ) { onClick() }
            .padding(horizontal = 16.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = fg, fontWeight = if (pressed) FontWeight.SemiBold else FontWeight.Medium)
    }
}

@Composable
fun EmptyHint(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 22.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
