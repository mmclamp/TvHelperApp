package com.tvhelper.app.protocol.rc

import com.tvhelper.app.protocol.Bytes

/**
 * RC type 6 —— 触摸 SendTouch。
 *
 * 逆向依据：g2.p(SendTouchPacket)、g2.o(SendTouchHeader)、g2.n(SendTouchData)。
 *
 * 帧结构：
 * ```
 * [06][payloadLen 2B BE]
 *   [subType=01][msgId 4B BE][dataLen 2B BE]      <- SendTouchHeader
 *   [TLV ...]                                      <- SendTouchData
 * ```
 *
 * SendTouchData 为 MotionEvent 全量序列化，TLV 子码必须严格对齐原版
 * `g2.n.c()` 引用的 Netty `BinaryMemcacheOpcodes` 常量（不是连续编号！）：
 * ```
 * 04 downTime(i64)  05 eventTime(i64)  02 action(i32)  10 pointerCount(i32)
 * 每指: 11 index(i32) 12 id(i32) 13 toolType(i32)
 *       14 orientation(f32) 15 pressure(f32) 16 size(f32)
 *       17 toolMajor(f32) 18 toolMinor(f32) 19 touchMajor(f32) 1A touchMinor(f32)
 *       1B x(f32) 1C y(f32)
 * 01 metaState(i32)  08 buttonState(i32)  09 xPrecision(f32)  0A yPrecision(f32)
 * 06 deviceId(i32)  0B edgeFlags(i32)  07 source(i32)  03 flags(i32)
 * ```
 * 历史坑：早期实现把 code 当成从 0C 起的连续编号，结果电视端按 code 解析时
 * pointerCount 缺失（默认 0 指），且 y(17) 撞上 toolMajor，整帧被丢弃，
 * 表现为「帧全部发出但电视毫无反应」。改动此表前务必对照 g2/n.java。
 */
object RcTouchCodec {

    const val SUB_TYPE_REQUEST = 1

    // MotionEvent action
    const val ACTION_DOWN = 0
    const val ACTION_UP = 1
    const val ACTION_MOVE = 2
    const val ACTION_CANCEL = 3

    const val TOOL_TYPE_FINGER = 1

    /** InputDevice.SOURCE_TOUCHSCREEN */
    const val SOURCE_TOUCHSCREEN = 0x00001002

    /**
     * InputDevice.SOURCE_MOUSE —— 鼠标源。小米电视对 RC 触控板触摸用 MOUSE 源时
     * 才会在电视上显示可定位指针并联动侧边栏（TOUCHSCREEN 源进入 touch mode 会清除
     * DPAD 焦点高亮，表现为「焦点对不上、不知在哪」）。复刻遥控页统一用此源。
     */
    const val SOURCE_MOUSE = 0x00002002

    /** MotionEvent.BUTTON_PRIMARY —— 鼠标左键按下态；DOWN/MOVE(按住) 时置位，UP/CANCEL 清零 */
    const val BUTTON_PRIMARY = 1

    // ---- SendTouchData TLV code（原版 g2.n.c() → BinaryMemcacheOpcodes.xxx）----
    const val T_DOWN_TIME = 4
    const val T_EVENT_TIME = 5
    const val T_ACTION = 2
    const val T_POINTER_COUNT = 0x10   // STAT
    const val T_POINTER_INDEX = 0x11   // SETQ
    const val T_POINTER_ID = 0x12      // ADDQ
    const val T_TOOL_TYPE = 0x13       // REPLACEQ
    const val T_ORIENTATION = 0x14     // DELETEQ
    const val T_PRESSURE = 0x15        // INCREMENTQ
    const val T_SIZE = 0x16            // DECREMENTQ
    const val T_TOOL_MAJOR = 0x17      // QUITQ
    const val T_TOOL_MINOR = 0x18      // FLUSHQ
    const val T_TOUCH_MAJOR = 0x19     // APPENDQ
    const val T_TOUCH_MINOR = 0x1A     // PREPENDQ
    const val T_X = 0x1B
    const val T_Y = 0x1C               // TOUCH
    const val T_META_STATE = 1
    const val T_BUTTON_STATE = 8
    const val T_X_PRECISION = 9
    const val T_Y_PRECISION = 10
    const val T_DEVICE_ID = 6
    const val T_EDGE_FLAGS = 0x0B      // VERSION
    const val T_SOURCE = 7
    const val T_FLAGS = 3

    /** 虚拟触摸设备 id。-1 是虚拟键盘，配 SOURCE_TOUCHSCREEN 会被电视端判为非法设备 */
    const val VIRTUAL_TOUCH_DEVICE_ID = 0

    /**
     * 虚拟鼠标设备 id。MOUSE 源下电视端据此维护一个指针设备；用非零正数（而非 0/未知），
     * 避免被 InputDispatcher 当成默认设备而忽略指针移动。
     */
    const val VIRTUAL_MOUSE_DEVICE_ID = 1

    @Volatile
    private var msgIdSeq = 0

    private fun nextMsgId(): Int {
        msgIdSeq = (msgIdSeq + 1) and 0x7FFFFFFF
        if (msgIdSeq == 0) msgIdSeq = 1
        return msgIdSeq
    }

    /** 仅供单测固定 msgId */
    @JvmStatic
    fun resetMsgIdForTest(value: Int) {
        msgIdSeq = value
    }

    data class TouchPointer(
        val id: Int = 0,
        val toolType: Int = TOOL_TYPE_FINGER,
        val x: Float,
        val y: Float,
        val pressure: Float = 1f,
        val size: Float = 1f,
        val orientation: Float = 0f,
        val toolMajor: Float = 1f,
        val toolMinor: Float = 1f,
        val touchMajor: Float = 1f,
        val touchMinor: Float = 1f,
    )

    data class TouchEvent(
        val action: Int,
        val downTime: Long,
        val eventTime: Long,
        val pointers: List<TouchPointer>,
        val metaState: Int = 0,
        val buttonState: Int = 0,
        val xPrecision: Float = 1f,
        val yPrecision: Float = 1f,
        val deviceId: Int = VIRTUAL_MOUSE_DEVICE_ID,
        val edgeFlags: Int = 0,
        val source: Int = SOURCE_MOUSE,
        val flags: Int = 0,
    )

    private fun i(code: Int, v: Int) = Bytes.concat(byteArrayOf(code.toByte()), Bytes.i32be(v))
    private fun l(code: Int, v: Long) = Bytes.concat(byteArrayOf(code.toByte()), Bytes.i64be(v))
    private fun f(code: Int, v: Float) = Bytes.concat(byteArrayOf(code.toByte()), Bytes.f32be(v))

    fun buildTouchData(e: TouchEvent): ByteArray {
        var out = Bytes.concat(
            l(T_DOWN_TIME, e.downTime),
            l(T_EVENT_TIME, e.eventTime),
            i(T_ACTION, e.action),
            i(T_POINTER_COUNT, e.pointers.size),
        )
        e.pointers.forEachIndexed { index, p ->
            out = Bytes.concat(
                out,
                i(T_POINTER_INDEX, index),
                i(T_POINTER_ID, p.id),
                i(T_TOOL_TYPE, p.toolType),
                f(T_ORIENTATION, p.orientation),
                f(T_PRESSURE, p.pressure),
                f(T_SIZE, p.size),
                f(T_TOOL_MAJOR, p.toolMajor),
                f(T_TOOL_MINOR, p.toolMinor),
                f(T_TOUCH_MAJOR, p.touchMajor),
                f(T_TOUCH_MINOR, p.touchMinor),
                f(T_X, p.x),
                f(T_Y, p.y),
            )
        }
        out = Bytes.concat(
            out,
            i(T_META_STATE, e.metaState),
            i(T_BUTTON_STATE, e.buttonState),
            f(T_X_PRECISION, e.xPrecision),
            f(T_Y_PRECISION, e.yPrecision),
        )
        out = Bytes.concat(
            out,
            i(T_DEVICE_ID, e.deviceId),
            i(T_EDGE_FLAGS, e.edgeFlags),
            i(T_SOURCE, e.source),
            i(T_FLAGS, e.flags),
        )
        return out
    }

    fun frame(e: TouchEvent): ByteArray {
        val data = buildTouchData(e)
        val header = Bytes.concat(
            byteArrayOf(SUB_TYPE_REQUEST.toByte()),
            Bytes.i32be(nextMsgId()),
            Bytes.i16be(data.size),
        )
        return RcCodec.frame(RcCodec.TYPE_TOUCH, Bytes.concat(header, data))
    }
}
