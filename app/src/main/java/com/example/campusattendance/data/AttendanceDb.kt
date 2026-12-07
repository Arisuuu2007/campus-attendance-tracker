package com.example.campusattendance.data

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "subjects")
data class Subject(@PrimaryKey(autoGenerate = true) val id: Long = 0, val code: String, val name: String, val minimum: Double = 75.0)

@Entity(tableName = "timetable", indices = [Index(value = ["weekday", "start", "subjectId"], unique = true)])
data class ClassSlot(@PrimaryKey(autoGenerate = true) val id: Long = 0, val subjectId: Long, val weekday: Int, val start: String, val end: String, val room: String = "")

@Entity(tableName = "attendance", indices = [Index(value = ["slotId", "date"], unique = true)])
data class Attendance(@PrimaryKey(autoGenerate = true) val id: Long = 0, val slotId: Long, val subjectId: Long, val date: String, val status: String, val note: String = "")

@Dao
interface AttendanceDao {
    @Query("SELECT * FROM subjects ORDER BY name") fun subjects(): Flow<List<Subject>>
    @Query("SELECT * FROM subjects ORDER BY name") suspend fun allSubjects(): List<Subject>
    @Query("SELECT * FROM timetable ORDER BY weekday,start") fun slots(): Flow<List<ClassSlot>>
    @Query("SELECT * FROM timetable ORDER BY weekday,start") suspend fun allSlots(): List<ClassSlot>
    @Query("SELECT * FROM attendance ORDER BY date DESC") fun records(): Flow<List<Attendance>>
    @Query("SELECT * FROM attendance ORDER BY date DESC") suspend fun allRecords(): List<Attendance>
    @Query("SELECT * FROM attendance WHERE slotId=:slot AND date=:date LIMIT 1") suspend fun recordFor(slot: Long, date: String): Attendance?
    @Insert suspend fun addSubject(item: Subject): Long
    @Update suspend fun updateSubject(item: Subject)
    @Delete suspend fun deleteSubject(item: Subject)
    @Insert suspend fun addSlot(item: ClassSlot): Long
    @Update suspend fun updateSlot(item: ClassSlot)
    @Delete suspend fun deleteSlot(item: ClassSlot)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putAttendance(item: Attendance): Long
    @Query("DELETE FROM attendance WHERE id=:id") suspend fun deleteAttendance(id: Long)
    @Query("DELETE FROM attendance WHERE subjectId=:subjectId") suspend fun deleteAttendanceForSubject(subjectId: Long)
    @Query("DELETE FROM attendance") suspend fun clearAttendance()
    @Query("DELETE FROM timetable") suspend fun clearSlots()
    @Query("DELETE FROM subjects") suspend fun clearSubjects()
}

@Database(entities = [Subject::class, ClassSlot::class, Attendance::class], version = 1, exportSchema = false)
abstract class AttendanceDb : RoomDatabase() {
    abstract fun dao(): AttendanceDao
    companion object {
        @Volatile private var INSTANCE: AttendanceDb? = null
        fun get(context: Context): AttendanceDb = INSTANCE ?: synchronized(this) {
            INSTANCE ?: Room.databaseBuilder(context.applicationContext, AttendanceDb::class.java, "campus-attendance.db")
                .addCallback(object : Callback() {
                    override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) { super.onCreate(db) }
                }).build().also { INSTANCE = it }
        }
    }
}
