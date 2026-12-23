package com.jarvis.assistant

import android.Manifest
import android.app.Application
import android.content.ComponentName
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.PackageInfo
import android.content.pm.ResolveInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Looper
import android.provider.ContactsContract
import androidx.test.core.app.ApplicationProvider
import com.jarvis.assistant.control.PhoneControlEngine
import com.jarvis.assistant.data.model.AppSettings
import com.jarvis.assistant.data.model.ContactMatch
import com.jarvis.assistant.data.model.PendingConfirmation
import com.jarvis.assistant.data.model.PhoneActionResult
import com.jarvis.assistant.data.model.VoiceLanguage
import com.jarvis.assistant.data.repository.JarvisRepository
import com.jarvis.assistant.domain.NaturalCommandParser
import com.jarvis.assistant.domain.ParsedCommand
import com.jarvis.assistant.domain.YouTubeActionMode
import com.jarvis.assistant.network.JarvisApiClient
import com.jarvis.assistant.network.TtsResult
import com.jarvis.assistant.voice.VoiceAssistantManager
import com.jarvis.assistant.voice.VoiceSourcePlan
import com.jarvis.assistant.voice.VoiceSourceSelector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MasterFixAuditTest {

    // 1. YouTube open command
    @Test
    fun `01 youtube open command parses and launches app`() {
        val cmd = NaturalCommandParser.parse("JARVIS YouTube kholo.")
        assertTrue(cmd is ParsedCommand.OpenApp)
        assertEquals("YouTube", (cmd as ParsedCommand.OpenApp).appQuery)

        val context = ApplicationProvider.getApplicationContext<Context>()
        registerInstalledApp(context, "com.google.android.youtube", "com.google.android.youtube.HomeActivity")
        val res = PhoneControlEngine(context).openYouTube(mode = YouTubeActionMode.OPEN)
        assertTrue(res is PhoneActionResult.Success)
        assertEquals("Opened YouTube.", (res as PhoneActionResult.Success).message)
    }

    // 2. YouTube search command
    @Test
    fun `02 youtube search command distinguishes search mode honestly`() {
        val cmd = NaturalCommandParser.parse("YouTube par AI technology ki video search karo.")
        assertTrue("Expected PlayOnYouTube but got $cmd", cmd is ParsedCommand.PlayOnYouTube)
        val yt = cmd as ParsedCommand.PlayOnYouTube
        assertEquals(YouTubeActionMode.SEARCH, yt.mode)
        assertTrue(yt.query.contains("AI technology", ignoreCase = true))

        val context = ApplicationProvider.getApplicationContext<Context>()
        val shadowPm = shadowOf(context.packageManager)
        val browser = ComponentName("com.android.chrome", "com.android.chrome.Main")
        shadowPm.addActivityIfNotPresent(browser)
        val searchIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://www.youtube.com/results?search_query=${Uri.encode(yt.query)}")
        )
        @Suppress("DEPRECATION")
        shadowPm.addResolveInfoForIntent(searchIntent, resolveInfoFor(browser))

        val res = PhoneControlEngine(context).openYouTube(yt.query, yt.mode, yt.videoId)
        assertTrue(res is PhoneActionResult.Success)
        val msg = (res as PhoneActionResult.Success).message
        assertTrue(msg.contains("search results", ignoreCase = true))
        assertTrue(msg.contains("Tap a video", ignoreCase = true))
    }

    // 3. Specific video launch (exact video ID vs query-only)
    @Test
    fun `03 specific youtube video URL launches vnd youtube intent directly`() {
        val cmd = NaturalCommandParser.parse("Open this video https://youtu.be/dQw4w9WgXcQ")
        assertTrue("Expected PlayOnYouTube but got $cmd", cmd is ParsedCommand.PlayOnYouTube)
        val yt = cmd as ParsedCommand.PlayOnYouTube
        assertEquals("dQw4w9WgXcQ", yt.videoId)
        assertEquals(YouTubeActionMode.PLAY_VIDEO, yt.mode)

        val context = ApplicationProvider.getApplicationContext<Application>()
        registerInstalledApp(context, "com.google.android.youtube", "com.google.android.youtube.WatchActivity")
        val shadowPm = shadowOf(context.packageManager)
        val vndIntent = Intent(Intent.ACTION_VIEW, Uri.parse("vnd.youtube:dQw4w9WgXcQ")).apply {
            setPackage("com.google.android.youtube")
        }
        @Suppress("DEPRECATION")
        shadowPm.addResolveInfoForIntent(
            vndIntent,
            resolveInfoFor(ComponentName("com.google.android.youtube", "com.google.android.youtube.WatchActivity"))
        )

        val res = PhoneControlEngine(context).openYouTube(yt.query, yt.mode, yt.videoId)
        assertTrue("Expected Success but got $res", res is PhoneActionResult.Success)
        val launched = shadowOf(context).nextStartedActivity
        assertNotNull(launched)
        assertEquals("vnd.youtube:dQw4w9WgXcQ", launched?.data?.toString())
        assertTrue((res as PhoneActionResult.Success).message.contains("Launched YouTube video", ignoreCase = true))

        // Query without exact video ID must NOT pretend playback started
        val cricket = NaturalCommandParser.parse("Play a cricket highlights video.")
        assertTrue(cricket is ParsedCommand.PlayOnYouTube)
        assertEquals(YouTubeActionMode.PLAY_VIDEO, (cricket as ParsedCommand.PlayOnYouTube).mode)
        assertEquals("cricket highlights video", cricket.query)
    }

    // 4. WhatsApp open command
    @Test
    fun `04 whatsapp open command stays OpenApp`() {
        val cmd = NaturalCommandParser.parse("JARVIS WhatsApp kholo.")
        assertTrue(cmd is ParsedCommand.OpenApp)
        assertEquals("WhatsApp", (cmd as ParsedCommand.OpenApp).appQuery)
    }

    // 5. Contact lookup via ContactsContract
    @Test
    fun `05 contact lookup queries android contacts provider and normalizes number`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(context).grantPermissions(Manifest.permission.READ_CONTACTS)
        registerFakeContactsProvider(
            listOf("Sajjad" to "+92 300 1234567", "Ali" to "0301-7654321")
        )

        val engine = PhoneControlEngine(context)
        val matches = engine.resolveContactMatches("Sajjad")
        assertEquals(1, matches.size)
        assertEquals("Sajjad", matches.first().displayName)
        assertEquals("923001234567", matches.first().normalizedPhone)
    }

    // 6. WhatsApp message prefill (direct chat AND recipient-less draft)
    @Test
    fun `06 whatsapp message prefill uses supported intents and never claims sent`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        registerInstalledApp(context, "com.whatsapp", "com.whatsapp.HomeActivity")
        val shadowPm = shadowOf(context.packageManager)

        val prefillUri = Uri.parse("https://api.whatsapp.com/send?phone=923001234567&text=${Uri.encode("I am coming")}")
        val viewIntent = Intent(Intent.ACTION_VIEW, prefillUri).apply { setPackage("com.whatsapp") }
        @Suppress("DEPRECATION")
        shadowPm.addResolveInfoForIntent(viewIntent, resolveInfoFor(ComponentName("com.whatsapp", "com.whatsapp.ContactPicker")))

        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            setPackage("com.whatsapp")
        }
        @Suppress("DEPRECATION")
        shadowPm.addResolveInfoForIntent(sendIntent, resolveInfoFor(ComponentName("com.whatsapp", "com.whatsapp.ContactPicker")))

        val engine = PhoneControlEngine(context)
        val directRes = engine.executeOpenWhatsAppChat("Sajjad", "+92 300 1234567", "I am coming")
        assertTrue(directRes is PhoneActionResult.Success)
        val directMsg = (directRes as PhoneActionResult.Success).message
        assertTrue(directMsg.contains("has not sent it automatically", ignoreCase = true))
        val launchedDirect = shadowOf(context).nextStartedActivity
        assertEquals(prefillUri, launchedDirect?.data)

        // Recipient-less draft: "WhatsApp par message karo: Main baad mein call karunga."
        val draftCmd = NaturalCommandParser.parse("WhatsApp par message karo: Main baad mein call karunga.")
        assertTrue("Expected SendWhatsApp draft but got $draftCmd", draftCmd is ParsedCommand.SendWhatsApp)
        assertEquals("", (draftCmd as ParsedCommand.SendWhatsApp).recipient)
        assertEquals("Main baad mein call karunga", draftCmd.message)

        val draftPrep = engine.prepareWhatsAppConfirmation(draftCmd.recipient, draftCmd.message)
        assertTrue(draftPrep is PhoneActionResult.RequiresConfirmation)
        val draftExec = engine.executeOpenWhatsAppChat("Choose contact in WhatsApp", "", draftCmd.message)
        assertTrue(draftExec is PhoneActionResult.Success)
        val launchedDraft = shadowOf(context).nextStartedActivity
        assertEquals(Intent.ACTION_SEND, launchedDraft?.action)
        assertEquals("Main baad mein call karunga", launchedDraft?.getStringExtra(Intent.EXTRA_TEXT))
    }

    // 7. Duplicate contact handling
    @Test
    fun `07 duplicate contacts ask user to choose instead of guessing`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(context).grantPermissions(Manifest.permission.READ_CONTACTS)
        registerInstalledApp(context, "com.whatsapp", "com.whatsapp.HomeActivity")
        registerFakeContactsProvider(
            listOf(
                "Sajjad" to "+92 300 1111111",
                "Sajjad" to "+92 300 2222222"
            )
        )

        val res = PhoneControlEngine(context).prepareWhatsAppConfirmation("Sajjad", "Main ghar aa raha hoon")
        assertTrue("Expected RequiresConfirmation but got $res", res is PhoneActionResult.RequiresConfirmation)
        val conf = (res as PhoneActionResult.RequiresConfirmation).confirmation
        assertTrue("Expected SelectWhatsAppContact but got $conf", conf is PendingConfirmation.SelectWhatsAppContact)
        assertEquals(2, (conf as PendingConfirmation.SelectWhatsAppContact).matches.size)
        assertEquals("Main ghar aa raha hoon", conf.messageBody)

        // Deduplicated exact name + normalized number resolves cleanly as Single
        val resolution = PhoneControlEngine.selectContactResolution(
            listOf(
                ContactMatch("Sajjad", "0300-1111111", "923001111111"),
                ContactMatch("Sajjad", "+92 300 1111111", "923001111111")
            ),
            "Sajjad"
        )
        assertTrue(resolution is PhoneControlEngine.Companion.ContactResolution.Single)
    }

    // 8. Contact permission denied
    @Test
    fun `08 missing READ_CONTACTS permission requests permission honestly`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(context).denyPermissions(Manifest.permission.READ_CONTACTS)
        registerInstalledApp(context, "com.whatsapp", "com.whatsapp.HomeActivity")

        val res = PhoneControlEngine(context).prepareWhatsAppConfirmation("Sajjad", "Salam")
        assertTrue("Expected NeedsPermission but got $res", res is PhoneActionResult.NeedsPermission)
        val needs = res as PhoneActionResult.NeedsPermission
        assertEquals(Manifest.permission.READ_CONTACTS, needs.permission)
        assertTrue(needs.message.contains("Contacts permission", ignoreCase = true))
    }

    // 9. ElevenLabs TTS API response & Worker health schema
    @Test
    fun `09 parses modern and legacy health responses and elevenlabs tts errors`() {
        val modern = JarvisApiClient.parseHealthResponse(
            200,
            """{"status":"ok","service":"JARVIS AI Backend","configured":true,"provider":"gemini","ttsConfigured":true}"""
        )
        assertTrue(modern.reachable)
        assertTrue(modern.chatConfigured)
        assertTrue(modern.ttsConfigured)
        assertEquals("gemini", modern.provider)
        assertFalse(modern.isLegacyHealthFormat)

        val legacyLive = JarvisApiClient.parseHealthResponse(
            200,
            """{"status":"JARVIS Gemini backend online."}"""
        )
        assertTrue(legacyLive.reachable)
        assertFalse(legacyLive.ttsConfigured)
        assertTrue(legacyLive.isLegacyHealthFormat)

        val err503 = JarvisApiClient.parseTtsError(503, """{"error":"Dynamic ElevenLabs TTS is not configured."}""")
        assertTrue(err503.notConfigured)
        assertTrue(err503.message.contains("not configured", ignoreCase = true))
    }

    // 10 & 12. Chat speaker button playback & explicit Android TTS fallback notification
    @Test
    fun `10 and 12 chat speaker invokes dynamic tts and notifies explicitly on fallback`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val errors = mutableListOf<String>()
        var calledText: String? = null
        var calledLang: String? = null

        val manager = VoiceAssistantManager(
            context = context,
            onRecognizedText = {},
            onVoiceError = { errors.add(it) },
            dynamicTtsProvider = { text, lang ->
                calledText = text
                calledLang = lang
                TtsResult.Error("ElevenLabs /tts is not deployed yet — using Android TTS fallback.", notConfigured = true)
            },
            isDynamicTtsAvailable = { true }
        )
        manager.configureVoice(VoiceLanguage.UR_PK, 1.0f, 1.0f, useCustomVoice = true)
        manager.speak("Weather is sunny today.", VoiceLanguage.UR_PK, messageId = "m1", clipKey = null, notifyFallback = true)

        val deadline = System.currentTimeMillis() + 2_000L
        while (errors.isEmpty() && System.currentTimeMillis() < deadline) {
            Thread.sleep(20)
            shadowOf(Looper.getMainLooper()).idle()
        }

        assertEquals("Weather is sunny today.", calledText)
        assertEquals("ur-PK", calledLang)
        assertTrue("Expected explicit fallback notification but got $errors", errors.any { it.contains("fallback", ignoreCase = true) })
        assertNotNull(manager.ttsAvailabilityNote.value)

        // Unavailable dynamic TTS must notify user explicitly when tapped from chat speaker
        val errorsUnavailable = mutableListOf<String>()
        val managerUnavailable = VoiceAssistantManager(
            context = context,
            onRecognizedText = {},
            onVoiceError = { errorsUnavailable.add(it) },
            dynamicTtsProvider = null,
            isDynamicTtsAvailable = { false }
        )
        managerUnavailable.setDynamicUnavailableReasonProvider { "Live Worker lacks /tts — Android TTS fallback active." }
        managerUnavailable.configureVoice(VoiceLanguage.EN_US, 1.0f, 1.0f, useCustomVoice = true)
        managerUnavailable.speak("Normal AI reply", VoiceLanguage.EN_US, messageId = "m2", clipKey = null, notifyFallback = true)
        shadowOf(Looper.getMainLooper()).idle()

        assertTrue(errorsUnavailable.any { it.contains("lacks /tts", ignoreCase = true) })
        manager.destroy()
        managerUnavailable.destroy()
    }

    // 11. Selected voice persistence & routing
    @Test
    fun `11 voice selection persists and controls playback source`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = JarvisRepository(context)
        repo.saveSettings(AppSettings(customVoiceEnabled = false, voiceLanguage = VoiceLanguage.HI_IN))
        val loadedOff = repo.loadSettings()
        assertFalse(loadedOff.customVoiceEnabled)
        assertEquals(VoiceLanguage.HI_IN, loadedOff.voiceLanguage)
        assertEquals(
            VoiceSourcePlan.SYSTEM_TTS,
            VoiceSourceSelector.select(customVoiceEnabled = false, hasMatchingLocalClip = false, canAttemptDynamicTts = true)
        )

        repo.saveSettings(AppSettings(customVoiceEnabled = true))
        assertTrue(repo.loadSettings().customVoiceEnabled)
        assertEquals(
            VoiceSourcePlan.DYNAMIC_ELEVENLABS,
            VoiceSourceSelector.select(customVoiceEnabled = true, hasMatchingLocalClip = false, canAttemptDynamicTts = true)
        )
    }

    // 13. Roman Urdu, Hindi, and English command parsing matrix
    @Test
    fun `13 parses all prompt examples across Roman Urdu Hindi Urdu and English`() {
        // YouTube
        assertTrue(NaturalCommandParser.parse("JARVIS YouTube kholo.") is ParsedCommand.OpenApp)
        val atif = NaturalCommandParser.parse("YouTube par Atif Aslam ka gaana chalao.")
        assertTrue(atif is ParsedCommand.PlayOnYouTube && (atif as ParsedCommand.PlayOnYouTube).mode == YouTubeActionMode.PLAY_VIDEO)
        val cricket = NaturalCommandParser.parse("Play a cricket highlights video.")
        assertTrue(cricket is ParsedCommand.PlayOnYouTube && (cricket as ParsedCommand.PlayOnYouTube).query == "cricket highlights video")
        val aiSearch = NaturalCommandParser.parse("YouTube par AI technology ki video search karo.")
        assertTrue(aiSearch is ParsedCommand.PlayOnYouTube && (aiSearch as ParsedCommand.PlayOnYouTube).mode == YouTubeActionMode.SEARCH)
        val hiSearch = NaturalCommandParser.parse("यूट्यूब पर क्रिकेट हाइलाइट्स खोजो")
        assertTrue(hiSearch is ParsedCommand.PlayOnYouTube && (hiSearch as ParsedCommand.PlayOnYouTube).mode == YouTubeActionMode.SEARCH)

        // WhatsApp
        val s1 = NaturalCommandParser.parse("Sajjad ko WhatsApp message bhejo.")
        assertTrue(s1 is ParsedCommand.SendWhatsApp && (s1 as ParsedCommand.SendWhatsApp).recipient == "Sajjad")
        val s2 = NaturalCommandParser.parse("Sajjad ko bolo main ghar aa raha hoon.")
        assertTrue(s2 is ParsedCommand.SendWhatsApp && (s2 as ParsedCommand.SendWhatsApp).recipient == "Sajjad" && s2.message == "main ghar aa raha hoon")
        val s3 = NaturalCommandParser.parse("Send a WhatsApp message to Sajjad saying I am coming.")
        assertTrue(s3 is ParsedCommand.SendWhatsApp && (s3 as ParsedCommand.SendWhatsApp).recipient == "Sajjad" && s3.message == "I am coming")
        val s4 = NaturalCommandParser.parse("WhatsApp par message karo: Main baad mein call karunga.")
        assertTrue(s4 is ParsedCommand.SendWhatsApp && (s4 as ParsedCommand.SendWhatsApp).recipient.isEmpty() && s4.message == "Main baad mein call karunga")
    }

    @Test
    fun `14 regression tests for exact user WhatsApp colon and YouTube A B C D commands`() {
        // Priority 1: WhatsApp command with colon directly after "karo:" and "?" inside dictated text
        val waExact = NaturalCommandParser.parse("JARVIS, WhatsApp par Hussain ko message karo: Assalamualaikum, kaise ho?")
        assertTrue("Expected SendWhatsApp but got $waExact", waExact is ParsedCommand.SendWhatsApp)
        assertEquals("Hussain", (waExact as ParsedCommand.SendWhatsApp).recipient)
        assertEquals("Assalamualaikum, kaise ho?", waExact.message)

        val waOpenAndMsg = NaturalCommandParser.parse("JARVIS, WhatsApp kholo aur Hussain ko message karo: Salam!")
        assertTrue("Expected SendWhatsApp but got $waOpenAndMsg", waOpenAndMsg is ParsedCommand.SendWhatsApp)
        assertEquals("Hussain", (waOpenAndMsg as ParsedCommand.SendWhatsApp).recipient)
        assertEquals("Salam!", waOpenAndMsg.message)

        val waEnColon = NaturalCommandParser.parse("Send WhatsApp message to Hussain: Are you free?")
        assertTrue("Expected SendWhatsApp but got $waEnColon", waEnColon is ParsedCommand.SendWhatsApp)
        assertEquals("Hussain", (waEnColon as ParsedCommand.SendWhatsApp).recipient)
        assertEquals("Are you free?", waEnColon.message)

        // YouTube Command A: "kholo aur search karo <query>" must be SEARCH without "search karo" in query
        val ytA = NaturalCommandParser.parse("JARVIS, YouTube kholo aur search karo Iron Man trailer.")
        assertTrue("Expected PlayOnYouTube but got $ytA", ytA is ParsedCommand.PlayOnYouTube)
        assertEquals(YouTubeActionMode.SEARCH, (ytA as ParsedCommand.PlayOnYouTube).mode)
        assertEquals("Iron Man trailer", ytA.query)

        // YouTube Command B: "par Iron Man trailer chalao"
        val ytB = NaturalCommandParser.parse("JARVIS, YouTube par Iron Man trailer chalao.")
        assertTrue("Expected PlayOnYouTube but got $ytB", ytB is ParsedCommand.PlayOnYouTube)
        assertEquals(YouTubeActionMode.PLAY_VIDEO, (ytB as ParsedCommand.PlayOnYouTube).mode)
        assertEquals("Iron Man trailer", ytB.query)

        // YouTube Command C: verb-first and verb-last search
        val ytC1 = NaturalCommandParser.parse("JARVIS, YouTube par search karo Iron Man trailer.")
        assertTrue("Expected PlayOnYouTube but got $ytC1", ytC1 is ParsedCommand.PlayOnYouTube)
        assertEquals(YouTubeActionMode.SEARCH, (ytC1 as ParsedCommand.PlayOnYouTube).mode)
        assertEquals("Iron Man trailer", ytC1.query)

        val ytC2 = NaturalCommandParser.parse("JARVIS, YouTube par Kotlin tutorials search karo.")
        assertTrue("Expected PlayOnYouTube but got $ytC2", ytC2 is ParsedCommand.PlayOnYouTube)
        assertEquals(YouTubeActionMode.SEARCH, (ytC2 as ParsedCommand.PlayOnYouTube).mode)
        assertEquals("Kotlin tutorials", ytC2.query)

        // YouTube Command D: deictic "ye video play karo" without known videoId must NOT search for "ye video"
        val ytD = NaturalCommandParser.parse("JARVIS, YouTube par ye video play karo.")
        assertTrue("Expected PlayOnYouTube but got $ytD", ytD is ParsedCommand.PlayOnYouTube)
        assertEquals(YouTubeActionMode.PLAY_VIDEO, (ytD as ParsedCommand.PlayOnYouTube).mode)
        assertEquals("", ytD.query)
        assertEquals(null, ytD.videoId)

        val context = ApplicationProvider.getApplicationContext<Context>()
        val emptyPlayResult = PhoneControlEngine(context).openYouTube("", YouTubeActionMode.PLAY_VIDEO, null)
        assertTrue("Expected Failed clarifying which video to play, got $emptyPlayResult", emptyPlayResult is PhoneActionResult.Failed)
    }

    private fun registerInstalledApp(context: Context, pkg: String, activityClass: String) {
        val shadowPm = shadowOf(context.packageManager)
        val component = ComponentName(pkg, activityClass)
        shadowPm.installPackage(PackageInfo().apply { packageName = pkg })
        shadowPm.addActivityIfNotPresent(component)
        shadowPm.addIntentFilterForActivity(
            component,
            IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) }
        )
    }

    private fun resolveInfoFor(component: ComponentName): ResolveInfo = ResolveInfo().apply {
        activityInfo = ActivityInfo().apply {
            packageName = component.packageName
            name = component.className
        }
    }

    private fun registerFakeContactsProvider(entries: List<Pair<String, String>>) {
        FakeContactsProvider.rows = entries
        Robolectric.buildContentProvider(FakeContactsProvider::class.java)
            .create(ContactsContract.AUTHORITY)
    }

    class FakeContactsProvider : ContentProvider() {
        override fun onCreate(): Boolean = true
        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?
        ): Cursor {
            val cols = arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            )
            val cursor = MatrixCursor(cols)
            val q = selectionArgs?.firstOrNull()?.replace("%", "")?.lowercase().orEmpty()
            rows.filter { it.first.lowercase().contains(q) }.forEach { (name, num) ->
                cursor.addRow(arrayOf(name, num))
            }
            return cursor
        }
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

        companion object {
            var rows: List<Pair<String, String>> = emptyList()
        }
    }
}
