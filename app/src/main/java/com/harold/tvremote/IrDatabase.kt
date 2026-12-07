package com.harold.tvremote

enum class ApplianceCategory(val label: String) {
    TV("TV"),
    AIR_CONDITIONER("Air conditioner"),
    FAN("Electric fan"),
    AUDIO("Audio / Soundbar"),
    SET_TOP_BOX("Set-top box")
}

enum class IrAction(val label: String) {
    POWER("Power"),
    UP("Up"),
    DOWN("Down"),
    LEFT("Left"),
    RIGHT("Right"),
    OK("OK"),
    BACK("Back"),
    HOME("Home"),
    MENU("Menu"),
    SOURCE("Source"),
    VOL_UP("Vol +"),
    VOL_DOWN("Vol -"),
    MUTE("Mute"),
    CH_UP("Ch +"),
    CH_DOWN("Ch -"),
    PLAY("Play"),
    PAUSE("Pause"),
    REWIND("Rewind"),
    FAST_FORWARD("Fast forward"),
    DIGIT_0("0"),
    DIGIT_1("1"),
    DIGIT_2("2"),
    DIGIT_3("3"),
    DIGIT_4("4"),
    DIGIT_5("5"),
    DIGIT_6("6"),
    DIGIT_7("7"),
    DIGIT_8("8"),
    DIGIT_9("9"),
    INFO("Info"),

    // Air conditioner
    AC_POWER_TOGGLE("Power"),
    AC_TEMP_UP("Temp +"),
    AC_TEMP_DOWN("Temp -"),
    AC_MODE("Mode"),
    AC_FAN("Fan"),
    AC_SWING("Swing"),
    AC_TIMER("Timer"),

    // Electric fan
    FAN_POWER("Power"),
    FAN_SPEED("Speed"),
    FAN_OSCILLATE("Oscillate"),
    FAN_MODE("Mode"),
    FAN_TIMER("Timer")
}

data class IrProfile(
    val id: String,
    val brand: String,
    val category: ApplianceCategory,
    val description: String,
    val actions: Map<IrAction, IrFrameSpec>,
    val acProtocol: String? = null
) {
    val usesStatefulAc: Boolean
        get() = category == ApplianceCategory.AIR_CONDITIONER && acProtocol != null
}

/**
 * Native IR profile database built from public standard IR protocol specifications.
 */
object IrDatabase {

    private fun nec(addr: Int, cmd: Int, repeats: Int = 1) =
        IrFrameSpec.Standard(IrEncoding.NEC, addr, cmd, repeats)

    private fun samsung(addr: Int, cmd: Int) =
        IrFrameSpec.Standard(IrEncoding.SAMSUNG32, addr, cmd)

    private fun sony(addr: Int, cmd: Int) =
        IrFrameSpec.Standard(IrEncoding.SONY_SIRC_12, addr, cmd, repeats = 3)

    private fun rc5(addr: Int, cmd: Int) =
        IrFrameSpec.Standard(IrEncoding.RC5, addr, cmd)

    private fun kaseikyo(addr: Int, cmd: Int) =
        IrFrameSpec.Standard(IrEncoding.KASEIKYO, addr, cmd)

    private fun tvNecMap(
        addr: Int,
        power: Int = 0x08,
        volUp: Int = 0x02,
        volDown: Int = 0x03,
        mute: Int = 0x09,
        chUp: Int = 0x00,
        chDown: Int = 0x01,
        source: Int = 0x0B,
        menu: Int = 0x43,
        home: Int = 0x7C,
        up: Int = 0x40,
        down: Int = 0x41,
        left: Int = 0x07,
        right: Int = 0x06,
        ok: Int = 0x44,
        back: Int = 0x28,
        play: Int = 0xB0,
        pause: Int = 0xBA,
        rewind: Int = 0x8F,
        ff: Int = 0x8E,
        info: Int = 0xAA,
        digits: IntArray = intArrayOf(0x10, 0x11, 0x12, 0x13, 0x14, 0x15, 0x16, 0x17, 0x18, 0x19)
    ): Map<IrAction, IrFrameSpec> = mapOf(
        IrAction.POWER to nec(addr, power),
        IrAction.VOL_UP to nec(addr, volUp),
        IrAction.VOL_DOWN to nec(addr, volDown),
        IrAction.MUTE to nec(addr, mute),
        IrAction.CH_UP to nec(addr, chUp),
        IrAction.CH_DOWN to nec(addr, chDown),
        IrAction.SOURCE to nec(addr, source),
        IrAction.MENU to nec(addr, menu),
        IrAction.HOME to nec(addr, home),
        IrAction.UP to nec(addr, up),
        IrAction.DOWN to nec(addr, down),
        IrAction.LEFT to nec(addr, left),
        IrAction.RIGHT to nec(addr, right),
        IrAction.OK to nec(addr, ok),
        IrAction.BACK to nec(addr, back),
        IrAction.PLAY to nec(addr, play),
        IrAction.PAUSE to nec(addr, pause),
        IrAction.REWIND to nec(addr, rewind),
        IrAction.FAST_FORWARD to nec(addr, ff),
        IrAction.INFO to nec(addr, info),
        IrAction.DIGIT_0 to nec(addr, digits[0]),
        IrAction.DIGIT_1 to nec(addr, digits[1]),
        IrAction.DIGIT_2 to nec(addr, digits[2]),
        IrAction.DIGIT_3 to nec(addr, digits[3]),
        IrAction.DIGIT_4 to nec(addr, digits[4]),
        IrAction.DIGIT_5 to nec(addr, digits[5]),
        IrAction.DIGIT_6 to nec(addr, digits[6]),
        IrAction.DIGIT_7 to nec(addr, digits[7]),
        IrAction.DIGIT_8 to nec(addr, digits[8]),
        IrAction.DIGIT_9 to nec(addr, digits[9])
    )

    private val tvProfiles: List<IrProfile> = listOf(
        IrProfile(
            id = "tv_tcl",
            brand = "TCL (Template 1)",
            category = ApplianceCategory.TV,
            description = "TCL LED / Google TV (NEC 0x0E)",
            actions = tvNecMap(
                addr = 0x0E,
                power = 0xD5,
                volUp = 0xD2,
                volDown = 0xD3,
                mute = 0xC0,
                chUp = 0xD0,
                chDown = 0xD1,
                source = 0x5C,
                menu = 0xF0,
                home = 0xF7,
                up = 0xA6,
                down = 0xA7,
                left = 0xA9,
                right = 0xA8,
                ok = 0x0B,
                back = 0xD8,
                play = 0xB0,
                pause = 0xBA,
                rewind = 0x8F,
                ff = 0x8E,
                info = 0xC3
            )
        ),
        IrProfile(
            id = "tv_tcl_nec04",
            brand = "TCL (Template 2)",
            category = ApplianceCategory.TV,
            description = "TCL Google / Smart TV (NEC 0x04)",
            actions = tvNecMap(
                addr = 0x04,
                power = 0x08,
                volUp = 0x02,
                volDown = 0x03,
                mute = 0x09,
                chUp = 0x00,
                chDown = 0x01,
                source = 0x0B,
                menu = 0x43,
                home = 0x7C,
                up = 0x40,
                down = 0x41,
                left = 0x07,
                right = 0x06,
                ok = 0x44,
                back = 0x28,
                play = 0xB0,
                pause = 0xBA,
                rewind = 0x8F,
                ff = 0x8E,
                info = 0xAA
            )
        ),
        IrProfile(
            id = "tv_tcl_nec40",
            brand = "TCL (Template 3)",
            category = ApplianceCategory.TV,
            description = "TCL / Thomson / Skyworth Alt (NEC 0x40)",
            actions = tvNecMap(
                addr = 0x40,
                power = 0x12,
                volUp = 0x1A,
                volDown = 0x1E,
                mute = 0x10,
                chUp = 0x1B,
                chDown = 0x1F,
                source = 0x0F,
                menu = 0x5B,
                home = 0x54,
                up = 0x19,
                down = 0x1D,
                left = 0x42,
                right = 0x40,
                ok = 0x21,
                back = 0x43,
                play = 0x50,
                pause = 0x51,
                rewind = 0x52,
                ff = 0x53,
                info = 0x17,
                digits = intArrayOf(0x00, 0x01, 0x02, 0x03, 0x04, 0x05, 0x06, 0x07, 0x08, 0x09)
            )
        ),
        IrProfile(
            id = "tv_tcl_roku",
            brand = "TCL (Template 4)",
            category = ApplianceCategory.TV,
            description = "TCL Roku / Android TV (NEC 0x57)",
            actions = tvNecMap(
                addr = 0x57,
                power = 0x17,
                volUp = 0x0F,
                volDown = 0x10,
                mute = 0x20,
                chUp = 0x00,
                chDown = 0x01,
                source = 0x0B,
                menu = 0x61,
                home = 0x03,
                up = 0x19,
                down = 0x33,
                left = 0x1E,
                right = 0x2D,
                ok = 0x2A,
                back = 0x66,
                play = 0x4C,
                pause = 0x4D,
                rewind = 0x2C,
                ff = 0xAA,
                info = 0x62,
                digits = intArrayOf(0x70, 0x71, 0x72, 0x73, 0x74, 0x75, 0x76, 0x77, 0x78, 0x79)
            )
        ),
        IrProfile(
            id = "tv_samsung",
            brand = "Samsung",
            category = ApplianceCategory.TV,
            description = "Samsung Smart / LED TV (Samsung32 IR)",
            actions = mapOf(
                IrAction.POWER to samsung(0x07, 0x02),
                IrAction.VOL_UP to samsung(0x07, 0x07),
                IrAction.VOL_DOWN to samsung(0x07, 0x0B),
                IrAction.MUTE to samsung(0x07, 0x0F),
                IrAction.CH_UP to samsung(0x07, 0x12),
                IrAction.CH_DOWN to samsung(0x07, 0x10),
                IrAction.SOURCE to samsung(0x07, 0x01),
                IrAction.MENU to samsung(0x07, 0x1A),
                IrAction.HOME to samsung(0x07, 0x79),
                IrAction.UP to samsung(0x07, 0x60),
                IrAction.DOWN to samsung(0x07, 0x61),
                IrAction.LEFT to samsung(0x07, 0x65),
                IrAction.RIGHT to samsung(0x07, 0x62),
                IrAction.OK to samsung(0x07, 0x68),
                IrAction.BACK to samsung(0x07, 0x58),
                IrAction.PLAY to samsung(0x07, 0x47),
                IrAction.PAUSE to samsung(0x07, 0x4A),
                IrAction.REWIND to samsung(0x07, 0x45),
                IrAction.FAST_FORWARD to samsung(0x07, 0x48),
                IrAction.INFO to samsung(0x07, 0x1F),
                IrAction.DIGIT_0 to samsung(0x07, 0x11),
                IrAction.DIGIT_1 to samsung(0x07, 0x04),
                IrAction.DIGIT_2 to samsung(0x07, 0x05),
                IrAction.DIGIT_3 to samsung(0x07, 0x06),
                IrAction.DIGIT_4 to samsung(0x07, 0x08),
                IrAction.DIGIT_5 to samsung(0x07, 0x09),
                IrAction.DIGIT_6 to samsung(0x07, 0x0A),
                IrAction.DIGIT_7 to samsung(0x07, 0x0C),
                IrAction.DIGIT_8 to samsung(0x07, 0x0D),
                IrAction.DIGIT_9 to samsung(0x07, 0x0E)
            )
        ),
        IrProfile(
            id = "tv_coocaa",
            brand = "Coocaa",
            category = ApplianceCategory.TV,
            description = "Coocaa / Skyworth TV (NEC IR)",
            actions = tvNecMap(
                addr = 0x40,
                power = 0x12,
                volUp = 0x1A,
                volDown = 0x1E,
                mute = 0x10,
                chUp = 0x1B,
                chDown = 0x1F,
                source = 0x14,
                menu = 0x16,
                home = 0x48,
                up = 0x19,
                down = 0x1D,
                left = 0x42,
                right = 0x40,
                ok = 0x21,
                back = 0x17,
                digits = intArrayOf(0x00, 0x01, 0x02, 0x03, 0x04, 0x05, 0x06, 0x07, 0x08, 0x09)
            )
        ),
        IrProfile(
            id = "tv_devant",
            brand = "Devant",
            category = ApplianceCategory.TV,
            description = "Devant LED / Smart TV (NEC IR)",
            actions = tvNecMap(
                addr = 0x20,
                power = 0x10,
                volUp = 0x02,
                volDown = 0x03,
                mute = 0x09,
                chUp = 0x00,
                chDown = 0x01,
                source = 0x0B,
                menu = 0x43,
                home = 0x47,
                up = 0x40,
                down = 0x41,
                left = 0x07,
                right = 0x06,
                ok = 0x44,
                back = 0x28,
                digits = intArrayOf(0x50, 0x51, 0x52, 0x53, 0x54, 0x55, 0x56, 0x57, 0x58, 0x59)
            )
        ),
        IrProfile(
            id = "tv_astron",
            brand = "Astron",
            category = ApplianceCategory.TV,
            description = "Astron LED / Legacy TV (NEC IR)",
            actions = tvNecMap(
                addr = 0x00,
                power = 0x12,
                volUp = 0x1A,
                volDown = 0x1E,
                mute = 0x10,
                chUp = 0x1B,
                chDown = 0x1F,
                source = 0x0C,
                menu = 0x0D,
                home = 0x48,
                up = 0x04,
                down = 0x05,
                left = 0x06,
                right = 0x07,
                ok = 0x08,
                back = 0x09,
                digits = intArrayOf(0x50, 0x51, 0x52, 0x53, 0x54, 0x55, 0x56, 0x57, 0x58, 0x59)
            )
        ),
        IrProfile(
            id = "tv_sony",
            brand = "Sony",
            category = ApplianceCategory.TV,
            description = "Sony Bravia TV (SIRC 12-bit IR)",
            actions = mapOf(
                IrAction.POWER to sony(0x01, 0x15),
                IrAction.VOL_UP to sony(0x01, 0x12),
                IrAction.VOL_DOWN to sony(0x01, 0x13),
                IrAction.MUTE to sony(0x01, 0x14),
                IrAction.CH_UP to sony(0x01, 0x10),
                IrAction.CH_DOWN to sony(0x01, 0x11),
                IrAction.SOURCE to sony(0x01, 0x25),
                IrAction.MENU to sony(0x01, 0x60),
                IrAction.HOME to sony(0x01, 0x64),
                IrAction.UP to sony(0x01, 0x74),
                IrAction.DOWN to sony(0x01, 0x75),
                IrAction.LEFT to sony(0x01, 0x34),
                IrAction.RIGHT to sony(0x01, 0x33),
                IrAction.OK to sony(0x01, 0x65),
                IrAction.BACK to sony(0x01, 0x23),
                IrAction.PLAY to sony(0x01, 0x32),
                IrAction.PAUSE to sony(0x01, 0x39),
                IrAction.REWIND to sony(0x01, 0x3B),
                IrAction.FAST_FORWARD to sony(0x01, 0x3C),
                IrAction.INFO to sony(0x01, 0x3A),
                IrAction.DIGIT_0 to sony(0x01, 0x09),
                IrAction.DIGIT_1 to sony(0x01, 0x00),
                IrAction.DIGIT_2 to sony(0x01, 0x01),
                IrAction.DIGIT_3 to sony(0x01, 0x02),
                IrAction.DIGIT_4 to sony(0x01, 0x03),
                IrAction.DIGIT_5 to sony(0x01, 0x04),
                IrAction.DIGIT_6 to sony(0x01, 0x05),
                IrAction.DIGIT_7 to sony(0x01, 0x06),
                IrAction.DIGIT_8 to sony(0x01, 0x07),
                IrAction.DIGIT_9 to sony(0x01, 0x08)
            )
        ),
        IrProfile(
            id = "tv_philips",
            brand = "Philips",
            category = ApplianceCategory.TV,
            description = "Philips TV (RC5 IR)",
            actions = mapOf(
                IrAction.POWER to rc5(0x00, 0x0C),
                IrAction.VOL_UP to rc5(0x00, 0x10),
                IrAction.VOL_DOWN to rc5(0x00, 0x11),
                IrAction.MUTE to rc5(0x00, 0x0D),
                IrAction.CH_UP to rc5(0x00, 0x20),
                IrAction.CH_DOWN to rc5(0x00, 0x21),
                IrAction.SOURCE to rc5(0x00, 0x38),
                IrAction.MENU to rc5(0x00, 0x12),
                IrAction.HOME to rc5(0x00, 0x3C),
                IrAction.UP to rc5(0x00, 0x50),
                IrAction.DOWN to rc5(0x00, 0x51),
                IrAction.LEFT to rc5(0x00, 0x55),
                IrAction.RIGHT to rc5(0x00, 0x56),
                IrAction.OK to rc5(0x00, 0x57),
                IrAction.BACK to rc5(0x00, 0x0A),
                IrAction.PLAY to rc5(0x00, 0x35),
                IrAction.PAUSE to rc5(0x00, 0x30),
                IrAction.REWIND to rc5(0x00, 0x32),
                IrAction.FAST_FORWARD to rc5(0x00, 0x34),
                IrAction.INFO to rc5(0x00, 0x0F),
                IrAction.DIGIT_0 to rc5(0x00, 0x00),
                IrAction.DIGIT_1 to rc5(0x00, 0x01),
                IrAction.DIGIT_2 to rc5(0x00, 0x02),
                IrAction.DIGIT_3 to rc5(0x00, 0x03),
                IrAction.DIGIT_4 to rc5(0x00, 0x04),
                IrAction.DIGIT_5 to rc5(0x00, 0x05),
                IrAction.DIGIT_6 to rc5(0x00, 0x06),
                IrAction.DIGIT_7 to rc5(0x00, 0x07),
                IrAction.DIGIT_8 to rc5(0x00, 0x08),
                IrAction.DIGIT_9 to rc5(0x00, 0x09)
            )
        ),
        IrProfile(
            id = "tv_lg",
            brand = "LG",
            category = ApplianceCategory.TV,
            description = "LG webOS / LED TV (NEC IR)",
            actions = tvNecMap(addr = 0x04)
        ),
        IrProfile(
            id = "tv_generic",
            brand = "Generic TV",
            category = ApplianceCategory.TV,
            description = "Generic / Universal TV (NEC IR)",
            actions = tvNecMap(addr = 0x00)
        )
    )

    private val acProfiles: List<IrProfile> = listOf(
        IrProfile(
            id = "ac_carrier",
            brand = "Carrier / Condura",
            category = ApplianceCategory.AIR_CONDITIONER,
            description = "Carrier & Condura split AC (stateful)",
            actions = mapOf(
                IrAction.AC_SWING to nec(0xB1, 0x6B),
                IrAction.AC_TIMER to nec(0xB1, 0x6C)
            ),
            acProtocol = "carrier_stateful"
        ),
        IrProfile(
            id = "ac_daikin",
            brand = "Daikin",
            category = ApplianceCategory.AIR_CONDITIONER,
            description = "Daikin inverter split AC (stateful)",
            actions = mapOf(
                IrAction.AC_SWING to nec(0xB2, 0x6B),
                IrAction.AC_TIMER to nec(0xB2, 0x6C)
            ),
            acProtocol = "daikin_stateful"
        ),
        IrProfile(
            id = "ac_lg",
            brand = "LG",
            category = ApplianceCategory.AIR_CONDITIONER,
            description = "LG Dual Inverter AC (stateful)",
            actions = mapOf(
                IrAction.AC_SWING to nec(0xB3, 0x6B),
                IrAction.AC_TIMER to nec(0xB3, 0x6C)
            ),
            acProtocol = "lg_stateful"
        ),
        IrProfile(
            id = "ac_samsung",
            brand = "Samsung",
            category = ApplianceCategory.AIR_CONDITIONER,
            description = "Samsung WindFree / Inverter AC (stateful)",
            actions = mapOf(
                IrAction.AC_SWING to nec(0xB4, 0x6B),
                IrAction.AC_TIMER to nec(0xB4, 0x6C)
            ),
            acProtocol = "samsung_stateful"
        ),
        IrProfile(
            id = "ac_midea",
            brand = "Midea / Koppel",
            category = ApplianceCategory.AIR_CONDITIONER,
            description = "Midea & Koppel split AC (stateful)",
            actions = mapOf(
                IrAction.AC_SWING to nec(0xB5, 0x6B),
                IrAction.AC_TIMER to nec(0xB5, 0x6C)
            ),
            acProtocol = "midea_stateful"
        ),
        IrProfile(
            id = "ac_panasonic",
            brand = "Panasonic",
            category = ApplianceCategory.AIR_CONDITIONER,
            description = "Panasonic Nanoe / Inverter AC (stateful)",
            actions = mapOf(
                IrAction.AC_SWING to kaseikyo(0x01, 0x32),
                IrAction.AC_TIMER to kaseikyo(0x01, 0x34)
            ),
            acProtocol = "panasonic_stateful"
        ),
        IrProfile(
            id = "ac_tcl",
            brand = "TCL",
            category = ApplianceCategory.AIR_CONDITIONER,
            description = "TCL split AC (stateful)",
            actions = mapOf(
                IrAction.AC_SWING to nec(0xB7, 0x6B),
                IrAction.AC_TIMER to nec(0xB7, 0x6C)
            ),
            acProtocol = "tcl_stateful"
        )
    )

    private val fanProfiles: List<IrProfile> = listOf(
        IrProfile(
            id = "fan_asahi",
            brand = "Asahi",
            category = ApplianceCategory.FAN,
            description = "Asahi stand / tower fan (NEC IR)",
            actions = mapOf(
                IrAction.FAN_POWER to nec(0x01, 0x01),
                IrAction.FAN_SPEED to nec(0x01, 0x02),
                IrAction.FAN_OSCILLATE to nec(0x01, 0x03),
                IrAction.FAN_MODE to nec(0x01, 0x04),
                IrAction.FAN_TIMER to nec(0x01, 0x05)
            )
        ),
        IrProfile(
            id = "fan_standard",
            brand = "Standard / Hanabishi",
            category = ApplianceCategory.FAN,
            description = "Standard, Hanabishi & Camel electric fan (NEC IR)",
            actions = mapOf(
                IrAction.FAN_POWER to nec(0x02, 0x10),
                IrAction.FAN_SPEED to nec(0x02, 0x11),
                IrAction.FAN_OSCILLATE to nec(0x02, 0x12),
                IrAction.FAN_MODE to nec(0x02, 0x13),
                IrAction.FAN_TIMER to nec(0x02, 0x14)
            )
        ),
        IrProfile(
            id = "fan_kdk",
            brand = "KDK / Panasonic",
            category = ApplianceCategory.FAN,
            description = "KDK & Panasonic electric fan (Kaseikyo IR)",
            actions = mapOf(
                IrAction.FAN_POWER to kaseikyo(0x04, 0x01),
                IrAction.FAN_SPEED to kaseikyo(0x04, 0x02),
                IrAction.FAN_OSCILLATE to kaseikyo(0x04, 0x03),
                IrAction.FAN_MODE to kaseikyo(0x04, 0x04),
                IrAction.FAN_TIMER to kaseikyo(0x04, 0x05)
            )
        )
    )

    private val audioProfiles: List<IrProfile> = listOf(
        IrProfile(
            id = "audio_samsung",
            brand = "Samsung Soundbar",
            category = ApplianceCategory.AUDIO,
            description = "Samsung Soundbar / Home Theater (Samsung32 IR)",
            actions = mapOf(
                IrAction.POWER to samsung(0x2C, 0x02),
                IrAction.VOL_UP to samsung(0x2C, 0x07),
                IrAction.VOL_DOWN to samsung(0x2C, 0x0B),
                IrAction.MUTE to samsung(0x2C, 0x0F),
                IrAction.SOURCE to samsung(0x2C, 0x01),
                IrAction.PLAY to samsung(0x2C, 0x47),
                IrAction.PAUSE to samsung(0x2C, 0x4A),
                IrAction.REWIND to samsung(0x2C, 0x45),
                IrAction.FAST_FORWARD to samsung(0x2C, 0x48)
            )
        ),
        IrProfile(
            id = "audio_sony",
            brand = "Sony Audio",
            category = ApplianceCategory.AUDIO,
            description = "Sony Soundbar / AV Receiver (SIRC 15-bit IR)",
            actions = mapOf(
                IrAction.POWER to IrFrameSpec.Standard(IrEncoding.SONY_SIRC_15, 0x10, 0x15, repeats = 3),
                IrAction.VOL_UP to IrFrameSpec.Standard(IrEncoding.SONY_SIRC_15, 0x10, 0x12, repeats = 3),
                IrAction.VOL_DOWN to IrFrameSpec.Standard(IrEncoding.SONY_SIRC_15, 0x10, 0x13, repeats = 3),
                IrAction.MUTE to IrFrameSpec.Standard(IrEncoding.SONY_SIRC_15, 0x10, 0x14, repeats = 3),
                IrAction.SOURCE to IrFrameSpec.Standard(IrEncoding.SONY_SIRC_15, 0x10, 0x25, repeats = 3),
                IrAction.PLAY to IrFrameSpec.Standard(IrEncoding.SONY_SIRC_15, 0x10, 0x32, repeats = 3),
                IrAction.PAUSE to IrFrameSpec.Standard(IrEncoding.SONY_SIRC_15, 0x10, 0x39, repeats = 3)
            )
        ),
        IrProfile(
            id = "audio_lg",
            brand = "LG Soundbar",
            category = ApplianceCategory.AUDIO,
            description = "LG Soundbar / Mini Hi-Fi (NEC IR)",
            actions = mapOf(
                IrAction.POWER to nec(0x2A, 0x08),
                IrAction.VOL_UP to nec(0x2A, 0x02),
                IrAction.VOL_DOWN to nec(0x2A, 0x03),
                IrAction.MUTE to nec(0x2A, 0x09),
                IrAction.SOURCE to nec(0x2A, 0x0B),
                IrAction.PLAY to nec(0x2A, 0xB0),
                IrAction.PAUSE to nec(0x2A, 0xBA)
            )
        )
    )

    private val stbProfiles: List<IrProfile> = listOf(
        IrProfile(
            id = "stb_cignal",
            brand = "Cignal TV",
            category = ApplianceCategory.SET_TOP_BOX,
            description = "Cignal HD / Digital Set-Top Box (NEC IR)",
            actions = tvNecMap(
                addr = 0x1C,
                power = 0x01,
                volUp = 0x02,
                volDown = 0x03,
                mute = 0x04,
                chUp = 0x05,
                chDown = 0x06,
                source = 0x07,
                menu = 0x08,
                home = 0x09,
                up = 0x0A,
                down = 0x0B,
                left = 0x0C,
                right = 0x0D,
                ok = 0x0E,
                back = 0x0F,
                info = 0x1A
            )
        ),
        IrProfile(
            id = "stb_skycable",
            brand = "SkyCable",
            category = ApplianceCategory.SET_TOP_BOX,
            description = "SkyCable HD Box (NEC IR)",
            actions = tvNecMap(
                addr = 0x22,
                power = 0x0C,
                volUp = 0x10,
                volDown = 0x11,
                mute = 0x0D,
                chUp = 0x20,
                chDown = 0x21,
                menu = 0x12,
                up = 0x50,
                down = 0x51,
                left = 0x55,
                right = 0x56,
                ok = 0x57,
                back = 0x0A,
                info = 0x0F,
                digits = intArrayOf(0x00, 0x01, 0x02, 0x03, 0x04, 0x05, 0x06, 0x07, 0x08, 0x09)
            )
        ),
        IrProfile(
            id = "stb_dtv",
            brand = "ISDB-T / DTV Box",
            category = ApplianceCategory.SET_TOP_BOX,
            description = "Philippine Digital TV Box (Affordabox / Baron / Generic)",
            actions = tvNecMap(addr = 0x01)
        )
    )

    private val allProfiles: List<IrProfile> =
        tvProfiles + acProfiles + fanProfiles + audioProfiles + stbProfiles

    fun profilesFor(category: ApplianceCategory): List<IrProfile> =
        allProfiles.filter { it.category == category }

    fun findProfile(id: String): IrProfile? =
        allProfiles.firstOrNull { it.id == id }

    fun defaultProfile(category: ApplianceCategory): IrProfile =
        profilesFor(category).first()

    fun toIrAction(key: RemoteKey): IrAction = when (key) {
        RemoteKey.UP -> IrAction.UP
        RemoteKey.DOWN -> IrAction.DOWN
        RemoteKey.LEFT -> IrAction.LEFT
        RemoteKey.RIGHT -> IrAction.RIGHT
        RemoteKey.OK -> IrAction.OK
        RemoteKey.ENTER -> IrAction.OK
        RemoteKey.BACK -> IrAction.BACK
        RemoteKey.HOME -> IrAction.HOME
        RemoteKey.MENU -> IrAction.MENU
        RemoteKey.POWER -> IrAction.POWER
        RemoteKey.SOURCE -> IrAction.SOURCE
        RemoteKey.VOL_UP -> IrAction.VOL_UP
        RemoteKey.VOL_DOWN -> IrAction.VOL_DOWN
        RemoteKey.MUTE -> IrAction.MUTE
        RemoteKey.CH_UP -> IrAction.CH_UP
        RemoteKey.CH_DOWN -> IrAction.CH_DOWN
        RemoteKey.PLAY -> IrAction.PLAY
        RemoteKey.PAUSE -> IrAction.PAUSE
        RemoteKey.REWIND -> IrAction.REWIND
        RemoteKey.FAST_FORWARD -> IrAction.FAST_FORWARD
        RemoteKey.DIGIT_0 -> IrAction.DIGIT_0
        RemoteKey.DIGIT_1 -> IrAction.DIGIT_1
        RemoteKey.DIGIT_2 -> IrAction.DIGIT_2
        RemoteKey.DIGIT_3 -> IrAction.DIGIT_3
        RemoteKey.DIGIT_4 -> IrAction.DIGIT_4
        RemoteKey.DIGIT_5 -> IrAction.DIGIT_5
        RemoteKey.DIGIT_6 -> IrAction.DIGIT_6
        RemoteKey.DIGIT_7 -> IrAction.DIGIT_7
        RemoteKey.DIGIT_8 -> IrAction.DIGIT_8
        RemoteKey.DIGIT_9 -> IrAction.DIGIT_9
    }

    fun toIrAction(shortcut: TvShortcut): IrAction? = when (shortcut) {
        TvShortcut.SETTINGS -> IrAction.MENU
        TvShortcut.INFO -> IrAction.INFO
        TvShortcut.WIFI,
        TvShortcut.BLUETOOTH,
        TvShortcut.GUIDE,
        TvShortcut.CAPTIONS,
        TvShortcut.SLEEP,
        TvShortcut.PICTURE_MODE,
        TvShortcut.AUDIO_OUTPUT -> null
    }
}
