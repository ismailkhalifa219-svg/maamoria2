package com.ismail.maamoria2.data

import androidx.room.Entity
import androidx.room.PrimaryKey

data class MachineVisitItem(
    val id: String,
    val machineNumber: String,
    val machineName: String,
    val visitType: String,
    val startTime: String,
    val endTime: String,
    val notes: String
)

@Entity(tableName = "daily_reports")
data class DailyReportEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: String,
    val dayName: String,
    val teamLeader: String,
    val technician: String,
    val secondTechnician: String,
    val driverName: String,
    val vehicleNumber: String,
    val guard: String,
    val departureTime: String,
    val returnTime: String,
    val linkedShiftId: String = "",
    val signatureBase64: String = "",
    val visitsJson: String,
    val lineName: String = ""
)

@Entity(tableName = "shift_days")
data class ShiftDayEntity(
    @PrimaryKey val date: String,
    val shiftType: String,
    val colorHex: String,
    val isOff: Boolean,
    val notes: String = ""
)

@Entity(tableName = "shift_templates")
data class ShiftTemplateEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val startTime: String,
    val endTime: String,
    val breakMinutes: Int,
    val colorHex: String,
    val isOff: Boolean
)
@Entity(tableName = "documents")
data class DocumentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val category: String,
    val date: String,
    val linkTag: String,
    val fileUrisJson: String
)

@Entity(tableName = "penalties")
data class PenaltyEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: String,
    val status: String,
    val date: String,
    val time: String,
    val days: Double,
    val amount: Double,
    val refNumber: String,
    val appealDate: String,
    val reason: String
)

@Entity(tableName = "engineer_visits")
data class EngineerVisitEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: String,
    val engineerName: String,
    val roleOrCompany: String,
    val machineNumber: String,
    val timeFrom: String,
    val timeTo: String,
    val notes: String
)

@Entity(tableName = "leaves")
data class LeaveEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: String,
    val date: String,
    val daysCount: Double,
    val status: String,
    val timeFrom: String,
    val timeTo: String,
    val reason: String
)

@Entity(tableName = "incidents")
data class IncidentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: String,
    val time: String,
    val kind: String,
    val severity: String,
    val placeOrMachine: String,
    val description: String,
    val actionTaken: String
)
