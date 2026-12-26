package com.ismail.maamoria2.domain

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.JsonReader
import android.util.JsonToken
import android.widget.Toast
import androidx.core.content.FileProvider
import com.ismail.maamoria2.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader

object BackupManager {

    suspend fun exportFullBackup(context: Context, db: AppDatabase, settings: UserSettings) {
        exportFullBackupJson(context, db, settings)
    }

    suspend fun importFullBackup(context: Context, uri: Uri, db: AppDatabase, settingsStore: SettingsStore) {
        val current = settingsStore.settingsFlow.first()
        importFullBackupJson(context, uri, db, settingsStore, current)
    }

    suspend fun exportFullBackupJson(context: Context, db: AppDatabase, settings: UserSettings) {
        val dao = db.appDao()
        val root = JSONObject()
        root.put("version", 4)
        root.put("createdAt", DomainLogic.todayIso())

        root.put("settings", JSONObject().apply {
            put("ownerName", settings.ownerName); put("empCode", settings.empCode)
            put("empDept", settings.empDept); put("empBranch", settings.empBranch)
            put("annualQuota", settings.annualQuota); put("casualQuota", settings.casualQuota)
            put("machinesDictJson", settings.machinesDictJson); put("linesDictJson", settings.linesDictJson)
            put("faultsDictJson", settings.faultsDictJson); put("machineLocationsJson", settings.machineLocationsJson)
            put("shiftReminderEnabled", settings.shiftReminderEnabled); put("shiftReminderMinutes", settings.shiftReminderMinutes)
        })

        val repsArr = JSONArray()
        dao.getAllReports().first().forEach { r ->
            repsArr.put(JSONObject().apply {
                put("date", r.date); put("dayName", r.dayName); put("lineName", r.lineName); put("teamLeader", r.teamLeader)
                put("technician", r.technician); put("secondTechnician", r.secondTechnician)
                put("driverName", r.driverName); put("vehicleNumber", r.vehicleNumber); put("guard", r.guard)
                put("departureTime", r.departureTime); put("returnTime", r.returnTime)
                put("signatureBase64", r.signatureBase64); put("visitsJson", r.visitsJson)
            })
        }
        root.put("reports", repsArr)
        val shiftsArr = JSONArray()
        for (yr in 2023..2030) {
            for (mo in 1..12) {
                val ym = "%04d-%02d".format(yr, mo)
                dao.getShiftsForMonth(ym).first().forEach { s ->
                    shiftsArr.put(JSONObject().apply {
                        put("date", s.date.take(10))
                        put("shiftType", s.shiftType)
                        put("colorHex", s.colorHex)
                        put("isOff", s.isOff)
                        put("notes", s.notes)
                    })
                }
            }
        }
        root.put("shifts", shiftsArr)

        val tplArr = JSONArray()
        dao.getAllShiftTemplates().first().forEach { t ->
            tplArr.put(JSONObject().apply {
                put("name", t.name)
                put("startTime", t.startTime)
                put("endTime", t.endTime)
                put("breakMinutes", t.breakMinutes)
                put("colorHex", t.colorHex)
                put("isOff", t.isOff)
            })
        }
        root.put("shiftTemplates", tplArr)

        val leavesArr = JSONArray()
        dao.getAllLeaves().first().forEach { l ->
            leavesArr.put(JSONObject().apply {
                put("type", l.type); put("date", l.date); put("daysCount", l.daysCount)
                put("status", l.status); put("timeFrom", l.timeFrom); put("timeTo", l.timeTo); put("reason", l.reason)
            })
        }
        root.put("leaves", leavesArr)

        val penArr = JSONArray()
        dao.getAllPenalties().first().forEach { p ->
            penArr.put(JSONObject().apply {
                put("type", p.type); put("status", p.status); put("date", p.date); put("time", p.time)
                put("days", p.days); put("amount", p.amount); put("refNumber", p.refNumber); put("reason", p.reason)
            })
        }
        root.put("penalties", penArr)

        val engArr = JSONArray()
        dao.getAllEngineerVisits().first().forEach { e ->
            engArr.put(JSONObject().apply {
                put("date", e.date); put("engineerName", e.engineerName); put("roleOrCompany", e.roleOrCompany)
                put("machineNumber", e.machineNumber); put("timeFrom", e.timeFrom); put("timeTo", e.timeTo); put("notes", e.notes)
            })
        }
        root.put("engineers", engArr)

        val incArr = JSONArray()
        dao.getAllIncidents().first().forEach { inc ->
            incArr.put(JSONObject().apply {
                put("date", inc.date); put("time", inc.time); put("kind", inc.kind); put("severity", inc.severity)
                put("placeOrMachine", inc.placeOrMachine); put("description", inc.description); put("actionTaken", inc.actionTaken)
            })
        }
        root.put("incidents", incArr)

        saveAndShareJson(context, "Maamoria_FullBackup_${DomainLogic.todayIso()}.json", root.toString(2))
    }
    suspend fun importFullBackupJson(context: Context, uri: Uri, db: AppDatabase, settingsStore: SettingsStore, currentSettings: UserSettings) {
        val resultMsg = withContext(Dispatchers.IO) {
            try {
                val inputStream = context.contentResolver.openInputStream(uri)
                    ?: return@withContext "تعذر فتح الملف من النظام"
                val reader = JsonReader(InputStreamReader(inputStream, Charsets.UTF_8))
                reader.isLenient = true

                val dao = db.appDao()
                var repsCount = 0
                var machinesCount = 0
                var faultsCount = 0
                var shiftsCount = 0
                var othersCount = 0

                val existingTemplateNames = dao.getAllShiftTemplates().first()
                    .map { it.name.trim().lowercase() }.toMutableSet()

                val pendingShifts = mutableListOf<Triple<String, List<String>, String>>()

                var updatedSettings = currentSettings
                val mergedMachines = try { JSONObject(currentSettings.machinesDictJson) } catch (_: Exception) { JSONObject() }
                val mergedLines = DomainLogic.parseLinesMap(currentSettings.linesDictJson).mapValues { it.value.toMutableList() }.toMutableMap()
                val mergedLocations = try { JSONObject(currentSettings.machineLocationsJson) } catch (_: Exception) { JSONObject() }
                val mergedFaultsSet = mutableSetOf<String>().apply {
                    try {
                        val arr = JSONArray(currentSettings.faultsDictJson)
                        for (i in 0 until arr.length()) add(arr.getString(i))
                    } catch (_: Exception) { }
                }

                fun mergeLinesJsonString(rawJson: String) {
                    val incoming = DomainLogic.parseLinesMap(rawJson)
                    incoming.forEach { (lineName, codes) ->
                        val targetList = mergedLines.getOrPut(lineName) { mutableListOf() }
                        codes.forEach { c ->
                            mergedLines.values.forEach { it.remove(c) }
                            targetList.add(c)
                        }
                    }
                }

                fun readVal(r: JsonReader): String = when (r.peek()) {
                    JsonToken.STRING, JsonToken.NUMBER -> r.nextString()
                    JsonToken.BOOLEAN -> r.nextBoolean().toString()
                    JsonToken.NULL -> { r.nextNull(); "" }
                    else -> { r.skipValue(); "" }
                }

                fun readMap(r: JsonReader): Map<String, String> {
                    val map = mutableMapOf<String, String>()
                    r.beginObject()
                    while (r.hasNext()) {
                        val k = r.nextName()
                        if (r.peek() == JsonToken.BEGIN_OBJECT || r.peek() == JsonToken.BEGIN_ARRAY) r.skipValue()
                        else map[k] = readVal(r)
                    }
                    r.endObject()
                    return map
                }
                fun parseMachinesNode(r: JsonReader) {
                    if (r.peek() == JsonToken.BEGIN_OBJECT) {
                        r.beginObject()
                        while (r.hasNext()) {
                            val rawKey = r.nextName()
                            val cleanCode = DomainLogic.normalizeCode(rawKey)
                            if (r.peek() == JsonToken.BEGIN_OBJECT) {
                                val m = readMap(r)
                                val nm = m["name"] ?: m["machineName"] ?: m["title"] ?: ""
                                if (cleanCode.isNotBlank() && nm.isNotBlank()) { mergedMachines.put(cleanCode, nm); machinesCount++ }
                            } else {
                                val nm = readVal(r).trim()
                                if (cleanCode.isNotBlank() && nm.isNotBlank()) { mergedMachines.put(cleanCode, nm); machinesCount++ }
                            }
                        }
                        r.endObject()
                    } else if (r.peek() == JsonToken.BEGIN_ARRAY) {
                        r.beginArray()
                        while (r.hasNext()) {
                            if (r.peek() == JsonToken.BEGIN_OBJECT) {
                                val m = readMap(r)
                                val code = DomainLogic.normalizeCode(m["code"] ?: m["machineNumber"] ?: m["number"] ?: m["num"] ?: m["id"] ?: "")
                                val nm = (m["name"] ?: m["machineName"] ?: m["title"] ?: "").trim()
                                if (code.isNotBlank() && nm.isNotBlank()) { mergedMachines.put(code, nm); machinesCount++ }
                            } else r.skipValue()
                        }
                        r.endArray()
                    } else if (r.peek() == JsonToken.STRING) {
                        try {
                            val obj = JSONObject(r.nextString())
                            obj.keys().forEach { k ->
                                val c = DomainLogic.normalizeCode(k)
                                val v = obj.optString(k).trim()
                                if (c.isNotBlank() && v.isNotBlank()) { mergedMachines.put(c, v); machinesCount++ }
                            }
                        } catch (_: Exception) { }
                    } else r.skipValue()
                }

                fun parseLinesNode(r: JsonReader) {
                    if (r.peek() == JsonToken.BEGIN_OBJECT) {
                        val tempObj = JSONObject()
                        r.beginObject()
                        while (r.hasNext()) {
                            val ln = r.nextName()
                            val arr = JSONArray()
                            if (r.peek() == JsonToken.BEGIN_ARRAY) {
                                r.beginArray()
                                while (r.hasNext()) {
                                    val c = DomainLogic.normalizeCode(readVal(r))
                                    if (c.isNotBlank()) arr.put(c)
                                }
                                r.endArray()
                            } else r.skipValue()
                            tempObj.put(ln, arr)
                        }
                        r.endObject()
                        mergeLinesJsonString(tempObj.toString())
                    } else if (r.peek() == JsonToken.STRING) {
                        mergeLinesJsonString(r.nextString())
                    } else r.skipValue()
                }

                fun parseFaultsNode(r: JsonReader) {
                    if (r.peek() == JsonToken.BEGIN_ARRAY) {
                        r.beginArray()
                        while (r.hasNext()) {
                            val f = if (r.peek() == JsonToken.BEGIN_OBJECT) {
                                val m = readMap(r)
                                m["name"] ?: m["title"] ?: m["fault"] ?: m["label"] ?: ""
                            } else readVal(r)
                            if (f.trim().isNotBlank() && mergedFaultsSet.add(f.trim())) faultsCount++
                        }
                        r.endArray()
                    } else if (r.peek() == JsonToken.STRING) {
                        try {
                            val arr = JSONArray(r.nextString())
                            for (i in 0 until arr.length()) {
                                val f = arr.optString(i).trim()
                                if (f.isNotBlank() && mergedFaultsSet.add(f)) faultsCount++
                            }
                        } catch (_: Exception) { }
                    } else r.skipValue()
                }
                suspend fun parseReportsArray(r: JsonReader) {
                    r.beginArray()
                    while (r.hasNext()) {
                        if (r.peek() != JsonToken.BEGIN_OBJECT) { r.skipValue(); continue }
                        r.beginObject()
                        var headerMap = emptyMap<String, String>()
                        val flatMap = mutableMapOf<String, String>()
                        var visitsStr = "[]"
                        var sig = ""

                        while (r.hasNext()) {
                            when (val key = r.nextName()) {
                                "header" -> if (r.peek() == JsonToken.BEGIN_OBJECT) headerMap = readMap(r) else r.skipValue()
                                "visits" -> {
                                    if (r.peek() == JsonToken.BEGIN_ARRAY) {
                                        val vArr = JSONArray()
                                        r.beginArray()
                                        while (r.hasNext()) {
                                            if (r.peek() == JsonToken.BEGIN_OBJECT) {
                                                val vm = readMap(r)
                                                val mCode = DomainLogic.normalizeCode(vm["machineNumber"] ?: vm["code"] ?: "")
                                                val mName = vm["machineName"] ?: vm["name"] ?: ""
                                                val fName = vm["visitType"] ?: vm["fault"] ?: ""
                                                if (mCode.isNotBlank() && mName.isNotBlank() && !mergedMachines.has(mCode)) {
                                                    mergedMachines.put(mCode, mName); machinesCount++
                                                }
                                                fName.split("+").map { it.trim() }.filter { it.isNotBlank() }.forEach {
                                                    if (mergedFaultsSet.add(it)) faultsCount++
                                                }
                                                vArr.put(JSONObject().apply {
                                                    put("id", vm["id"] ?: System.nanoTime().toString())
                                                    put("machineNumber", mCode)
                                                    put("machineName", mName)
                                                    put("visitType", fName)
                                                    put("startTime", vm["startTime"] ?: "")
                                                    put("endTime", vm["endTime"] ?: "")
                                                    put("notes", vm["notes"] ?: "")
                                                })
                                            } else r.skipValue()
                                        }
                                        r.endArray()
                                        visitsStr = vArr.toString()
                                    } else r.skipValue()
                                }
                                "visitsJson" -> visitsStr = readVal(r)
                                "signature", "signatureBase64" -> sig = readVal(r)
                                else -> flatMap[key] = readVal(r)
                            }
                        }
                        r.endObject()

                        val src = if (headerMap.isNotEmpty()) headerMap else flatMap
                        val dt = (src["date"] ?: "").take(10)
                        if (dt.isNotBlank()) {
                            dao.upsertReport(
                                DailyReportEntity(
                                    0L, dt, src["dayName"] ?: DomainLogic.getArabicDayName(dt),
                                    src["teamLeader"] ?: "", src["technician"] ?: "", src["secondTechnician"] ?: "",
                                    src["driverName"] ?: "", src["vehicleNumber"] ?: "", src["guard"] ?: "",
                                    src["departureTime"] ?: "", src["returnTime"] ?: "", "", sig, visitsStr,
                                    src["lineName"] ?: ""
                                )
                            )
                            repsCount++
                        }
                    }
                    r.endArray()
                }
                val shiftIdMap = mutableMapOf(
                    "sh_1" to "Morning Shift", "morning" to "Morning Shift",
                    "sh_2" to "Day Shift", "day" to "Day Shift",
                    "sh_3" to "Night", "night" to "Night",
                    "sh_4" to "Off", "off" to "Off",
                    "sh_5" to "Leave", "leave" to "Leave"
                )
                val shiftColorMap = mutableMapOf(
                    "Morning Shift" to "#e0af68",
                    "Day Shift" to "#7aa2f7",
                    "Night" to "#bb9af7",
                    "Off" to "#565f89",
                    "Leave" to "#9ece6a"
                )

                fun normalizeShiftLabel(raw: String): String {
                    val clean = raw.trim()
                    return shiftIdMap[clean.lowercase()] ?: when (clean.lowercase()) {
                        "morning", "morning shift" -> "Morning Shift"
                        "day", "day shift" -> "Day Shift"
                        "night", "night shift" -> "Night"
                        "off" -> "Off"
                        "leave" -> "Leave"
                        else -> clean
                    }
                }

                fun parseShiftsNode(r: JsonReader) {
                    if (r.peek() == JsonToken.BEGIN_OBJECT) {
                        r.beginObject()
                        while (r.hasNext()) {
                            val dt = r.nextName().take(10)
                            val rawIds = mutableListOf<String>()
                            var customColor = ""
                            if (r.peek() == JsonToken.BEGIN_OBJECT) {
                                r.beginObject()
                                while (r.hasNext()) {
                                    when (r.nextName()) {
                                        "shiftIds", "shifts" -> {
                                            if (r.peek() == JsonToken.BEGIN_ARRAY) {
                                                r.beginArray()
                                                while (r.hasNext()) {
                                                    val idVal = readVal(r)
                                                    if (idVal.isNotBlank()) rawIds.add(idVal)
                                                }
                                                r.endArray()
                                            } else r.skipValue()
                                        }
                                        "shiftType", "type", "name", "shiftId" -> {
                                            val v = readVal(r)
                                            if (v.isNotBlank()) rawIds.add(v)
                                        }
                                        "colorHex", "color" -> customColor = readVal(r)
                                        else -> r.skipValue()
                                    }
                                }
                                r.endObject()
                            } else if (r.peek() == JsonToken.BEGIN_ARRAY) {
                                r.beginArray()
                                while (r.hasNext()) {
                                    val v = readVal(r)
                                    if (v.isNotBlank()) rawIds.add(v)
                                }
                                r.endArray()
                            } else {
                                val v = readVal(r)
                                if (v.isNotBlank()) rawIds.add(v)
                            }
                            if (dt.length >= 8 && rawIds.isNotEmpty()) {
                                pendingShifts.add(Triple(dt, rawIds, customColor))
                            }
                        }
                        r.endObject()
                    } else if (r.peek() == JsonToken.BEGIN_ARRAY) {
                        r.beginArray()
                        while (r.hasNext()) {
                            if (r.peek() == JsonToken.BEGIN_OBJECT) {
                                var dt = ""
                                var customColor = ""
                                val rawIds = mutableListOf<String>()
                                r.beginObject()
                                while (r.hasNext()) {
                                    when (r.nextName()) {
                                        "date" -> dt = readVal(r).take(10)
                                        "shiftIds", "shifts" -> {
                                            if (r.peek() == JsonToken.BEGIN_ARRAY) {
                                                r.beginArray()
                                                while (r.hasNext()) {
                                                    val v = readVal(r)
                                                    if (v.isNotBlank()) rawIds.add(v)
                                                }
                                                r.endArray()
                                            } else r.skipValue()
                                        }
                                        "shiftType", "type", "name", "shiftId" -> {
                                            val v = readVal(r)
                                            if (v.isNotBlank()) rawIds.add(v)
                                        }
                                        "colorHex", "color" -> customColor = readVal(r)
                                        else -> r.skipValue()
                                    }
                                }
                                r.endObject()
                                if (dt.length >= 8 && rawIds.isNotEmpty()) {
                                    pendingShifts.add(Triple(dt, rawIds, customColor))
                                }
                            } else r.skipValue()
                        }
                        r.endArray()
                    } else r.skipValue()
                }
                suspend fun parseContainerObject(r: JsonReader) {
                    r.beginObject()
                    while (r.hasNext()) {
                        when (r.nextName()) {
                            "db", "data", "dicts", "dictionaries" -> if (r.peek() == JsonToken.BEGIN_OBJECT) parseContainerObject(r) else r.skipValue()
                            "reports" -> if (r.peek() == JsonToken.BEGIN_ARRAY) parseReportsArray(r) else r.skipValue()
                            "machines", "machinesDict", "machinesDictJson" -> parseMachinesNode(r)
                            "lines", "linesDict", "linesDictJson" -> parseLinesNode(r)
                            "faults", "faultsDict", "faultsDictJson" -> parseFaultsNode(r)
                            "shifts", "shiftDays", "calendar" -> parseShiftsNode(r)
                            "shiftTemplates", "templates" -> if (r.peek() == JsonToken.BEGIN_ARRAY) {
                                r.beginArray()
                                while (r.hasNext()) {
                                    if (r.peek() == JsonToken.BEGIN_OBJECT) {
                                        val tm = readMap(r)
                                        val tid = tm["id"] ?: ""
                                        val tname = (tm["name"] ?: "").trim()
                                        val tcol = tm["colorHex"] ?: tm["color"] ?: "#72639C"
                                        val toff = (tm["isOff"] ?: "false").toBoolean()
                                        if (tid.isNotBlank() && tname.isNotBlank()) shiftIdMap[tid.lowercase()] = tname
                                        if (tname.isNotBlank()) {
                                            shiftColorMap[tname] = tcol
                                            if (existingTemplateNames.add(tname.lowercase())) {
                                                dao.upsertShiftTemplate(ShiftTemplateEntity(0L, tname, tm["startTime"] ?: "07:00", tm["endTime"] ?: "15:00", (tm["breakMinutes"] ?: "0").toIntOrNull() ?: 0, tcol, toff))
                                            }
                                        }
                                    } else r.skipValue()
                                }
                                r.endArray()
                            } else r.skipValue()
                            "leaves" -> if (r.peek() == JsonToken.BEGIN_ARRAY) {
                                r.beginArray()
                                while (r.hasNext()) {
                                    if (r.peek() == JsonToken.BEGIN_OBJECT) {
                                        val lm = readMap(r)
                                        dao.upsertLeave(LeaveEntity(0L, lm["type"] ?: "سنوية", lm["date"] ?: "", (lm["daysCount"] ?: lm["days"] ?: "1").toDoubleOrNull() ?: 1.0, lm["status"] ?: "معتمد", lm["timeFrom"] ?: "", lm["timeTo"] ?: "", lm["reason"] ?: ""))
                                        othersCount++
                                    } else r.skipValue()
                                }
                                r.endArray()
                            } else r.skipValue()
                            "penalties" -> if (r.peek() == JsonToken.BEGIN_ARRAY) {
                                r.beginArray()
                                while (r.hasNext()) {
                                    if (r.peek() == JsonToken.BEGIN_OBJECT) {
                                        val pm = readMap(r)
                                        dao.upsertPenalty(PenaltyEntity(0L, pm["type"] ?: "جزاء", pm["status"] ?: "ساري", pm["date"] ?: "", pm["time"] ?: "", (pm["days"] ?: "0").toDoubleOrNull() ?: 0.0, (pm["amount"] ?: "0").toDoubleOrNull() ?: 0.0, pm["refNumber"] ?: pm["ref"] ?: "", "", pm["reason"] ?: ""))
                                        othersCount++
                                    } else r.skipValue()
                                }
                                r.endArray()
                            } else r.skipValue()
                            "engineers", "engineerVisits" -> if (r.peek() == JsonToken.BEGIN_ARRAY) {
                                r.beginArray()
                                while (r.hasNext()) {
                                    if (r.peek() == JsonToken.BEGIN_OBJECT) {
                                        val em = readMap(r)
                                        dao.upsertEngineerVisit(EngineerVisitEntity(0L, em["date"] ?: "", em["engineerName"] ?: em["name"] ?: "", em["roleOrCompany"] ?: em["role"] ?: "", em["machineNumber"] ?: "", em["timeFrom"] ?: "", em["timeTo"] ?: "", em["notes"] ?: ""))
                                        othersCount++
                                    } else r.skipValue()
                                }
                                r.endArray()
                            } else r.skipValue()
                            "incidents" -> if (r.peek() == JsonToken.BEGIN_ARRAY) {
                                r.beginArray()
                                while (r.hasNext()) {
                                    if (r.peek() == JsonToken.BEGIN_OBJECT) {
                                        val im = readMap(r)
                                        dao.upsertIncident(IncidentEntity(0L, im["date"] ?: "", im["time"] ?: "", im["kind"] ?: "حدث", im["severity"] ?: "عادية", im["placeOrMachine"] ?: "", im["description"] ?: "", im["actionTaken"] ?: ""))
                                        othersCount++
                                    } else r.skipValue()
                                }
                                r.endArray()
                            } else r.skipValue()
                            "settings", "prefs" -> if (r.peek() == JsonToken.BEGIN_OBJECT) {
                                r.beginObject()
                                while (r.hasNext()) {
                                    when (r.nextName()) {
                                        "machinesDictJson", "machines" -> parseMachinesNode(r)
                                        "linesDictJson", "lines" -> parseLinesNode(r)
                                        "faultsDictJson", "faults" -> parseFaultsNode(r)
                                        "machineLocationsJson" -> {
                                            try {
                                                val locObj = JSONObject(readVal(r))
                                                locObj.keys().forEach { k -> mergedLocations.put(k, locObj.optString(k)) }
                                            } catch (_: Exception) { }
                                        }
                                        "ownerName" -> updatedSettings = updatedSettings.copy(ownerName = readVal(r).ifBlank { updatedSettings.ownerName })
                                        "empCode" -> updatedSettings = updatedSettings.copy(empCode = readVal(r).ifBlank { updatedSettings.empCode })
                                        "empDept" -> updatedSettings = updatedSettings.copy(empDept = readVal(r).ifBlank { updatedSettings.empDept })
                                        "empBranch" -> updatedSettings = updatedSettings.copy(empBranch = readVal(r).ifBlank { updatedSettings.empBranch })
                                        "annualQuota" -> updatedSettings = updatedSettings.copy(annualQuota = readVal(r).toIntOrNull() ?: updatedSettings.annualQuota)
                                        "casualQuota" -> updatedSettings = updatedSettings.copy(casualQuota = readVal(r).toIntOrNull() ?: updatedSettings.casualQuota)
                                        "shiftReminderEnabled" -> updatedSettings = updatedSettings.copy(shiftReminderEnabled = readVal(r).toBoolean())
                                        "shiftReminderMinutes" -> updatedSettings = updatedSettings.copy(shiftReminderMinutes = readVal(r).toIntOrNull() ?: updatedSettings.shiftReminderMinutes)
                                        else -> r.skipValue()
                                    }
                                }
                                r.endObject()
                            } else r.skipValue()
                            else -> r.skipValue()
                        }
                    }
                    r.endObject()
                }
                parseContainerObject(reader)
                reader.close()

                pendingShifts.forEach { (dt, rawIds, customColor) ->
                    val distinctNames = rawIds.map { normalizeShiftLabel(it) }.filter { it.isNotBlank() }.distinct()
                    if (distinctNames.isNotEmpty()) {
                        val joined = distinctNames.joinToString(" / ")
                        val isOffDay = distinctNames.any { it.equals("Off", true) || it.equals("Leave", true) }
                        val col = customColor.ifBlank { shiftColorMap[distinctNames.first()] ?: "#72639C" }
                        dao.upsertShiftDay(ShiftDayEntity(dt, joined, col, isOffDay))
                        shiftsCount++
                    }
                }

                val finalFaultsArr = JSONArray().apply { mergedFaultsSet.forEach { put(it) } }
                val finalLinesObj = JSONObject().apply {
                    mergedLines.forEach { (ln, codes) -> put(ln, JSONArray().apply { codes.distinct().forEach { put(it) } }) }
                }
                updatedSettings = updatedSettings.copy(
                    machinesDictJson = mergedMachines.toString(),
                    linesDictJson = finalLinesObj.toString(),
                    faultsDictJson = finalFaultsArr.toString(),
                    machineLocationsJson = mergedLocations.toString()
                )
                settingsStore.saveSettings(updatedSettings)

                "تم الاستيراد بنجاح: $repsCount تقرير | $machinesCount ماكينة | $faultsCount عطل | $shiftsCount شيفت | $othersCount أخرى"
            } catch (e: Exception) {
                "فشل الاستيراد: ${e.message}"
            }
        }
        Toast.makeText(context, resultMsg, Toast.LENGTH_LONG).show()
    }

    fun exportDictsJson(context: Context, settings: UserSettings) {
        val obj = JSONObject().apply {
            put("machines", try { JSONObject(settings.machinesDictJson) } catch (_: Exception) { JSONObject() })
            put("lines", try { JSONObject(settings.linesDictJson) } catch (_: Exception) { JSONObject() })
            put("faults", try { JSONArray(settings.faultsDictJson) } catch (_: Exception) { JSONArray() })
        }
        saveAndShareJson(context, "Maamoria_Dicts_${DomainLogic.todayIso()}.json", obj.toString(2))
    }

    suspend fun importDictsJson(context: Context, uri: Uri, settingsStore: SettingsStore, currentSettings: UserSettings) {
        try {
            val raw = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: return
            val obj = JSONObject(raw.trim().removePrefix("\uFEFF"))
            val rootNode = obj.optJSONObject("db") ?: obj
            val mObj = rootNode.optJSONObject("machines")?.toString() ?: currentSettings.machinesDictJson
            val lObj = rootNode.optJSONObject("lines")?.toString() ?: currentSettings.linesDictJson
            val fArr = rootNode.optJSONArray("faults")?.toString() ?: currentSettings.faultsDictJson
            settingsStore.saveSettings(currentSettings.copy(machinesDictJson = mObj, linesDictJson = lObj, faultsDictJson = fArr))
            Toast.makeText(context, "تم استيراد القواميس والخطوط بنجاح!", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(context, "خطأ في ملف القواميس: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun saveAndShareJson(context: Context, fileName: String, content: String) {
        try {
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val file = File(exportDir, fileName)
            FileOutputStream(file).use { it.write(content.toByteArray(Charsets.UTF_8)) }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                    put(MediaStore.MediaColumns.MIME_TYPE, "application/json")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOCUMENTS}/Maamoria/backups")
                }
                val uri = context.contentResolver.insert(MediaStore.Files.getContentUri("external"), values)
                uri?.let { context.contentResolver.openOutputStream(it)?.use { os -> os.write(content.toByteArray(Charsets.UTF_8)) } }
            }

            Toast.makeText(context, "تم الحفظ في Documents/Maamoria/backups/$fileName", Toast.LENGTH_SHORT).show()
            val shareUri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/json"
                putExtra(Intent.EXTRA_STREAM, shareUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "حفظ / مشاركة $fileName"))
        } catch (e: Exception) {
            Toast.makeText(context, "خطأ أثناء التصدير: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }
}
