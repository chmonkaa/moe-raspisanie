package ru.lessonflow.schedule.data
import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao interface LessonDao {
    @Query("SELECT * FROM lessons ORDER BY day, number") fun observe(): Flow<List<Lesson>>
    @Query("SELECT * FROM lessons WHERE day=:day ORDER BY number") suspend fun day(day: Int): List<Lesson>
    @Insert(onConflict=OnConflictStrategy.REPLACE) suspend fun add(item: Lesson): Long
    @Insert(onConflict=OnConflictStrategy.REPLACE) suspend fun addAll(items: List<Lesson>)
    @Update suspend fun update(item: Lesson)
    @Delete suspend fun delete(item: Lesson)
    @Query("DELETE FROM lessons") suspend fun clear()
    @Transaction
    suspend fun replaceAll(items: List<Lesson>) { clear(); addAll(items) }
}
@Database(entities=[Lesson::class], version=1, exportSchema=false)
abstract class AppDb: RoomDatabase() {
    abstract fun lessons(): LessonDao
    companion object {
        @Volatile private var instance: AppDb? = null
        fun get(c: Context): AppDb = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(c.applicationContext, AppDb::class.java, "lessons.db").build().also { instance=it }
        }
    }
}
