package com.tvhelper.app.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.tvhelper.app.data.SettingsStore

/**
 * 当前生效的深浅色模式，由 [TvHelperTheme] 按「设置项 > 跟随系统」解析后提供。
 *
 * 局部自定义调色板（如遥控页的 [com.tvhelper.app.ui.remote.RemoteScreen]）不依赖
 * MaterialTheme 色阶，但必须读取同一份解析结果；若各自调用 isSystemInDarkTheme()，
 * App 内切换主题时会出现「其它页面已变、遥控页仍停留旧模式」的失同步。
 */
val LocalTvDarkTheme = compositionLocalOf { false }

/** 当前生效的外观风格（经典 / 澎湃玻璃 / 液态玻璃），玻璃组件据此切换质感 */
val LocalSkin = compositionLocalOf { SettingsStore.Skin.CLASSIC }

// 品牌主色：深蓝 + 青（呼应电视屏幕与遥控器）
private val BrandBlue = Color(0xFF3D7EFF)
private val BrandCyan = Color(0xFF35C6E8)
private val BrandAmber = Color(0xFFFFB300)
private val BrandRed = Color(0xFFE5484D)
private val BrandGreen = Color(0xFF30A46C)

private val DarkScheme = darkColorScheme(
    primary = BrandBlue,
    // HIG accessibility: 深色主题亮强调色配白字对比度仅 1.79–3.91:1，全部低于 4.5:1。
    // 参照 Material 3 深色主题惯例：亮色主色配深色前景（各强调色实测均 ≥5.37:1）。
    onPrimary = Color(0xFF101418),
    primaryContainer = Color(0xFF1B2A4A),
    onPrimaryContainer = Color(0xFFCFE0FF),
    secondary = BrandCyan,
    onSecondary = Color(0xFF04202A),
    tertiary = BrandAmber,
    onTertiary = Color(0xFF2A1C00),
    background = Color(0xFF0E1116),
    onBackground = Color(0xFFE6E9EF),
    surface = Color(0xFF161A21),
    onSurface = Color(0xFFE6E9EF),
    surfaceVariant = Color(0xFF222833),
    onSurfaceVariant = Color(0xFFB9C0CC),
    outline = Color(0xFF39414F),
    error = BrandRed,
    onError = Color.White,
)

private val LightScheme = lightColorScheme(
    primary = Color(0xFF1F5FD8),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE6FF),
    onPrimaryContainer = Color(0xFF00174A),
    secondary = Color(0xFF0E7C99),
    onSecondary = Color.White,
    tertiary = Color(0xFF8A5A00),
    onTertiary = Color.White,
    background = Color(0xFFF7F9FC),
    onBackground = Color(0xFF1A1C1F),
    surface = Color.White,
    onSurface = Color(0xFF1A1C1F),
    surfaceVariant = Color(0xFFE6EAF2),
    onSurfaceVariant = Color(0xFF43474E),
    outline = Color(0xFFC3C8D2),
    error = Color(0xFFC0322F),
    onError = Color.White,
)

/**
 * 业务语义色。
 *
 * [online]/[offline]/[warn]/[danger] 是**图形色**（状态点、圆弧、图标），只需 3:1。
 * 但同一色值用作**文字**时门槛升至 4.5:1，淡色主题下 [warn](#FFB300 vs 白 1.79:1)、
 * [danger](#E5484D vs 白 3.91:1)、[online](#30A46C vs 白 3.16:1) 都会失败。
 * 以下 *Text 变体按当前主题取合规值：深色仍用亮色，浅色换深色阶，实测均 ≥4.5:1。
 */
object TvColors {
    val online = BrandGreen
    val offline = Color(0xFF8A9099)
    val warn = BrandAmber
    val danger = BrandRed

    /** 深 #30A46C on #161A21 = 5.53:1；浅 #1E7A50 on 白 = 5.31:1 */
    @Composable
    fun successText(): Color = if (MaterialTheme.colorScheme.background.luminance() < 0.5f)
        BrandGreen else Color(0xFF1E7A50)

    /** 深 #FFB300 on #0E1116 = 10.54:1；浅 #8A5A00 on 白 = 5.93:1 */
    @Composable
    fun warnText(): Color = if (MaterialTheme.colorScheme.background.luminance() < 0.5f)
        BrandAmber else Color(0xFF8A5A00)

    /** 深 #FF6B6F on #161A21 = 6.30:1；浅 #C0322F on 白 = 5.62:1 */
    @Composable
    fun dangerText(): Color = if (MaterialTheme.colorScheme.background.luminance() < 0.5f)
        Color(0xFFFF6B6F) else Color(0xFFC0322F)
}

/** 按强调色生成配色方案：替换 primary / primaryContainer 系列，其余沿用品牌基底 */
private fun accentScheme(dark: Boolean, accent: SettingsStore.AccentColor) = run {
    val base = if (dark) DarkScheme else LightScheme
    val primary = if (dark) Color(accent.dark) else Color(accent.light)
    // 琥珀亮度高，深色底上配白字对比不够，用深棕字
    // 深色主题前景色：亮强调色配白字对比度 1.79–3.91:1（HIG 要求 ≥4.5:1），
    // 故深色主题统一改用深色前景；琥珀最亮，用更深的棕色进一步拉开对比。
    val onPrimary = if (!dark) Color.White
    else if (accent == SettingsStore.AccentColor.AMBER) Color(0xFF1A1000)
    else Color(0xFF101418)
    base.copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = lerp(base.surface, primary, if (dark) 0.30f else 0.16f),
        onPrimaryContainer = lerp(primary, if (dark) Color.White else Color.Black, if (dark) 0.72f else 0.78f),
    )
}

/**
 * 在品牌配色之上叠加外观风格（质感层）。
 *
 * 玻璃风格的核心是「容器半透明」：surface / surfaceContainer* / surfaceVariant
 * 改为带 alpha 的颜色，配合 [TvBackdrop] 的模糊光斑背景与玻璃卡片的高光描边，
 * 让卡片透出背后有内容感的底色，形成玻璃观感。
 *
 * 注意：Compose 没有 backdrop-filter，玻璃卡片不做「背景实时模糊」；
 * 模糊只施加在 App 自绘的背景层上（见 TvBackdrop），卡片本身保持半透明分层。
 */
private fun skinScheme(base: ColorScheme, dark: Boolean, skin: SettingsStore.Skin): ColorScheme =
    when (skin) {
        SettingsStore.Skin.CLASSIC -> base
        SettingsStore.Skin.MIUIX -> base.copy(
            background = if (dark) Color(0xFF101318) else Color(0xFFF4F5F7),
            surface = (if (dark) Color(0xFF2C3038) else Color.White).copy(alpha = 0.74f),
            surfaceVariant = (if (dark) Color(0xFF2C3038) else Color.White).copy(alpha = 0.60f),
            surfaceContainerLowest = (if (dark) Color(0xFF23262C) else Color.White).copy(alpha = 0.55f),
            surfaceContainerLow = (if (dark) Color(0xFF272B32) else Color.White).copy(alpha = 0.62f),
            surfaceContainer = (if (dark) Color(0xFF2C3038) else Color.White).copy(alpha = 0.72f),
            surfaceContainerHigh = (if (dark) Color(0xFF32363E) else Color.White).copy(alpha = 0.80f),
            surfaceContainerHighest = (if (dark) Color(0xFF383C44) else Color.White).copy(alpha = 0.86f),
        )
        SettingsStore.Skin.LIQUID_GLASS -> base.copy(
            background = if (dark) Color(0xFF0C1016) else Color(0xFFEDF1F8),
            surface = (if (dark) Color(0xFF23262C) else Color.White).copy(alpha = 0.42f),
            surfaceVariant = (if (dark) Color(0xFF23262C) else Color.White).copy(alpha = 0.36f),
            surfaceContainerLowest = (if (dark) Color(0xFF1B1E24) else Color.White).copy(alpha = 0.32f),
            surfaceContainerLow = (if (dark) Color(0xFF1E222A) else Color.White).copy(alpha = 0.38f),
            surfaceContainer = (if (dark) Color(0xFF23262C) else Color.White).copy(alpha = 0.44f),
            surfaceContainerHigh = (if (dark) Color(0xFF292D35) else Color.White).copy(alpha = 0.52f),
            surfaceContainerHighest = (if (dark) Color(0xFF2F333B) else Color.White).copy(alpha = 0.60f),
        )
    }

/** 澎湃玻璃/液态玻璃的大圆角体系（经典风格沿用 Material 默认） */
private fun skinShapes(skin: SettingsStore.Skin): Shapes? = when (skin) {
    SettingsStore.Skin.CLASSIC -> null
    SettingsStore.Skin.MIUIX -> Shapes(
        extraSmall = RoundedCornerShape(12.dp),
        small = RoundedCornerShape(16.dp),
        medium = RoundedCornerShape(22.dp),
        large = RoundedCornerShape(28.dp),
        extraLarge = RoundedCornerShape(32.dp),
    )
    SettingsStore.Skin.LIQUID_GLASS -> Shapes(
        extraSmall = RoundedCornerShape(14.dp),
        small = RoundedCornerShape(18.dp),
        medium = RoundedCornerShape(24.dp),
        large = RoundedCornerShape(30.dp),
        extraLarge = RoundedCornerShape(36.dp),
    )
}

@Composable
fun TvHelperTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    accent: SettingsStore.AccentColor = SettingsStore.AccentColor.BLUE,
    skin: SettingsStore.Skin = SettingsStore.Skin.CLASSIC,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val baseScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        else -> accentScheme(darkTheme, accent)
    }
    val colorScheme = skinScheme(baseScheme, darkTheme, skin)

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            window.statusBarColor = android.graphics.Color.TRANSPARENT
            window.navigationBarColor = android.graphics.Color.TRANSPARENT
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
        }
    }

    CompositionLocalProvider(
        LocalTvDarkTheme provides darkTheme,
        LocalSkin provides skin,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            shapes = skinShapes(skin) ?: MaterialTheme.shapes,
            content = content,
        )
    }
}
