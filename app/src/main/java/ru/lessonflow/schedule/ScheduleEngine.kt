package ru.lessonflow.schedule

import ru.lessonflow.schedule.data.Lesson
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit

data class Status(val title: String, val detail: String, val next: LocalDateTime?, val current: Lesson? = null, val following: Lesson? = null)

object ScheduleEngine {
    fun calculate(all: List<Lesson>, now: LocalDateTime = LocalDateTime.now()): Status {
        val day = now.dayOfWeek.value
        if (day !in 1..5) return Status("Сегодня уроков нет", "Хорошего отдыха!", nextSchoolDay(all, now))
        val today = all.filter { it.day == day && valid(it.start) && valid(it.end) }.sortedBy { it.start }
        if (today.isEmpty()) return Status("Расписание не заполнено", "Добавь уроки вручную или распознай фотографию.", nextSchoolDay(all, now))
        val time = now.toLocalTime()
        val current = today.firstOrNull { !time.isBefore(LocalTime.parse(it.start)) && time.isBefore(LocalTime.parse(it.end)) }
        val next = today.firstOrNull { LocalTime.parse(it.start).isAfter(time) }
        if (current != null) {
            val end = LocalDateTime.of(now.toLocalDate(), LocalTime.parse(current.end))
            val mins = ChronoUnit.MINUTES.between(now, end).coerceAtLeast(0)
            val detail = buildString {
                append("Идёт урок • Осталось $mins мин")
                next?.let { append(" • Далее: ${it.subject} [${it.start}–${it.end}]") }
            }
            return Status("${current.subject} [${current.start}–${current.end}]", detail, end, current, next)
        }
        if (next != null) {
            val start = LocalDateTime.of(now.toLocalDate(), LocalTime.parse(next.start))
            val room = next.room.takeIf { it.isNotBlank() }?.let { " • Каб. $it" }.orEmpty()
            return Status("Перемена", "Далее: ${next.subject} [${next.start}–${next.end}]$room", start, null, next)
        }
        return Status("Уроки на сегодня закончились", "До завтра!", nextSchoolDay(all, now))
    }

    private fun nextSchoolDay(all: List<Lesson>, now: LocalDateTime): LocalDateTime? {
        for (offset in 1..7) {
            val date = now.toLocalDate().plusDays(offset.toLong())
            if (date.dayOfWeek.value in 1..5) {
                val first = all.filter { it.day == date.dayOfWeek.value && valid(it.start) }.minByOrNull { it.start }
                if (first != null) return LocalDateTime.of(date, LocalTime.parse(first.start))
            }
        }
        return null
    }
    private fun valid(value: String) = runCatching { LocalTime.parse(value) }.isSuccess
}
