package com.tvhelper.app.protocol.udt

/**
 * 小米「UDT 6093」语音通道的私有帧封装（逆向自 o6.c UDTPacket）。
 *
 * 实测小米的 milink udt 并非真·UDT over UDP，而是 **TCP 连接 + 自研 16 字节包头** 的可靠封装。
 * 每帧 = [16 字节头] + [payload]，头结构：
 *
 * ```
 * [0]      0x55                     固定魔数
 * [1]      0x10                     高4位=1(flag)，bit3=1 表示还有后续分片（大包用，语音小包恒0）
 * [2..6]   0                        保留
 * [7]      低5位 = 16              包头长度（电视端据此解析头）
 * [8..11]  payload 长度 (大端 u32)
 * [12..13] localPort  (原版填 3335)
 * [14..15] param      (原版 new c(ip, 6093, 2050) 的第三参 2050)
 * ```
 *
 * 语音为小包（≤4096），一次发完，[1] 的 bit3 恒 0。
 */
object UdtPacketCodec {
    const val MAGIC: Int = 0x55
    const val FLAG: Int = 0x10
    const val HEADER_LEN: Int = 16

    /** 原版 o6.b / c 握手里使用的两个字段值（保持原样以求电视端兼容） */
    const val DEFAULT_LOCAL_PORT: Int = 3335
    const val DEFAULT_PARAM: Int = 2050

    fun encode(
        payload: ByteArray,
        localPort: Int = DEFAULT_LOCAL_PORT,
        param: Int = DEFAULT_PARAM,
    ): ByteArray {
        val header = ByteArray(HEADER_LEN)
        header[0] = MAGIC.toByte()
        header[1] = FLAG.toByte()
        header[7] = FLAG.toByte() // 低5位 = 16 → 包头长度
        val len = payload.size
        header[8] = (len ushr 24).toByte()
        header[9] = (len ushr 16).toByte()
        header[10] = (len ushr 8).toByte()
        header[11] = len.toByte()
        header[12] = (localPort ushr 8).toByte()
        header[13] = localPort.toByte()
        header[14] = (param ushr 8).toByte()
        header[15] = param.toByte()
        return header + payload
    }
}
