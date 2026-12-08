package kz.nextlesson.data.db

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import kz.nextlesson.domain.Homework
import kz.nextlesson.domain.Lesson
import java.time.LocalDate
import java.time.LocalTime

@Entity(tableName = "lessons")
data class LessonEntity(
    @PrimaryKey(autoGenerate = true) val pk: Long = 0,
    val date: String,
    val number: Int,
    val subject: String,
    val room: String?,
    val start: String,
    val end: String,
    val cancelled: Boolean,
    /** null = ДЗ нет; пустая строка = ДЗ только во вложении. */
    val hwText: String?,
    val hwFiles: Boolean,
    val hwBooks: Boolean,
    val lessonId: String?,
    val prevId: String?,
    val subjectKey: String?,
    val teacher: String?,
    val theme: String?,
    val type: String?,
)

fun Lesson.toEntity(): LessonEntity = LessonEntity(
    date = date.toString(),
    number = number,
    subject = subject,
    room = room,
    start = (start ?: LocalTime.MIDNIGHT).toString(),
    end = (end ?: LocalTime.MIDNIGHT).toString(),
    cancelled = cancelled,
    hwText = homework?.text,
    hwFiles = homework?.hasFiles ?: false,
    hwBooks = homework?.hasBooks ?: false,
    lessonId = id,
    prevId = prevId,
    subjectKey = subjectKey,
    teacher = teacher,
    theme = theme,
    type = type,
)

fun LessonEntity.toLesson(): Lesson = Lesson(
    date = LocalDate.parse(date),
    number = number,
    subject = subject,
    room = room,
    start = LocalTime.parse(start),
    end = LocalTime.parse(end),
    cancelled = cancelled,
    homework = hwText?.let { Homework(text = it, hasFiles = hwFiles, hasBooks = hwBooks) },
    id = lessonId,
    prevId = prevId,
    subjectKey = subjectKey,
    teacher = teacher,
    theme = theme,
    type = type,
)

@Dao
abstract class LessonDao {
    @Query("SELECT * FROM lessons")
    abstract suspend fun all(): List<LessonEntity>

    @Query("DELETE FROM lessons")
    abstract suspend fun clear()

    @Insert
    abstract suspend fun insertAll(items: List<LessonEntity>)

    /** Полная замена кэша одной транзакцией: виджет никогда не увидит половину данных. */
    @Transaction
    open suspend fun replaceAll(items: List<LessonEntity>) {
        clear()
        insertAll(items)
    }
}

@Database(entities = [LessonEntity::class], version = 1, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun lessonDao(): LessonDao

    companion object {
        @Volatile private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "nextlesson.db")
                .fallbackToDestructiveMigration()
                .build()
                .also { instance = it }
        }
    }
}
