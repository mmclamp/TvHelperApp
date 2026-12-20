package com.tvhelper.app.ui.settings

import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tvhelper.app.BuildConfig
import com.tvhelper.app.data.SettingsStore
import com.tvhelper.app.log.FileLogger
import com.tvhelper.app.ui.common.TvCard
import com.tvhelper.app.ui.common.glassBorderColor
import com.tvhelper.app.ui.common.glassSurfaceColor
import com.tvhelper.app.ui.theme.LocalSkin
import com.tvhelper.app.ui.theme.LocalTvDarkTheme
import com.tvhelper.app.vm.TvViewModel

/** 设置页：外观（深浅色）+ 连接（自动连接） */
@Composable
fun SettingsScreen(vm: TvViewModel) {
    val themeMode by vm.themeMode.collectAsState()
    val accent by vm.accentColor.collectAsState()
    val skin by vm.skin.collectAsState()
    val autoConnect by vm.autoConnect.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            "设置",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
        )

        // ---- 外观
        SectionLabel("外观")
        TvCard {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("深浅色模式", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SettingsStore.ThemeMode.entries.forEach { mode ->
                        GlassFilterChip(
                            selected = themeMode == mode,
                            onClick = { vm.setThemeMode(mode) },
                            label = mode.label,
                        )
                    }
                }
                Text("强调色", style = MaterialTheme.typography.titleSmall)
                AccentPicker(selected = accent, onSelect = { vm.setAccentColor(it) })
                Text("外观风格", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SettingsStore.Skin.entries.forEach { s ->
                        GlassFilterChip(
                            selected = skin == s,
                            onClick = { vm.setSkin(s) },
                            label = s.label,
                        )
                    }
                }
                Text(
                    when (skin) {
                        SettingsStore.Skin.CLASSIC -> "经典实色卡片，兼容性最好"
                        SettingsStore.Skin.MIUIX -> "半透明容器 + 细亮描边 + 大圆角，澎湃 M3 玻璃质感"
                        SettingsStore.Skin.LIQUID_GLASS -> "更通透 + 斜向高光，模拟 iOS 液态玻璃"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // ---- 连接
        SectionLabel("连接")
        TvCard {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("自动连接上次电视", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "打开应用时自动连接最近一次成功连接的电视",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = autoConnect, onCheckedChange = { vm.setAutoConnect(it) })
            }
        }

        // ---- 后台保活
        SectionLabel("后台保活")
        BatteryWhitelistCard()

        // ---- 关于
        SectionLabel("关于")
        TvCard {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SettingRow("版本", BuildConfig.VERSION_NAME)
                SettingRow("VersionCode", BuildConfig.VERSION_CODE.toString())
                SettingRow("构建时间", BuildConfig.BUILD_TIME)
                SettingRow("协议", "AirKan / milink UDT（加密通道）")
                SettingRow("支持设备", "小米 / 红米 MIUI TV")
                LogRow()
            }
        }
    }
}

/** 运行日志状态行：显示当前日志文件大小，提示排查入口 */
@Composable
private fun LogRow() {
    val ctx = LocalContext.current
    var sizeText by remember { mutableStateOf("已开启") }
    LaunchedEffect(Unit) {
        val f = FileLogger.currentFile
        if (f != null && f.exists()) {
            val kb = f.length() / 1024
            sizeText = if (kb > 0) "已记录 ${kb}KB" else "已开启"
        } else {
            sizeText = "不可用"
        }
    }
    SettingRow("运行日志", sizeText)
}

/**
 * 外观感知的选择 chip：玻璃风格下半透明底 + 细亮描边 + 强调色选中胶囊
 * （与底部导航 / 遥控页切换同视觉语言）；经典模式保持 Material3 默认 FilterChip。
 */
@Composable
private fun GlassFilterChip(selected: Boolean, onClick: () -> Unit, label: String) {
    val glass = LocalSkin.current != SettingsStore.Skin.CLASSIC
    if (!glass) {
        FilterChip(selected = selected, onClick = onClick, label = { Text(label) })
        return
    }
    val dark = LocalTvDarkTheme.current
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        shape = RoundedCornerShape(50),
        colors = FilterChipDefaults.filterChipColors(
            containerColor = glassSurfaceColor() ?: Color.Transparent,
            selectedContainerColor = MaterialTheme.colorScheme.primary
                .copy(alpha = if (dark) 0.30f else 0.20f),
            labelColor = MaterialTheme.colorScheme.onSurface,
            selectedLabelColor = MaterialTheme.colorScheme.primary,
        ),
        border = BorderStroke(0.5.dp, glassBorderColor()),
    )
}

/** 强调色色板：圆形色块，选中画勾 + 描边；固定单行，放不下横向滑动 */
@Composable
private fun AccentPicker(
    selected: SettingsStore.AccentColor,
    onSelect: (SettingsStore.AccentColor) -> Unit,
) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(SettingsStore.AccentColor.entries) { c ->
            val isSel = selected == c
            val glass = LocalSkin.current != SettingsStore.Skin.CLASSIC
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(Color(c.dark))
                    .border(
                        width = if (isSel) 2.5.dp else 1.dp,
                        color = when {
                            isSel -> MaterialTheme.colorScheme.onSurface
                            glass -> glassBorderColor()
                            else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                        },
                        shape = CircleShape,
                    )
                    // HIG accessibility：每个色块都要有标签（含未选中态），
                    // 勾号仅在选中时出现，原实现下未选中色块对 TalkBack 无声。
                    .clickable(
                        onClickLabel = if (isSel) "${c.label}，已选中" else "选择${c.label}",
                    ) { onSelect(c) },
                contentAlignment = Alignment.Center,
            ) {
                if (isSel) {
                    Icon(
                        Icons.Default.Check,
                        contentDescription = null,
                        // 白勾在部分亮色强调色上对比不足，改用与色块强反差的固定深色描边底。
                        tint = if (c == SettingsStore.AccentColor.BLUE ||
                            c == SettingsStore.AccentColor.CYAN ||
                            c == SettingsStore.AccentColor.GREEN) Color.White
                        else Color(0xFF101418),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

/** 后台保活：申请忽略电池优化。ColorOS 等会把未加白的应用进程冻结，掐断所有连接 */
@Composable
private fun BatteryWhitelistCard() {
    val context = LocalContext.current
    val powerManager = context.getSystemService(android.os.PowerManager::class.java)
    val ignoring = powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))  // 波纹裁剪到卡片圆角内
            .clickable(enabled = !ignoring) {
                runCatching {
                    context.startActivity(
                        Intent(
                            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                            Uri.parse("package:${context.packageName}"),
                        )
                    )
                }
            }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                if (ignoring) "后台保活：已开启" else "申请忽略电池优化",
                style = MaterialTheme.typography.titleSmall,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                if (ignoring) {
                    "已加入电池优化白名单，息屏后连接更稳定"
                } else {
                    "点按弹窗选择「允许」，否则息屏后系统会冻结应用断开连接"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 4.dp, top = 4.dp),
    )
}

@Composable
private fun SettingRow(label: String, value: String) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
