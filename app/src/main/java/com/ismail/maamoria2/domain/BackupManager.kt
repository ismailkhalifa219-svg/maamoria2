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

    suspend fun exportFullBackupJson(context: Context, db: AppDatabase, settings: UserSettings) {
        val dao = db.appDao()
        val root = JSONObject()
        root.put("version", 2)
        root.put("createdAt", DomainLogic.todayIso())

        root.put("settings", JSONObject().apply {
            put("ownerName", settings.ownerName); put("empCode", settings.empCode)
            put("empDept", settings.empDept); put("empBranch", settings.empBranch)
            put("annualQuota", settings.annualQuota); put("casualQuota", settings.casualQuota)
            put("machinesDictJson", settings.machinesDictJson); put("faultsDictJson", settings.faultsDictJson)
        })

        val repsArr = JSONArray()
        dao.getAllReports().first().forEach { r ->
            repsArr.put(JSONObject().apply {
                put("date", r.date); put("dayName", r.dayName); put("teamLeader", r.teamLeader)
                put("technician", r.technician); put("secondTechnician", r.secondTechnician)
                put("driverName", r.driverName); put("vehicleNumber", r.vehicleNumber); put("guard", r.guard)
                put("departureTime", r.departureTime); put("returnTime", r.returnTime)
                put("signatureBase64", r.signatureBase64); put("visitsJson", r.visitsJson)
            })
        }
        root.put("reports", repsArr)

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
                var count = 0
                var updatedSettings = currentSettings

                fun readJsonValueAsString(r: JsonReader): String {
                    return when (r.peek()) {
                        JsonToken.STRING -> r.nextString()
                        JsonToken.NUMBER -> r.nextString()
                        JsonToken.BOOLEAN -> r.nextBoolean().toString()
                        JsonToken.NULL -> { r.nextNull(); "" }
                        else -> { r.skipValue(); "" }
                    }
                }

                fun readObjectToMap(r: JsonReader): Map<String, String> {
                    val map = mutableMapOf<String, String>()
                    r.beginObject()
                    while (r.hasNext()) {
                        val k = r.nextName()
                        if (r.peek() == JsonToken.BEGIN_OBJECT || r.peek() == JsonToken.BEGIN_ARRAY) r.skipValue()
                        else map[k] = readJsonValueAsString(r)
                    }
                    r.endObject()
                    return map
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
                        var shiftId = ""

                        while (r.hasNext()) {
                            when (val key = r.nextName()) {
                                "header" -> if (r.peek() == JsonToken.BEGIN_OBJECT) headerMap = readObjectToMap(r) else r.skipValue()
                                "visits" -> {
                                    if (r.peek() == JsonToken.BEGIN_ARRAY) {
                                        val vArr = JSONArray()
                                        r.beginArray()
                                        while (r.hasNext()) {
                                            if (r.peek() == JsonToken.BEGIN_OBJECT) {
                                                val vm = readObjectToMap(r)
                                                vArr.put(JSONObject().apply {
                                                    put("id", vm["id"] ?: System.nanoTime().toString())
                                                    put("machineNumber", vm["machineNumber"] ?: vm["code"] ?: "")
                                                    put("machineName", vm["machineName"] ?: vm["name"] ?: "")
                                                    put("visitType", vm["visitType"] ?: vm["fault"] ?: "")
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
                                "visitsJson" -> visitsStr = readJsonValueAsString(r)
                                "signature", "signatureBase64" -> sig = readJsonValueAsString(r)
                                "shiftId" -> shiftId = readJsonValueAsString(r)
                                else -> flatMap[key] = readJsonValueAsString(r)
                            }
                        }
                        r.endObject()

                        val src = if (headerMap.isNotEmpty()) headerMap else flatMap
                        val dt = src["date"] ?: ""
                        if (dt.isNotBlank()) {
                            dao.upsertReport(
                                DailyReportEntity(
                                    0L, dt, src["dayName"] ?: DomainLogic.getArabicDayName(dt),
                                    src["teamLeader"] ?: "", src["technician"] ?: "", src["secondTechnician"] ?: "",
                                    src["driverName"] ?: "", src["vehicleNumber"] ?: "", src["guard"] ?: "",
                                    src["departureTime"] ?: "", src["returnTime"] ?: "", shiftId, sig, visitsStr
                                )
                            )
                            count++
                        }
                    }
                    r.endArray()
                }

                suspend fun parseDbNode(r: JsonReader) {
                    r.beginObject()
                    while (r.hasNext()) {
                        when (r.nextName()) {
                            "reports" -> if (r.peek() == JsonToken.BEGIN_ARRAY) parseReportsArray(r) else r.skipValue()
                            "machines" -> if (r.peek() == JsonToken.BEGIN_OBJECT) {
                                val m = readObjectToMap(r)
                                val obj = JSONObject(updatedSettings.machinesDictJson)
                                m.forEach { (k, v) -> obj.put(k, v); count++ }
                                updatedSettings = updatedSettings.copy(machinesDictJson = obj.toString())
                            } else r.skipValue()
                            "faults" -> if (r.peek() == JsonToken.BEGIN_ARRAY) {
                                val arr = JSONArray(updatedSettings.faultsDictJson)
                                r.beginArray()
                                while (r.hasNext()) { arr.put(readJsonValueAsString(r)); count++ }
                                r.endArray()
                                updatedSettings = updatedSettings.copy(faultsDictJson = arr.toString())
                            } else r.skipValue()
                            "shifts" -> if (r.peek() == JsonToken.BEGIN_OBJECT) {
                                r.beginObject()
                                while (r.hasNext()) {
                                    val dt = r.nextName()
                                    val shName = if (r.peek() == JsonToken.BEGIN_OBJECT) {
                                        val sm = readObjectToMap(r)
                                        sm["type"] ?: sm["name"] ?: ""
                                    } else readJsonValueAsString(r)
                                    if (shName.isNotBlank()) {
                                        dao.upsertShiftDay(ShiftDayEntity(dt, shName, "#72639C", shName.equals("Off", true) || shName.equals("Leave", true)))
                                        count++
                                    }
                                }
                                r.endObject()
                            } else r.skipValue()
                            "leaves" -> if (r.peek() == JsonToken.BEGIN_ARRAY) {
                                r.beginArray()
                                while (r.hasNext()) {
                                    if (r.peek() == JsonToken.BEGIN_OBJECT) {
                                        val lm = readObjectToMap(r)
                                        dao.upsertLeave(LeaveEntity(0L, lm["type"] ?: "سنوية", lm["date"] ?: "", (lm["daysCount"] ?: lm["days"] ?: "1").toDoubleOrNull() ?: 1.0, lm["status"] ?: "معتمد", lm["timeFrom"] ?: "", lm["timeTo"] ?: "", lm["reason"] ?: ""))
                                        count++
                                    } else r.skipValue()
                                }
                                r.endArray()
                            } else r.skipValue()
                            "penalties" -> if (r.peek() == JsonToken.BEGIN_ARRAY) {
                                r.beginArray()
                                while (r.hasNext()) {
                                    if (r.peek() == JsonToken.BEGIN_OBJECT) {
                                        val pm = readObjectToMap(r)
                                        dao.upsertPenalty(PenaltyEntity(0L, pm["type"] ?: "جزاء", pm["status"] ?: "ساري", pm["date"] ?: "", pm["time"] ?: "", (pm["days"] ?: "0").toDoubleOrNull() ?: 0.0, (pm["amount"] ?: "0").toDoubleOrNull() ?: 0.0, pm["refNumber"] ?: pm["ref"] ?: "", "", pm["reason"] ?: ""))
                                        count++
                                    } else r.skipValue()
                                }
                                r.endArray()
                            } else r.skipValue()
                            else -> r.skipValue()
                        }
                    }
                    r.endObject()
                }

                reader.beginObject()
                while (reader.hasNext()) {
                    when (reader.nextName()) {
                        "db", "data" -> if (reader.peek() == JsonToken.BEGIN_OBJECT) parseDbNode(reader) else reader.skipValue()
                        "reports" -> if (reader.peek() == JsonToken.BEGIN_ARRAY) parseReportsArray(reader) else reader.skipValue()
                        "settings", "prefs" -> if (reader.peek() == JsonToken.BEGIN_OBJECT) {
                            val sm = readObjectToMap(reader)
                            updatedSettings = updatedSettings.copy(
                                ownerName = sm["ownerName"]?.takeIf { it.isNotBlank() } ?: updatedSettings.ownerName,
                                empCode = sm["empCode"]?.takeIf { it.isNotBlank() } ?: updatedSettings.empCode,
                                empDept = sm["empDept"]?.takeIf { it.isNotBlank() } ?: updatedSettings.empDept,
                                empBranch = sm["empBranch"]?.takeIf { it.isNotBlank() } ?: updatedSettings.empBranch,
                                annualQuota = sm["annualQuota"]?.toIntOrNull() ?: updatedSettings.annualQuota,
                                casualQuota = sm["casualQuota"]?.toIntOrNull() ?: updatedSettings.casualQuota,
                                machinesDictJson = sm["machinesDictJson"]?.takeIf { it.isNotBlank() } ?: updatedSettings.machinesDictJson,
                                faultsDictJson = sm["faultsDictJson"]?.takeIf { it.isNotBlank() } ?: updatedSettings.faultsDictJson
                            )
                        } else reader.skipValue()
                        else -> reader.skipValue()
                    }
                }
                reader.endObject()
                reader.close()

                settingsStore.saveSettings(updatedSettings)
                "تم استيراد ($count) عنصر بنجاح من النسخة الاحتياطية!"
            } catch (e: Exception) {
                "فشل الاستيراد: ${e.message}"
            }
        }
        Toast.makeText(context, resultMsg, Toast.LENGTH_LONG).show()
    }

    fun exportDictsJson(context: Context, settings: UserSettings) {
        val obj = JSONObject().apply {
            put("machines", try { JSONObject(settings.machinesDictJson) } catch (_: Exception) { JSONObject() })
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
            val fArr = rootNode.optJSONArray("faults")?.toString() ?: currentSettings.faultsDictJson
            settingsStore.saveSettings(currentSettings.copy(machinesDictJson = mObj, faultsDictJson = fArr))
            Toast.makeText(context, "تم استيراد القواميس بنجاح!", Toast.LENGTH_SHORT).show()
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
