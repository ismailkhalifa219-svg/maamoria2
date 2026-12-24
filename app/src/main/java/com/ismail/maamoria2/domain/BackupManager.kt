package com.ismail.maamoria2.domain

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.core.content.FileProvider
import com.ismail.maamoria2.data.*
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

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
        try {
            val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: return
            val root = JSONObject(text)
            val dao = db.appDao()

            root.optJSONObject("settings")?.let { s ->
                settingsStore.saveSettings(
                    currentSettings.copy(
                        ownerName = s.optString("ownerName", currentSettings.ownerName),
                        empCode = s.optString("empCode", currentSettings.empCode),
                        empDept = s.optString("empDept", currentSettings.empDept),
                        empBranch = s.optString("empBranch", currentSettings.empBranch),
                        annualQuota = s.optInt("annualQuota", currentSettings.annualQuota),
                        casualQuota = s.optInt("casualQuota", currentSettings.casualQuota),
                        machinesDictJson = s.optString("machinesDictJson", currentSettings.machinesDictJson),
                        faultsDictJson = s.optString("faultsDictJson", currentSettings.faultsDictJson)
                    )
                )
            }

            root.optJSONArray("reports")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    dao.upsertReport(
                        DailyReportEntity(
                            0L, o.optString("date"), o.optString("dayName"), o.optString("teamLeader"),
                            o.optString("technician"), o.optString("secondTechnician"), o.optString("driverName"),
                            o.optString("vehicleNumber"), o.optString("guard"), o.optString("departureTime"),
                            o.optString("returnTime"), "", o.optString("signatureBase64"), o.optString("visitsJson", "[]")
                        )
                    )
                }
            }

            root.optJSONArray("leaves")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    dao.upsertLeave(LeaveEntity(0L, o.optString("type"), o.optString("date"), o.optDouble("daysCount", 1.0), o.optString("status", "معتمد"), o.optString("timeFrom"), o.optString("timeTo"), o.optString("reason")))
                }
            }

            root.optJSONArray("penalties")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    dao.upsertPenalty(PenaltyEntity(0L, o.optString("type"), o.optString("status"), o.optString("date"), o.optString("time"), o.optDouble("days"), o.optDouble("amount"), o.optString("refNumber"), "", o.optString("reason")))
                }
            }

            Toast.makeText(context, "تم استيراد النسخة الاحتياطية بنجاح!", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(context, "ملف النسخة غير صالح: ${e.message}", Toast.LENGTH_LONG).show()
        }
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
            val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: return
            val obj = JSONObject(text)
            val mObj = obj.optJSONObject("machines")?.toString() ?: currentSettings.machinesDictJson
            val fArr = obj.optJSONArray("faults")?.toString() ?: currentSettings.faultsDictJson
            settingsStore.saveSettings(currentSettings.copy(machinesDictJson = mObj, faultsDictJson = fArr))
            Toast.makeText(context, "تم استيراد قواميس الماكينات والأعطال بنجاح!", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(context, "خطأ في قراءة ملف القواميس: ${e.message}", Toast.LENGTH_LONG).show()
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
