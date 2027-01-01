package com.jarvis.assistant.experience

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.jarvis.assistant.mood.JarvisMood
import com.jarvis.assistant.persona.JarvisPersona
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.jarvisExperienceStore by preferencesDataStore(name = "jarvis_experience")

/** Persistent, user-local persona and recent mood signal; no audio is retained. */
class ExperiencePreferences(private val context: Context) {
    private val personaKey = stringPreferencesKey("persona")
    private val moodKey = stringPreferencesKey("last_mood")
    val persona: Flow<JarvisPersona> = context.jarvisExperienceStore.data.map { p ->
        runCatching { JarvisPersona.valueOf(p[personaKey] ?: JarvisPersona.PROFESSIONAL.name) }.getOrDefault(JarvisPersona.PROFESSIONAL)
    }
    val mood: Flow<JarvisMood> = context.jarvisExperienceStore.data.map { p ->
        runCatching { JarvisMood.valueOf(p[moodKey] ?: JarvisMood.NEUTRAL.name) }.getOrDefault(JarvisMood.NEUTRAL)
    }
    suspend fun setPersona(value: JarvisPersona) { context.jarvisExperienceStore.edit { it[personaKey] = value.name } }
    suspend fun setMood(value: JarvisMood) { context.jarvisExperienceStore.edit { it[moodKey] = value.name } }
}
