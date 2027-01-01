package com.jarvis.assistant

import android.Manifest
import android.app.Application
import android.app.SearchManager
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
import android.provider.ContactsContract
import android.provider.MediaStore
import androidx.test.core.app.ApplicationProvider
import com.jarvis.assistant.config.JarvisConfig
import com.jarvis.assistant.control.PhoneControlEngine
import com.jarvis.assistant.data.model.PendingConfirmation
import com.jarvis.assistant.data.model.PhoneActionResult
import com.jarvis.assistant.domain.NaturalCommandParser
import com.jarvis.assistant.domain.ParsedCommand
import com.jarvis.assistant.domain.SystemSettingType
import com.jarvis.assistant.domain.YouTubeActionMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RestoreAuditVerificationTest {

    @Test
    fun `parses exact user WhatsApp and YouTube examples plus new phrasing variants`() {
        val waExact = NaturalCommandParser.parse("Jarvis, Hussain ko WhatsApp message bhejo.")
        assertTrue("Expected SendWhatsApp but got $waExact", waExact is ParsedCommand.SendWhatsApp)
        assertEquals("Hussain", (waExact as ParsedCommand.SendWhatsApp).recipient)
        assertEquals("", waExact.message)

        val waMsgBeforeVerb = NaturalCommandParser.parse("Hussain ko WhatsApp par Assalamualaikum bhejo")
        assertTrue("Expected SendWhatsApp but got $waMsgBeforeVerb", waMsgBeforeVerb is ParsedCommand.SendWhatsApp)
        assertEquals("Hussain", (waMsgBeforeVerb as ParsedCommand.SendWhatsApp).recipient)
        assertEquals("Assalamualaikum", waMsgBeforeVerb.message)

        val waKholKe = NaturalCommandParser.parse("WhatsApp khol ke Hussain ko message bhejo")
        assertTrue("Expected SendWhatsApp but got $waKholKe", waKholKe is ParsedCommand.SendWhatsApp)
        assertEquals("Hussain", (waKholKe as ParsedCommand.SendWhatsApp).recipient)

        val ytExact = NaturalCommandParser.parse("Jarvis, YouTube par Atif Aslam ka song play karo.")
        assertTrue("Expected PlayOnYouTube but got $ytExact", ytExact is ParsedCommand.PlayOnYouTube)
        assertEquals(YouTubeActionMode.PLAY_VIDEO, (ytExact as ParsedCommand.PlayOnYouTube).mode)
        assertEquals("Atif Aslam ka song", ytExact.query)

        val ytKholKe = NaturalCommandParser.parse("YouTube khol ke Atif Aslam ka song play karo")
        assertTrue("Expected PlayOnYouTube but got $ytKholKe", ytKholKe is ParsedCommand.PlayOnYouTube)
        assertEquals(YouTubeActionMode.PLAY_VIDEO, (ytKholKe as ParsedCommand.PlayOnYouTube).mode)
        assertEquals("Atif Aslam ka song", ytKholKe.query)
    }

    @Test
    fun `parses restored Termux-style phone utility commands locally`() {
        assertEquals(ParsedCommand.GetTimeAndDate, NaturalCommandParser.parse("Jarvis, time kya hua hai?"))
        assertEquals(ParsedCommand.VibratePhone, NaturalCommandParser.parse("phone vibrate karo"))
        assertEquals(ParsedCommand.SetRingerMode("silent"), NaturalCommandParser.parse("silent mode"))
        assertEquals(ParsedCommand.SetRingerMode("vibrate"), NaturalCommandParser.parse("vibrate mode"))
        assertEquals(ParsedCommand.SetRingerMode("normal"), NaturalCommandParser.parse("normal mode"))
        assertEquals(ParsedCommand.ReadClipboard, NaturalCommandParser.parse("what is in my clipboard"))
        assertEquals(ParsedCommand.CopyToClipboard("Hello world"), NaturalCommandParser.parse("copy Hello world"))
        assertEquals(ParsedCommand.OpenCalculator, NaturalCommandParser.parse("calculator kholo"))
        assertEquals(ParsedCommand.OpenSetting(SystemSettingType.HOTSPOT), NaturalCommandParser.parse("hotspot kholo"))
        assertEquals(ParsedCommand.OpenSetting(SystemSettingType.MOBILE_DATA), NaturalCommandParser.parse("mobile data settings"))
        assertEquals(ParsedCommand.OpenSetting(SystemSettingType.AIRPLANE), NaturalCommandParser.parse("airplane mode settings"))
        assertEquals(ParsedCommand.OpenSetting(SystemSettingType.APP_INFO), NaturalCommandParser.parse("jarvis permissions"))
        assertEquals(ParsedCommand.OpenMaps("Lahore Airport"), NaturalCommandParser.parse("navigate to Lahore Airport"))
        assertEquals(ParsedCommand.WebSearch("weather Karachi"), NaturalCommandParser.parse("google search weather Karachi"))
    }

    @Test
    fun `resolves contact after stripping spoken honorifics and requires confirmation`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(context).grantPermissions(Manifest.permission.READ_CONTACTS)
        registerInstalledApp(context, "com.whatsapp", "com.whatsapp.HomeActivity")
        HonorificContactsProvider.rows = listOf("Hussain" to "+92 300 4445556")
        Robolectric.buildContentProvider(HonorificContactsProvider::class.java)
            .create(ContactsContract.AUTHORITY)

        val res = PhoneControlEngine(context).prepareWhatsAppConfirmation("Hussain bhai", "Assalamualaikum")
        assertTrue("Expected RequiresConfirmation but got $res", res is PhoneActionResult.RequiresConfirmation)
        val conf = (res as PhoneActionResult.RequiresConfirmation).confirmation
        assertTrue("Expected SendWhatsApp confirmation but got $conf", conf is PendingConfirmation.SendWhatsApp)
        assertEquals("Hussain", (conf as PendingConfirmation.SendWhatsApp).recipientLabel)
        assertEquals("923004445556", conf.phoneNumber)
    }

    @Test
    fun `uses ACTION_SEND fallback honestly when WhatsApp deep link is blocked by OEM`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        registerInstalledApp(context, "com.whatsapp", "com.whatsapp.HomeActivity")
        val shadowPm = shadowOf(context.packageManager)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            setPackage("com.whatsapp")
        }
        @Suppress("DEPRECATION")
        shadowPm.addResolveInfoForIntent(
            sendIntent,
            resolveInfoFor(ComponentName("com.whatsapp", "com.whatsapp.ContactPicker"))
        )

        val res = PhoneControlEngine(context).executeOpenWhatsAppChat("Hussain", "+92 300 4445556", "Salam bhai")
        assertTrue("Expected Success via ACTION_SEND fallback, got $res", res is PhoneActionResult.Success)
        val msg = (res as PhoneActionResult.Success).message
        assertTrue(msg.contains("has not sent it automatically", ignoreCase = true))
        assertTrue(msg.contains("Select Hussain", ignoreCase = true))
        val launched = shadowOf(context).nextStartedActivity
        assertEquals(Intent.ACTION_SEND, launched?.action)
        assertEquals("Salam bhai", launched?.getStringExtra(Intent.EXTRA_TEXT))
    }

    @Test
    fun `uses MEDIA_PLAY_FROM_SEARCH for YouTube PLAY_VIDEO when YouTube app supports it`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        registerInstalledApp(context, "com.google.android.youtube", "com.google.android.youtube.HomeActivity")
        val shadowPm = shadowOf(context.packageManager)
        val playIntent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
            setPackage("com.google.android.youtube")
        }
        @Suppress("DEPRECATION")
        shadowPm.addResolveInfoForIntent(
            playIntent,
            resolveInfoFor(ComponentName("com.google.android.youtube", "com.google.android.youtube.ResultsActivity"))
        )

        val res = PhoneControlEngine(context).openYouTube(
            query = "Atif Aslam ka song",
            mode = YouTubeActionMode.PLAY_VIDEO
        )
        assertTrue("Expected Success, got $res", res is PhoneActionResult.Success)
        val launched = shadowOf(context).nextStartedActivity
        assertEquals(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH, launched?.action)
        assertEquals("Atif Aslam ka song", launched?.getStringExtra(SearchManager.QUERY))
    }

    @Test
    fun `clipboard copy read and worker url stay intact`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val engine = PhoneControlEngine(context)
        val copyRes = engine.copyToClipboard("JARVIS test note")
        assertTrue(copyRes is PhoneActionResult.Success)
        val readRes = engine.readClipboard()
        assertTrue(readRes is PhoneActionResult.Success)
        assertTrue((readRes as PhoneActionResult.Success).message.contains("JARVIS test note"))
        assertEquals("https://jarvis-ai-backend.jarvisbackend.workers.dev", JarvisConfig.DEFAULT_WORKER_URL)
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

    class HonorificContactsProvider : ContentProvider() {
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
