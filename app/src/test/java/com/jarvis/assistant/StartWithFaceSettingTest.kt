package com.jarvis.assistant

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.jarvis.assistant.data.model.AppSettings
import com.jarvis.assistant.data.repository.JarvisRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class StartWithFaceSettingTest {

    @Test
    fun startWithFaceIsOnByDefault() {
        assertTrue(AppSettings().startWithFace)
    }

    @Test
    fun startWithFacePersistsWhenTurnedOff() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = JarvisRepository(context)

        repo.saveSettings(AppSettings(startWithFace = false))
        assertFalse(repo.loadSettings().startWithFace)

        repo.saveSettings(AppSettings(startWithFace = true))
        assertTrue(repo.loadSettings().startWithFace)
    }

    @Test
    fun savedSettingsWithoutTheKeyDefaultToFace() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("jarvis_settings", Context.MODE_PRIVATE).edit().clear().commit()
        assertEquals(true, JarvisRepository(context).loadSettings().startWithFace)
    }
}
