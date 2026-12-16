package ru.lessonflow.schedule.vision

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import com.google.gson.Gson
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import ru.lessonflow.schedule.data.Lesson
import ru.lessonflow.schedule.data.Settings
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

class VisionParser(private val context: Context, private val settings: Settings) {
    private val client = OkHttpClient.Builder().callTimeout(90, TimeUnit.SECONDS).build()

    suspend fun parse(uri: Uri): List<Lesson> = withContext(Dispatchers.IO) {
        val cfg=settings.get()
        require(cfg.key.isNotBlank()) { "Сначала укажите API-ключ в настройках." }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) error("Не удалось прочитать изображение.")
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 2560) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.RGB_565 }
        val bitmap = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?: error("Не удалось открыть фотографию.")
        val scale=minOf(1f,1280f/maxOf(bitmap.width,bitmap.height))
        val small=if(scale<1f) Bitmap.createScaledBitmap(bitmap,(bitmap.width*scale).toInt(),(bitmap.height*scale).toInt(),true) else bitmap
        val bytes=ByteArrayOutputStream().use { small.compress(Bitmap.CompressFormat.JPEG,85,it); it.toByteArray() }
        if(small !== bitmap) small.recycle()
        bitmap.recycle()
        val image=Base64.encodeToString(bytes,Base64.NO_WRAP)
        val prompt = "Ты распознаёшь расписание класса 6-В. Верни ТОЛЬКО JSON вида " +
            """{"days":{"1":[{"num":1,"subject":"Русский язык","start":"08:15","end":"08:55","room":"316"}]}}""" +
            ". Дни: 1=Пн,2=Вт,3=Ср,4=Чт,5=Пт. Не выдумывай предметы и кабинеты. " +
            "Кабинет бери из соответствующей ячейки. Время звонков: " +
            "1 08:15-08:55;2 09:05-09:45;3 10:00-10:40;4 10:50-11:30;5 11:45-12:25;" +
            "6 12:35-13:15;7 13:25-14:05;8 14:15-14:50;9 15:00-15:40;10 15:50-16:30;11 16:40-17:20."
        val json=Gson().toJson(mapOf("model" to cfg.model,"temperature" to 0.1,
            "messages" to listOf(
                mapOf("role" to "system","content" to prompt),
                mapOf("role" to "user","content" to listOf(
                    mapOf("type" to "text","text" to "Распознай таблицу расписания."),
                    mapOf("type" to "image_url","image_url" to mapOf("url" to "data:image/jpeg;base64,$image"))
                ))
            )))
        val request=Request.Builder().url(cfg.url).header("Authorization","Bearer ${cfg.key}")
            .post(json.toRequestBody("application/json".toMediaType())).build()
        val response=client.newCall(request).execute()
        val raw=response.body?.string().orEmpty()
        if(!response.isSuccessful) error("Ошибка API ${response.code}. Проверьте ключ, модель и адрес API.")
        val content=try { JsonParser.parseString(raw).asJsonObject["choices"].asJsonArray[0]
            .asJsonObject["message"].asJsonObject["content"].asString }
            catch(_:Exception) { error("Сервис вернул ответ неизвестного формата.") }
        val cleaned=content.replace(Regex("(?s)```(?:json)?"),"").replace("```","").trim()
        val root=try { JsonParser.parseString(cleaned).asJsonObject }
            catch(_:Exception) { error("Не удалось прочитать расписание. Сделайте фотографию чётче.") }
        val days=root.getAsJsonObject("days") ?: error("В ответе не найдены дни недели.")
        val result=mutableListOf<Lesson>()
        for((d,array) in days.entrySet()) {
            val day=d.toIntOrNull() ?: continue
            if(day !in 1..5 || !array.isJsonArray) continue
            for(item in array.asJsonArray) {
                val o=item.asJsonObject
                val n=o.get("num")?.asInt ?: continue
                val subject=o.get("subject")?.asString?.trim().orEmpty()
                val start=o.get("start")?.asString.orEmpty()
                val end=o.get("end")?.asString.orEmpty()
                val room=o.get("room")?.asString.orEmpty()
                if(subject.isNotBlank() && start.matches(Regex("\\d{2}:\\d{2}")) && end.matches(Regex("\\d{2}:\\d{2}")))
                    result.add(Lesson(day=day,number=n,subject=subject,start=start,end=end,room=room))
            }
        }
        if(result.isEmpty()) error("На фотографии не найдено уроков.")
        result
    }
}
