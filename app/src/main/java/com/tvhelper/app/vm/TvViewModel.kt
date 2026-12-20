package com.tvhelper.app.vm

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.tvhelper.app.data.ConnectionPhase
import com.tvhelper.app.data.ConnectionState
import com.tvhelper.app.data.InstallState
import com.tvhelper.app.data.Notice
import com.tvhelper.app.data.PairingState
import com.tvhelper.app.data.PinnedApp
import com.tvhelper.app.data.PowerTapResult
import com.tvhelper.app.data.SettingsStore
import com.tvhelper.app.data.TvDevice
import com.tvhelper.app.data.TvPowerState
import com.tvhelper.app.data.TvRepository
import com.tvhelper.app.data.toPinned
import com.tvhelper.app.net.DiscoveredDevice
import com.tvhelper.app.net.MdnsDiscovery
import com.tvhelper.app.net.NetUtils
import com.tvhelper.app.net.TvApi
import com.tvhelper.app.net.VoiceUdtClient
import com.tvhelper.app.protocol.rc.RcKeyCodec
import com.tvhelper.app.protocol.rc.RcTouchCodec
import com.tvhelper.app.protocol.rc.TvKey
import com.tvhelper.app.protocol.udt.RemoteApp
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class TvViewModel(
    private val repo: TvRepository,
    private val appContext: Context,
) : ViewModel() {

    val connection: StateFlow<ConnectionState> = repo.connection
    val installedApps: StateFlow<List<RemoteApp>> = repo.installedApps
    val appsLoading: StateFlow<Boolean> = repo.appsLoading
    val installState: StateFlow<InstallState> = repo.install
    val pairingState: StateFlow<PairingState> = repo.pairing
    val appIcons: StateFlow<Map<String, ByteArray>> = repo.appIcons
    val tvVolume: StateFlow<Int?> = repo.tvVolume
    val tvVolumeMax: StateFlow<Int> = repo.tvVolumeMax
    val tvMuted: StateFlow<Boolean?> = repo.tvMuted

    /** 电视电源状态机（亮屏/待开机/关机），驱动电源键的状态区分 UI */
    val tvPowerState: StateFlow<TvPowerState> = repo.tvPowerState

    /** 电视屏幕是否点亮（true=亮屏 / false=息屏待机 / null=未知），驱动「电源」(注入) vs「打开」(唤醒) 分流 */
    val tvScreenOn: StateFlow<Boolean?> = repo.tvScreenOn

    /** 电源键冷却截止时刻（驱动遥控页 3s 倒计时遮罩） */
    val powerCooldownUntil: StateFlow<Long> = repo.powerCooldownUntil

    /** 电视真实开机/待机状态（:6095 探活）：驱动电源按钮两色，不驱动连接状态 UI */
    val controlAlive: StateFlow<Boolean?> = repo.controlAlive

    /** 非阻塞的电源轻提示（如「没对准？」），显示在按钮标签位，绝不锁按钮 */
    val powerHint: SharedFlow<String> = repo.powerHints

    private val _powerTapEvent = MutableSharedFlow<PowerTapResult>(extraBufferCapacity = 8)

    /** 每次点击电源键的结果：FIRED=发射成功 / COOLDOWN=冷却中（触发抖动）/ FAILED=无设备或发射失败 */
    val powerTapEvent: SharedFlow<PowerTapResult> = _powerTapEvent

    val pinnedApps: StateFlow<List<PinnedApp>> =
        repo.pinnedApps.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val autoConnect: StateFlow<Boolean> =
        repo.autoConnect.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    val themeMode: StateFlow<SettingsStore.ThemeMode> =
        repo.themeMode.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsStore.ThemeMode.SYSTEM)

    val accentColor: StateFlow<SettingsStore.AccentColor> =
        repo.accentColor.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsStore.AccentColor.BLUE)

    val knownDevices: StateFlow<List<TvDevice>> =
        repo.knownDevices.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val lastDevice: StateFlow<TvDevice?> =
        repo.lastDevice.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    // ---------------- 扫描

    private val _scanResults = MutableStateFlow<List<DiscoveredDevice>>(emptyList())
    val scanResults: StateFlow<List<DiscoveredDevice>> = _scanResults.asStateFlow()

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()

    private var scanJob: Job? = null

    // ---------------- 提示

    private val _message = MutableStateFlow<Notice?>(null)
    val message: StateFlow<Notice?> = _message.asStateFlow()

    /** 本机局域网 IP。枚举网卡涉及系统调用，放到 IO 线程算完再回填，避免主线程抖动 */
    private val _localIp = MutableStateFlow<String?>(null)
    val localIp: StateFlow<String?> = _localIp.asStateFlow()

    /**
     * 触摸帧串行队列：DOWN/MOVE/UP 必须严格按序写入 RC 通道。
     * 原实现每个回调各起一个 viewModelScope.launch，协程并发调度会让 UP 先于 DOWN 落地，
     * 电视端收到「没有按下的抬起」会丢弃整个手势。
     */
    private val touchFrames = Channel<RcTouchCodec.TouchEvent>(Channel.UNLIMITED)

    init {
        viewModelScope.launch {
            while (isActive) {
                repo.sendTouch(touchFrames.receive())
            }
        }
        viewModelScope.launch {
            repo.notices.collect { _message.value = it }
        }
        viewModelScope.launch {
            _localIp.value = withContext(Dispatchers.IO) { NetUtils.localIpv4() }
        }
        // 重连成功后兜底释放卡键：长按期间连接断开会导致 UP 帧发不出去，
        // 电视端按键一直处于按下状态，输入系统被楔死（物理遥控器也失灵）
        viewModelScope.launch {
            var wasRcConnected = false
            repo.connection.collect { st ->
                if (st.rcConnected && !wasRcConnected && repeatKeyCode != null) {
                    releaseRepeatedKey()
                }
                wasRcConnected = st.rcConnected
            }
        }
        // 自动连接：勾选了开关且记住了上次设备（force=false 防止与 ON_RESUME 重入并发建连）
        viewModelScope.launch {
            val target = repo.autoConnectTarget() ?: return@launch
            repo.connect(target, force = false)
        }
    }

    fun consumeMessage() {
        _message.value = null
    }

    fun startScan() {
        if (_scanning.value) return
        _scanning.value = true
        _scanResults.value = emptyList()
        scanJob = viewModelScope.launch {
            runCatching {
                MdnsDiscovery(appContext).discover().collect { d ->
                    _scanResults.value = (_scanResults.value.filterNot { it.host == d.host } + d)
                }
            }.onFailure {
                _message.value = Notice("mDNS 发现失败：${it.message}", true)
            }
        }
        // 15s 自动停
        viewModelScope.launch {
            delay(15_000)
            stopScan()
        }
    }

    fun stopScan() {
        scanJob?.cancel()
        scanJob = null
        _scanning.value = false
    }

    // ---------------- 连接

    fun connect(device: TvDevice) {
        viewModelScope.launch {
            stopScan()
            repo.connect(device)
        }
    }

    fun connectDiscovered(d: DiscoveredDevice) {
        connect(repo.deviceFrom(d))
    }

    fun connectManualIp(ip: String) {
        viewModelScope.launch {
            stopScan()
            repo.probeAndConnect(ip.trim())
        }
    }

    fun disconnect() {
        repo.disconnect()
    }

    fun setAutoConnect(enabled: Boolean) {
        repo.setAutoConnect(enabled)
    }

    /**
     * 回前台/热启动时的自动连接：未连接且记住了设备时直接重连，
     * 不跳转连接页。连接中或已连接时为空操作。
     */
    fun tryAutoConnect() {
        viewModelScope.launch {
            val state = repo.connection.value
            if (state.isConnected || state.phase == ConnectionPhase.CONNECTING) return@launch
            val target = repo.autoConnectTarget() ?: return@launch
            // force=false：与 init 自动连接并发时，谁先建连成功谁生效，后到者直接跳过
            repo.connect(target, force = false)
        }
    }

    fun setThemeMode(mode: SettingsStore.ThemeMode) {
        viewModelScope.launch { repo.setThemeMode(mode) }
    }

    fun setAccentColor(color: SettingsStore.AccentColor) {
        viewModelScope.launch { repo.setAccentColor(color) }
    }

    val skin: StateFlow<SettingsStore.Skin> =
        repo.skin.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsStore.Skin.CLASSIC)

    fun setSkin(skin: SettingsStore.Skin) {
        viewModelScope.launch { repo.setSkin(skin) }
    }

    fun forgetDevice(device: com.tvhelper.app.data.TvDevice) {
        repo.forgetDevice(device.id)
    }

    // ---------------- 应用图标

    fun ensureIcon(pkg: String) {
        repo.ensureIcon(pkg)
    }

    // ---------------- 授权配对

    fun submitPairingCode(code: String) {
        repo.submitPairingCode(code)
    }

    fun dismissPairing() {
        repo.dismissPairing()
    }

    fun retryPairing() {
        repo.retryPairing()
    }

    // ---------------- 遥控

    fun sendKey(keyCode: Int) {
        viewModelScope.launch { repo.sendKey(keyCode) }
    }

    /**
     * 长按语义：仅发一次 DOWN（不连发），返回按下时刻 downTime 供 releaseKey 配对。
     * 专供语音键「按住唤醒小爱」——按下即唤起电视端聆听，松手结束。
     */
    fun pressKey(keyCode: Int): Long {
        val downTime = android.os.SystemClock.uptimeMillis()
        viewModelScope.launch { repo.sendKeyDown(keyCode, downTime, repeatCount = 0, eventTime = downTime) }
        return downTime
    }

    /** 配套 pressKey：发一次 UP 复用按下时 downTime 配对，避免电视端按键卡死 */
    fun releaseKey(keyCode: Int, downTime: Long) {
        viewModelScope.launch { repo.sendKeyUp(keyCode, downTime, eventTime = android.os.SystemClock.uptimeMillis()) }
    }

    // ---------------- 原版语音（手机麦克风 → TCP:6093 → 电视端小爱识别）

    private var voiceClient: VoiceUdtClient? = null

    /**
     * 启动原版式语音：建 TCP:6093 通道并把手机麦克风 PCM 实时推流给电视端小爱识别。
     * 在 IO 协程内建连，成功才置 [voiceClient]；UI 以「按住即播、松手即停」语义调用即可。
     */
    fun startVoice() {
        if (voiceClient != null) return
        val host = connection.value.device?.host ?: run {
            Log.w("TvViewModel", "startVoice 但电视未连接")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val client = VoiceUdtClient(host)
            if (client.connect()) {
                voiceClient = client
                client.startRecording()
                Log.i("TvViewModel", "语音通道已连 $host，开始推流")
            } else {
                Log.w("TvViewModel", "语音通道连接电视 $host 失败")
            }
        }
    }

    /** 停止语音推流并关闭通道 */
    fun stopVoice() {
        val c = voiceClient ?: return
        voiceClient = null
        viewModelScope.launch(Dispatchers.IO) { c.stop() }
    }

    private var repeatJob: Job? = null

    /** 长按中（等待松手发 UP）的按键码与按下时刻；keyCode null = 无长按 */
    private var repeatKeyCode: Int? = null
    private var repeatDownTime: Long = 0L

    /**
     * 首键 DOWN 是否已落地（含成功/失败结论）的信号。
     * v1.8.9 踩坑：短按 = start 后立即 stop（间隔可 <1ms），若 DOWN 帧依赖可取消协程，
     * 会被 stopKeyRepeat 的 cancel 杀死在发出之前（日志表现为「StandaloneCoroutine was cancelled」），
     * 方向键单击完全失效。因此 DOWN 用独立不可取消协程发送，stop 侧等信号再补 UP。
     */
    private var downSentSignal: CompletableDeferred<Boolean>? = null

    /**
     * 长按连发：对齐物理遥控器的标准 repeat 模式——
     * 按下发一次 DOWN(repeat=0)，之后每 180ms 发一次 DOWN（repeatCount 递增），
     * 松手时补一次 UP。UP 帧必须复用按下的 downTime（电视端按 downTime 配对 DOWN/UP，
     * 配不上会造成按键卡死、电视输入系统被楔死），eventTime 用松手时刻。
     * 任一帧发送失败立即停止，避免失败后继续轰炸。
     */
    fun startKeyRepeat(keyCode: Int) {
        stopKeyRepeat()
        repeatKeyCode = keyCode
        val downTime = android.os.SystemClock.uptimeMillis()
        repeatDownTime = downTime
        val signal = CompletableDeferred<Boolean>()
        downSentSignal = signal
        // 首键 DOWN：独立协程发送，绝不挂在会被 stopKeyRepeat 取消的 job 上
        viewModelScope.launch {
            val ok = repo.sendKeyDown(keyCode, downTime, repeatCount = 0, eventTime = downTime)
            signal.complete(ok)
            if (!ok && repeatKeyCode == keyCode) repeatKeyCode = null
        }
        // 连发循环：可取消（stopKeyRepeat 时 cancel 掉剩余连发帧）
        repeatJob = viewModelScope.launch {
            var repeat = 1
            while (isActive) {
                delay(180)
                if (repeatKeyCode != keyCode) return@launch
                val now = android.os.SystemClock.uptimeMillis()
                if (!repo.sendKeyDown(keyCode, downTime, repeatCount = repeat, eventTime = now)) return@launch
                repeat++
            }
        }
    }

    fun stopKeyRepeat() {
        repeatJob?.cancel()
        repeatJob = null
        releaseRepeatedKey()
    }

    private var volumeJob: Job? = null

    /**
     * 音量单步调节：原版 SocialRequest.setVolume 走 UDT 通道直接设绝对值（逆向确认，
     * RC 按键/播放控制帧电视都不理）。每次点击 ±1，不做长按连发。
     * 电视响应到达后回填真实值（Repository 内 NonCancellable，不会丢响应结论）。
     */
    fun adjustVolume(up: Boolean) {
        volumeJob?.cancel()
        volumeJob = viewModelScope.launch {
            val max = repo.tvVolumeMax.value
            // 以缓存里的电视真实值为基准，自校准防漂移
            val base = repo.tvVolume.value ?: (max / 2)
            val v = if (up) minOf(base + 1, max) else maxOf(base - 1, 0)
            repo.setVolume(v)
        }
    }

    /**
     * 切换静音：Social setMute 电视实测不支持，走 RC MUTE 键（实测有效）。
     * 状态由 Repository 本地跟踪（调音量自动视为解除静音）。
     */
    fun toggleMute() {
        viewModelScope.launch {
            repo.toggleMuteKey()
        }
    }

    /**
     * 单电源按钮统一入口：对齐原版「一个按钮，按下瞬间按连接态分流」。
     * 明确亮屏走 UDT 注入 POWER（关屏）；其余情况（含本机固件不支持 isScreenOn 的 unknown 态）
     * 走红外切换键（亮/息/关机都能切）+ 红外不可用时兜底 BLE/SPP/WOL。
     */
    fun power() {
        viewModelScope.launch { _powerTapEvent.emit(repo.power()) }
    }

    /**
     * 电源键「开机」：电视息屏/关机、RC 已断时调用。
     * 前置条件：本机需授予蓝牙权限（BLE 广播开机用），否则该路径被跳过——由仓库在提示里说明。
     */
    fun powerOn() {
        viewModelScope.launch { repo.powerOn() }
    }

    /** 电源键「关机/息屏」：对已连接的电视发送 POWER 键 */
    fun powerOff() {
        viewModelScope.launch { repo.powerOff() }
    }

    /** 补发 UP 帧释放长按；失败（连接断开等）自动重试，重连成功后再兜底一次 */
    private fun releaseRepeatedKey(attempt: Int = 0) {
        val code = repeatKeyCode ?: return
        val downTime = repeatDownTime
        val signal = downSentSignal
        repeatKeyCode = null
        downSentSignal = null
        viewModelScope.launch {
            // 等 DOWN 落地再补 UP：UP 早于 DOWN 到达会被电视按 downTime 配对丢弃，导致按键楔死。
            // DOWN 结论为失败则不需要 UP；最多等 500ms，超时仍发 UP 兜底（DOWN 若还在路上，配对的 UP 正好释放它）。
            val downOk = withTimeoutOrNull(500) {
                signal?.await() ?: true
            } ?: true
            if (!downOk) return@launch
            val now = android.os.SystemClock.uptimeMillis()
            val ok = repo.sendKeyUp(code, downTime, eventTime = now)
            if (!ok && attempt < 3) {
                delay(500)
                repeatKeyCode = code
                repeatDownTime = downTime
                releaseRepeatedKey(attempt + 1)
            }
        }
    }

    fun sendTouch(action: Int, x: Float, y: Float, downTime: Long, eventTime: Long) {
        val released = action == RcTouchCodec.ACTION_UP || action == RcTouchCodec.ACTION_CANCEL
        // MOUSE 源下：DOWN/MOVE(按住) 时 buttonState 置位主键，UP/CANCEL 清零。
        // 电视端据此把触摸当成「鼠标按下-拖动-抬起」，从而显示可定位指针、侧边栏联动；
        // 若始终为 0 会被当成悬停移动，点击无效。
        val buttonState = if (released) 0 else RcTouchCodec.BUTTON_PRIMARY
        touchFrames.trySend(
            RcTouchCodec.TouchEvent(
                action = action,
                downTime = downTime,
                eventTime = eventTime,
                // ACTION_UP/CANCEL 的 pressure 必须为 0，且保留最后坐标（不能瞬移到 0,0）
                pointers = listOf(
                    RcTouchCodec.TouchPointer(
                        x = x, y = y, pressure = if (released) 0f else 1f,
                    ),
                ),
                buttonState = buttonState,
                deviceId = RcTouchCodec.VIRTUAL_MOUSE_DEVICE_ID,
                source = RcTouchCodec.SOURCE_MOUSE,
            )
        )
    }

    // ---------------- 应用管理

    fun refreshApps() {
        viewModelScope.launch { repo.refreshInstalledApps() }
    }

    fun openApp(app: RemoteApp) {
        viewModelScope.launch { repo.openApp(app.packageName, app.displayName) }
    }

    fun openPinned(app: PinnedApp) {
        viewModelScope.launch { repo.openApp(app.packageName, app.displayName) }
    }

    fun togglePin(app: RemoteApp) {
        viewModelScope.launch {
            val added = repo.togglePin(app.toPinned())
            _message.value = Notice(
                if (added) "已固定到首页：${app.displayName}" else "已取消固定：${app.displayName}"
            )
        }
    }

    fun togglePin(app: PinnedApp) {
        viewModelScope.launch {
            val added = repo.togglePin(app)
            _message.value = Notice(
                if (added) "已固定到首页：${app.displayName}" else "已取消固定：${app.displayName}"
            )
        }
    }

    fun movePin(from: Int, to: Int) {
        viewModelScope.launch { repo.movePin(from, to) }
    }

    fun uninstallApp(app: RemoteApp) {
        viewModelScope.launch { repo.uninstallApp(app.packageName) }
    }

    // ---------------- 安装

    fun installApk(uri: Uri, displayName: String?) {
        viewModelScope.launch { repo.installApk(uri, displayName) }
    }

    fun resetInstall() = repo.resetInstallState()

    companion object {
        fun factory(repo: TvRepository, context: Context): ViewModelProvider.Factory =
            viewModelFactory {
                initializer { TvViewModel(repo, context.applicationContext) }
            }
    }
}
