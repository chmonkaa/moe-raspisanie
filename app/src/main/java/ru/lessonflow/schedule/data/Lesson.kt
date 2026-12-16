package ru.lessonflow.schedule.data
import androidx.room.Entity
import androidx.room.PrimaryKey
@Entity(tableName = "lessons")
data class Lesson(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val day: Int, val number: Int, val subject: String,
    val start: String, val end: String, val room: String = ""
)
