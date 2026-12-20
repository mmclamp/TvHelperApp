package com.tvhelper.app.net

import android.util.Log
import com.tvhelper.app.data.PairingStore
import com.tvhelper.app.protocol.airkan.AirkanCrypto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * 小米电视「手机安装 APK」V2 协议客户端（HTTP :6095 /phoneAppInstallV2）。
 *
 * 逆向依据：
 * - tvassistant/d.java (ApkPostManagerV2)：POST multipart 上传，path=phoneAppInstallV2，port=6095
 * - tvassistant/b.java：按设备能力分流 V1/V2，新固件走 V2
 * - a3/c.java::h()：session 签名生成
 * - z2/d.java::b()/c()：查询串拼装与 magic 生成
 * - b3/e.java (TvAuthData)：tv_id / public_key / serial_num
 *
 * 流程：
 * 1. 生成签名 session（RSA 公钥加密 "airkan&serial_num=N"，自定义 Base64 + URL 编码）
 * 2. GET /phoneAppInstallV2?device_id&magic&tail&encrypt → 电视弹确认框，取 sessionId
 * 3. POST /phoneAppInstallV2?session=<sessionId> → multipart 上传 APK
 *
 * 注意：电视端 6095 只响应局域网来源；UDT installUrlApp 在新固件上未实现（反射失败）。
 */
class PhoneAppInstallClient(
    private val pairingStore: PairingStore,
) {
    companion object {
        private const val TAG = "PhoneAppInstall"
        // 原版 d.java::k()：固件版本 >=85 用 9095，否则 6095。
        // 新固件（含本机 Redmi 电视）的 V2 安装服务在 9095；6095 上仅残留旧服务，
        // 对 V2 签名返回误导性的 60010/Unknown category。9095 才返回真实业务码。
        private const val PORT = 9095
        private const val PATH = "phoneAppInstallV2"
        private const val BOUNDARY = "--------httpPostFromPhone"
        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 600_000
    }

    sealed class Result {
        data class Success(val responseCode: Int) : Result()
        data class Failure(val reason: String) : Result()
    }

    /**
     * 生成 V2 签名 session 查询串。
     *
     * 对齐 a3.c.h(mTvSecId, "", true)：
     * - payload = "airkan" + "" + "" + "serial_num=" + (serial_num + 1)
     * - strE2 = URLEncoder.encode(a3.c.e(payload, public_key), UTF-8)
     *   a3.c.e = RSA 裸变换加密 + 自定义 Base64（$ 填充）
     * - session = z2.d.b(deviceId, z2.d.c(), strE2)
     *   = "device_id=<id>&magic=<6位>&tail=<0..3>&encrypt=<strE2>"
     */
    private fun buildSession(deviceId: String, tvId: String, authPubKey: String): String {
        val serial = pairingStore.nextSerialNum(tvId)
        val payload = "airkan&serial_num=$serial"
        // 原版 a3.c.h() → a3.c.e()：Cipher.getInstance("RSA") 标准语义 = RSA/ECB/PKCS1Padding。
        // 签名 payload 仅 19 字节 < PKCS1 上限 245，单块 PKCS1 加密 → 电视端 PKCS1 解密得干净明文。
        // 配对 payload 251 字节超限，原版靠 str2.length()-11 截断后用 PKCS1（另走 a3.c.e 的截断分支）。
        // 切勿用 NoPadding：19 字节输入会被左补零，电视端解出的 serial 带前导零 → "invalid serial num"(60007)。
        // 9095 实测对照：NoPadding→60007(invalid serial，能读到 airkan 前缀)，
        // PKCS1→60017(Invalid prefix)。证明电视端按 NoPadding 解密，必须用 NoPadding。
        Log.i(TAG, "buildSession serial=$serial payload=$payload")
        val encrypted = AirkanCrypto.rsaEncryptRaw(authPubKey, payload.toByteArray(Charsets.UTF_8))
        val sign = AirkanCrypto.b64Encode(encrypted)
        val encodedSign = URLEncoder.encode(sign, "UTF-8")
        // 原版 z2.d.b()：检测 str2 末尾 '=' 决定 tail，并在检测到时截断。
        // 但 str2 是 URLEncoder 编码后的签名串（$ → %24），末尾恒为数字 '4'，不会是 '='，
        // 故 tail 恒为 0 且 encrypt 不截断。用 '$' 判断（得出 1/2）是错的，会让电视端还原签名失败。
        val tail = 0
        val magic = AirkanCrypto.magicNumber()
        return "device_id=$deviceId&magic=$magic&tail=$tail&encrypt=$encodedSign"
    }

    /**
     * 上传 APK 到电视。
     * @param host 电视 IP
     * @param tvId 电视授权 ID
     * @param authPubKey 电视授权 RSA 公钥（自定义 Base64）
     * @param apk 本地 APK 文件
     * @param displayName 电视端显示的文件名
     * @param onProgress 上传字节回调
     */
    suspend fun upload(
        host: String,
        deviceId: String,
        tvId: String,
        authPubKey: String,
        apk: File,
        displayName: String,
        onProgress: (suspend (sent: Long, total: Long) -> Unit)? = null,
    ): Result = withContext(Dispatchers.IO) {
        try {
            // 原版 d.java::u()→AsyncTaskC0172d→v(str)：签名串直接作为 POST 的 query string，
            // 没有独立的 GET 会话步骤。签名串内含一次性 serial_num，若先 GET 会被电视端消耗，
            // 随后的 POST 再用同串即判定重放失败（60010）。因此必须直接一步 POST。
            val session = buildSession(deviceId, tvId, authPubKey)
            val uploadUrl = "http://$host:$PORT/$PATH?$session"
            Log.i(TAG, "上传 APK POST $uploadUrl size=${apk.length()}")
            val resp = postApk(uploadUrl, apk, displayName, onProgress)
            Log.i(TAG, "上传响应 code=${resp.code} body=${resp.body.take(500)}")
            if (resp.code == 200) Result.Success(resp.code)
            else {
                // serial 必须与电视端计数器严格同步（严格递增）。失败也保留递增后的值，
                // 以便下次推送尝试下一个流水号，直到与电视端对齐。
                Result.Failure("电视拒绝安装（HTTP ${resp.code}）：${resp.body.take(120)}")
            }
        } catch (t: Throwable) {
            Log.e(TAG, "上传失败", t)
            Result.Failure("上传失败：${t.message}")
        }
    }

    private data class UploadResp(val code: Int, val body: String)

    /** 复刻 d.java::v() 的 multipart POST（chunked，Filedata 字段，FileName 头） */
    private suspend fun postApk(
        url: String,
        apk: File,
        displayName: String,
        onProgress: (suspend (Long, Long) -> Unit)?,
    ): UploadResp {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.connectTimeout = CONNECT_TIMEOUT_MS
        conn.readTimeout = READ_TIMEOUT_MS
        conn.doInput = true
        conn.doOutput = true
        conn.useCaches = false
        conn.setChunkedStreamingMode(0)
        conn.setRequestProperty("Connection", "keep-alive")
        conn.setRequestProperty("Accept", "text/*")
        conn.addRequestProperty("FileName", apk.name)
        conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=$BOUNDARY")
        return try {
            val out = DataOutputStream(conn.outputStream)
            out.writeBytes("--$BOUNDARY\r\n")
            out.writeBytes("Content-Disposition: form-data;name=\"Filedata\"; filename=\"")
            out.write(displayName.toByteArray(Charsets.UTF_8))
            out.writeBytes("\"\r\n\r\n")
            val total = apk.length()
            var sent = 0L
            val buf = ByteArray(64 * 1024)
            FileInputStream(apk).use { ins ->
                while (true) {
                    val n = ins.read(buf)
                    if (n == -1) break
                    out.write(buf, 0, n)
                    sent += n
                    onProgress?.invoke(sent, total)
                }
            }
            out.writeBytes("\r\n--$BOUNDARY--\r\n")
            out.flush()
            out.close()
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            UploadResp(code, body)
        } finally {
            conn.disconnect()
        }
    }
}
