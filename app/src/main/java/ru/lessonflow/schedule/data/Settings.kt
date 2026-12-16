package ru.lessonflow.schedule.data

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first

private val Context.store by preferencesDataStore("settings")

class Settings(private val context: Context) {
    private val apiKey = stringPreferencesKey("key")
    private val apiUrl = stringPreferencesKey("url")
    private val apiModel = stringPreferencesKey("model")
    private val notice = booleanPreferencesKey("notice")
    private val theme = stringPreferencesKey("theme")
    private val font = stringPreferencesKey("font")
    private val accent = stringPreferencesKey("accent")
    private val radius = intPreferencesKey("radius")
    private val animations = booleanPreferencesKey("animations")
    private val widgetAlpha = intPreferencesKey("widget_alpha")

    data class Values(
        val key: String, val url: String, val model: String, val notice: Boolean,
        val theme: String = "MONO", val font: String = "SYSTEM", val accent: String = "#BDBDBD",
        val radius: Int = 22, val animations: Boolean = true, val widgetAlpha: Int = 90
    )

    suspend fun get(): Values {
        val p = context.store.data.first()
        return Values(
            p[apiKey] ?: "", p[apiUrl] ?: "https://openrouter.ai/api/v1/chat/completions",
            p[apiModel] ?: "openai/gpt-4o-mini", p[notice] ?: true,
            p[theme] ?: "MONO", p[font] ?: "SYSTEM", p[accent] ?: "#BDBDBD",
            p[radius] ?: 22, p[animations] ?: true, p[widgetAlpha] ?: 90
        )
    }

    suspend fun save(key: String, url: String, model: String, notifications: Boolean) {
        context.store.edit {
            it[apiKey] = key.trim(); it[apiUrl] = url.trim(); it[apiModel] = model.trim(); it[notice] = notifications
        }
    }

    suspend fun saveAppearance(themeName: String, fontName: String, accentHex: String, cardRadius: Int, useAnimations: Boolean, alpha: Int) {
        context.store.edit {
            it[theme] = themeName; it[font] = fontName; it[accent] = accentHex
            it[radius] = cardRadius.coerceIn(10, 30); it[animations] = useAnimations; it[widgetAlpha] = alpha.coerceIn(20, 100)
        }
    }
}
