package com.ismail.maamoria2.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface AppDao {
    @Query("SELECT * FROM daily_reports ORDER BY date DESC, id DESC")
    fun getAllReports(): Flow<List<DailyReportEntity>>

    @Query("SELECT * FROM daily_reports ORDER BY date DESC, id DESC LIMIT 1")
    suspend fun getLastReport(): DailyReportEntity?

    @Upsert
    suspend fun upsertReport(report: DailyReportEntity): Long

    @Delete
    suspend fun deleteReport(report: DailyReportEntity)

    @Query("SELECT * FROM shift_days WHERE date LIKE :ymPrefix || '%'")
    fun getShiftsForMonth(ymPrefix: String): Flow<List<ShiftDayEntity>>

    @Query("SELECT * FROM shift_days WHERE date >= :fromDate ORDER BY date ASC LIMIT 14")
    suspend fun getUpcomingShifts(fromDate: String): List<ShiftDayEntity>

    @Upsert
    suspend fun upsertShiftDay(shift: ShiftDayEntity)

    @Query("DELETE FROM shift_days WHERE date = :date")
    suspend fun deleteShiftDay(date: String)

    @Query("DELETE FROM shift_days WHERE date LIKE :ymPrefix || '%'")
    suspend fun clearMonthShifts(ymPrefix: String)

    @Query("SELECT * FROM shift_templates")
    fun getAllShiftTemplates(): Flow<List<ShiftTemplateEntity>>

    @Upsert
    suspend fun upsertShiftTemplate(template: ShiftTemplateEntity)

    @Delete
    suspend fun deleteShiftTemplate(template: ShiftTemplateEntity)

    @Query("SELECT * FROM documents ORDER BY date DESC, id DESC")
    fun getAllDocuments(): Flow<List<DocumentEntity>>

    @Upsert
    suspend fun upsertDocument(doc: DocumentEntity)

    @Delete
    suspend fun deleteDocument(doc: DocumentEntity)

    @Query("SELECT * FROM penalties ORDER BY date DESC, id DESC")
    fun getAllPenalties(): Flow<List<PenaltyEntity>>

    @Upsert
    suspend fun upsertPenalty(penalty: PenaltyEntity)

    @Delete
    suspend fun deletePenalty(penalty: PenaltyEntity)

    @Query("SELECT * FROM engineer_visits ORDER BY date DESC, id DESC")
    fun getAllEngineerVisits(): Flow<List<EngineerVisitEntity>>

    @Upsert
    suspend fun upsertEngineerVisit(visit: EngineerVisitEntity)

    @Delete
    suspend fun deleteEngineerVisit(visit: EngineerVisitEntity)

    @Query("SELECT * FROM leaves ORDER BY date DESC, id DESC")
    fun getAllLeaves(): Flow<List<LeaveEntity>>

    @Upsert
    suspend fun upsertLeave(leave: LeaveEntity)

    @Delete
    suspend fun deleteLeave(leave: LeaveEntity)

    @Query("SELECT * FROM incidents ORDER BY date DESC, id DESC")
    fun getAllIncidents(): Flow<List<IncidentEntity>>

    @Upsert
    suspend fun upsertIncident(incident: IncidentEntity)

    @Delete
    suspend fun deleteIncident(incident: IncidentEntity)
}

