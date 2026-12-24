/*
 * Slingshot Organizer
 * Copyright (C) 2021-2026 Slingshot Collective
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.slingshot.planner.shared.data

import com.slingshot.planner.shared.model.HistoricalEventItem
import com.slingshot.planner.shared.model.SimpleDate
import com.slingshot.planner.shared.platform.PlatformTime
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.tan

/**
 * Pure Kotlin Multiplatform calculator for movable annual holidays, religious observances,
 * equinoxes/solstices, perihelion/aphelion, and meteor shower peaks across `1900`–`2100`.
 *
 * Keeps year-varying dates out of static `historicalevents.txt` so every calendar year displays
 * its own accurate movable dates.
 */
object MovableHolidaysEngine {

    private const val JDN_UNIX_EPOCH = 2440588L // 1970-01-01 noon UTC
    private const val JD_UNIX_EPOCH = 2440587.5 // 1970-01-01 00:00 UTC
    private const val HEBREW_EPOCH_JDN = 347997L

    private val zodiacAnimals = listOf(
        "Rat", "Ox", "Tiger", "Rabbit", "Dragon", "Snake",
        "Horse", "Goat", "Monkey", "Rooster", "Dog", "Pig"
    )

    private data class EquinoxTerm(val a: Int, val b: Double, val c: Double)

    private val meeusEquinoxTerms = listOf(
        EquinoxTerm(485, 324.96, 1934.136),
        EquinoxTerm(203, 337.23, 32964.467),
        EquinoxTerm(199, 342.08, 20.186),
        EquinoxTerm(182, 27.85, 445267.112),
        EquinoxTerm(156, 73.14, 45036.886),
        EquinoxTerm(136, 171.52, 22518.443),
        EquinoxTerm(77, 222.54, 65928.934),
        EquinoxTerm(74, 296.72, 3034.906),
        EquinoxTerm(70, 243.58, 9037.513),
        EquinoxTerm(58, 119.81, 33718.147),
        EquinoxTerm(52, 297.17, 150.678),
        EquinoxTerm(50, 21.02, 2281.226),
        EquinoxTerm(45, 247.54, 29929.562),
        EquinoxTerm(44, 325.15, 31555.956),
        EquinoxTerm(29, 60.93, 4443.417),
        EquinoxTerm(18, 155.12, 67555.328),
        EquinoxTerm(17, 288.79, 4562.452),
        EquinoxTerm(16, 198.04, 62894.029),
        EquinoxTerm(14, 199.76, 31436.921),
        EquinoxTerm(12, 95.39, 14577.848),
        EquinoxTerm(12, 287.11, 31931.756),
        EquinoxTerm(12, 320.81, 34777.259),
        EquinoxTerm(9, 227.73, 1222.114),
        EquinoxTerm(8, 15.45, 16859.074)
    )

    private data class MoonLonTerm(val coeff: Int, val d: Int, val m: Int, val mp: Int, val f: Int)

    private val moonLonTerms = listOf(
        MoonLonTerm(6288774, 0, 0, 1, 0),
        MoonLonTerm(1274027, 2, 0, -1, 0),
        MoonLonTerm(658314, 2, 0, 0, 0),
        MoonLonTerm(213618, 0, 0, 2, 0),
        MoonLonTerm(-185116, 0, 1, 0, 0),
        MoonLonTerm(-114332, 0, 0, 0, 2),
        MoonLonTerm(58793, 2, 0, -2, 0),
        MoonLonTerm(57066, 2, -1, -1, 0),
        MoonLonTerm(53322, 2, 0, 1, 0),
        MoonLonTerm(45758, 2, -1, 0, 0),
        MoonLonTerm(-40923, 0, 1, -1, 0),
        MoonLonTerm(-34720, 1, 0, 0, 0),
        MoonLonTerm(-30383, 0, 1, 1, 0),
        MoonLonTerm(15327, 2, 0, 0, -2),
        MoonLonTerm(-12528, 0, 0, 1, 2),
        MoonLonTerm(10980, 0, 0, 1, -2),
        MoonLonTerm(10675, 4, 0, -1, 0),
        MoonLonTerm(10034, 0, 0, 3, 0),
        MoonLonTerm(8548, 4, 0, -2, 0),
        MoonLonTerm(-7888, 2, 1, -1, 0),
        MoonLonTerm(-6766, 2, 1, 0, 0),
        MoonLonTerm(-5163, 1, 0, -1, 0),
        MoonLonTerm(4987, 1, 1, 0, 0),
        MoonLonTerm(4036, 2, -1, 1, 0)
    )

    private data class MeteorShowerSpec(
        val approxMonth: Int,
        val approxDay: Int,
        val targetSolarLonDeg: Double,
        val label: String
    )

    private val meteorShowers = listOf(
        MeteorShowerSpec(1, 3, 283.15, "Peak of Quadrantid meteor shower"),
        MeteorShowerSpec(4, 22, 32.45, "Lyrid meteor shower peaks"),
        MeteorShowerSpec(5, 5, 45.20, "Eta Aquarid meteor shower"),
        MeteorShowerSpec(7, 28, 125.80, "Delta Aquarid meteor shower"),
        MeteorShowerSpec(8, 12, 140.25, "Peak of Perseid meteor shower"),
        MeteorShowerSpec(10, 21, 208.20, "Orionid meteor shower"),
        MeteorShowerSpec(11, 17, 235.40, "Peak of Leonid meteor shower"),
        MeteorShowerSpec(12, 14, 262.35, "Geminid meteor shower")
    )

    private val cacheByYear = mutableMapOf<Int, Map<SimpleDate, List<HistoricalEventItem>>>()

    fun getMovableEventsForDate(date: SimpleDate): List<HistoricalEventItem> {
        if (date.year < SimpleDate.MIN_YEAR || date.year > SimpleDate.MAX_YEAR) return emptyList()
        val yearMap = cacheByYear.getOrPut(date.year) { computeMovableEventsForYear(date.year) }
        return yearMap[date].orEmpty()
    }

    internal fun computeMovableEventsForYear(year: Int): Map<SimpleDate, List<HistoricalEventItem>> {
        val bucket = mutableMapOf<SimpleDate, MutableList<HistoricalEventItem>>()

        fun add(date: SimpleDate, description: String) {
            if (date.year != year) return
            val list = bucket.getOrPut(date) { mutableListOf() }
            if (list.none { it.event == description }) {
                list.add(
                    HistoricalEventItem(
                        day = date.day.toString(),
                        month = date.monthNameLower,
                        year = "",
                        event = description
                    )
                )
            }
        }

        // 1. Weekday-based & observed civic holidays / DST
        if (year >= 1986) {
            add(nthWeekdayOfMonth(year, 1, weekdayMonZero = 0, n = 3), "Martin Luther King, Jr. Day holiday")
        }
        val presidentsDay = if (year >= 1971) {
            nthWeekdayOfMonth(year, 2, weekdayMonZero = 0, n = 3)
        } else {
            SimpleDate(year, 2, 22)
        }
        add(presidentsDay, "Presidents Day bank holiday")

        if (year >= 2007) {
            add(
                nthWeekdayOfMonth(year, 3, weekdayMonZero = 6, n = 2),
                "Daylight savings begins at 2 am - spring forward an hour"
            )
            add(
                nthWeekdayOfMonth(year, 11, weekdayMonZero = 6, n = 1),
                "Daylight savings time ends at 2 am - Fall back an hour"
            )
        } else if (year >= 1987) {
            add(
                nthWeekdayOfMonth(year, 4, weekdayMonZero = 6, n = 1),
                "Daylight savings begins at 2 am - spring forward an hour"
            )
            add(
                lastWeekdayOfMonth(year, 10, weekdayMonZero = 6),
                "Daylight savings time ends at 2 am - Fall back an hour"
            )
        } else if (year >= 1967) {
            add(
                lastWeekdayOfMonth(year, 4, weekdayMonZero = 6),
                "Daylight savings begins at 2 am - spring forward an hour"
            )
            add(
                lastWeekdayOfMonth(year, 10, weekdayMonZero = 6),
                "Daylight savings time ends at 2 am - Fall back an hour"
            )
        }

        if (year >= 1999) {
            add(
                lastWeekdayOfMonth(year, 4, weekdayMonZero = 2),
                "Denim Day - protest Italian court overturning of rape conviction because victim wore jeans"
            )
        }
        add(lastWeekdayOfMonth(year, 4, weekdayMonZero = 4), "Arbor Day, US")

        if (year >= 1914) {
            add(nthWeekdayOfMonth(year, 5, weekdayMonZero = 6, n = 2), "Mother’s Day in US")
        }
        add(mondayOnOrBefore(SimpleDate(year, 5, 24)), "Victoria Day (Canada)")

        val memorialDay = if (year >= 1971) {
            lastWeekdayOfMonth(year, 5, weekdayMonZero = 0)
        } else {
            SimpleDate(year, 5, 30)
        }
        add(memorialDay, "Memorial Day")

        val juneteenthActual = SimpleDate(year, 6, 19)
        if (year >= 2021) {
            val juneteenthObserved = observedUsFederalHoliday(juneteenthActual)
            add(juneteenthObserved, "Juneteenth (bank holiday)")
            if (juneteenthObserved != juneteenthActual) {
                add(juneteenthActual, "Juneteenth")
            }
        } else {
            add(juneteenthActual, "Juneteenth")
        }

        if (year >= 1910) {
            add(nthWeekdayOfMonth(year, 6, weekdayMonZero = 6, n = 3), "Father's Day")
        }

        add(nthWeekdayOfMonth(year, 9, weekdayMonZero = 0, n = 1), "Labor Day (US bank holiday)")

        if (year >= 1957) {
            add(nthWeekdayOfMonth(year, 10, weekdayMonZero = 0, n = 2), "Canadian Thanksgiving")
        }
        val indigenousDay = if (year >= 1971) {
            nthWeekdayOfMonth(year, 10, weekdayMonZero = 0, n = 2)
        } else {
            SimpleDate(year, 10, 12)
        }
        add(indigenousDay, "Indigenous People’s Day / Columbus Day (USA)")

        if (year >= 1954) {
            val veteransActual = SimpleDate(year, 11, 11)
            val veteransObserved = observedUsFederalHoliday(veteransActual)
            add(veteransObserved, "Veterans Day observed (bank holiday)")
            if (veteransObserved != veteransActual) {
                add(veteransActual, "Veterans Day")
            }
        }

        val mexRevObserved = if (year >= 2006) {
            nthWeekdayOfMonth(year, 11, weekdayMonZero = 0, n = 3)
        } else {
            SimpleDate(year, 11, 20)
        }
        add(mexRevObserved, "Mexico Revolution Day observed (bank holiday in Mexico)")

        val usThanksgiving = nthWeekdayOfMonth(year, 11, weekdayMonZero = 3, n = 4)
        add(usThanksgiving, "Thanksgiving (United States)")
        if (year >= 1992) {
            add(usThanksgiving.plusDays(1), "Buy Nothing Day")
        }

        // 2. Easter-cycle Christian holidays (Gregorian Computus)
        val easter = computeEasterSunday(year)
        add(easter.plusDays(-47), "Mardi Gras")
        add(easter.plusDays(-46), "Ash Wednesday (Christian)")
        add(easter.plusDays(-7), "Palm Sunday (Christian)")
        add(easter.plusDays(-2), "Good Friday (Christian)")
        add(easter, "Easter Sunday (Christian)")

        // 3. Jewish (Hebrew Lunisolar) holidays (begins at sundown = Erev date)
        val hySpring = year + 3760
        val hyFall = year + 3761
        add(jdnToDate(purim14AdarJdn(hySpring) - 1L), "Purim starts at sundown (Jewish)")
        add(jdnToDate(nisan15Jdn(hySpring) - 1L), "Passover begins at sundown (Jewish)")
        add(
            jdnToDate(roshHashanahJdn(hyFall) - 1L),
            "Rosh Hashanah begins at sundown (Jewish New Year $hyFall)"
        )
        add(jdnToDate(roshHashanahJdn(hyFall) + 8L), "Yom Kippur begins at sundown (Jewish)")
        // Check both hySpring and hyFall for 24 Kislev (in case Erev Chanukah falls on Jan 1 or late Dec)
        for (hy in listOf(hySpring, hyFall)) {
            add(jdnToDate(kislev25Jdn(hy) - 1L), "Chanukah begins at sundown (Jewish)")
        }

        // 4. Islamic (Umm al-Qura Hijri) holidays (handles years where a Hijri date occurs twice)
        val hyApprox = ((year - 622) * 33) / 32
        val islamicSpecs = listOf(
            Triple(9, 1, "Ramadan begins at sunset (Muslim)"),
            Triple(10, 1, "Eid al-Fitr begins at sundown (Muslim)"),
            Triple(12, 10, "Eid al Adha begins at sunset (Muslim)"),
            Triple(3, 12, "Mawlid al-Nabi begins at sundown (Muslim)")
        )
        for (hy in (hyApprox - 1)..(hyApprox + 2)) {
            for ((hm, hd, label) in islamicSpecs) {
                val monthStart = ummAlQuraMonthStart(hy, hm)
                val holidayDate = monthStart.plusDays(hd - 1)
                add(holidayDate, label)
            }
        }

        // 5. East Asian Lunar New Year
        val (lnyDate, lnyLabel) = computeLunarNewYear(year)
        add(lnyDate, lnyLabel)

        // 6. Equinoxes, Solstices, and Persian/Zoroastrian Nowruz
        for (season in 0..3) {
            val jde = equinoxSolsticeJde(year, season)
            val epochMs = jdeToEpochMs(jde, year)
            val localDt = PlatformTime.epochMsToLocalDateTime(epochMs)
            val tzShort = PlatformTime.timezoneShortName(epochMs)
            val hhMm = "${localDt.hour.toString().padStart(2, '0')}:${localDt.minute.toString().padStart(2, '0')}"
            val timeWithTz = if (tzShort.isNotBlank()) "$hhMm $tzShort" else hhMm

            val label = when (season) {
                0 -> "Spring (vernal) equinox; first day of Spring ($timeWithTz)"
                1 -> "Summer Solstice $timeWithTz"
                2 -> "Autumn Equinox ($timeWithTz)"
                else -> "Winter Solstice $timeWithTz"
            }
            add(localDt.date, label)

            if (season == 0) {
                // Solar Hijri 1 Farvardin (Nowruz): Vernal equinox before/after Tehran true solar noon (~12:04 IRST = 08:34 UTC)
                val tehranShiftedMs = epochMs + (3 * 3600_000L + 26 * 60_000L) // +03:26 so 12:04 IRST maps to 12:00
                val tehranDays = floorDivLong(tehranShiftedMs, SimpleDate.DAY_IN_MS)
                val tehranMsOfDay = tehranShiftedMs - tehranDays * SimpleDate.DAY_IN_MS
                val baseDate = SimpleDate.fromEpochDays(tehranDays)
                val nowruzDate = if (tehranMsOfDay >= 12L * 3600_000L) baseDate.plusDays(1) else baseDate
                add(nowruzDate, "Nowruz, Zoroastrian/Persian New Year")
            }
        }

        // 7. Perihelion & Aphelion
        val (periDate, aphDate) = computePerihelionAndAphelion(year)
        add(periDate, "Perihelion - Earth closest to sun")
        add(aphDate, "Aphelion - Earth farthest from Sun")

        // 8. Meteor shower peaks (by Earth solar longitude)
        for (spec in meteorShowers) {
            val peakDate = computeMeteorShowerDate(year, spec)
            add(peakDate, spec.label)
        }

        // 9. Hindu & Jain Lunisolar holidays (Sidereal Lahiri Panchang)
        for ((hDate, hLabel) in computeHinduJainHolidays(year)) {
            add(hDate, hLabel)
        }

        return bucket
    }

    // --- Civil Weekday Helpers ---

    private fun nthWeekdayOfMonth(year: Int, month: Int, weekdayMonZero: Int, n: Int): SimpleDate {
        val first = SimpleDate(year, month, 1)
        val offset = (weekdayMonZero - first.dayOfWeekMondayZero + 7) % 7
        return first.plusDays(offset + (n - 1) * 7)
    }

    private fun lastWeekdayOfMonth(year: Int, month: Int, weekdayMonZero: Int): SimpleDate {
        val last = SimpleDate(year, month, SimpleDate.daysInMonth(year, month))
        val back = (last.dayOfWeekMondayZero - weekdayMonZero + 7) % 7
        return last.plusDays(-back)
    }

    private fun mondayOnOrBefore(anchor: SimpleDate): SimpleDate =
        anchor.plusDays(-anchor.dayOfWeekMondayZero)

    private fun observedUsFederalHoliday(actual: SimpleDate): SimpleDate =
        when (actual.dayOfWeekMondayZero) {
            5 -> actual.plusDays(-1) // Saturday -> Friday
            6 -> actual.plusDays(1)  // Sunday -> Monday
            else -> actual
        }

    private fun dateToJdn(date: SimpleDate): Long = date.toEpochDays() + JDN_UNIX_EPOCH

    private fun jdnToDate(jdn: Long): SimpleDate = SimpleDate.fromEpochDays(jdn - JDN_UNIX_EPOCH)

    private fun floorDivLong(a: Long, b: Long): Long {
        var r = a / b
        if ((a xor b) < 0L && r * b != a) r--
        return r
    }

    // --- Western Gregorian Easter (Anonymous Gregorian / Meeus) ---

    internal fun computeEasterSunday(year: Int): SimpleDate {
        val a = year % 19
        val b = year / 100
        val c = year % 100
        val d = b / 4
        val e = b % 4
        val f = (b + 8) / 25
        val g = (b - f + 1) / 3
        val h = (19 * a + b - d - g + 15) % 30
        val i = c / 4
        val k = c % 4
        val l = (32 + 2 * e + 2 * i - h - k) % 7
        val m = (a + 11 * h + 22 * l) / 451
        val month = (h + l - 7 * m + 114) / 31
        val day = ((h + l - 7 * m + 114) % 31) + 1
        return SimpleDate(year, month, day)
    }

    // --- Hebrew Lunisolar Calendar (Dershowitz & Reingold) ---

    private fun isHebrewLeapYear(hy: Int): Boolean =
        modPositive(7L * hy + 1L, 19L) < 7L

    private fun modPositive(a: Long, m: Long): Long {
        val r = a % m
        return if (r < 0L) r + m else r
    }

    private fun hebrewElapsedDays(hy: Int): Long {
        val prev = (hy - 1).toLong()
        val monthsElapsed = 235L * floorDivLong(prev, 19L) +
            12L * modPositive(prev, 19L) +
            floorDivLong(7L * modPositive(prev, 19L) + 1L, 19L)

        val partsElapsed = 204L + 793L * modPositive(monthsElapsed, 1080L)
        val hoursElapsed = 5L + 12L * monthsElapsed +
            793L * floorDivLong(monthsElapsed, 1080L) +
            floorDivLong(partsElapsed, 1080L)

        val conjunctionDay = 1L + 29L * monthsElapsed + floorDivLong(hoursElapsed, 24L)
        val conjunctionParts = 1080L * modPositive(hoursElapsed, 24L) + modPositive(partsElapsed, 1080L)

        val dow = modPositive(conjunctionDay, 7L)
        val altDay = if (
            conjunctionParts >= 19440L ||
            (dow == 2L && conjunctionParts >= 9924L && !isHebrewLeapYear(hy)) ||
            (dow == 1L && conjunctionParts >= 16789L && isHebrewLeapYear(hy - 1))
        ) {
            conjunctionDay + 1L
        } else {
            conjunctionDay
        }

        val altDow = modPositive(altDay, 7L)
        return if (altDow == 0L || altDow == 3L || altDow == 5L) altDay + 1L else altDay
    }

    private fun roshHashanahJdn(hy: Int): Long = HEBREW_EPOCH_JDN + hebrewElapsedDays(hy)

    private fun kislev25Jdn(hy: Int): Long {
        val yearLen = (roshHashanahJdn(hy + 1) - roshHashanahJdn(hy)).toInt()
        val cheshvanLen = if (yearLen % 10 == 5) 30L else 29L
        return roshHashanahJdn(hy) + 30L + cheshvanLen + 24L
    }

    private fun nisan15Jdn(hy: Int): Long = roshHashanahJdn(hy + 1) - 163L

    private fun purim14AdarJdn(hy: Int): Long = roshHashanahJdn(hy + 1) - 193L

    // --- Astronomical Algorithms (Jean Meeus) ---

    private fun degToRad(deg: Double): Double = deg * (PI / 180.0)

    private fun radToDeg(rad: Double): Double = rad * (180.0 / PI)

    private fun normDeg(deg: Double): Double {
        val r = deg % 360.0
        return if (r < 0.0) r + 360.0 else r
    }

    private fun deltaTSeconds(year: Int): Double {
        val t = year - 2000.0
        return 62.92 + 0.32217 * t + 0.005589 * t * t
    }

    private fun jdeToEpochMs(jde: Double, year: Int): Long =
        ((jde - JD_UNIX_EPOCH) * 86_400_000.0 - deltaTSeconds(year) * 1000.0).roundToLong()

    private fun sunApparentLongitude(jde: Double): Double {
        val t = (jde - 2451545.0) / 36525.0
        val l0 = normDeg(280.46646 + 36000.76983 * t + 0.0003032 * t * t)
        val m = degToRad(normDeg(357.52911 + 35999.05029 * t - 0.0001537 * t * t))
        val c = (1.914602 - 0.004817 * t - 0.000014 * t * t) * sin(m) +
            (0.019993 - 0.000101 * t) * sin(2.0 * m) +
            0.000289 * sin(3.0 * m)
        val trueLon = l0 + c
        val omega = degToRad(125.04 - 1934.136 * t)
        return normDeg(trueLon - 0.00569 - 0.00478 * sin(omega))
    }

    private fun moonApparentLongitude(jde: Double): Double {
        val t = (jde - 2451545.0) / 36525.0
        val lp = normDeg(218.3164477 + 481267.88123421 * t - 0.0015786 * t * t)
        val d = degToRad(normDeg(297.8501921 + 445267.1114034 * t - 0.0018819 * t * t))
        val m = degToRad(normDeg(357.5291092 + 35999.0502909 * t - 0.0001536 * t * t))
        val mp = degToRad(normDeg(134.9633964 + 477198.8675055 * t + 0.0087414 * t * t))
        val f = degToRad(normDeg(93.2720950 + 483202.0175233 * t - 0.0036539 * t * t))
        val e = 1.0 - 0.002516 * t - 0.0000074 * t * t

        var sigmaL = 0.0
        for (term in moonLonTerms) {
            val mult = if (term.m != 0) e.pow(abs(term.m)) else 1.0
            sigmaL += term.coeff * mult * sin(term.d * d + term.m * m + term.mp * mp + term.f * f)
        }
        return normDeg(lp + sigmaL / 1_000_000.0)
    }

    private fun newMoonJde(k: Int): Double {
        val kd = k.toDouble()
        val t = kd / 1236.85
        val jde = 2451550.09766 +
            29.530588861 * kd +
            0.00015437 * t * t -
            0.000000150 * t * t * t +
            0.00000000073 * t * t * t * t
        val e = 1.0 - 0.002516 * t - 0.0000074 * t * t
        val m = degToRad(normDeg(2.5534 + 29.10535670 * kd - 0.0000014 * t * t))
        val mp = degToRad(normDeg(201.5643 + 385.81693528 * kd + 0.0107582 * t * t))
        val f = degToRad(normDeg(160.7108 + 390.67050284 * kd - 0.0016118 * t * t))
        val om = degToRad(normDeg(124.7746 - 1.56375588 * kd + 0.0020672 * t * t))

        val corr = -0.40720 * sin(mp) +
            0.17241 * e * sin(m) +
            0.01608 * sin(2.0 * mp) +
            0.01039 * sin(2.0 * f) +
            0.00739 * e * sin(mp - m) -
            0.00514 * e * sin(mp + m) +
            0.00208 * e * e * sin(2.0 * m) -
            0.00111 * sin(mp - 2.0 * f) -
            0.00057 * sin(mp + 2.0 * f) +
            0.00056 * e * sin(2.0 * mp + m) -
            0.00042 * sin(3.0 * mp) +
            0.00042 * e * sin(m + 2.0 * f) +
            0.00038 * e * sin(m - 2.0 * f) -
            0.00024 * e * sin(2.0 * mp - m) -
            0.00017 * sin(om)
        return jde + corr
    }

    private fun equinoxSolsticeJde(year: Int, season: Int): Double {
        val y = (year - 2000.0) / 1000.0
        val jde0 = when (season) {
            0 -> 2451623.80984 + 365242.37404 * y + 0.05169 * y * y - 0.00411 * y * y * y - 0.00057 * y.pow(4)
            1 -> 2451716.56767 + 365241.62603 * y + 0.00325 * y * y + 0.00888 * y * y * y - 0.00030 * y.pow(4)
            2 -> 2451810.21715 + 365242.01767 * y - 0.11575 * y * y + 0.00337 * y * y * y + 0.00078 * y.pow(4)
            else -> 2451900.05952 + 365242.74049 * y - 0.06223 * y * y - 0.00823 * y * y * y + 0.00032 * y.pow(4)
        }
        val t = (jde0 - 2451545.0) / 36525.0
        val w = 35999.373 * t - 2.47
        val dl = 1.0 + 0.0334 * cos(degToRad(w)) + 0.0007 * cos(degToRad(2.0 * w))
        var s = 0.0
        for (term in meeusEquinoxTerms) {
            s += term.a * cos(degToRad(term.b + term.c * t))
        }
        return jde0 + (0.00001 * s) / dl
    }

    private fun computePerihelionAndAphelion(year: Int): Pair<SimpleDate, SimpleDate> {
        val kPeri = (0.99997 * (year - 2000.01)).roundToInt().toDouble()
        var jdePeri = 2451547.507 + 365.2596358 * kPeri + 0.0000000156 * kPeri * kPeri
        jdePeri += 1.278 * sin(degToRad(328.41 + 132.788585 * kPeri)) -
            0.055 * sin(degToRad(316.13 + 584.903153 * kPeri)) -
            0.091 * sin(degToRad(346.20 + 450.380738 * kPeri)) -
            0.056 * sin(degToRad(136.95 + 659.306737 * kPeri)) -
            0.045 * sin(degToRad(249.52 + 329.653368 * kPeri))

        val kAph = kPeri + 0.5
        var jdeAph = 2451547.507 + 365.2596358 * kAph + 0.0000000156 * kAph * kAph
        jdeAph += -1.352 * sin(degToRad(328.41 + 132.788585 * kAph)) +
            0.061 * sin(degToRad(316.13 + 584.903153 * kAph)) +
            0.062 * sin(degToRad(346.20 + 450.380738 * kAph)) +
            0.029 * sin(degToRad(136.95 + 659.306737 * kAph)) +
            0.031 * sin(degToRad(249.52 + 329.653368 * kAph))

        val periLocal = PlatformTime.epochMsToLocalDateTime(jdeToEpochMs(jdePeri, year)).date
        val aphLocal = PlatformTime.epochMsToLocalDateTime(jdeToEpochMs(jdeAph, year)).date
        return periLocal to aphLocal
    }

    private fun computeMeteorShowerDate(year: Int, spec: MeteorShowerSpec): SimpleDate {
        var jde = dateToJdn(SimpleDate(year, spec.approxMonth, spec.approxDay)).toDouble()
        repeat(5) {
            val cur = sunApparentLongitude(jde)
            var diff = (spec.targetSolarLonDeg - cur) % 360.0
            if (diff > 180.0) diff -= 360.0
            if (diff < -180.0) diff += 360.0
            jde += diff / 0.9856
        }
        return PlatformTime.epochMsToLocalDateTime(jdeToEpochMs(jde, year)).date
    }

    // --- Chinese / East Asian Lunar New Year (UTC+8 Beijing Astronomical Rule) ---

    private fun jdeToBeijingDate(jde: Double, year: Int): SimpleDate {
        val beijingMs = jdeToEpochMs(jde, year) + 8L * 3600_000L
        return SimpleDate.fromEpochDays(floorDivLong(beijingMs, SimpleDate.DAY_IN_MS))
    }

    private fun hasMajorSolarTermBetweenBeijingDates(dStart: SimpleDate, dEnd: SimpleDate): Boolean {
        // Midnight CST (UTC+8) = JDN - 0.5 - 8/24
        val jd1 = dateToJdn(dStart) - 0.5 - (8.0 / 24.0)
        val jd2 = dateToJdn(dEnd) - 0.5 - (8.0 / 24.0)
        val l1 = sunApparentLongitude(jd1)
        var l2 = sunApparentLongitude(jd2)
        if (l2 < l1) l2 += 360.0
        return floor(l1 / 30.0).toInt() != floor((l2 - 1e-9) / 30.0).toInt()
    }

    private fun computeLunarNewYear(year: Int): Pair<SimpleDate, String> {
        val wsPrev = jdeToBeijingDate(equinoxSolsticeJde(year - 1, 3), year - 1)
        val wsCurr = jdeToBeijingDate(equinoxSolsticeJde(year, 3), year)
        val k0 = ((year - 2000.0) * 12.3685).roundToInt() - 3
        val newMoons = (k0 until (k0 + 20)).map { k -> jdeToBeijingDate(newMoonJde(k), year) }

        val idxPrev = newMoons.indexOfLast { it <= wsPrev }.coerceAtLeast(0)
        val idxCurr = newMoons.indexOfLast { it <= wsCurr }.coerceAtLeast(idxPrev + 12)

        val lnyDate = if (idxCurr - idxPrev == 12) {
            newMoons[idxPrev + 2]
        } else {
            val leapIn12thOr1st =
                !hasMajorSolarTermBetweenBeijingDates(newMoons[idxPrev + 1], newMoons[idxPrev + 2]) ||
                    !hasMajorSolarTermBetweenBeijingDates(newMoons[idxPrev + 2], newMoons[idxPrev + 3])
            if (leapIn12thOr1st) newMoons[idxPrev + 3] else newMoons[idxPrev + 2]
        }

        val animalIdx = modPositive((year - 4).toLong(), 12L).toInt()
        val animal = zodiacAnimals[animalIdx]
        val chineseYear = year + 2698
        return lnyDate to "Lunar New Year (Year of the $animal – $chineseYear)"
    }

    // --- Islamic Umm al-Qura Calendar (Makkah Conjunction & Moonset-after-Sunset) ---

    private fun ummAlQuraMonthStart(hy: Int, hm: Int): SimpleDate {
        val k = (hy - 1420) * 12 + (hm - 1) - 9
        val gyEst = 622 + (hy * 32) / 33
        val jdNm = newMoonJde(k) - deltaTSeconds(gyEst) / 86400.0

        val makkahMs = ((jdNm - JD_UNIX_EPOCH) * 86_400_000.0).roundToLong() + 3L * 3600_000L
        val candDate = SimpleDate.fromEpochDays(floorDivLong(makkahMs, SimpleDate.DAY_IN_MS))

        for (offset in 0..2) {
            val d = candDate.plusDays(offset)
            val (jdSunset, moonAltDeg) = makkahSunsetAndMoonAltitude(d)
            if (jdNm < jdSunset && moonAltDeg > 0.12) {
                return d.plusDays(1)
            }
        }
        return candDate.plusDays(2)
    }

    private fun makkahSunsetAndMoonAltitude(date: SimpleDate): Pair<Double, Double> {
        val makkahLat = degToRad(21.4225)
        val makkahLonDeg = 39.8262
        val jdn = dateToJdn(date)
        val jdNoon = jdn - 0.5 + (12.0 - makkahLonDeg / 15.0) / 24.0
        val eps = degToRad(23.439 - 0.0000004 * (jdNoon - 2451545.0))

        val lamSun = degToRad(sunApparentLongitude(jdNoon))
        val decSun = asin(sin(eps) * sin(lamSun))
        val raSun = atan2(cos(eps) * sin(lamSun), cos(lamSun))

        val cosH0 = ((sin(degToRad(-0.8333)) - sin(makkahLat) * sin(decSun)) /
            (cos(makkahLat) * cos(decSun))).coerceIn(-1.0, 1.0)
        val h0Hours = radToDeg(acos(cosH0)) / 15.0

        val tNoon = (jdNoon - 2451545.0) / 36525.0
        val l0Rad = degToRad(normDeg(280.46646 + 36000.76983 * tNoon))
        val eotDeg = radToDeg(atan2(sin(l0Rad - raSun), cos(l0Rad - raSun)))
        val jdSunset = jdNoon + (h0Hours - eotDeg / 15.0) / 24.0

        val ts = (jdSunset - 2451545.0) / 36525.0
        val lamMoon = degToRad(moonApparentLongitude(jdSunset))
        val f = degToRad(normDeg(93.2720950 + 483202.0175233 * ts))
        val d = degToRad(normDeg(297.8501921 + 445267.1114034 * ts))
        val mp = degToRad(normDeg(134.9633964 + 477198.8675055 * ts))
        val betaMoon = degToRad(
            5.128122 * sin(f) +
                0.280602 * sin(mp + f) +
                0.277693 * sin(mp - f) +
                0.173237 * sin(2.0 * d - f)
        )

        val decMoon = asin(sin(betaMoon) * cos(eps) + cos(betaMoon) * sin(eps) * sin(lamMoon))
        val raMoon = atan2(sin(lamMoon) * cos(eps) - tan(betaMoon) * sin(eps), cos(lamMoon))

        val gmstDeg = normDeg(280.46061837 + 360.98564736629 * (jdSunset - 2451545.0))
        val lstRad = degToRad(normDeg(gmstDeg + makkahLonDeg))
        val hourAngleMoon = lstRad - raMoon

        val sinAlt = sin(makkahLat) * sin(decMoon) + cos(makkahLat) * cos(decMoon) * cos(hourAngleMoon)
        val altDeg = radToDeg(asin(sinAlt.coerceIn(-1.0, 1.0)))
        return jdSunset to altDeg
    }

    // --- Hindu & Jain Sidereal Lahiri Panchang ---

    private fun lahiriAyanamsa(year: Int): Double = 23.853 + 0.01397 * (year - 2000.0)

    private fun tithiAtJd(jd: Double): Int {
        val diff = normDeg(moonApparentLongitude(jd) - sunApparentLongitude(jd))
        return floor(diff / 12.0).toInt() + 1 // 1..30
    }

    private fun jdIstSunrise(d: SimpleDate): Double = dateToJdn(d) - 0.5 + (0.5 / 24.0)   // ~06:00 IST
    private fun jdIstEvening(d: SimpleDate): Double = dateToJdn(d) - 0.5 + (13.0 / 24.0)  // ~18:30 IST
    private fun jdIstMidnight(d: SimpleDate): Double = dateToJdn(d) - 0.5 + (18.5 / 24.0) // ~24:00 IST

    private data class AmantaMonth(val monthIndex: Int, val isAdhika: Boolean, val startJd: Double)

    private fun computeHinduJainHolidays(year: Int): List<Pair<SimpleDate, String>> {
        val out = mutableListOf<Pair<SimpleDate, String>>()
        val ayanamsa = lahiriAyanamsa(year)
        val k0 = ((year - 2000.0) * 12.3685).roundToInt() - 2
        val nms = (k0 until (k0 + 17)).map { k -> newMoonJde(k) }

        val months = mutableListOf<AmantaMonth>()
        for (i in 0 until (nms.size - 1)) {
            val jd1 = nms[i]
            val jd2 = nms[i + 1]
            val r1 = floor(normDeg(sunApparentLongitude(jd1) - ayanamsa) / 30.0).toInt()
            val r2 = floor(normDeg(sunApparentLongitude(jd2) - ayanamsa) / 30.0).toInt()
            val isAdhika = (r1 == r2)
            val mIdx = (r1 + 1) % 12 // 0 = Chaitra, 4 = Shravana, 5 = Bhadrapada, 6 = Ashvin
            months.add(AmantaMonth(mIdx, isAdhika, jd1))
        }

        // 1. Mahavir Jayanti: Chaitra (0) Shukla Trayodashi (tithi 13 at IST sunrise)
        months.firstOrNull { it.monthIndex == 0 && !it.isAdhika }?.let { m ->
            val baseJdn = m.startJd.roundToLong()
            val found = (10L..16L).map { jdnToDate(baseJdn + it) }
                .firstOrNull { it.year == year && tithiAtJd(jdIstSunrise(it)) == 13 }
                ?: (10L..16L).map { jdnToDate(baseJdn + it) }
                    .firstOrNull { it.year == year && tithiAtJd(jdIstEvening(it)) == 13 }
            if (found != null) out.add(found to "Mahavir Jayanti (Jain)")
        }

        // 2. Krishna Janmashtami: Shravana Amanta (4) Krishna Ashtami (Udaya-tithi 23 at sunrise, fallback midnight)
        months.firstOrNull { it.monthIndex == 4 && !it.isAdhika }?.let { m ->
            val baseJdn = m.startJd.roundToLong()
            val candidates = (19L..26L).map { jdnToDate(baseJdn + it) }.filter { it.year == year }
            val found = candidates.firstOrNull { tithiAtJd(jdIstSunrise(it)) == 23 }
                ?: candidates.firstOrNull { tithiAtJd(jdIstMidnight(it)) == 23 }
            if (found != null) out.add(found to "Krishna Janmashtami (Hindu)")
        }

        // 3. Paryushan begins (Jain): 7 days before Samvatsari (Bhadrapada [5] Shukla Chaturthi, tithi 4)
        months.firstOrNull { it.monthIndex == 5 && !it.isAdhika }?.let { m ->
            val baseJdn = m.startJd.roundToLong()
            val candidates = (1L..7L).map { jdnToDate(baseJdn + it) }.filter { it.year == year }
            val samvatsari = candidates.firstOrNull { tithiAtJd(jdIstEvening(it)) == 4 }
                ?: candidates.firstOrNull { tithiAtJd(jdIstSunrise(it)) == 4 }
            if (samvatsari != null) {
                out.add(samvatsari.plusDays(-7) to "Paryushan begins (Jain)")
            }
        }

        // 4. Dasera (Ashvin [6] Shukla Dashami, tithi 10) & 5. Diwali (Ashvin Amavasya, tithi 30 at Pradosha evening)
        months.firstOrNull { it.monthIndex == 6 && !it.isAdhika }?.let { m ->
            val baseJdn = m.startJd.roundToLong()
            val daseraCandidates = (7L..13L).map { jdnToDate(baseJdn + it) }.filter { it.year == year }
            val dasera = daseraCandidates.firstOrNull { tithiAtJd(jdIstEvening(it)) == 10 }
                ?: daseraCandidates.firstOrNull { tithiAtJd(jdIstSunrise(it)) == 10 }
            if (dasera != null) out.add(dasera to "Dasera (Hindu)")

            val diwaliCandidates = (27L..32L).map { jdnToDate(baseJdn + it) }.filter { it.year == year }
            val diwali = diwaliCandidates.firstOrNull { tithiAtJd(jdIstEvening(it)) == 30 }
                ?: diwaliCandidates.firstOrNull { tithiAtJd(jdIstSunrise(it)) == 30 }
            if (diwali != null) out.add(diwali to "Diwali (Hindu, Jain, Sikh)")
        }

        return out
    }
}
