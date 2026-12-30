package com.jarvis.assistant

import com.jarvis.assistant.data.model.InstalledAppInfo
import com.jarvis.assistant.domain.AppLaunchResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppLaunchResolverTest {
    private val apps = listOf(
        InstalledAppInfo("Instagram", "com.instagram.android"),
        InstalledAppInfo("WhatsApp", "com.whatsapp"),
        InstalledAppInfo("YouTube", "com.google.android.youtube"),
        InstalledAppInfo("YouTube Music", "com.google.android.apps.youtube.music"),
        InstalledAppInfo("Snapchat", "com.snapchat.android")
    )

    @Test fun partialUniqueNameResolvesExactPackage() {
        assertEquals("com.instagram.android", AppLaunchResolver.resolve(apps, "insta")?.packageName)
    }

    @Test fun aliasesResolveKnownLauncherLabels() {
        assertEquals("com.whatsapp", AppLaunchResolver.resolve(apps, "wa")?.packageName)
    }

    @Test fun exactNameWinsButAmbiguousPartialNameIsRejected() {
        assertEquals("com.google.android.youtube", AppLaunchResolver.resolve(apps, "youtube")?.packageName)
        assertNull(AppLaunchResolver.resolve(apps, "yout"))
    }

    @Test fun emptyAndUnknownNamesAreRejected() {
        assertNull(AppLaunchResolver.resolve(apps, ""))
        assertNull(AppLaunchResolver.resolve(apps, "nonexistent"))
    }
}
