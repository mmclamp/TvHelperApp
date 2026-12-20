package com.tvhelper.app.ui.theme

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.tvhelper.app.data.SettingsStore

/**
 * 玻璃外观风格的氛围背景：强调色光斑 + 斜向氛围渐变。
 *
 * 设计依据（复刻澎湃 M3 / iOS 液态玻璃的关键取舍）：
 * - Compose 没有 backdrop-filter，无法对「卡片背后实时内容」做模糊；
 *   玻璃质感改由「半透明容器 + 背景光斑 + 高光描边」三层合成。
 * - 模糊只施加在 App 自绘的光斑层上：Modifier.blur() 基于 RenderEffect，
 *   API 31+ 生效；低版本光斑本就是径向渐变，仅少了柔化，观感可接受（自动降级）。
 * - 切勿把 renderEffect 挂在卡片自身的 graphicsLayer 上——那会把卡片里的
 *   文字一起模糊（原文方案的错误用法）。
 */
@Composable
fun TvBackdrop(modifier: Modifier = Modifier) {
    val skin = LocalSkin.current
    if (skin == SettingsStore.Skin.CLASSIC) return

    val dark = LocalTvDarkTheme.current
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val tertiary = MaterialTheme.colorScheme.tertiary

    // 两种玻璃拉开差距：澎湃玻璃光斑淡雅克制（磨砂底更实，靠卡片质感说话）；
    // 液态玻璃光斑浓郁饱满（彩色玻璃底 + rim 描边，背景色彩是主角）
    val blobAlpha = if (skin == SettingsStore.Skin.LIQUID_GLASS) 0.42f else 0.13f
    val washAlpha = if (skin == SettingsStore.Skin.LIQUID_GLASS) {
        if (dark) 0.12f else 0.16f
    } else 0.05f

    // RenderEffect 模糊：API 31+；低版本自动降级（渐变本身已柔）
    val blurModifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        Modifier.blur(90.dp)
    } else Modifier

    Box(modifier.fillMaxSize()) {
        // 顶部主色氛围渐变 + 底部次色渐变，双端都给浅色模式提供色彩支撑
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to primary.copy(alpha = washAlpha),
                        0.55f to Color.Transparent,
                        1f to secondary.copy(alpha = washAlpha * 0.8f),
                    )
                )
        )
        // 主色光斑：右上
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .offset(x = 70.dp, y = (-50).dp)
                .size(300.dp)
                .then(blurModifier)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        listOf(primary.copy(alpha = blobAlpha), Color.Transparent)
                    )
                )
        )
        // 次色光斑：左下
        Box(
            Modifier
                .align(Alignment.BottomStart)
                .offset(x = (-60).dp, y = 120.dp)
                .size(360.dp)
                .then(blurModifier)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        listOf(secondary.copy(alpha = blobAlpha * 0.8f), Color.Transparent)
                    )
                )
        )
        if (skin == SettingsStore.Skin.LIQUID_GLASS) {
            // 液态玻璃专属：第三、第四颗光斑（三色系 + 主色呼应），
            // 让「液态彩色玻璃」与澎湃磨砂拉开决定性差距
            Box(
                Modifier
                    .align(Alignment.Center)
                    .offset(x = 130.dp, y = 40.dp)
                    .size(220.dp)
                    .then(blurModifier)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            listOf(tertiary.copy(alpha = blobAlpha * 0.7f), Color.Transparent)
                        )
                    )
            )
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = 40.dp, y = (-80).dp)
                    .size(280.dp)
                    .then(blurModifier)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            listOf(primary.copy(alpha = blobAlpha * 0.6f), Color.Transparent)
                        )
                    )
            )
        }
    }
}
