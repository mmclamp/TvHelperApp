package com.tvhelper.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.core.content.ContextCompat
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tvhelper.app.data.SettingsStore
import com.tvhelper.app.ui.connect.ConnectScreen
import com.tvhelper.app.ui.home.HomeScreen
import com.tvhelper.app.ui.install.InstallScreen
import com.tvhelper.app.ui.remote.RemoteScreen
import com.tvhelper.app.ui.settings.SettingsScreen
import com.tvhelper.app.ui.theme.LocalTvDarkTheme
import com.tvhelper.app.ui.theme.TvBackdrop
import com.tvhelper.app.ui.theme.TvHelperTheme
import com.tvhelper.app.vm.TvViewModel

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Android 13+ 通知权限：前台保活服务的常驻通知需要它才能显示
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            registerForActivityResult(ActivityResultContracts.RequestPermission()) {}
                .launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent {
            AppRoot()
        }
    }
}

private enum class Tab(val label: String, val icon: ImageVector) {
    HOME("首页", Icons.Default.Home),
    REMOTE("遥控", Icons.Default.PlayArrow),
    INSTALL("安装", Icons.Default.Add),
    CONNECT("连接", Icons.Default.Search),
    SETTINGS("设置", Icons.Default.Settings);

    /** 不在底部栏显示，从首页「安装 APK」按钮进入 */
    val showInBar: Boolean get() = this != INSTALL
}

@Composable
private fun AppRoot() {
    val context = LocalContext.current
    val app = context.applicationContext as TvHelperApp

    val vm: TvViewModel = viewModel(
        factory = TvViewModel.factory(app.container.repository, context)
    )

    // 深浅色：设置项 > 跟随系统；强调色：设置项，注入主题主色；风格：经典/玻璃质感层
    val themeMode by vm.themeMode.collectAsState()
    val accent by vm.accentColor.collectAsState()
    val skin by vm.skin.collectAsState()
    val darkTheme = when (themeMode) {
        SettingsStore.ThemeMode.SYSTEM -> isSystemInDarkTheme()
        SettingsStore.ThemeMode.LIGHT -> false
        SettingsStore.ThemeMode.DARK -> true
    }

    // 回前台（热启动）时若已断线且开启了自动连接，直接重连，不跳连接页
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) vm.tryAutoConnect()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    TvHelperTheme(darkTheme = darkTheme, accent = accent, skin = skin) {
        // 玻璃风格：背景色 + TvBackdrop 光斑都在 AppContent 的捕获层内绘制——
        // 毛玻璃胶囊重绘的是捕获层，底层若画在捕获层外，胶囊里就会缺一层底色，
        // 表现为「一块颜色对不上的色斑」。Scaffold 透明后 contentColorFor(Transparent)
        // 解析不出前景色，文字会回退成继承的黑色，必须显式提供 onBackground。
        CompositionLocalProvider(
            LocalContentColor provides MaterialTheme.colorScheme.onBackground
        ) {
            AppContent(vm, glassSkin = skin != SettingsStore.Skin.CLASSIC)
        }
    }
    PairingDialog(vm)
}

@Composable
private fun AppContent(vm: TvViewModel, glassSkin: Boolean) {
    val context = LocalContext.current

    var tab by rememberSaveable { mutableStateOf(Tab.HOME) }

    // 系统返回键：非首页 tab（安装页由首页进入，不在底部栏）一律返回首页，
    // 而不是直接退出应用
    BackHandler(enabled = tab != Tab.HOME) { tab = Tab.HOME }

    // Notice → Toast（一次性消费）
    val message by vm.message.collectAsState()
    LaunchedEffect(message) {
        val m = message ?: return@LaunchedEffect
        Toast.makeText(
            context,
            m.text,
            if (m.isError) Toast.LENGTH_LONG else Toast.LENGTH_SHORT
        ).show()
        vm.consumeMessage()
    }

    val tabs: @Composable (PaddingValues) -> Unit = { inner ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner)
        ) {
            // 页面切换动效：按 tab 顺序方向滑入滑出 + 淡入淡出，spring 驱动（Q 弹手感）
            AnimatedContent(
                targetState = tab,
                transitionSpec = {
                    val forward = targetState.ordinal >= initialState.ordinal
                    val slideSpec = spring<IntOffset>(dampingRatio = 0.85f, stiffness = 380f)
                    (
                        slideInHorizontally(slideSpec) { full -> (full / 4 * if (forward) 1 else -1) } +
                            fadeIn(tween(200))
                        ) togetherWith (
                        slideOutHorizontally(slideSpec) { full -> (-full / 4 * if (forward) 1 else -1) } +
                            fadeOut(tween(140))
                        )
                },
                label = "pageSwitch",
            ) { t ->
                when (t) {
                    Tab.HOME -> HomeScreen(
                        vm = vm,
                        onGoConnect = { tab = Tab.CONNECT },
                        onGoInstall = { tab = Tab.INSTALL },
                    )
                    Tab.REMOTE -> RemoteScreen(vm = vm, onGoConnect = { tab = Tab.CONNECT })
                    Tab.INSTALL -> InstallScreen(vm = vm)
                    Tab.CONNECT -> ConnectScreen(vm = vm)
                    Tab.SETTINGS -> SettingsScreen(vm = vm)
                }
            }
        }
    }

    if (!glassSkin) {
        // 经典风格：M3 通栏底部导航 + 弹簧滑动指示器（不用悬浮胶囊）
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = { ClassicNavBar(current = tab, onSelect = { tab = it }) }
        ) { inner -> tabs(inner) }
        return
    }

    // 玻璃模式：真实毛玻璃管线（对齐 miuix LayerBackdrop 的实现机制）——
    // 1) 根捕获层把导航栏以外的内容记录进 GraphicsLayer；
    // 2) 胶囊内平移重绘捕获层 + BlurEffect 模糊 + 主题色 scrim；
    // 3) 导航栏放在捕获层之外，避免自采样反馈（bar 的像素不会进入自己的背景）。
    val backdropLayer = rememberGraphicsLayer()
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .drawWithContent {
                    backdropLayer.record { this@drawWithContent.drawContent() }
                    drawLayer(backdropLayer)
                }
        ) {
            // 背景色与光斑必须在捕获层内：胶囊毛玻璃重绘的正是这一层，
            // 这样胶囊透出的颜色才与周围环境一致
            Box(
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
            )
            TvBackdrop()
            Scaffold(
                containerColor = Color.Transparent,
                bottomBar = {
                    // 占位：与 GlassBottomBar 同高（56dp 胶囊 + 8dp 底距 + 导航栏安全区）
                    Spacer(
                        Modifier
                            .fillMaxWidth()
                            .windowInsetsPadding(WindowInsets.navigationBars)
                            .height(64.dp)
                    )
                }
            ) { inner -> tabs(inner) }
        }
        GlassBottomBar(
            current = tab,
            onSelect = { tab = it },
            backdrop = backdropLayer,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

/**
 * 经典风格底部导航：M3 通栏形态（surfaceContainer 底、64x32 胶囊指示器、
 * 图标 + 标签两行），指示器随选中项 spring 平移（与玻璃胶囊同一动效手感）。
 */
@Composable
private fun ClassicNavBar(current: Tab, onSelect: (Tab) -> Unit) {
    val tabs = Tab.entries.filter { it.showInBar }
    var rowW by remember { mutableStateOf(0f) }
    val itemW = if (tabs.isEmpty()) 0f else rowW / tabs.size
    val sel = tabs.indexOf(current).coerceAtLeast(0)
    val slidePx by animateFloatAsState(
        targetValue = sel * itemW,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 340f),
        label = "classicSlide",
    )
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Box(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .height(80.dp)
                .onGloballyPositioned { rowW = it.size.width.toFloat() }
        ) {
            // 滑动指示器：64x32dp 胶囊，位置与 item 内图标区对齐（顶部 8dp）
            if (rowW > 0f && itemW > 0f) {
                Box(
                    Modifier
                        .align(Alignment.TopStart)
                        .offset(
                            x = with(LocalDensity.current) {
                                (slidePx + (itemW - 64.dp.toPx()) / 2).toDp()
                            },
                            y = 8.dp,
                        )
                        .size(width = 64.dp, height = 32.dp)
                        .clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.secondaryContainer)
                )
            }
            Row(Modifier.fillMaxSize()) {
                tabs.forEach { t ->
                    val selected = t == current
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) { onSelect(t) }
                            .padding(top = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            Modifier.size(width = 64.dp, height = 32.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                t.icon,
                                contentDescription = t.label,
                                modifier = Modifier.size(24.dp),
                                tint = if (selected) MaterialTheme.colorScheme.onSecondaryContainer
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            t.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) MaterialTheme.colorScheme.onSurface
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
    }
}

/**
 * 玻璃风格的悬浮胶囊底部导航（真实毛玻璃版）。
 *
 * 配方对齐逆向结论（LSPosed FloatingBottomBar / miuix LayerBackdrop）：
 * - 悬浮布局：start/end 28dp、bottom 8dp + 导航栏安全区，胶囊高 56dp；
 * - 背景 = 捕获层平移重绘（RenderEffect BlurEffect 模糊）+ scrim（模糊开启 0.4 alpha）；
 * - API < 31 无 RenderEffect：跳过模糊层，scrim 加深到 0.72 保证可读（自动降级）；
 * - 细亮描边 + 弹簧滑动高亮。
 */
@Composable
private fun GlassBottomBar(
    current: Tab,
    onSelect: (Tab) -> Unit,
    backdrop: GraphicsLayer,
    modifier: Modifier = Modifier,
) {
    val dark = LocalTvDarkTheme.current
    val hasBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val blurPx = with(LocalDensity.current) { 14.dp.toPx() }
    var origin by remember { mutableStateOf(Offset.Zero) }

    // 滑动高亮：等宽格子 + spring 回弹位移（Q 弹切换动效）
    val barTabs = Tab.entries.filter { it.showInBar }
    val selIndex = barTabs.indexOf(current).coerceAtLeast(0)
    var rowWidthPx by remember { mutableStateOf(0f) }
    val density = LocalDensity.current
    val itemW = if (barTabs.isEmpty()) 0f else rowWidthPx / barTabs.size
    val insetPx = with(density) { 5.dp.toPx() }
    val slidePx by animateFloatAsState(
        targetValue = selIndex * itemW,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 340f),
        label = "navSlide",
    )

    Box(
        modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(start = 28.dp, end = 28.dp, bottom = 8.dp)
            .onGloballyPositioned { origin = it.positionInRoot() }
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(56.dp)
                .clip(RoundedCornerShape(50))
                .border(
                    0.5.dp,
                    if (dark) Color.White.copy(alpha = 0.14f)
                    else Color(0xFF1F2937).copy(alpha = 0.12f),
                    RoundedCornerShape(50),
                )
        ) {
            // 1. 毛玻璃层：把捕获层按 -origin 平移，让「胶囊背后的世界」落进胶囊
            if (hasBlur) {
                Box(
                    Modifier
                        .matchParentSize()
                        .graphicsLayer { renderEffect = BlurEffect(blurPx, blurPx) }
                        .drawBehind {
                            translate(-origin.x, -origin.y) { drawLayer(backdrop) }
                        }
                )
            }
            // 2. scrim：主题色薄纱，模糊开启时 0.4（参考实现同款），无模糊加深兜底
            Box(
                Modifier
                    .matchParentSize()
                    .background(
                        (if (dark) Color(0xFF141820) else Color.White)
                            .copy(alpha = if (hasBlur) 0.40f else 0.72f)
                    )
            )
            // 3. 滑动高亮胶囊：跟随选中项 spring 平移（带回弹过冲）
            if (rowWidthPx > 0f && barTabs.isNotEmpty()) {
                Box(
                    Modifier
                        .align(Alignment.CenterStart)
                        .offset { IntOffset((slidePx + insetPx).roundToInt(), 0) }
                        .width(with(density) { (itemW - insetPx * 2).toDp() })
                        .height(40.dp)
                        .clip(RoundedCornerShape(50))
                        .background(
                            MaterialTheme.colorScheme.primary
                                .copy(alpha = if (dark) 0.24f else 0.15f)
                        )
                )
            }
            // 4. 导航项：等宽格子，图标选中时 spring 缩放回弹
            Row(
                Modifier
                    .matchParentSize()
                    .onGloballyPositioned { rowWidthPx = it.size.width.toFloat() },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                barTabs.forEach { t ->
                    val selected = t == current
                    val iconScale by animateFloatAsState(
                        targetValue = if (selected) 1f else 0.88f,
                        animationSpec = spring(dampingRatio = 0.45f, stiffness = 550f),
                        label = "navIconScale",
                    )
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            // 无波纹点击：玻璃胶囊上的 Material 波纹效果很差，改为纯按压
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) { onSelect(t) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                t.icon,
                                contentDescription = t.label,
                                tint = if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .size(22.dp)
                                    .graphicsLayer {
                                        scaleX = iconScale
                                        scaleY = iconScale
                                    },
                            )
                            Text(
                                t.label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * AirKan 授权配对弹窗：电视收到 requestAuth 后会显示 6 位授权码，
 * 用户在此输入后完成密钥交换，启用 RC/UDT 加密通道。
 */
@Composable
private fun PairingDialog(vm: TvViewModel) {
    val pairing by vm.pairingState.collectAsState()
    when (pairing.phase) {
        com.tvhelper.app.data.PairingPhase.AWAITING_CODE,
        com.tvhelper.app.data.PairingPhase.COMPLETING,
        com.tvhelper.app.data.PairingPhase.FAILED,
        -> {
            var code by rememberSaveable(pairing.phase) { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = { vm.dismissPairing() },
                title = { Text("电视授权配对") },
                text = {
                    androidx.compose.foundation.layout.Column {
                        Text(
                            when (pairing.phase) {
                                com.tvhelper.app.data.PairingPhase.AWAITING_CODE ->
                                    "电视屏幕上正在显示 6 位授权码，请在下方输入："
                                com.tvhelper.app.data.PairingPhase.COMPLETING ->
                                    "正在完成配对…"
                                else ->
                                    pairing.error ?: "配对失败"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        if (pairing.phase == com.tvhelper.app.data.PairingPhase.AWAITING_CODE) {
                            OutlinedTextField(
                                value = code,
                                onValueChange = { v -> code = v.filter { it.isDigit() }.take(6) },
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text("6 位授权码") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                singleLine = true,
                            )
                        }
                    }
                },
                confirmButton = {
                    if (pairing.phase == com.tvhelper.app.data.PairingPhase.AWAITING_CODE) {
                        androidx.compose.material3.TextButton(
                            onClick = { vm.submitPairingCode(code) },
                            enabled = code.length == 6,
                        ) { Text("确认") }
                    } else if (pairing.phase == com.tvhelper.app.data.PairingPhase.FAILED) {
                        androidx.compose.material3.TextButton(onClick = { vm.retryPairing() }) {
                            Text("重试")
                        }
                    }
                },
                dismissButton = {
                    androidx.compose.material3.TextButton(onClick = { vm.dismissPairing() }) {
                        Text("取消")
                    }
                },
            )
        }
        else -> Unit
    }
}
