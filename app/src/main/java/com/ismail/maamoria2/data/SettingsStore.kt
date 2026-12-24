package com.ismail.maamoria2.data

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "maamoria2_settings")

data class UserSettings(
    val ownerName: String = "",
    val ownerRole: String = "teamLeader",
    val empCode: String = "",
    val empDept: String = "",
    val empBranch: String = "",
    val empLine: String = "",
    val annualQuota: Int = 21,
    val casualQuota: Int = 7,
    val pinCode: String = "",
    val defaultStartTab: String = "daily",
    val shaveEnabled: Boolean = true,
    val shaveTime: String = "20:00",
    val alertSoundEnabled: Boolean = true,
    val repeatMachineAlert: Boolean = true,
    val repeatThreshold: Int = 2,
    val leaveLowAlert: Boolean = true,
    val backupReminderAlert: Boolean = true,
    val quietHours: Boolean = false,
    val quietStart: String = "23:00",
    val quietEnd: String = "07:00",
    val maxBackupsKeep: Int = 15,
    val machinesDictJson: String = "{}",
    val machineCoordsJson: String = "{}",
    val faultsDictJson: String = "[]",
    val crewPresetsJson: String = "[]"
)

class SettingsStore(private val context: Context) {
    private object Keys {
        val OWNER_NAME = stringPreferencesKey("owner_name")
        val OWNER_ROLE = stringPreferencesKey("owner_role")
        val EMP_CODE = stringPreferencesKey("emp_code")
        val EMP_DEPT = stringPreferencesKey("emp_dept")
        val EMP_BRANCH = stringPreferencesKey("emp_branch")
        val EMP_LINE = stringPreferencesKey("emp_line")
        val ANNUAL_QUOTA = intPreferencesKey("annual_quota")
        val CASUAL_QUOTA = intPreferencesKey("casual_quota")
        val PIN_CODE = stringPreferencesKey("pin_code")
        val DEFAULT_TAB = stringPreferencesKey("default_tab")
        val SHAVE_ENABLED = booleanPreferencesKey("shave_enabled")
        val SHAVE_TIME = stringPreferencesKey("shave_time")
        val ALERT_SOUND = booleanPreferencesKey("alert_sound")
        val REPEAT_MACHINE = booleanPreferencesKey("repeat_machine")
        val REPEAT_THRESHOLD = intPreferencesKey("repeat_threshold")
        val LEAVE_LOW = booleanPreferencesKey("leave_low")
        val BACKUP_REMINDER = booleanPreferencesKey("backup_reminder")
        val QUIET_HOURS = booleanPreferencesKey("quiet_hours")
        val QUIET_START = stringPreferencesKey("quiet_start")
        val QUIET_END = stringPreferencesKey("quiet_end")
        val MAX_BACKUPS = intPreferencesKey("max_backups")
        val MACHINES_DICT = stringPreferencesKey("machines_dict")
        val MACHINE_COORDS = stringPreferencesKey("machine_coords")
        val FAULTS_DICT = stringPreferencesKey("faults_dict")
        val CREW_PRESETS = stringPreferencesKey("crew_presets")
    }

    val settingsFlow: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        UserSettings(
            ownerName = prefs[Keys.OWNER_NAME] ?: "",
            ownerRole = prefs[Keys.OWNER_ROLE] ?: "teamLeader",
            empCode = prefs[Keys.EMP_CODE] ?: "",
            empDept = prefs[Keys.EMP_DEPT] ?: "",
            empBranch = prefs[Keys.EMP_BRANCH] ?: "",
            empLine = prefs[Keys.EMP_LINE] ?: "",
            annualQuota = prefs[Keys.ANNUAL_QUOTA] ?: 21,
            casualQuota = prefs[Keys.CASUAL_QUOTA] ?: 7,
            pinCode = prefs[Keys.PIN_CODE] ?: "",
            defaultStartTab = prefs[Keys.DEFAULT_TAB] ?: "daily",
            shaveEnabled = prefs[Keys.SHAVE_ENABLED] ?: true,
            shaveTime = prefs[Keys.SHAVE_TIME] ?: "20:00",
            alertSoundEnabled = prefs[Keys.ALERT_SOUND] ?: true,
            repeatMachineAlert = prefs[Keys.REPEAT_MACHINE] ?: true,
            repeatThreshold = prefs[Keys.REPEAT_THRESHOLD] ?: 2,
            leaveLowAlert = prefs[Keys.LEAVE_LOW] ?: true,
            backupReminderAlert = prefs[Keys.BACKUP_REMINDER] ?: true,
            quietHours = prefs[Keys.QUIET_HOURS] ?: false,
            quietStart = prefs[Keys.QUIET_START] ?: "23:00",
            quietEnd = prefs[Keys.QUIET_END] ?: "07:00",
            maxBackupsKeep = prefs[Keys.MAX_BACKUPS] ?: 15,
            machinesDictJson = prefs[Keys.MACHINES_DICT] ?: "{}",
            machineCoordsJson = prefs[Keys.MACHINE_COORDS] ?: "{}",
            faultsDictJson = prefs[Keys.FAULTS_DICT] ?: "[]",
            crewPresetsJson = prefs[Keys.CREW_PRESETS] ?: "[]"
        )
    }

    suspend fun saveSettings(s: UserSettings) {
        context.dataStore.edit { prefs ->
            prefs[Keys.OWNER_NAME] = s.ownerName
            prefs[Keys.OWNER_ROLE] = s.ownerRole
            prefs[Keys.EMP_CODE] = s.empCode
            prefs[Keys.EMP_DEPT] = s.empDept
            prefs[Keys.EMP_BRANCH] = s.empBranch
            prefs[Keys.EMP_LINE] = s.empLine
            prefs[Keys.ANNUAL_QUOTA] = s.annualQuota
            prefs[Keys.CASUAL_QUOTA] = s.casualQuota
            prefs[Keys.PIN_CODE] = s.pinCode
            prefs[Keys.DEFAULT_TAB] = s.defaultStartTab
            prefs[Keys.SHAVE_ENABLED] = s.shaveEnabled
            prefs[Keys.SHAVE_TIME] = s.shaveTime
            prefs[Keys.ALERT_SOUND] = s.alertSoundEnabled
            prefs[Keys.REPEAT_MACHINE] = s.repeatMachineAlert
            prefs[Keys.REPEAT_THRESHOLD] = s.repeatThreshold
            prefs[Keys.LEAVE_LOW] = s.leaveLowAlert
            prefs[Keys.BACKUP_REMINDER] = s.backupReminderAlert
            prefs[Keys.QUIET_HOURS] = s.quietHours
            prefs[Keys.QUIET_START] = s.quietStart
            prefs[Keys.QUIET_END] = s.quietEnd
            prefs[Keys.MAX_BACKUPS] = s.maxBackupsKeep
            prefs[Keys.MACHINES_DICT] = s.machinesDictJson
            prefs[Keys.MACHINE_COORDS] = s.machineCoordsJson
            prefs[Keys.FAULTS_DICT] = s.faultsDictJson
            prefs[Keys.CREW_PRESETS] = s.crewPresetsJson
        }
    }
}
