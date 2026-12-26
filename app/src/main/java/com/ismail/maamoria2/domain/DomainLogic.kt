package com.ismail.maamoria2.domain

import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import com.ismail.maamoria2.data.DailyReportEntity
import com.ismail.maamoria2.data.MachineVisitItem
import com.ismail.maamoria2.data.ShiftTemplateEntity
import com.ismail.maamoria2.data.UserSettings
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

data class SmartImportResult(
    val visits: List<MachineVisitItem>,
    val detectedLine: String = "",
    val detectedCrew: List<String> = emptyList(),
    val detectedVehicle: String = ""
)

object DomainLogic {

    val DEFAULT_SHIFTS = listOf(
        ShiftTemplateEntity(1, "Morning Shift", "07:00", "15:00", 0, "#e0af68", false),
        ShiftTemplateEntity(2, "Day Shift", "07:00", "23:00", 0, "#f7768e", false),
        ShiftTemplateEntity(3, "Night", "15:00", "23:00", 0, "#bb9af7", false),
        ShiftTemplateEntity(4, "Off", "", "", 0, "#38a5f0", true),
        ShiftTemplateEntity(5, "Leave", "", "", 0, "#9ece6a", true)
    )

    fun normalizeCode(input: String): String {
        val arabicDigits = "٠١٢٣٤٥٦٧٨٩"
        val sb = StringBuilder()
        for (ch in input.trim()) {
            val idx = arabicDigits.indexOf(ch)
            sb.append(if (idx >= 0) idx.toString() else ch)
        }
        return sb.toString()
    }

    fun todayIso(): String = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)

    fun nowTime(): String = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))

    fun getArabicDayName(isoDate: String): String {
        return try {
            val date = LocalDate.parse(isoDate)
            date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale("ar"))
        } catch (_: Exception) { "" }
    }

    fun toMinutes(timeStr: String): Int? {
        if (!timeStr.contains(":")) return null
        val parts = timeStr.split(":")
        val h = parts.getOrNull(0)?.toIntOrNull() ?: return null
        val m = parts.getOrNull(1)?.toIntOrNull() ?: return null
        return h * 60 + m
    }

    fun minutesDiff(start: String, end: String): Int {
        val s = toMinutes(start) ?: return 0
        val e = toMinutes(end) ?: return 0
        val diff = e - s
        return if (diff < 0) diff + 1440 else diff
    }

    fun formatDuration(mins: Int): String {
        val safe = maxOf(0, mins)
        val h = safe / 60
        val m = safe % 60
        return if (h == 0) "${m}m" else "${h}h ${m}m"
    }
    fun isQuietHoursNow(settings: UserSettings): Boolean {
        if (!settings.quietHours) return false
        val now = LocalTime.now()
        val cur = now.hour * 60 + now.minute
        val s = toMinutes(settings.quietStart) ?: return false
        val e = toMinutes(settings.quietEnd) ?: return false
        return if (s <= e) cur in s..e else (cur >= s || cur <= e)
    }

    fun playAlertSound(settings: UserSettings) {
        if (!settings.alertSoundEnabled || isQuietHoursNow(settings)) return
        try {
            val toneGen = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 90)
            toneGen.startTone(ToneGenerator.TONE_PROP_BEEP2, 350)
        } catch (_: Exception) { }
    }

    fun parseVisits(jsonStr: String): List<MachineVisitItem> {
        val list = mutableListOf<MachineVisitItem>()
        try {
            val arr = JSONArray(jsonStr.ifBlank { "[]" })
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(
                    MachineVisitItem(
                        id = obj.optString("id", System.nanoTime().toString()),
                        machineNumber = obj.optString("machineNumber"),
                        machineName = obj.optString("machineName"),
                        visitType = obj.optString("visitType"),
                        startTime = obj.optString("startTime"),
                        endTime = obj.optString("endTime"),
                        notes = obj.optString("notes")
                    )
                )
            }
        } catch (_: Exception) { }
        return list
    }

    fun serializeVisits(list: List<MachineVisitItem>): String {
        val arr = JSONArray()
        list.forEach { v ->
            arr.put(JSONObject().apply {
                put("id", v.id)
                put("machineNumber", v.machineNumber)
                put("machineName", v.machineName)
                put("visitType", v.visitType)
                put("startTime", v.startTime)
                put("endTime", v.endTime)
                put("notes", v.notes)
            })
        }
        return arr.toString()
    }

    fun calcTravelGapMinutes(departureTime: String, returnTime: String, visits: List<MachineVisitItem>): Int {
        data class Interval(val s: Int, val e: Int)
        val valid = visits.mapNotNull { v ->
            val s = toMinutes(v.startTime)
            val e = toMinutes(v.endTime)
            if (s != null && e != null) Interval(s, if (e < s) e + 1440 else e) else null
        }.sortedBy { it.s }

        if (valid.isEmpty()) return 0
        var gap = 0
        val depM = toMinutes(departureTime)
        val retM = toMinutes(returnTime)

        if (depM != null && valid[0].s > depM) gap += valid[0].s - depM
        for (i in 1 until valid.size) {
            if (valid[i].s > valid[i - 1].e) gap += valid[i].s - valid[i - 1].e
        }
        if (retM != null) {
            val adjRet = if (depM != null && retM < depM) retM + 1440 else retM
            if (adjRet > valid.last().e) gap += adjRet - valid.last().e
        }
        return gap
    }
    fun buildTimeWarnings(departureTime: String, returnTime: String, visits: List<MachineVisitItem>): List<String> {
        val warnings = mutableListOf<String>()
        val depM = toMinutes(departureTime)
        val retM = toMinutes(returnTime)
        data class ItemInterval(val s: Int, val e: Int, val label: String)
        val intervals = mutableListOf<ItemInterval>()

        visits.forEachIndexed { idx, v ->
            val s = toMinutes(v.startTime)
            val e = toMinutes(v.endTime)
            val label = v.machineNumber.ifBlank { v.machineName.ifBlank { "صف ${idx + 1}" } }
            if (s != null && e != null) {
                if (e < s) warnings.add("زيارة ($label): النهاية قبل البداية.")
                if (depM != null && s < depM) warnings.add("زيارة ($label): البداية قبل الخروج.")
                if (retM != null && depM != null && retM >= depM && e > retM) {
                    warnings.add("زيارة ($label): النهاية بعد العودة.")
                }
                intervals.add(ItemInterval(s, e, label))
            }
        }
        intervals.sortBy { it.s }
        for (i in 1 until intervals.size) {
            if (intervals[i].s < intervals[i - 1].e) {
                warnings.add("تداخل زمني بين (${intervals[i - 1].label}) و(${intervals[i].label}).")
            }
        }
        return warnings
    }

    fun checkRepeatMachine30Days(code: String, reports: List<DailyReportEntity>, threshold: Int): String? {
        val clean = normalizeCode(code).lowercase()
        if (clean.isBlank()) return null
        val cutoff = LocalDate.now().minusDays(30).format(DateTimeFormatter.ISO_LOCAL_DATE)
        var total = 0
        val faultsCount = mutableMapOf<String, Int>()

        reports.filter { it.date >= cutoff }.forEach { rep ->
            parseVisits(rep.visitsJson).forEach { v ->
                if (normalizeCode(v.machineNumber).lowercase() == clean) {
                    total++
                    v.visitType.split(Regex("\\s*\\+\\s*")).map { it.trim() }.filter { it.isNotEmpty() }.forEach { ft ->
                        faultsCount[ft] = (faultsCount[ft] ?: 0) + 1
                    }
                }
            }
        }
        val repeated = faultsCount.filter { it.value >= threshold }
        if (repeated.isEmpty()) return null
        val details = repeated.entries.joinToString("، ") { "${it.key} (${it.value})" }
        return "تنبيه تكرار للمكنة ($code): $details | الإجمالي: $total"
    }

    fun checkMaintenanceDue60Days(machinesDictJson: String, reports: List<DailyReportEntity>): String? {
        val machinesObj = try { JSONObject(machinesDictJson) } catch (_: Exception) { return null }
        val knownCodes = machinesObj.keys().asSequence().toList()
        if (knownCodes.isEmpty() || reports.isEmpty()) return null

        val lastVisitMap = mutableMapOf<String, String>()
        reports.forEach { rep ->
            parseVisits(rep.visitsJson).forEach { v ->
                val code = normalizeCode(v.machineNumber)
                if (code.isNotBlank() && rep.date.isNotBlank()) {
                    val prev = lastVisitMap[code]
                    if (prev == null || rep.date > prev) lastVisitMap[code] = rep.date
                }
            }
        }
        val today = LocalDate.now()
        val dueList = mutableListOf<String>()
        knownCodes.forEach { code ->
            val last = lastVisitMap[code] ?: return@forEach
            try {
                val days = ChronoUnit.DAYS.between(LocalDate.parse(last), today)
                if (days >= 60) dueList.add("$code ($days يوم)")
            } catch (_: Exception) { }
        }
        if (dueList.isEmpty()) return null
        val preview = dueList.take(6).joinToString("، ") + if (dueList.size > 6) " ..." else ""
        return "صيانة دورية مستحقة (+60 يوم): $preview"
    }
    fun parseLinesMap(linesDictJson: String): LinkedHashMap<String, List<String>> {
        val map = LinkedHashMap<String, List<String>>()
        try {
            val obj = JSONObject(linesDictJson.ifBlank { "{}" })
            obj.keys().forEach { lineName ->
                val arr = obj.optJSONArray(lineName)
                val codes = mutableListOf<String>()
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val c = normalizeCode(arr.optString(i))
                        if (c.isNotBlank()) codes.add(c)
                    }
                }
                map[lineName] = codes
            }
        } catch (_: Exception) { }
        return map
    }

    fun findLineForMachine(code: String, linesDictJson: String): String {
        val clean = normalizeCode(code)
        if (clean.isBlank()) return ""
        val lines = parseLinesMap(linesDictJson)
        return lines.entries.firstOrNull { (_, codes) ->
            codes.any { it.equals(clean, ignoreCase = true) }
        }?.key ?: ""
    }

    fun parseSmartImportText(
        rawText: String,
        machinesDict: Map<String, String>,
        linesDictJson: String,
        faultsDict: List<String>,
        knownCrew: List<String>,
        knownVehicles: List<String>
    ): SmartImportResult {
        val normalizedText = normalizeCode(rawText)
        val lines = normalizedText.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val addedCodes = linkedSetOf<String>()
        val extractedVisits = mutableListOf<MachineVisitItem>()

        val dictLookup = machinesDict.entries.associate { (k, v) -> normalizeCode(k).lowercase() to (normalizeCode(k) to v) }
        val tokenRegex = Regex("""[A-Za-z0-9_-]+""")

        fun detectFaultInText(text: String, machineCode: String, machineName: String): String {
            val matchedDictFaults = faultsDict.filter { f -> f.isNotBlank() && text.contains(f, ignoreCase = true) }
            if (matchedDictFaults.isNotEmpty()) return matchedDictFaults.joinToString(" + ")

            val cleaned = text
                .replace(machineCode, "", ignoreCase = true)
                .replace(machineName, "", ignoreCase = true)
                .replace(Regex("""[#:\-\|\(\)\[\]•*،,]"""), " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
            if (cleaned.length in 3..60 && !cleaned.all { it.isDigit() }) return cleaned
            return ""
        }

        lines.forEachIndexed { idx, line ->
            val codesInLine = mutableListOf<Pair<String, String>>()
            tokenRegex.findAll(line).forEach { m ->
                val token = m.value.trim('#', '-', ':', '.', ',', '(', ')').lowercase()
                val matched = dictLookup[token]
                if (matched != null && addedCodes.add(matched.first.lowercase())) {
                    codesInLine.add(matched)
                }
            }
            if (codesInLine.isNotEmpty()) {
                val nextLine = lines.getOrNull(idx + 1).orEmpty()
                val nextLineHasMachine = tokenRegex.findAll(nextLine).any { m ->
                    dictLookup.containsKey(m.value.trim('#', '-', ':', '.', ',', '(', ')').lowercase())
                }
                codesInLine.forEach { (code, name) ->
                    var fault = detectFaultInText(line, code, name)
                    if (fault.isBlank() && nextLine.isNotBlank() && !nextLineHasMachine) {
                        fault = faultsDict.firstOrNull { f -> f.isNotBlank() && nextLine.contains(f, ignoreCase = true) }
                            ?: nextLine.take(60)
                    }
                    extractedVisits.add(
                        MachineVisitItem(
                            id = System.nanoTime().toString() + "_" + code,
                            machineNumber = code,
                            machineName = name,
                            visitType = fault,
                            startTime = "",
                            endTime = "",
                            notes = ""
                        )
                    )
                }
            }
        }

        val allLines = parseLinesMap(linesDictJson).keys
        var detectedLine = allLines.firstOrNull { ln -> ln.isNotBlank() && normalizedText.contains(ln, ignoreCase = true) } ?: ""
        if (detectedLine.isBlank() && extractedVisits.isNotEmpty()) {
            detectedLine = findLineForMachine(extractedVisits.first().machineNumber, linesDictJson)
        }

        val detectedCrew = knownCrew.filter { name -> name.length >= 3 && normalizedText.contains(name, ignoreCase = true) }.distinct()
        val detectedVehicle = knownVehicles.firstOrNull { v -> v.length >= 2 && normalizedText.contains(v, ignoreCase = true) } ?: ""

        return SmartImportResult(extractedVisits, detectedLine, detectedCrew, detectedVehicle)
    }

    fun buildDailyRouteMapUri(visits: List<MachineVisitItem>, locationsMap: Map<String, String>): Uri? {
        val points = visits.filter { it.machineNumber.isNotBlank() || it.machineName.isNotBlank() }.mapNotNull { v ->
            val saved = locationsMap[normalizeCode(v.machineNumber)]?.trim().orEmpty()
            when {
                saved.isNotBlank() -> extractCoordOrQuery(saved)
                v.machineName.isNotBlank() -> "${v.machineName} ${v.machineNumber}".trim()
                v.machineNumber.isNotBlank() -> "ATM ${v.machineNumber}"
                else -> null
            }
        }
        if (points.isEmpty()) return null
        if (points.size == 1) return Uri.parse("geo:0,0?q=${Uri.encode(points.first())}")
        val dest = Uri.encode(points.last())
        val waypoints = points.dropLast(1).joinToString("|") { Uri.encode(it) }
        return Uri.parse("https://google.com")
    }

    private fun extractCoordOrQuery(rawLoc: String): String {
        val coordRegex = Regex("""(-?\d{1,2}\.\d+)\s*,\s*(-?\d{1,3}\.\d+)""")
        val match = coordRegex.find(rawLoc)
        return if (match != null) "${match.groupValues[1]},${match.groupValues[2]}" else rawLoc
    }
}
