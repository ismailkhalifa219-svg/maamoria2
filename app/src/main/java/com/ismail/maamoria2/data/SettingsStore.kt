package com.ismail.maamoria2.data

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

val Context.settingsDataStore by preferencesDataStore(name = "maamoria_settings")

data class UserSettings(
    val ownerName: String = "",
    val ownerRole: String = "teamLeader",
    val empCode: String = "",
    val empDept: String = "",
    val empBranch: String = "",
    val annualQuota: Int = 21,
    val casualQuota: Int = 7,
    val pinCode: String = "",
    val alertSoundEnabled: Boolean = true,
    val alertTone: String = "chime",
    val repeatMachineAlert: Boolean = true,
    val repeatThreshold: Int = 2,
    val shaveEnabled: Boolean = false,
    val shaveTime: String = "20:00",
    val machinesDictJson: String = "{}",
    val faultsDictJson: String = "[]",
    val machineLocationsJson: String = "{}"
)

class SettingsStore(private val context: Context) {
    companion object {
        val OWNER_NAME = stringPreferencesKey("ownerName")
        val OWNER_ROLE = stringPreferencesKey("ownerRole")
        val EMP_CODE = stringPreferencesKey("empCode")
        val EMP_DEPT = stringPreferencesKey("empDept")
        val EMP_BRANCH = stringPreferencesKey("empBranch")
        val ANNUAL_QUOTA = intPreferencesKey("annualQuota")
        val CASUAL_QUOTA = intPreferencesKey("casualQuota")
        val PIN_CODE = stringPreferencesKey("pinCode")
        val ALERT_SOUND = booleanPreferencesKey("alertSoundEnabled")
        val ALERT_TONE = stringPreferencesKey("alertTone")
        val REPEAT_ALERT = booleanPreferencesKey("repeatMachineAlert")
        val REPEAT_THRESHOLD = intPreferencesKey("repeatThreshold")
        val SHAVE_ENABLED = booleanPreferencesKey("shaveEnabled")
        val SHAVE_TIME = stringPreferencesKey("shaveTime")
        val MACHINES_DICT = stringPreferencesKey("machinesDictJson")
        val FAULTS_DICT = stringPreferencesKey("faultsDictJson")
        val MACHINE_LOCATIONS = stringPreferencesKey("machineLocationsJson")
    }
    val settingsFlow: Flow<UserSettings> = context.settingsDataStore.data.map { prefs ->
        UserSettings(
            ownerName = prefs[OWNER_NAME] ?: "",
            ownerRole = prefs[OWNER_ROLE] ?: "teamLeader",
            empCode = prefs[EMP_CODE] ?: "",
            empDept = prefs[EMP_DEPT] ?: "",
            empBranch = prefs[EMP_BRANCH] ?: "",
            annualQuota = prefs[ANNUAL_QUOTA] ?: 21,
            casualQuota = prefs[CASUAL_QUOTA] ?: 7,
            pinCode = prefs[PIN_CODE] ?: "",
            alertSoundEnabled = prefs[ALERT_SOUND] ?: true,
            alertTone = prefs[ALERT_TONE] ?: "chime",
            repeatMachineAlert = prefs[REPEAT_ALERT] ?: true,
            repeatThreshold = prefs[REPEAT_THRESHOLD] ?: 2,
            shaveEnabled = prefs[SHAVE_ENABLED] ?: false,
            shaveTime = prefs[SHAVE_TIME] ?: "20:00",
            machinesDictJson = prefs[MACHINES_DICT] ?: "{}",
            faultsDictJson = prefs[FAULTS_DICT] ?: "[]",
            machineLocationsJson = prefs[MACHINE_LOCATIONS] ?: "{}"
        )
    }

    suspend fun saveSettings(updated: UserSettings) {
        context.settingsDataStore.edit { prefs ->
            prefs[OWNER_NAME] = updated.ownerName
            prefs[OWNER_ROLE] = updated.ownerRole
            prefs[EMP_CODE] = updated.empCode
            prefs[EMP_DEPT] = updated.empDept
            prefs[EMP_BRANCH] = updated.empBranch
            prefs[ANNUAL_QUOTA] = updated.annualQuota
            prefs[CASUAL_QUOTA] = updated.casualQuota
            prefs[PIN_CODE] = updated.pinCode
            prefs[ALERT_SOUND] = updated.alertSoundEnabled
            prefs[ALERT_TONE] = updated.alertTone
            prefs[REPEAT_ALERT] = updated.repeatMachineAlert
            prefs[REPEAT_THRESHOLD] = updated.repeatThreshold
            prefs[SHAVE_ENABLED] = updated.shaveEnabled
            prefs[SHAVE_TIME] = updated.shaveTime
            prefs[MACHINES_DICT] = updated.machinesDictJson
            prefs[FAULTS_DICT] = updated.faultsDictJson
            prefs[MACHINE_LOCATIONS] = updated.machineLocationsJson
        }
    }
}
