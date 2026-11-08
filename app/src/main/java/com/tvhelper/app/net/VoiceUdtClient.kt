package com.tvhelper.app.net

import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import com.tvhelper.app.protocol.udt.UdtPacketCodec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.IOException
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket

/**
 * 原版小米电视助手语音通道（t8.a VoiceManager + com.xiaomi.milink.udt）的纯 TCP 复刻。
 *
 * 逆向确认（见 .workbuddy/memory）：所谓「UDT 6093」实为 TCP 连电视 :6093，外加 o6.c 的
 * 16 字节私有包头封装，应用层把手机麦克风 16k/stereo/PCM16 裸流实时推给电视，由电视端小爱识别。
 * 本类不依赖小米私有 UDT 库 / native .so，直接用标准 Socket + AudioRecord 实现同款协议。
 *
 * 完整握手序列（逆向自 t8.a）：
 *  1) TCP connect :6093
 *  2) UDTPacket( o6.b 握手 {0,0,0,0,5,0, 0x0D,0x07, 0x08,0x02} )   传输层握手
 *  3) UDTPacket( {0x11, 34, 51, 0} )                                语音会话握手（未配对路径）
 *  4) UDTPacket( {0x11, 34, 51, 0x11} )                             开始录音
 *  5) 循环：AudioRecord 读一块 → UDTPacket(payload = PCM) 发送
 *  6) UDTPacket( {0x11, 34, 51, 34} )                               停止
 *
 * 未配对（本 App 现状）路径下语音数据不加密，与 VoiceManager.j() 的裸流分支一致。
 */
class VoiceUdtClient(
    private val tvIp: String,
    private val port: Int = 6093,
) {
    companion object {
        private const val TAG = "VoiceUdtClient"
        private const val SAMPLE_RATE = 16000
        // 原版 t8.a$d：f21542f=16=CHANNEL_IN_MONO、f21543g=2=ENCODING_PCM_16BIT
        // 电视端小爱按「单声道 16bit/16k」解码，错用 STEREO 会让每帧采样错位导致识别失败。
        private const val CHANNELS = AudioFormat.CHANNEL_IN_MONO
        private const val ENCODING = AudioFormat.ENCODING_PCM_16BIT
        private const val AUDIO_SOURCE = MediaRecorder.AudioSource.MIC // 原版 f21540d=1=MIC
        private const val READ_CHUNK = 4096
        private const val CONNECT_TIMEOUT_MS = 6000

        // 语音控制命令（netty BinaryMemcacheOpcodes.SETQ = 0x11）
        private val CMD_SESSION_HELLO = byteArrayOf(0x11, 34, 51, 0)
        private val CMD_START = byteArrayOf(0x11, 34, 51, 0x11)
        private val CMD_STOP = byteArrayOf(0x11, 34, 51, 34)
    }

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var socket: Socket? = null
    private var out: OutputStream? = null
    private var recorder: AudioRecord? = null
    private var recordJob: Job? = null

    /** 建立 TCP 连接并完成三层握手；失败返回 false */
    fun connect(): Boolean = runCatching {
        val s = Socket()
        s.tcpNoDelay = true
        s.soTimeout = 0
        s.connect(InetSocketAddress(tvIp, port), CONNECT_TIMEOUT_MS)
        socket = s
        out = s.getOutputStream()

        // 1) 传输层握手：o6.b 包 {0,0,0,0,5,0, lp>>8, lp, p>>8, p}
        //    关键：o6.d 构造里调用 b(0, 0, handshake) —— 包头里的 localPort/param 必须填 0，
        //    真正的 3335/2050 写在 UDTControlData 负载（上面 10 字节），不能填进包头。
        val lp = UdtPacketCodec.DEFAULT_LOCAL_PORT
        val p = UdtPacketCodec.DEFAULT_PARAM
        val transport = byteArrayOf(
            0, 0, 0, 0, 5, 0,
            (lp ushr 8).toByte(), lp.toByte(),
            (p ushr 8).toByte(), p.toByte(),
        )
        sendRaw(UdtPacketCodec.encode(transport, 0, 0))
        // 原版 onConnectionCreated 是在「收到电视对握手的回包」后才发会话握手，
        // 这里等一小段让电视完成握手处理再发后续帧，避免握手还没落地就被覆盖。
        Thread.sleep(150)
        // 2) 语音会话握手（未配对路径，包头填真实 3335/2050）
        sendRaw(UdtPacketCodec.encode(CMD_SESSION_HELLO))
        true
    }.onFailure { Log.w(TAG, "connect 失败：${it.message}") }.getOrDefault(false)

    /** 启动录音并把 PCM 实时推流（在内部 IO 协程执行；connect 必须先成功） */
    fun startRecording() {
        if (out == null) {
            Log.w(TAG, "startRecording 但通道未连接")
            return
        }
        recordJob?.cancel()
        recordJob = scope.launch {
            runCatching {
                val minBuf = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNELS, ENCODING)
                val bufSize = if (minBuf > SAMPLE_RATE) minBuf else SAMPLE_RATE
                val ar = AudioRecord(
                    AUDIO_SOURCE,
                    SAMPLE_RATE, CHANNELS, ENCODING, bufSize,
                )
                if (ar.state != AudioRecord.STATE_INITIALIZED) {
                    Log.e(TAG, "AudioRecord 初始化失败")
                    ar.release()
                    return@runCatching
                }
                recorder = ar
                ar.startRecording()
                Log.i(TAG, "录音开始，采样率=$SAMPLE_RATE 声道=stereo 格式=PCM16")
                // 3) 开始录音命令
                sendRaw(UdtPacketCodec.encode(CMD_START))
                val buf = ByteArray(READ_CHUNK)
                while (isActive) {
                    val n = ar.read(buf, 0, buf.size)
                    if (n <= 0) break
                    sendRaw(UdtPacketCodec.encode(buf.copyOf(n)))
                }
            }.onFailure { Log.w(TAG, "录音线程异常：${it.message}") }
        }
    }

    /** 停止录音、发停止命令并关闭通道 */
    fun stop() {
        recordJob?.cancel()
        recordJob = null
        runCatching { recorder?.stop() }
        runCatching { recorder?.release() }
        recorder = null
        // 4) 停止命令
        runCatching { sendRaw(UdtPacketCodec.encode(CMD_STOP)) }
        runCatching { out?.flush() }
        runCatching { socket?.close() }
        socket = null
        out = null
        scope.cancel()
    }

    private fun sendRaw(frame: ByteArray) {
        val o = out ?: throw IOException("VoiceUdt 未连接")
        synchronized(this) {
            o.write(frame)
            o.flush()
        }
    }
}
