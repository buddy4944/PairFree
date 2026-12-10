package io.github.omegadestroyer.pairfree.protocol.tozo

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.SessionTalk
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.Value

/**
 * TOZO unified BLE session (`tozo-ble-v1`, docs/tozo/PROTOCOL.md).
 *
 * Frame layout: `[cmd0, cmd1, len, payload..., checksum]`, where `checksum = sum(payload) & 0xFF`.
 */
public class TozoSession(public val model: TozoModel?) : SessionTalk<ByteArray>() {
    public var stateSnapshot: EarbudState = EarbudState()
        private set

    private var wearDetection: Boolean? = null
    private var ldac: Boolean? = null
    private var bootUpAnc: Boolean? = null
    private var customAncLevel: Int? = null
    private var lrBalance: Int? = null
    private var touchConfig: ByteArray? = null

    override val state: EarbudState get() = stateSnapshot
    override val pacing: Pacing = Pacing(replyMs = 1_000L, gapMs = 40L)
    override val groups: List<SettingGroup>
        get() {
            val deviceSettings = listOfNotNull(
                wearDetection?.let { Setting.Toggle("tozo_wear_detection", it) },
                bootUpAnc?.let { Setting.Toggle("tozo_boot_up_anc", it) },
                customAncLevel?.let { Setting.Level("tozo_custom_anc_level", it, 1, 10) },
            )
            val audioSettings = listOfNotNull(
                ldac?.let { Setting.Toggle("tozo_ldac", it) },
                lrBalance?.let { Setting.Level("tozo_lr_balance", it, 0, 11) },
            )
            val cfg = touchConfig
            val leftTouch = if (cfg != null && cfg.size >= 10) touchRows(cfg, 0, LEFT_TOUCH_KEYS) else emptyList()
            val rightTouch = if (cfg != null && cfg.size >= 10) touchRows(cfg, 5, RIGHT_TOUCH_KEYS) else emptyList()
            return listOfNotNull(
                SettingGroup("tozo_audio", SettingTab.SOUND, audioSettings).takeIf { audioSettings.isNotEmpty() },
                SettingGroup("tozo_device", SettingTab.DEVICE, deviceSettings).takeIf { deviceSettings.isNotEmpty() },
                SettingGroup("tozo_touch_left", SettingTab.CONTROLS, leftTouch).takeIf { leftTouch.isNotEmpty() },
                SettingGroup("tozo_touch_right", SettingTab.CONTROLS, rightTouch).takeIf { rightTouch.isNotEmpty() },
            )
        }

    private fun touchRows(cfg: ByteArray, base: Int, keys: List<String>): List<Setting> =
        keys.mapIndexed { idx, key ->
            val raw = cfg[base + idx].toInt() and 0xFF
            Setting.Choice(key, TOUCH_ACTIONS[raw], TOUCH_ACTION_KEYS)
        }

    private val allowedReads = setOf(
        0x0001, // GET_DEVICE_FW_VERSION
        0x0002, // GET_DEVICE_BATTERY_LEVEL
        0x0003, // GET_DEVICE_BUTTON_CONFIG
        0x0004, // GET_DEVICE_ANC_ONOFF
        0x0005, // GET_DSP_HT_ONOFF
        0x0006, // GET_DSP_GAMING_MODE_ONOFF
        0x0007, // GET_DSP_REDUCE_WIND_NOISE_ONOFF
        0x0008, // GET_DSP_LEISURE_MODE_ONOFF
        0x000F, // GET_DSP_CUSTOM_ANC_LEVEL
        0x0011, // GET_DSP_ADAPTIVE_MODE_ONOFF
        0x0012, // GET_DSP_BOOT_UP_ANC_MODE
        0x0013, // GET_SOUND_EFFECT_MODE
        0x0016, // GET_WEAR_DETECTION_STATUS
        0x0018, // GET_DSP_SENIOR_EQ_GAIN
        0x0025, // GET_1_TO_2_ONOFF
        0x0026, // GET_LR_SOUND_BALANCE
        0x0029, // GET_LDAC_ONOFF
        0x0030, // GET_DEVICE_ANC_MODE
        0x0031, // GET_DEVICE_CONN_STATUS
    )

    private val allowedWrites = setOf(
        0x1003, // SET_DEVICE_BUTTON_CONFIG
        0x1004, // SET_DEVICE_ANC_ONOFF
        0x1005, // SET_DSP_HT_ONOFF
        0x1006, // SET_DSP_GAMING_MODE_ONOFF
        0x1007, // SET_DSP_REDUCE_WIND_NOISE_ONOFF
        0x1008, // SET_DSP_LEISURE_MODE_ONOFF
        0x100F, // SET_DSP_CUSTOM_ANC_LEVEL
        0x1011, // SET_DSP_ADAPTIVE_MODE_ONOFF
        0x1012, // SET_DSP_BOOT_UP_ANC_MODE
        0x1013, // SET_SOUND_EFFECT_MODE
        0x1016, // SET_WEAR_DETECTION_STATUS
        0x1018, // SET_DSP_SENIOR_EQ_GAIN
        0x1025, // SET_1_TO_2_ONOFF
        0x1026, // SET_LR_SOUND_BALANCE
        0x1029, // SET_LDAC_ONOFF
    )

    public companion object {
        private val LEFT_TOUCH_KEYS = listOf(
            "tozo_touch_left_single",
            "tozo_touch_left_double",
            "tozo_touch_left_triple",
            "tozo_touch_left_hold",
        )
        private val RIGHT_TOUCH_KEYS = listOf(
            "tozo_touch_right_single",
            "tozo_touch_right_double",
            "tozo_touch_right_triple",
            "tozo_touch_right_hold",
        )
        private val TOUCH_ACTIONS = mapOf(
            0 to "tozo_act_none",
            1 to "tozo_act_play_pause",
            2 to "tozo_act_next",
            3 to "tozo_act_prev",
            4 to "tozo_act_voice",
            5 to "tozo_act_vol_up",
            6 to "tozo_act_vol_down",
            7 to "tozo_act_game",
            8 to "tozo_act_anc",
            10 to "tozo_act_normal",
        )
        private val TOUCH_ACTION_KEYS = TOUCH_ACTIONS.values.toList()
        private val TOUCH_BYTES = TOUCH_ACTIONS.entries.associate { (k, v) -> v to k }

        /** Builds one `tozo-ble-v1` frame `[cmd0, cmd1, len, payload..., checksum]`. */
        public fun frame(cmd0: Int, cmd1: Int, vararg payload: Int): ByteArray {
            val sum = payload.sum() and 0xFF
            return ByteArray(4 + payload.size).apply {
                this[0] = (cmd0 and 0xFF).toByte()
                this[1] = (cmd1 and 0xFF).toByte()
                this[2] = (payload.size and 0xFF).toByte()
                for (i in payload.indices) this[3 + i] = (payload[i] and 0xFF).toByte()
                this[3 + payload.size] = sum.toByte()
            }
        }
    }

    override fun start(): List<ByteArray> = listOf(
        frame(0x00, 0x01), // FW version
        frame(0x00, 0x02), // Battery L/R
        frame(0x00, 0x03), // Button / touch config
        frame(0x00, 0x30), // ANC mode
        frame(0x00, 0x06), // Gaming mode
        frame(0x00, 0x0F), // Custom ANC level
        frame(0x00, 0x12), // Boot-up ANC mode
        frame(0x00, 0x16), // Wear detection
        frame(0x00, 0x25), // Multipoint (1-to-2)
        frame(0x00, 0x26), // L/R sound balance
        frame(0x00, 0x29), // LDAC
    )

    override fun poll(): List<ByteArray> = listOf(frame(0x00, 0x02))

    override fun allowed(message: ByteArray): Boolean {
        if (message.size < 4) return false
        val len = message[2].toInt() and 0xFF
        if (message.size != 4 + len) return false
        var sum = 0
        for (i in 0 until len) sum = (sum + (message[3 + i].toInt() and 0xFF)) and 0xFF
        if (sum != (message[3 + len].toInt() and 0xFF)) return false
        val cmdId = ((message[0].toInt() and 0xFF) shl 8) or (message[1].toInt() and 0xFF)
        return cmdId in allowedReads || cmdId in allowedWrites
    }

    override fun bytes(message: ByteArray): ByteArray = message

    override fun set(command: Command, value: Int): List<ByteArray>? = when (command) {
        Command.ANC_MODE -> when (value) {
            0 -> listOf(frame(0x10, 0x04, 0x00)) // Off
            1 -> listOf(frame(0x10, 0x04, 0x01)) // ANC On
            2 -> listOf(frame(0x10, 0x05, 0x01)) // Transparency
            3 -> listOf(frame(0x10, 0x07, 0x01)) // Reduce Wind Noise
            4 -> listOf(frame(0x10, 0x08, 0x01)) // Leisure Mode
            5 -> listOf(frame(0x10, 0x11, 0x01)) // Adaptive ANC
            else -> null
        }
        Command.GAME_MODE -> listOf(frame(0x10, 0x06, if (value != 0) 0x01 else 0x00))
        Command.MULTIPOINT -> listOf(frame(0x10, 0x25, if (value != 0) 0x01 else 0x00))
        else -> null
    }

    override fun change(change: SettingChange): List<ByteArray>? = when (change) {
        is SettingChange.Toggle -> when (change.key) {
            "tozo_wear_detection" -> {
                wearDetection = change.on
                listOf(frame(0x10, 0x16, if (change.on) 0x01 else 0x00))
            }
            "tozo_ldac" -> {
                ldac = change.on
                listOf(frame(0x10, 0x29, if (change.on) 0x01 else 0x00))
            }
            "tozo_boot_up_anc" -> {
                bootUpAnc = change.on
                listOf(frame(0x10, 0x12, if (change.on) 0x01 else 0x00))
            }
            else -> null
        }
        is SettingChange.Choice -> {
            val byteVal = TOUCH_BYTES[change.option] ?: return null
            val cfg = touchConfig?.copyOf() ?: return null
            if (cfg.size < 10) return null
            val leftIdx = LEFT_TOUCH_KEYS.indexOf(change.key)
            val rightIdx = RIGHT_TOUCH_KEYS.indexOf(change.key)
            when {
                leftIdx >= 0 -> cfg[leftIdx] = byteVal.toByte()
                rightIdx >= 0 -> cfg[5 + rightIdx] = byteVal.toByte()
                else -> return null
            }
            touchConfig = cfg
            listOf(frame(0x10, 0x03, *IntArray(10) { cfg[it].toInt() and 0xFF }))
        }
        is SettingChange.Level -> when (change.key) {
            "tozo_custom_anc_level" -> {
                val level = change.value.coerceIn(1, 10)
                customAncLevel = level
                listOf(frame(0x10, 0x0F, level * 2))
            }
            "tozo_lr_balance" -> {
                val balance = change.value.coerceIn(0, 11)
                lrBalance = balance
                listOf(frame(0x10, 0x26, balance))
            }
            else -> null
        }
        else -> null
    }

    override fun feed(bytes: ByteArray): Fed {
        if (bytes.size < 4) return Fed(false)
        val len = bytes[2].toInt() and 0xFF
        if (bytes.size < 4 + len) return Fed(false)
        val cmdId = ((bytes[0].toInt() and 0xFF) shl 8) or (bytes[1].toInt() and 0xFF)
        val payload = bytes.copyOfRange(3, 3 + len)
        val updated = LinkedHashMap(stateSnapshot.values)
        var changed = false

        when (cmdId) {
            0x0001 -> if (payload.size >= 3) {
                val fw = "${payload[0].toInt() and 0xFF}.${payload[1].toInt() and 0xFF}.${payload[2].toInt() and 0xFF}"
                updated[Command.FIRMWARE_VERSION] = Value.Text(fw)
                changed = true
            }
            0x0002, 0x200E -> if (payload.isNotEmpty()) {
                val left = payload[0].toInt() and 0xFF
                if (left <= 100) updated[Command.BATTERY_LEFT] = Value.Number(left)
                if (payload.size >= 2) {
                    val right = payload[1].toInt() and 0xFF
                    if (right <= 100) updated[Command.BATTERY_RIGHT] = Value.Number(right)
                }
                changed = true
            }
            0x0030, 0x2030 -> if (payload.isNotEmpty()) {
                val raw = payload[0].toInt() and 0xFF
                if (raw != 0xFF) {
                    updated[Command.ANC_MODE] = Value.Number(raw)
                    changed = true
                }
            }
            0x0006, 0x200F -> if (payload.isNotEmpty()) {
                val raw = payload[0].toInt() and 0xFF
                if (raw != 0xFF) {
                    updated[Command.GAME_MODE] = Value.Switch(raw == 1)
                    changed = true
                }
            }
            0x0025, 0x201C -> if (payload.isNotEmpty()) {
                val raw = payload[0].toInt() and 0xFF
                if (raw != 0xFF) {
                    updated[Command.MULTIPOINT] = Value.Switch(raw == 1)
                    changed = true
                }
            }
            0x0003 -> if (payload.size >= 10) {
                touchConfig = payload.copyOfRange(0, 10)
                changed = true
            }
            0x0012 -> if (payload.isNotEmpty()) {
                val raw = payload[0].toInt() and 0xFF
                if (raw != 0xFF) {
                    bootUpAnc = (raw == 1)
                    changed = true
                }
            }
            0x0016, 0x201E -> if (payload.isNotEmpty()) {
                val raw = payload[0].toInt() and 0xFF
                if (raw != 0xFF) {
                    wearDetection = (raw == 1)
                    changed = true
                }
            }
            0x0029, 0x2020 -> if (payload.isNotEmpty()) {
                val raw = payload[0].toInt() and 0xFF
                if (raw != 0xFF) {
                    ldac = (raw == 1)
                    changed = true
                }
            }
            0x000F, 0x2019 -> if (payload.isNotEmpty()) {
                val raw = payload[0].toInt() and 0xFF
                if (raw != 0xFF) {
                    customAncLevel = (raw / 2).coerceIn(1, 10)
                    changed = true
                }
            }
            0x0026, 0x201D -> if (payload.isNotEmpty()) {
                val raw = payload[0].toInt() and 0xFF
                if (raw in 0..11) {
                    lrBalance = raw
                    changed = true
                }
            }
        }

        if (changed) stateSnapshot = stateSnapshot.copy(values = updated)
        val isReply = (cmdId ushr 8) == 0x00
        return Fed(changed, if (isReply) listOf(cmdId) else emptyList())
    }
}
