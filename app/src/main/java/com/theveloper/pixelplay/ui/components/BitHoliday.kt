package com.theveloper.pixelplay.ui.components

import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import java.time.LocalDate

/** Bit 节日限定外观（开发者选项可强制预览）。 */
enum class BitHoliday(val key: String) {
    SPRING_FESTIVAL("spring_festival"),
    NATIONAL_DAY("national_day"),
    MID_AUTUMN("mid_autumn"),
    DRAGON_BOAT("dragon_boat"),
    HALLOWEEN("halloween"),
    CHRISTMAS("christmas"),
    BIRTHDAY("birthday"),
}

data class BitHolidayPalette(
    val glow: Color,
    val blush: Color,
    val happyEyes: Boolean,
    val faceDx: Float = 0f,
    val faceDy: Float = 0f,
)

val BitHoliday.palette: BitHolidayPalette
    get() = when (this) {
        BitHoliday.SPRING_FESTIVAL -> BitHolidayPalette(Color(0x47FFD573), Color(0xFFFF7A7A), happyEyes = true)
        BitHoliday.NATIONAL_DAY -> BitHolidayPalette(Color(0x42FF7462), Color(0xFFFF7A70), happyEyes = true)
        BitHoliday.MID_AUTUMN -> BitHolidayPalette(Color(0x4CFFE89E), Color(0xFFFF9EB5), happyEyes = false, faceDx = 0.45f, faceDy = -0.42f)
        BitHoliday.DRAGON_BOAT -> BitHolidayPalette(Color(0x3DB6FFE0), Color(0xFFFF94A8), happyEyes = true, faceDx = -0.08f, faceDy = -0.08f)
        BitHoliday.HALLOWEEN -> BitHolidayPalette(Color(0x4DB692FF), Color(0xFFFF9F5A), happyEyes = false, faceDx = 0.20f, faceDy = -0.08f)
        BitHoliday.CHRISTMAS -> BitHolidayPalette(Color(0x42EBFFFA), Color(0xFFFF7E8C), happyEyes = true, faceDy = -0.22f)
        BitHoliday.BIRTHDAY -> BitHolidayPalette(Color(0x3DFFE07D), Color(0xFFFF7FA0), happyEyes = true)
    }

object BitHolidayPreviewState {
    const val AUTO = "auto"
    const val OFF = "off"

    /** 由 MainActivity 同步自 DataStore；Compose 读取时自动重组 BitMascotCanvas。 */
    var settingKey by mutableStateOf(AUTO)

    fun resolve(today: LocalDate = LocalDate.now()): BitHoliday? = resolve(settingKey, today)

    fun resolve(key: String, today: LocalDate = LocalDate.now()): BitHoliday? {
        if (key == OFF) return null
        if (key != AUTO) return BitHoliday.entries.firstOrNull { it.key == key }
        return holidayForDate(today)
    }
}

/** 按公历/农历规则匹配节日；使用 Android ICU ChineseCalendar（API 24+）。 */
fun holidayForDate(date: LocalDate): BitHoliday? {
    val month = date.monthValue
    val day = date.dayOfMonth
    // 公历固定日期节日
    if (month == 10 && day in 1..7) return BitHoliday.NATIONAL_DAY
    if ((month == 10 && day >= 30) || (month == 11 && day == 1)) return BitHoliday.HALLOWEEN
    if (month == 12 && day in 23..26) return BitHoliday.CHRISTMAS

    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return null
    return runCatching {
        val cc = android.icu.util.ChineseCalendar().apply { timeInMillis = date.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli() }
        if (cc.get(android.icu.util.ChineseCalendar.IS_LEAP_MONTH) != 0) return null
        val lunarMonth = cc.get(android.icu.util.ChineseCalendar.MONTH) + 1
        val lunarDay = cc.get(android.icu.util.ChineseCalendar.DAY_OF_MONTH)
        when {
            (lunarMonth == 1 && lunarDay in 1..7) || (lunarMonth == 12 && lunarDay >= 29) -> BitHoliday.SPRING_FESTIVAL
            lunarMonth == 8 && lunarDay == 15 -> BitHoliday.MID_AUTUMN
            lunarMonth == 5 && lunarDay == 5 -> BitHoliday.DRAGON_BOAT
            else -> null
        }
    }.getOrNull()
}
