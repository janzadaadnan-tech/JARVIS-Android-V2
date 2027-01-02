package com.jarvis.assistant.domain

import com.jarvis.assistant.data.model.MemoryCategory
import com.jarvis.assistant.data.model.RepeatInterval
import java.util.Calendar

enum class SystemSettingType {
    WIFI, BLUETOOTH, SOUND, LOCATION, DISPLAY, HOTSPOT, MOBILE_DATA, AIRPLANE, DND,
    CAMERA, PRIVACY, BATTERY, STORAGE, NOTIFICATIONS, ACCESSIBILITY, DEVELOPER,
    APP_INFO, GENERAL
}

enum class MediaAction {
    PLAY_PAUSE, NEXT, PREVIOUS
}

enum class YouTubeActionMode {
    OPEN, SEARCH, PLAY_VIDEO
}

enum class NavigationAction { BACK, HOME, RECENTS, NOTIFICATIONS, SCROLL_DOWN, SCROLL_UP, SCROLL_DOWN_SMALL, SCROLL_UP_SMALL }

sealed class ParsedCommand {
    data class ReadNotifications(val app: String? = null) : ParsedCommand()
    data class ReplyToNotification(val text: String) : ParsedCommand()
    /** continuous = keep repeating small scroll steps until "stop" or a failure. */
    data class Navigate(val action: NavigationAction, val continuous: Boolean = false) : ParsedCommand()
    data object StartGestureMode : ParsedCommand()
    data class ToggleFlashlight(val enabled: Boolean, val brightnessPercent: Int? = null) : ParsedCommand()
    data class AdjustVolume(val delta: Int? = null, val absolutePercent: Int? = null, val mute: Boolean = false) : ParsedCommand()
    data class SetBrightness(val percent: Int) : ParsedCommand()
    data class OpenSetting(val type: SystemSettingType) : ParsedCommand()
    data class OpenApp(val appQuery: String) : ParsedCommand()
    data class OpenAndSearch(val appQuery: String, val query: String) : ParsedCommand()
    data class PlayOnYouTube(
        val query: String,
        val mode: YouTubeActionMode = YouTubeActionMode.PLAY_VIDEO,
        val videoId: String? = null
    ) : ParsedCommand()
    data object OpenCamera : ParsedCommand()
    data object OpenGallery : ParsedCommand()
    data class FindFile(val query: String) : ParsedCommand()
    data object OpenDialer : ParsedCommand()
    data object OpenContacts : ParsedCommand()
    data class CallContact(val target: String) : ParsedCommand()
    data class SendWhatsApp(val recipient: String, val message: String) : ParsedCommand()
    data class SendSms(val recipient: String, val message: String) : ParsedCommand()
    data class SetAlarm(val hour: Int, val minute: Int, val label: String) : ParsedCommand()
    data class CreateReminder(
        val title: String,
        val triggerAtMillis: Long,
        val repeatInterval: RepeatInterval,
        val isAlarm: Boolean
    ) : ParsedCommand()
    data class CreateCalendarEvent(val title: String, val startMillis: Long) : ParsedCommand()
    data object CheckBattery : ParsedCommand()
    data object ShowDeviceInfo : ParsedCommand()
    data class MediaControl(val action: MediaAction) : ParsedCommand()
    data class SeekMedia(val seconds: Int, val forward: Boolean) : ParsedCommand()
    data object ReplayMedia : ParsedCommand()
    data class ChromeSearch(val query: String) : ParsedCommand()
    data object RepeatLastSearch : ParsedCommand()
    data class TapOnScreen(val label: String) : ParsedCommand()
    data class LongPressOnScreen(val label: String) : ParsedCommand()
    data class DragOnScreen(val fromX: Int, val fromY: Int, val toX: Int, val toY: Int) : ParsedCommand()
    data class TypeOnScreen(val text: String) : ParsedCommand()
    data class PostComment(val text: String) : ParsedCommand()
    data object CapturePhoto : ParsedCommand()
    data class SearchInCurrentApp(val query: String) : ParsedCommand()
    data object ReadCurrentScreen : ParsedCommand()
    data class ShareText(val text: String) : ParsedCommand()
    data class SaveMemory(val content: String, val category: MemoryCategory) : ParsedCommand()
    data class RecallMemory(val query: String) : ParsedCommand()
    data object GetTimeAndDate : ParsedCommand()
    data object VibratePhone : ParsedCommand()
    data object ReadClipboard : ParsedCommand()
    data class CopyToClipboard(val text: String) : ParsedCommand()
    data class SetRingerMode(val mode: String) : ParsedCommand()
    data class OpenMaps(val query: String) : ParsedCommand()
    data class WebSearch(val query: String) : ParsedCommand()
    data object OpenCalculator : ParsedCommand()
    data object MorningBriefing : ParsedCommand()
    data class Calculate(val expression: String) : ParsedCommand()
    // V3 Universal Voice Command Engine intents
    data class TakeOverTask(val goal: String) : ParsedCommand()
    data class AnalyzeScreen(val question: String) : ParsedCommand()
    data class GenerateImage(val prompt: String) : ParsedCommand()
    data class PhotoTo3D(val prompt: String) : ParsedCommand()
    data class CreateWebsite(val prompt: String) : ParsedCommand()
    data class GenerateVideo(val prompt: String) : ParsedCommand()
    data class ResearchCouncil(val query: String) : ParsedCommand()
    data class WhatIfAnalysis(val scenario: String) : ParsedCommand()
    data class OpenV3Module(val moduleKey: String) : ParsedCommand()
    /** Iron Man Suite modules: RADAR, NAV, CCTV, AVATAR, CORE, GESTURE, AR_VISION, etc. */
    data class OpenIronManModule(val moduleKey: String) : ParsedCommand()
    // YouTube Creator Command Center & official vidIQ MCP intents
    data class CreatorAction(val actionKey: String, val query: String) : ParsedCommand()
    data object StopSpeaking : ParsedCommand()
    data object None : ParsedCommand()
}

/**
 * Deterministic multilingual command parser for English, Roman Urdu, Urdu script, and Hindi.
 * Returns ParsedCommand.None for general conversation so JARVIS forwards it to the Groq AI backend.
 */
object NaturalCommandParser {

    private val wakePrefixRegex = Regex(
        """^\s*(?:(?:hey|hi|ok|okay|hello|suno|yo|please|plz)\s+)*(?:jarvis|jarves|jarvish|جاروس|जार्विस)[\s,:!\-،।]*""",
        RegexOption.IGNORE_CASE
    )

    private val politePrefixRegex = Regex(
        """^\s*(?:please|plz|can\s+you|could\s+you|would\s+you|kindly|kya\s+(?:tum|aap)|zara|zarra|bhai|yaar|कृपया|क्या\s+(?:तुम|आप)|ذرا)\s+""",
        RegexOption.IGNORE_CASE
    )

    private val trailingPunctuationRegex = Regex("""[\s.?!,،।;:]+$""")

    // A spoken YouTube command often carries the NEXT steps in the same breath
    // ("... aur thoda scroll karo, latest video pe click karo, 10 second forward karo").
    // Those steps must never be typed into the YouTube search box as part of the query.
    private val youtubeBareChainCutRegex = Regex(
        """\s+(?:scroll|click|tap|forward|rewind|subscribe|skip)\b.*$""",
        RegexOption.IGNORE_CASE
    )
    private val youtubeConnectedChainCutRegex = Regex(
        """(?:[,;।]|\s+(?:aur|and|phir|fir|then|uske\s+baad|us\s+ke\s+baad))\s+(?:aage|peeche|like|comment|latest|pehli|first|open|play|scroll|click|tap|forward|rewind|subscribe|skip)\b.*$""",
        RegexOption.IGNORE_CASE
    )
    private val youtubeDanglingConnectorRegex = Regex(
        """(?:\s+(?:aur|and|phir|fir|then|thoda|thora|thodi|zara|sa|si|karo|kar|karein|bhi))+\s*$""",
        RegexOption.IGNORE_CASE
    )

    private val YOUTUBE_PLAY_VERB = Regex(
        """(?i)\b(?:play|chalao|chala\s+do|bajao|lagao|sunao)\b|چلاؤ|بجاؤ|چلائیں|चलाओ|बजाओ|प्ले|चला\s+दो"""
    )

    private val YOUTUBE_FILLER_WORDS = Regex(
        """(?i)\b(?:jarvis|youtube|you\s+tube|open|kholo|kholna|khol\s+de|khol\s+do|karke|khol\s+ke|kar\s+do|kar\s+de|karo|yaar|yar|please|ek|a|an|song|gana|gaana|play|chalao|chala\s+do|chala\s+de|bajao|lagao|sunao|kar|do|de|ka|ki|ko|par|pe|on|in|and|aur|hi|mujhe|se|wala|wali|app|کھولو|کھول|اوپن|खोलो|ओपन)\b"""
    )

    /** The sentence is dictating a message, whatever commands the message text mentions. */
    private val MESSAGE_INTENT = Regex(
        """(?i)\b(?:message|msg|sms)\b|میسج|پیغام|मैसेज|मेसेज|\bko\s+(?:bolo|bol\s*do|batao|bata\s*do|kaho|keh\s*do)\b|को\s+(?:बोलो|बताओ|कहो)|کو\s+(?:بولو|بتاؤ|کہو)"""
    )

    /** Spoken instructions that precede the real message: "message ye karna hai ke ...". */
    private val DICTATION_PREFIX = Regex(
        """(?i)^(?:(?:ke|keh|ki|that|कि|के|کہ)\s+|(?:(?:ye|yeh|ये|यह|یہ)\s+)?(?:message|msg|मैसेज|मेसेज|میسج)\s+(?:(?:ye|yeh|ये|यह|یہ)\s+)?(?:(?:karna|karni|likhna|bhejna|करना|लिखना|भेजना|کرنا|لکھنا|بھیجنا)\s+)?(?:hai|h|है|ہے)(?:\s+(?:ke|ki|keh|कि|के|کہ))?[\s,:\-]+|(?:ye|yeh|ये|यह|یہ)\s+(?:likho|likh\s+do|bhejo|bhej\s+do|लिखो|भेजो|لکھو|بھیجو)\s+(?:ke|ki|कि|के|کہ)\s+)"""
    )

    private fun cleanDictation(message: String): String {
        var result = message.trim()
        repeat(3) {
            val next = result.replace(DICTATION_PREFIX, "").trim()
            if (next.isNotEmpty()) result = next
        }
        return result
    }

    private val readNotificationsRegex = Regex(
        """(?:(?:read|check|show)\s+(?:out\s+)?(?:my\s+|the\s+)?(?:new\s+)?(?:notifications?|messages))|""" +
            """(?:(?:meri\s+|mere\s+)?(?:notifications?|messages?)\s+(?:parho|parhein|padho|padhao|sunao|sunaein|batao|check\s+karo|parh\s+kar\s+sunao))|""" +
            """(?:(?:मेरी\s+|मेरे\s+)?(?:नोटिफिकेशन|नोटिफ़िकेशन|मैसेज)\s*(?:पढ़ो|पढ़ो|सुनाओ|बताओ|चेक करो))|""" +
            """(?:(?:میری\s+|میرے\s+)?(?:نوٹیفکیشن|نوٹیفیکیشن|میسج)\s*(?:پڑھو|سناؤ|بتاؤ))"""
    )
    private val gestureModeRegex = Regex(
        """(?:(?:start|open|turn\s+on|enable)\s+)?(?:hand\s+)?gestures?\s+(?:mode|control)(?:\s+(?:on|chalu\s+karo|on\s+karo|kholo))?|""" +
            """(?:ishar[ae]y?\s+(?:mode\s+)?(?:on\s+karo|chalu\s+karo|kholo))|(?:जेस्चर\s+मोड.*)|(?:इशारे\s+चालू\s+करो)"""
    )

    private val checkApps = listOf(
        "WhatsApp" to """whats\s*app|واٹس\s*ایپ|व्हाट्सएप|व्हाट्सऐप|वॉट्सऐप""",
        "Gmail" to """g\s*mail|e-?mails?|جی\s*میل|ای\s*میل|जीमेल|ईमेल""",
        "YouTube" to """you\s*tube|یو\s*ٹیوب|یوٹیوب|यूट्यूब""",
        "Instagram" to """instagram|insta|انسٹاگرام|इंस्टाग्राम""",
        "Facebook" to """facebook|messenger|فیس\s*بک|फेसबुक"""
    )
    private val mentionsMessages = Regex(
        """\b(?:messages?|msg|mail|email|comments?|notifications?)\b|مسیج|میسج|پیغام|میل|मैसेज|मेसेज|संदेश|मेल"""
    )
    private val asksToCheck = Regex(
        """\b(?:check|read|aaya|aya|aye|aaye|aayi|ayi|parho|padho|sunao|batao|dekho)\b|""" +
            """آیا|آئے|آئی|پڑھو|سناؤ|بتاؤ|چیک|आया|आए|आई|पढ़ो|सुनाओ|बताओ|चेक"""
    )
    /** Words left in "Gmail check karo" once the app name is removed. */
    private val bareCheckWords = Regex("""(?:\s|check|read|my|karo|kar|do|ko\s*i|please|چیک|کرو|चेक|करो)*""")
    private val sendingRegex = Regex("""\b(?:send|bhejo|bhej|likho|reply|write)\b|بھیجو|لکھو|भेजो|लिखो""")

    /** "Ali ko message karo ke ..." is dictation, never a request to read. */
    private val addressedToSomeone = Regex("""\bko\b|\sto\s|\sکو\s|\sको\s""")

    /** "WhatsApp pe kis ka message aaya", "Gmail check karo": read that app's notifications. */
    private fun parseAppMessageCheck(text: String): ParsedCommand? {
        if (sendingRegex.containsMatchIn(text) || addressedToSomeone.containsMatchIn(text)) return null
        if (!asksToCheck.containsMatchIn(text)) return null
        val app = checkApps.firstOrNull { Regex(it.second).containsMatchIn(text) } ?: return null
        val aboutMessages = mentionsMessages.containsMatchIn(text) ||
            bareCheckWords.matches(text.replace(Regex(app.second), " "))
        return if (aboutMessages) ParsedCommand.ReadNotifications(app.first) else null
    }

    private val navigationPhrases = mapOf(
        NavigationAction.BACK to """(?:go\s+)?back(?:\s+(?:karo|kar\s+do|jao|chalo|aao|ao|aa\s+jao))?|(?:isko|is\s+ko)\s+(?:back|band)\s+(?:karo|kar\s+do)|p(?:ee|i)chh?[ey]\s+(?:jao|karo|chalo|hato)|wapas\s+(?:jao|chalo|aao|ao)|بیک(?:\s+کرو)?|پیچھے\s+(?:جاؤ|کرو|چلو)|واپس\s+(?:جاؤ|چلو)|बैक(?:\s+करो)?|पीछे\s+(?:जाओ|करो|चलो)|वापस\s+(?:जाओ|चलो)""",
        NavigationAction.HOME to """(?:go\s+(?:to\s+)?)?home(?:\s+screen)?(?:\s+(?:par|pe|per))?(?:\s+(?:jao|karo|chalo))?|ہوم(?:\s+(?:پر|سکرین))?(?:\s+(?:جاؤ|کرو))?|होम(?:\s+(?:पर|स्क्रीन))?(?:\s+(?:जाओ|करो))?""",
        NavigationAction.RECENTS to """(?:show\s+|open\s+)?recent\s+apps?(?:\s+(?:dikhao|kholo))?|ریسنٹ\s+ایپس(?:\s+دکھاؤ)?|रीसेंट\s+ऐप्स?(?:\s+दिखाओ)?""",
        NavigationAction.NOTIFICATIONS to """(?:(?:open|show|khol(?:o|do)|dikhao)\s+)?(?:notification|notifications)\s+(?:panel|shade|tray|bar)(?:\s+(?:kholo|khol\s+do|dikhao|open\s+karo|show\s+karo))?|status\s+bar\s+(?:kholo|khol\s+do|open\s+karo)|نوٹیفکیشن\s+(?:پینل\s+)?(?:کھولو|دکھاؤ)|नोटिफिकेशन\s+(?:पैनल\s+)?(?:खोलो|दिखाओ)""",
        NavigationAction.SCROLL_DOWN to """(?:scroll|skroll|skrol)(?:\s+(?:down|neeche))?(?:\s+(?:karo|kar\s+do|karein))?|go\s+down|move\s+down|niche\s+(?:jao|karo)|neeche\s+(?:aao|jao|karo)|(?:n(?:ee|i|e)ch(?:e|ay|ey|y))\s+(?:scroll\s+)?(?:karo|jao)|نیچے\s+(?:کرو|جاؤ|سکرول\s+کرو)|नीचे\s+(?:करो|जाओ|स्क्रॉल\s+करो)""",
        NavigationAction.SCROLL_UP to """(?:up|upar|oopar)\s+(?:scroll|skroll|skrol)(?:\s+karo)?|(?:scroll|skroll|skrol)\s+(?:up|upar|oopar)(?:\s+(?:karo|kar\s+do|karein))?|go\s+up|move\s+up|upar\s+(?:jao|karo|aao)|oopar\s+(?:jao|karo)|(?:oo?pa?r)\s+(?:scroll\s+)?(?:karo|jao)|اوپر\s+(?:کرو|جاؤ|سکرول\s+کرو)|ऊपर\s+(?:करो|जाओ|स्क्रॉल\s+करो)"""
    )

    /** "thora scroll karo", "chhota neeche", "thoda upar karo": a partial scroll, not a full page. */
    private val smallScrollPhrase = Regex(
        """(?:(?:thora|thoda|thodi|thori|chhota|chhoti|chota|chotta)\s+(?:scroll|skroll|skrol|neeche|niche|upar|oopar)(?:\s+(?:karo|kar\s+do|karein|jao))?|(?:scroll|skroll|skrol|neeche|niche|upar|oopar)\s+(?:thora|thoda|thodi|chhota|chhoti|chota)(?:\s+(?:karo|kar\s+do|karein))?)""",
        RegexOption.IGNORE_CASE
    )
    private val upWord = Regex("""\b(?:upar|oopar|up)\b|اوپر|ऊपर""", RegexOption.IGNORE_CASE)
    /** "poora scroll" means the full-page scroll, which the normal phrases already match. */
    private val fullScrollPrefix = Regex(
        """^(?:poora|pura|poori|puri)\s+(?=scroll|skroll|skrol|neeche|niche|upar|oopar)""",
        RegexOption.IGNORE_CASE
    )

    /** Whole-sentence matches only, so "back camera kholo" or "home work" are left alone. */
    private fun parseNavigation(text: String): ParsedCommand? {
        // "ye youtube ko back karo" means press Back, not search YouTube for "back".
        val trimmed = text.trim()
        if (smallScrollPhrase.matches(trimmed)) {
            return ParsedCommand.Navigate(
                if (upWord.containsMatchIn(trimmed)) NavigationAction.SCROLL_UP_SMALL else NavigationAction.SCROLL_DOWN_SMALL
            )
        }
        val bare = trimmed.replaceFirst(fullScrollPrefix, "").replace(navigationTarget, "")
        val match = navigationPhrases.entries.firstOrNull { Regex(it.value).matches(bare) } ?: return null
        val isScroll = match.key == NavigationAction.SCROLL_DOWN || match.key == NavigationAction.SCROLL_UP
        val singlePage = fullScrollPrefix.containsMatchIn(trimmed)
        return ParsedCommand.Navigate(match.key, continuous = isScroll && !singlePage)
    }

    /** "stop", "ruk jao", "band karo", "bas karo", "ruko na": always interrupts, in English, Urdu or Roman Urdu. */
    private val stopCommandRegex = Regex(
        """^(?:jarvis\s+)?(?:stop|ruk(?:o|\s+jao|\s+ja|\s+jaao)|bas|band\s+(?:karo|kar\s+do|kr\s+do)|chup(?:\s+ho\s+jao)?|quiet|silence)(?:\s+(?:karo|kar\s+do|kr\s+do|ho\s+jao|please|it|na|now|abhi))*$|^(?:رک\s*جاؤ|رک\s*جاو|رکو|روکو|بس|بس\s*کرو|بند\s*کرو|بند\s*کر\s*دو|چپ)(?:\s+(?:کرو|کر\s*دو))*$|^(?:रुको|रुक\s+जाओ|बस|बंद\s+करो|चुप)(?:\s+(?:करो|कर\s+दो))*$""",
        RegexOption.IGNORE_CASE
    )

    /** Like, follow, subscribe, share, save: a tap on the matching on-screen button. */
    private val socialTapPhrases: List<Pair<Regex, String>> = listOf(
        Regex("""^(?:unlike|unlike\s+karo|dislike|dislike\s+karo)$""", RegexOption.IGNORE_CASE) to "Unlike",
        Regex("""^(?:like|like\s+karo|like\s+kar\s+do|pasand\s+karo|pasand\s+kar\s+do|لائک(?:\s+کرو)?|پسند\s+کرو|लाइक(?:\s+करो)?)$""", RegexOption.IGNORE_CASE) to "Like",
        Regex("""^(?:unfollow|unfollow\s+karo|ان\s*فالو(?:\s+کرو)?|अनफॉलो(?:\s+करो)?)$""", RegexOption.IGNORE_CASE) to "Unfollow",
        Regex("""^(?:follow|follow\s+karo|follow\s+kar\s+do|فالو(?:\s+کرو)?|फॉलो(?:\s+करो)?)$""", RegexOption.IGNORE_CASE) to "Follow",
        Regex("""^(?:subscribe|subscribe\s+karo|subscribe\s+kar\s+do|سبسکرائب(?:\s+کرو)?|सब्सक्राइब(?:\s+करो)?)$""", RegexOption.IGNORE_CASE) to "Subscribe",
        Regex("""^(?:share|share\s+karo|share\s+kar\s+do|شیئر(?:\s+کرو)?|शेयर(?:\s+करो)?)$""", RegexOption.IGNORE_CASE) to "Share",
        Regex("""^(?:save|save\s+karo|save\s+kar\s+do|bookmark|bookmark\s+karo|سیو(?:\s+کرو)?|सेव(?:\s+करो)?)$""", RegexOption.IGNORE_CASE) to "Save"
    )

    /** "comment karo nice video", "comment likho <text>". */
    private val commentPhrase = Regex(
        """^(?:comment|comments|کمنٹ|कमेंट)\s+(?:karo|kar\s+do|kro|likho|likh\s+do|karein|کرو|کر\s*دو|لکھو|करो|लिखो)\s*[:\-]?\s*(.+)$""",
        RegexOption.IGNORE_CASE
    )

    /** "CarryMinati ki first video open karo", "<any person> ki latest video youtube pe chalao". */
    private val firstVideoPhrase = Regex(
        """^(.+?)\s+(?:ki|ke|k|کی|کے|की|के)\s+(?:first|pehli|pehla|latest|recent|nayi|nai|naya|new|top|پہلی|نئی|पहली|नई)\s+(?:video|videos|clip|reel|gaana|song|ویڈیو|वीडियो)\s+(?:(youtube|you\s*tube|yt|tiktok|tik\s*tok|instagram|insta|spotify)\s+(?:pe|par|per|pr|mein|me|on)\s+)?(?:kholo|khol\s+do|kholdo|open\s+karo|open\s+kar\s+do|chalao|chala\s+do|play\s+karo|play\s+kar\s+do|dikhao|open|play)$""",
        RegexOption.IGNORE_CASE
    )

    /** "photo khincho", "camera kholo aur photo click karo". */
    private val capturePhotoPhrase = Regex(
        """^(?:camera\s+kholo\s+aur\s+)?(?:photo|pic|selfie|फोटो|तस्वीर|تصویر)\s+(?:khincho|khinch\s+do|khich\s+do|khinch\s+lo|click\s+karo|click\s+kar\s+do|capture\s+karo|le\s+lo)$""",
        RegexOption.IGNORE_CASE
    )

    /** "profile kholo", "meri profile dikhao", "open my profile". */
    private val profilePhrase = Regex(
        """^(?:meri\s+|apni\s+|my\s+)?profile\s+(?:kholo|khol\s+do|dikhao|open\s+karo|open)$|^(?:open|show)\s+(?:my\s+|meri\s+)?profile$""",
        RegexOption.IGNORE_CASE
    )

    /** "photo dikhao", "last photo dikhao": shows the latest picture in the gallery. */
    private val photoPreviewPhrase = Regex(
        """^(?:last\s+|latest\s+|pichli\s+|aakhri\s+)?photo\s+(?:dikhao|dikha\s+do|dekho|dikhaao|show\s+karo|preview\s+karo)$""",
        RegexOption.IGNORE_CASE
    )

    /** Commands that work on whatever app is in front: stop, social buttons, comments, first video. */
    private fun parseUniversalAction(text: String): ParsedCommand? {
        if (capturePhotoPhrase.matches(text)) return ParsedCommand.CapturePhoto
        if (profilePhrase.matches(text)) return ParsedCommand.TapOnScreen("Profile")
        if (photoPreviewPhrase.matches(text)) return ParsedCommand.OpenGallery
        socialTapPhrases.firstOrNull { it.first.matches(text) }?.let { return ParsedCommand.TapOnScreen(it.second) }
        commentPhrase.find(text)?.let { match ->
            val body = match.groupValues[1].trim()
            if (body.isNotBlank()) return ParsedCommand.PostComment(body)
        }
        firstVideoPhrase.find(text)?.let { match ->
            val leadingApp = Regex("""^(youtube|you\s*tube|yt|tiktok|tik\s*tok|instagram|insta|spotify)\s+(?:pe|par|per|pr|mein|me|on)\s+""", RegexOption.IGNORE_CASE)
                .find(match.groupValues[1].trim())
            val person = if (leadingApp != null) match.groupValues[1].trim().substring(leadingApp.value.length).trim()
            else match.groupValues[1].trim()
            if (person.isBlank()) return null
            val app = match.groupValues[2].ifBlank { leadingApp?.groupValues?.get(1).orEmpty() }.lowercase().replace(" ", "")
            return if (app.isEmpty() || app == "youtube" || app == "yt") {
                ParsedCommand.PlayOnYouTube(query = person, mode = YouTubeActionMode.PLAY_VIDEO)
            } else {
                ParsedCommand.OpenAndSearch(appQuery = app, query = person)
            }
        }
        return null
    }

    private val navigationTarget = Regex(
        """^(?:(?:ye|yeh|is|یہ|ये|यह)\s+)?(?:you\s*tube|یو\s*ٹیوب|یوٹیوب|यूट्यूब)\s+(?:(?:ko|se|کو|سے|को|से)\s+)?(?:(?:ye|yeh|یہ|ये|यह)\s+)?"""
    )

    private val backThenRegex = Regex(
        """^(?:(?:isko|is\s+ko|ise|اس\s+کو|इसको)\s+)?(?:back|band|بیک|بند|बैक|बंद)\s*(?:kar\s*ke|kr\s*ke|karke|کر\s*کے|कर\s*के)\s+""",
        RegexOption.IGNORE_CASE
    )

    private val whatsAppPerRegex = Regex("""(whats\s*app|واٹس\s*ایپ|व्हाट्सएप)\s+(?:per|pr)(?=\s)""", RegexOption.IGNORE_CASE)

    private val musicPlayRegex = Regex(
        """^(?:(?:mujhe|mere\s+liye|ek|koi|ye|yeh|wo|woh)\s+)*(?:gaana|gana|song|music|गाना|गाने|گانا|میوزک)\s*(.*?)\s*(?:lagao|laga\s+do|chalao|chala\s+do|bajao|baja\s+do|play\s+karo|play|lagaw|लगाओ|चलाओ|बजाओ|प्ले\s+करो|لگاؤ|چلاؤ|بجاؤ)\s*$""",
        RegexOption.IGNORE_CASE
    )
    private val deicticYouTubePlayRegex = Regex(
        """^(?:is|ye|yeh|ise|iss|wo|woh)\s+(?:song|gaana|gana|gaane|video|music)\s*(?:ko\s+)?(?:play|chalao|chala\s+do|lagao|laga\s+do|bajao|baja\s+do)(?:\s+(?:karo|kar\s*do))?$""",
        RegexOption.IGNORE_CASE
    )
    private val replayRegex = Regex(
        """^(?:(?:song|music|gaana|gana)\s+)?(?:dobara|dobaara|phir\s+se|replay|repeat|shuru\s+se|start\s+over)(?:\s+(?:song|music|gaana|gana))?(?:\s+(?:play|chalao|lagao|laga\s+do|bajao|baja\s+do))?(?:\s*(?:karo|kar\s*do))?$""",
        RegexOption.IGNORE_CASE
    )
    private val repeatSearchRegex = Regex(
        """^(?:wahi|same|phir\s+se|dobara|dobaara)\s+(?:search|dhoondo|dhundo)(?:\s*(?:karo|kar\s*do))?$""",
        RegexOption.IGNORE_CASE
    )
    private val chromeSearchRegexes = listOf(
        Regex("""^(?:chrome|crome)\s+(?:kholo|khol\s+do|open\s+karo|open)\s+(?:aur|and)\s+(?:google\s+)?search\s+karo\s+(.+)$""", RegexOption.IGNORE_CASE),
        Regex("""^(?:chrome|crome)\s+(?:par|pe|mein|me|pr)\s+(.+?)\s+(?:search|dhoondo|dhundo)(?:\s*(?:karo|kar\s*do))?$""", RegexOption.IGNORE_CASE)
    )
    private val musicPauseRegex = Regex(
        """(?:gaana|gana|song|music|गाना|گانا)\s*(?:band|roko|rok\s+do|pause|बंद|روکو|بند)(?:\s+karo|\s+kar\s+do)?""",
        RegexOption.IGNORE_CASE
    )

    fun parse(rawInput: String, nowMillis: Long = System.currentTimeMillis()): ParsedCommand =
        when (val command = parseCommand(rawInput, nowMillis)) {
            is ParsedCommand.SendWhatsApp -> command.copy(message = cleanDictation(command.message))
            is ParsedCommand.SendSms -> command.copy(message = cleanDictation(command.message))
            else -> command
        }

    private fun parseCommand(rawInput: String, nowMillis: Long): ParsedCommand {
        // Speech typing often writes "par" as "per", which was then taken as the contact's name.
        val original = rawInput.trim().replaceFirst(whatsAppPerRegex, "$1 par")
        if (original.isEmpty()) return ParsedCommand.None

        var cleaned = original
            .replace(wakePrefixRegex, "")
            .replace(trailingPunctuationRegex, "")
            .trim()

        // Strip up to two leading polite phrases ("please can you open WhatsApp?")
        repeat(2) {
            val next = cleaned.replace(politePrefixRegex, "").trim()
            if (next != cleaned) cleaned = next
        }
        if (stopCommandRegex.matches(cleaned)) return ParsedCommand.StopSpeaking
        parseUniversalAction(cleaned)?.let { return it }
        cleaned = cleaned
            .replace(Regex("""\s+(?:please|plz|for\s+me|now|kar\s+sakte\s+ho|sakte\s+ho|सकते\s+हो)\s*$""", RegexOption.IGNORE_CASE), "")
            .replace(trailingPunctuationRegex, "")
            .trim()

        val text = cleaned.lowercase()
        if (text.isEmpty()) return ParsedCommand.None

        // Resolve repeat-search and YouTube-specific requests before the generic
        // "X search karo" rule can misroute them to the current app.
        if (repeatSearchRegex.matches(cleaned)) return ParsedCommand.RepeatLastSearch
        parseYouTubeAction(cleaned)?.let { return it }

        // Launch an app and search inside it as one ordered voice action.
        Regex("""^(?:open|launch|start)\s+(.+?)\s+(?:and|aur)\s+(?:search|find)\s+(?:for\s+)?(.+)$""", RegexOption.IGNORE_CASE)
            .find(cleaned)?.let { match ->
                val app = normalizeAppTarget(match.groupValues[1])
                val query = match.groupValues[2].trim()
                if (isLikelyAppQuery(app) && query.isNotBlank()) return ParsedCommand.OpenAndSearch(app, query)
            }
        Regex("""^(.+?)\s+(?:kholo|khol\s+do|open\s+karo)\s+(?:aur|and)\s+(.+?)\s+search\s+(?:karo|kar\s+do)$""", RegexOption.IGNORE_CASE)
            .find(cleaned)?.let { match ->
                val app = normalizeAppTarget(match.groupValues[1])
                val query = match.groupValues[2].trim()
                if (isLikelyAppQuery(app) && query.isNotBlank()) return ParsedCommand.OpenAndSearch(app, query)
            }
        Regex("""^(.+?)\s+(?:search|dhoondo|dhundo)\s+(?:karo|kar\s+do)$""", RegexOption.IGNORE_CASE)
            .find(cleaned)?.let { match ->
                val query = match.groupValues[1].trim()
                if (query.isNotBlank()) return ParsedCommand.SearchInCurrentApp(query)
            }
        Regex("""^(?:search|find|dhoondo|dhundo)\s+(?:for\s+)?(.+)$""", RegexOption.IGNORE_CASE)
            .find(cleaned)?.let { match ->
                val query = match.groupValues[1].trim()
                if (query.isNotBlank()) return ParsedCommand.SearchInCurrentApp(query)
            }
        // Stop speaking

        // Iron Man Suite / internal modules (voice must never claim these are missing)
        parseIronManSuiteIntent(text)?.let { return it }

        if (text in setOf("stop", "jarvis stop", "stop automation", "cancel mission", "stop speaking", "chup", "chup ho jao", "bas", "quiet", "silence", "ruko", "رک जाओ", "رک جاؤ", "रुको", "चुप")) {
            return ParsedCommand.StopSpeaking
        }

        // Project Ghost Operator: explicit seek and visible UI interaction commands.
        Regex("""^(?:(?:song|music|gaana|gana)\s*)?(?:move|go|seek|skip)?\s*(\d{1,2})\s*(?:seconds?|secs?)\s*(forward|ahead|aage|back|backward|peeche|peechay|آگے|پیچھے|आगे|पीछे)(?:\s*(?:karo|kar\s*do))?$""", RegexOption.IGNORE_CASE)
            .find(cleaned)?.let { match ->
                val direction = match.groupValues[2].lowercase()
                return ParsedCommand.SeekMedia(match.groupValues[1].toInt().coerceIn(1, 120), direction in setOf("forward", "ahead", "aage", "آگے", "आगे"))
            }
        // "is song ko play karo" right after a YouTube search: play the result of that search
        if (deicticYouTubePlayRegex.containsMatchIn(cleaned)) {
            return ParsedCommand.PlayOnYouTube(query = "", mode = YouTubeActionMode.PLAY_VIDEO)
        }
        // Replay from the start: "song dobara play karo", "replay", "shuru se chalao"
        if (replayRegex.containsMatchIn(cleaned)) return ParsedCommand.ReplayMedia
        // Repeat the last search: "wahi search karo", "phir se search karo"
        if (repeatSearchRegex.containsMatchIn(cleaned)) return ParsedCommand.RepeatLastSearch
        // Chrome with an explicit query: "Chrome kholo aur Google search karo X", "chrome par X search karo"
        chromeSearchRegexes.forEach { regex ->
            regex.find(cleaned)?.let { match ->
                val query = match.groupValues[1].trim().trimEnd('?', '.', '!')
                if (query.isNotEmpty()) return ParsedCommand.ChromeSearch(query)
            }
        }
        Regex("""^(?:reply\s+to\s+(?:the\s+)?(?:latest|last)\s+notification|notification\s+ka\s+reply|latest\s+notification\s+ko\s+reply)\s*[:,-]?\s*(.+)$""", RegexOption.IGNORE_CASE)
            .find(cleaned)?.let { return ParsedCommand.ReplyToNotification(it.groupValues[1].trim()) }
        Regex("""^(?:long\s*press|long\s*click|hold|press\s*and\s*hold)\s+(.+)$""", RegexOption.IGNORE_CASE)
            .find(cleaned)?.let { return ParsedCommand.LongPressOnScreen(it.groupValues[1].trim()) }
        Regex("""^drag\s+(?:from\s+)?(\d{1,3})\s*,\s*(\d{1,3})\s+(?:to|se)\s+(\d{1,3})\s*,\s*(\d{1,3})$""", RegexOption.IGNORE_CASE)
            .find(cleaned)?.let { m ->
                val points = (1..4).map { m.groupValues[it].toInt() }
                if (points.all { it in 0..100 }) return ParsedCommand.DragOnScreen(points[0], points[1], points[2], points[3])
            }
        // Play by title in the current app: "yeh jo cartoon hai Ambulance play karo", "cartoon play karo".
        // The title must not contain app, media or sentence words, so generic and compound commands are left alone.
        Regex("""^(?:yeh\s+|ye\s+)?(?:(?:jo|wo|woh|vo)\s+)?(?:.+?\s+(?:hai|hain)\s+)?(?![\s\S]*\b(?:youtube|yt|kholo|khol|open|aur|and|par|pe|on|song|gaana|gana|music|video|dobara|phir|replay|again|is|ye|yeh|wo|woh|vo|jo|ko|ki|ka|ke)\b)(.+?)\s+(?:play|chalao|bajao)(?:\s+(?:karo|kar\s+do|karein|kardo))?$""", RegexOption.IGNORE_CASE)
            .find(cleaned)?.let { m -> m.groupValues[1].trim().takeIf { it.isNotBlank() }?.let { return ParsedCommand.TapOnScreen(it) } }
        // Roman Urdu only: "play karo Ambulance", "chalao Ambulance", "bajao Ambulance".
        Regex("""^(?:play\s+karo|chalao|bajao)\s+(?:karo\s+|kar\s+do\s+)?(?![\s\S]*\b(?:youtube|yt|kholo|khol|open|aur|and|par|pe|on|song|gaana|gana|music|video|dobara|phir|replay|again|is|ye|yeh|wo|woh|vo|jo|ko|ki|ka|ke)\b)(.+)$""", RegexOption.IGNORE_CASE)
            .find(cleaned)?.let { m -> m.groupValues[1].trim().takeIf { it.isNotBlank() }?.let { return ParsedCommand.TapOnScreen(it) } }
        Regex("""^(?:tap|click|press|select)\s+(.+)$""", RegexOption.IGNORE_CASE)
            .find(cleaned)?.let { return ParsedCommand.TapOnScreen(it.groupValues[1].trim()) }
        Regex("""^(?:type|enter|likho|لکھو)\s+(.+)$""", RegexOption.IGNORE_CASE)
            .find(cleaned)?.let { return ParsedCommand.TypeOnScreen(it.groupValues[1].trim()) }
        Regex("""^(?:search in this app for|search this app for|is app mein search karo)\s+(.+)$""", RegexOption.IGNORE_CASE)
            .find(cleaned)?.let { return ParsedCommand.SearchInCurrentApp(it.groupValues[1].trim()) }
        if (text in setOf("read this screen", "read screen", "screen par kya hai", "yeh screen parho", "اسکرین پڑھو", "स्क्रीन पढ़ो")) {
            return ParsedCommand.ReadCurrentScreen
        }

        // Music words in Roman Urdu / Hindi / English: "gaana lagao", "song chalao X", "music bajao"
        musicPlayRegex.find(cleaned)?.let { match ->
            val title = match.groupValues[1].trim()
            if (title.isBlank() || isDeicticVideoReference(title)) {
                return ParsedCommand.MediaControl(MediaAction.PLAY_PAUSE)
            }
            return ParsedCommand.PlayOnYouTube(query = title, mode = YouTubeActionMode.PLAY_VIDEO)
        }
        if (musicPauseRegex.matches(text)) return ParsedCommand.MediaControl(MediaAction.PLAY_PAUSE)

        // Whole-sentence matches only, so ordinary messages that mention these words are not captured.
        if (readNotificationsRegex.matches(text)) return ParsedCommand.ReadNotifications()
        parseAppMessageCheck(text)?.let { return it }
        parseNavigation(text)?.let { return it }
        // "isko back karke ... play karo": drop the lead-in and understand the rest.
        backThenRegex.find(cleaned)?.let { match ->
            val rest = parseCommand(cleaned.substring(match.range.last + 1), nowMillis)
            if (rest is ParsedCommand.PlayOnYouTube || rest is ParsedCommand.OpenApp) return rest
        }
        if (gestureModeRegex.matches(text)) return ParsedCommand.StartGestureMode

        // Memory save (requires confirmation in UI)
        parseSaveMemory(cleaned, text)?.let { return it }

        // Memory recall
        if (matchesAny(text, listOf("what do you remember", "recall memory", "show memories", "mera note", "meri yaad", "yaad hai"))) {
            val query = cleaned
                .replace(Regex("(?i)(what do you remember( about)?|recall memory|show memories|mera note|meri yaad|yaad hai)"), "")
                .trim()
            return ParsedCommand.RecallMemory(query)
        }

        // Dictated messages go first, so "Ali ko message karo ke torch on karo" never toggles the torch.
        if (MESSAGE_INTENT.containsMatchIn(cleaned)) {
            val dictated = original.replace(wakePrefixRegex, "").trim()
            (parseWhatsApp(cleaned, dictated) ?: parseSms(cleaned))?.let { return it }
        }

        // Flashlight / Torch (English, Roman Urdu, Urdu, Hindi)
        parseFlashlight(text)?.let { return it }

        // Volume controls
        parseVolume(text)?.let { return it }

        // Brightness
        parseBrightness(text)?.let { return it }

        // Settings shortcuts
        if (matchesAny(text, listOf("wifi setting", "wi-fi setting", "open wifi", "wifi kholo", "wifi on", "wifi off", "وائی فائی", "वाईफाई", "वाई-फाई"))) {
            return ParsedCommand.OpenSetting(SystemSettingType.WIFI)
        }
        if (matchesAny(text, listOf("bluetooth setting", "open bluetooth", "bluetooth kholo", "bluetooth on", "bluetooth off", "بلوٹوتھ", "ब्लूटूथ"))) {
            return ParsedCommand.OpenSetting(SystemSettingType.BLUETOOTH)
        }
        if (matchesAny(text, listOf("sound setting", "audio setting", "volume setting", "sound kholo", "ringtone setting", "साउंड सेटिंग"))) {
            return ParsedCommand.OpenSetting(SystemSettingType.SOUND)
        }
        if (matchesAny(text, listOf("location setting", "gps setting", "open location", "location kholo", "gps on", "लोकेशन सेटिंग"))) {
            return ParsedCommand.OpenSetting(SystemSettingType.LOCATION)
        }
        if (matchesAny(text, listOf("display setting", "screen setting", "brightness setting", "display kholo", "डिस्प्ले सेटिंग"))) {
            return ParsedCommand.OpenSetting(SystemSettingType.DISPLAY)
        }
        if (matchesAny(text, listOf("hotspot", "tethering", "ہاٹ سپاٹ", "हॉटस्पॉट"))) {
            return ParsedCommand.OpenSetting(SystemSettingType.HOTSPOT)
        }
        if (matchesAny(text, listOf("mobile data", "cellular data", "data setting", "sim setting", "موبائل ڈیٹا", "मोबाइल डेटा"))) {
            return ParsedCommand.OpenSetting(SystemSettingType.MOBILE_DATA)
        }
        if (matchesAny(text, listOf("airplane mode", "flight mode", "aeroplane mode", "ایئرپلین موڈ", "फ्लाइट मोड"))) {
            return ParsedCommand.OpenSetting(SystemSettingType.AIRPLANE)
        }
        if (matchesAny(text, listOf("do not disturb", "dnd setting", "dnd mode"))) {
            return ParsedCommand.OpenSetting(SystemSettingType.DND)
        }
        // V3 Universal Voice intents (high priority so natural phrases route directly to the right engine)
        parseV3UniversalIntents(cleaned, text)?.let { return it }

        if (matchesAny(text, listOf("camera setting", "camera settings", "cam setting", "کیمرہ سیٹنگ", "कैमरा सेटिंग"))) {
            return ParsedCommand.OpenSetting(SystemSettingType.CAMERA)
        }
        if (matchesAny(text, listOf("privacy setting", "privacy settings", "پرائیویسی سیٹنگ", "प्राइवेसी सेटिंग"))) {
            return ParsedCommand.OpenSetting(SystemSettingType.PRIVACY)
        }
        if (matchesAny(text, listOf("battery setting", "battery settings", "power setting", "بیٹری سیٹنگ", "बैटरी सेटिंग"))) {
            return ParsedCommand.OpenSetting(SystemSettingType.BATTERY)
        }
        if (matchesAny(text, listOf("storage setting", "storage settings", "اسٹوریج سیٹنگ", "स्टोरेज सेटिंग"))) {
            return ParsedCommand.OpenSetting(SystemSettingType.STORAGE)
        }
        if (matchesAny(text, listOf("notification setting", "notification settings", "نوٹیفکیشن سیٹنگ", "नोटिफिकेशन सेटिंग"))) {
            return ParsedCommand.OpenSetting(SystemSettingType.NOTIFICATIONS)
        }
        if (matchesAny(text, listOf("accessibility setting", "accessibility settings", "ایکسسیبلٹی سیٹنگ", "एक्सेसिबिलिटी सेटिंग"))) {
            return ParsedCommand.OpenSetting(SystemSettingType.ACCESSIBILITY)
        }
        if (matchesAny(text, listOf("developer option", "developer setting", "usb debugging"))) {
            return ParsedCommand.OpenSetting(SystemSettingType.DEVELOPER)
        }
        if (text in setOf("permission", "permissions", "check permissions", "my permissions") ||
            matchesAny(text, listOf("app permission", "jarvis permission", "open app info", "jarvis settings", "permission setting"))) {
            return ParsedCommand.OpenSetting(SystemSettingType.APP_INFO)
        }
        if (text in setOf(
                "open settings", "open setting", "settings", "setting", "setting kholo", "settings kholo",
                "phone settings", "phone setting", "open phone settings", "open phone setting",
                "phone settings kholo", "phone setting kholo", "phone ki settings", "phone ki setting",
                "mobile settings", "mobile setting", "open mobile settings", "mobile ki settings",
                "device settings", "device setting", "system settings", "system setting", "general settings",
                "android settings", "android setting", "open android settings", "go to settings",
                "settings open karo", "setting open karo", "phone settings open karo",
                "سیٹنگز", "سیٹنگ", "فون سیٹنگز", "فون سیٹنگ", "فون کی سیٹنگ", "سیٹنگ کھولو", "سیٹنگز کھولو",
                "सेटिंग्स", "सेटिंग", "सेटिंग खोलो", "सेटिंग्स खोलो",
                "फोन सेटिंग", "फोन सेटिंग्स", "फ़ोन सेटिंग", "फ़ोन सेटिंग्स",
                "मोबाइल सेटिंग", "मोबाइल सेटिंग्स", "फोन की सेटिंग", "फोन की सेटिंग्स"
            ) ||
            Regex("""^(?:(?:open|launch|show|go\s+to)\s+)?(?:(?:my|the)\s+)?(?:phone|mobile|device|system|android|general)?\s*settings?(?:\s+(?:kholo|khol\s+do|open|open\s+karo|karo|کھولو|खोलो))?$""", RegexOption.IGNORE_CASE)
                .matches(cleaned)
        ) {
            return ParsedCommand.OpenSetting(SystemSettingType.GENERAL)
        }

        // Morning briefing (works 100% locally and offline)
        if (matchesAny(text, listOf("morning briefing", "morning brief", "daily briefing", "daily brief", "brief me", "my briefing", "good morning", "subah ki brief", "aaj ka plan", "आज का प्लान"))) {
            return ParsedCommand.MorningBriefing
        }

        // Fast safe local arithmetic (works offline)
        if (OfflineAssistantEngine.evaluateSimpleMath(cleaned) != null) {
            return ParsedCommand.Calculate(cleaned)
        }

        // Termux-style quick phone utilities (time/date, vibrate, ringer mode, clipboard, calculator, maps, web search)
        if (matchesAny(text, listOf("what time", "current time", "time kya hua", "kitna baje", "waqt kya", "today's date", "todays date", "what is the date", "what date", "aaj ki date", "aaj kya tarikh", "tarikh kya", "आज की तारीख", "समय क्या"))) {
            return ParsedCommand.GetTimeAndDate
        }
        if (text in setOf("vibrate", "vibrate phone", "phone vibrate", "phone vibrate karo", "vibrate karo", "buzz", "buzz phone", "وائبریٹ", "वाइब्रेट")) {
            return ParsedCommand.VibratePhone
        }
        if (matchesAny(text, listOf("silent mode", "phone silent", "silent karo", "mute phone", "ringer silent"))) {
            return ParsedCommand.SetRingerMode("silent")
        }
        if (matchesAny(text, listOf("vibrate mode", "ringer vibrate"))) {
            return ParsedCommand.SetRingerMode("vibrate")
        }
        if (matchesAny(text, listOf("normal mode", "ring mode", "sound mode", "unmute phone", "ringer normal"))) {
            return ParsedCommand.SetRingerMode("normal")
        }
        if (matchesAny(text, listOf("read clipboard", "what is in my clipboard", "whats in my clipboard", "show clipboard", "paste clipboard", "clipboard check", "clipboard dikhao"))) {
            return ParsedCommand.ReadClipboard
        }
        Regex("""^(?:copy|copy\s+to\s+clipboard)\s*[:\-]?\s+(.+)$""", RegexOption.IGNORE_CASE).find(cleaned)?.let { match ->
            val clip = match.groupValues[1].trim()
            if (clip.isNotEmpty()) return ParsedCommand.CopyToClipboard(clip)
        }
        if (matchesAny(text, listOf("open calculator", "launch calculator", "calculator kholo", "calculator open", "कैलकुलेटर खोलो"))) {
            return ParsedCommand.OpenCalculator
        }
        parseMapsOrWebSearch(cleaned)?.let { return it }

        // Share text
        parseShare(cleaned)?.let { return it }

        val afterWakeRaw = original
            .replace(wakePrefixRegex, "")
            .trim()

        // WhatsApp messaging (before SMS/call/open-app so "Hussain ko WhatsApp message karo" never hits AI fallback)
        // Pass afterWakeRaw so punctuation inside dictated messages (like "Assalamualaikum, kaise ho?") is preserved.
        parseWhatsApp(cleaned, afterWakeRaw)?.let { return it }

        // SMS (before generic open app/call)
        parseSms(cleaned)?.let { return it }

        // Phone call (ALWAYS requires confirmation)
        parseCall(cleaned, text)?.let { return it }

        // Calendar event (requires confirmation)
        parseCalendar(cleaned, text, nowMillis)?.let { return it }

        // Alarm / Reminder
        parseAlarmOrReminder(cleaned, text, nowMillis)?.let { return it }

        // Camera / Gallery / Dialer / Contacts
        parseFindFile(cleaned)?.let { return it }

        if (matchesAny(text, listOf("open camera", "launch camera", "camera open", "camera kholo", "take photo", "selfie", "کیمرہ", "कैमरा खोलो", "कैमरा ओपन", "कैमरा"))) {
            return ParsedCommand.OpenCamera
        }
        if (matchesAny(text, listOf("open gallery", "launch gallery", "gallery kholo", "open photos", "photos kholo", "گیلری", "गैलरी खोलो", "गैलरी"))) {
            return ParsedCommand.OpenGallery
        }
        if (matchesAny(text, listOf("open dialer", "dialer kholo", "phone app", "open keypad", "डायलर खोलो"))) {
            return ParsedCommand.OpenDialer
        }
        if (matchesAny(text, listOf("open contacts", "contacts kholo", "show contacts", "contact list", "कॉन्टैक्ट्स खोलो"))) {
            return ParsedCommand.OpenContacts
        }

        // Battery & device info
        if (matchesAny(text, listOf("battery", "charging", "charge level", "بیٹری", "बैटरी"))) {
            return ParsedCommand.CheckBattery
        }
        if (matchesAny(text, listOf("device info", "phone info", "system status", "storage", "android version", "model"))) {
            return ParsedCommand.ShowDeviceInfo
        }

        // YouTube play/search (before generic MediaControl and OpenApp)
        parseYouTubeAction(cleaned)?.let { return it }

        // Media playback (exact toggles kept before YouTube generic "play <video>" matching)
        if (matchesAny(text, listOf("next song", "next track", "skip song", "agla gana", "अगला गाना"))) {
            return ParsedCommand.MediaControl(MediaAction.NEXT)
        }
        if (matchesAny(text, listOf("previous song", "previous track", "pichla gana", "पिछला गाना"))) {
            return ParsedCommand.MediaControl(MediaAction.PREVIOUS)
        }
        if (text in setOf("pause music", "play music", "resume music", "gaana band", "gaana chalao", "play pause", "गाना बंद", "गाना चलाओ")) {
            return ParsedCommand.MediaControl(MediaAction.PLAY_PAUSE)
        }

        // Open installed app ("YouTube kholo", "open YouTube", "launch WhatsApp", "व्हाट्सएप खोलो")
        parseOpenApp(cleaned)?.let { return it }

        // Generic video/song play without explicit "YouTube" keyword ("Play a cricket highlights video", "Open this video https://youtu.be/...")
        parseImplicitYouTubePlay(cleaned)?.let { return it }

        // Last resort: any YouTube mention opens YouTube, so unusual phrasing never reaches the AI.
        parseYouTubeMention(cleaned)?.let { return it }

        return ParsedCommand.None
    }

    private fun parseFlashlight(text: String): ParsedCommand? {
        val mentionsFlash = matchesAny(text, listOf("flashlight", "torch", "flash light", "ٹارچ", "فلیش", "टॉर्च", "फ्लैशलाइट", "फ्लैश"))
        if (!mentionsFlash) return null

        val percent = extractPercent(text)
        if (percent != null && percent > 0) {
            return ParsedCommand.ToggleFlashlight(enabled = true, brightnessPercent = percent)
        }
        val off = matchesAny(text, listOf("off", "band", "close", "disable", "bujha", "بند", "बंद", "ऑफ"))
        val on = matchesAny(text, listOf("on", "chalu", "chalao", "open", "enable", "jala", "آن", "چالو", "चालू", "ऑन", "जला"))
        return when {
            off -> ParsedCommand.ToggleFlashlight(enabled = false)
            on -> ParsedCommand.ToggleFlashlight(enabled = true)
            else -> null
        }
    }

    private fun parseVolume(text: String): ParsedCommand? {
        val mentionsVolume = matchesAny(text, listOf("volume", "awaaz", "awaz", "sound level", "آواز", "वॉल्यूम", "आवाज़", "आवाज"))
        if (!mentionsVolume) return null

        // Do not use substring matching for "0%": it also matches the tail of
        // values such as "40%", incorrectly turning those requests into mute.
        val explicitZeroPercent = Regex("""(?<!\d)0\s*%(?!\d)""").containsMatchIn(text)
        if (matchesAny(text, listOf("mute", "silent", "band", "zero", "म्यूट", "बंद")) || explicitZeroPercent) {
            return ParsedCommand.AdjustVolume(mute = true)
        }
        val percent = extractPercent(text)
        if (percent != null) {
            return ParsedCommand.AdjustVolume(absolutePercent = percent)
        }
        return when {
            matchesAny(text, listOf("up", "increase", "raise", "high", "tez", "zyada", "barha", "barh", "loud", "تیز", "زیادہ", "बढ़ा", "तेज़", "ज़्यादा", "ज्यादा")) ->
                ParsedCommand.AdjustVolume(delta = 2)
            matchesAny(text, listOf("down", "decrease", "lower", "low", "kam", "dheema", "slow", "quiet", "کم", "कम", "धीमा")) ->
                ParsedCommand.AdjustVolume(delta = -2)
            else -> null
        }
    }

    private fun parseBrightness(text: String): ParsedCommand? {
        if (!matchesAny(text, listOf("brightness", "roshni"))) return null
        val percent = extractPercent(text) ?: return null
        return ParsedCommand.SetBrightness(percent)
    }

    internal fun extractYouTubeVideoId(raw: String): String? {
        val patterns = listOf(
            Regex("""(?:https?://)?(?:www\.|m\.)?youtube\.com/watch\?(?:[^#\s]*&)?v=([A-Za-z0-9_-]{11})(?:[&#\s]|$)""", RegexOption.IGNORE_CASE),
            Regex("""(?:https?://)?(?:www\.)?youtu\.be/([A-Za-z0-9_-]{11})(?:[?&#\s]|$)""", RegexOption.IGNORE_CASE),
            Regex("""(?:https?://)?(?:www\.|m\.)?youtube\.com/shorts/([A-Za-z0-9_-]{11})(?:[?&#\s]|$)""", RegexOption.IGNORE_CASE),
            Regex("""vnd\.youtube:([A-Za-z0-9_-]{11})(?:[?&#\s]|$)""", RegexOption.IGNORE_CASE)
        )
        for (regex in patterns) {
            regex.find(raw)?.groupValues?.getOrNull(1)?.let { return it }
        }
        return null
    }

    private fun isDeicticVideoReference(query: String): Boolean {
        val norm = query.lowercase().replace(Regex("""\s+"""), " ").trim()
        return norm in setOf(
            "", "ye", "yeh", "ye video", "yeh video", "is video", "wo video", "woh video",
            "this", "this video", "that", "that video", "video",
            "यह वीडियो", "यह", "वह वीडियो", "इस वीडियो",
            "یہ ویڈیو", "یہ", "وہ ویڈیو", "اس ویڈیو"
        )
    }

    private fun parseYouTubeAction(cleaned: String): ParsedCommand? {
        extractYouTubeVideoId(cleaned)?.let { videoId ->
            val label = cleaned
                .replace(Regex("""https?://\S+|vnd\.youtube:\S+""", RegexOption.IGNORE_CASE), "")
                .replace(Regex("""(?i)\b(?:open|play|watch|this|video|on|youtube|kholo|chalao|dikhao)\b"""), "")
                .replace(trailingPunctuationRegex, "")
                .trim()
                .ifEmpty { "YouTube video" }
            return ParsedCommand.PlayOnYouTube(query = label, mode = YouTubeActionMode.PLAY_VIDEO, videoId = videoId)
        }

        val mentionsYouTube = cleaned.contains("youtube", ignoreCase = true) ||
            cleaned.contains("you tube", ignoreCase = true) ||
            cleaned.contains("यूट्यूब") ||
            cleaned.contains("यूटूब") ||
            cleaned.contains("یوٹیوب")
        if (!mentionsYouTube) return null

        // "open YouTube and play <song>" / "open YouTube and search for <topic>"
        Regex("""^(?:open|launch)\s+(?:youtube|you\s+tube|यूट्यूब|یوٹیوب)\s+(?:and|aur|और)\s+(play|search|find|watch)(?:\s+for)?\s+(.+)$""", RegexOption.IGNORE_CASE)
            .find(cleaned)?.let { match ->
                val verb = match.groupValues[1].lowercase()
                val mode = if (verb == "search" || verb == "find") YouTubeActionMode.SEARCH else YouTubeActionMode.PLAY_VIDEO
                val q = cleanYouTubeQuery(match.groupValues[2])
                return ParsedCommand.PlayOnYouTube(q, mode = mode)
            }

        // "YouTube kholo aur search karo Iron Man trailer" / "YouTube khol ke play karo X" (verb BEFORE query)
        Regex("""^(?:youtube|you\s+tube|यूट्यूब|यूटूब|یوٹیوب)\s+(?:kholo|khol\s+ke|खोलो|खोल\s+के|کھولو|کھول\s+کے)(?:\s+(?:aur|and|और|اور))?\s+(search\s+karo|search|find|dhundo|talash\s+karo|play\s+karo|play|chalao|bajao|sunao|watch|सर्च\s+करो|खोजो|चलाओ|प्ले\s+करो|बजाओ|सुनाओ|بجاؤ|چلاؤ|سرچ\s+کرو|تلاش\s+کرو)(?:\s+(?:for|ke\s+liye|karo))?\s+(.+)$""", RegexOption.IGNORE_CASE)
            .find(cleaned)?.let { match ->
                val verb = match.groupValues[1].lowercase()
                val mode = if (matchesAny(verb, listOf("search", "find", "dhundo", "talash", "सर्च", "खोजो", "سرچ", "تلاش"))) {
                    YouTubeActionMode.SEARCH
                } else {
                    YouTubeActionMode.PLAY_VIDEO
                }
                val q = cleanYouTubeQuery(match.groupValues[2])
                return ParsedCommand.PlayOnYouTube(if (isDeicticVideoReference(q)) "" else q, mode = mode)
            }

        Regex("""^(?:youtube|you\s+tube|यूट्यूब|یوٹیوب)\s+(?:kholo|khol\s+ke|खोलो|खोल\s+के|کھولو|کھول\s+کے)(?:\s+(?:aur|and|और|اور))?\s+(.+?)\s*(chalao|bajao|sunao|play\s+karo|search\s+karo|dhundo|talash\s+karo|चलाओ|बजाओ|सुनाओ|प्ले\s+करो|सर्च\s+करो|چلاؤ|سرچ\s+کرو|تلاش\s+کرو)?$""", RegexOption.IGNORE_CASE)
            .find(cleaned)?.let { match ->
                val verb = match.groupValues[2].lowercase()
                val mode = if (verb.contains("search") || verb.contains("dhundo") || verb.contains("talash") || verb.contains("सर्च") || verb.contains("سرچ") || verb.contains("تلاش")) {
                    YouTubeActionMode.SEARCH
                } else {
                    YouTubeActionMode.PLAY_VIDEO
                }
                val q = cleanYouTubeQuery(match.groupValues[1])
                return ParsedCommand.PlayOnYouTube(if (isDeicticVideoReference(q)) "" else q, mode = mode)
            }

        // Verb-first after "YouTube par": "YouTube par search karo Iron Man trailer" / "YouTube par play karo X"
        Regex("""^(?:youtube|you\s+tube|यूट्यूब|यूटूब|یوٹیوب)\s+(?:par|pe|mein|me|पर|पे|में|پر|میں)\s+(search\s+karo|search|find|dhundo|talash\s+karo|play\s+karo|play|chalao|bajao|watch|सर्च\s+करो|खोजो|चलाओ|प्ले\s+करो|چلاؤ|سرچ\s+کرو|تلاش\s+کرو)(?:\s+(?:for|on))?\s+(.+)$""", RegexOption.IGNORE_CASE)
            .find(cleaned)?.let { match ->
                val verb = match.groupValues[1].lowercase()
                val mode = if (matchesAny(verb, listOf("search", "find", "dhundo", "talash", "सर्च", "खोजो", "سرچ", "تلاش"))) {
                    YouTubeActionMode.SEARCH
                } else {
                    YouTubeActionMode.PLAY_VIDEO
                }
                val q = cleanYouTubeQuery(match.groupValues[2])
                return ParsedCommand.PlayOnYouTube(if (isDeicticVideoReference(q)) "" else q, mode = mode)
            }

        // English: "play a song on YouTube", "play Kesariya on YouTube", "search X on YouTube", "watch X on YouTube"
        Regex("""^(play|search|find|watch|listen\s+to)\s+(.+?)\s+(?:on|in)\s+(?:youtube|you\s+tube|यूट्यूब|یوٹیوب)$""", RegexOption.IGNORE_CASE)
            .find(cleaned)?.let { match ->
                val verb = match.groupValues[1].lowercase()
                val mode = if (verb == "search" || verb == "find") YouTubeActionMode.SEARCH else YouTubeActionMode.PLAY_VIDEO
                val q = cleanYouTubeQuery(match.groupValues[2])
                return ParsedCommand.PlayOnYouTube(if (isDeicticVideoReference(q)) "" else q, mode = mode)
            }

        // English: "search YouTube for <query>" / "play on YouTube <query>"
        Regex("""^(search|find|play)\s+(?:on\s+)?(?:youtube|you\s+tube)(?:\s+for)?\s+(.+)$""", RegexOption.IGNORE_CASE)
            .find(cleaned)?.let { match ->
                val verb = match.groupValues[1].lowercase()
                val mode = if (verb == "search" || verb == "find") YouTubeActionMode.SEARCH else YouTubeActionMode.PLAY_VIDEO
                val q = cleanYouTubeQuery(match.groupValues[2])
                if (q.isNotEmpty()) return ParsedCommand.PlayOnYouTube(if (isDeicticVideoReference(q)) "" else q, mode = mode)
            }

        // Roman Urdu / Hindi / Urdu: "YouTube par <song> chalao", "YouTube par AI technology ki video search karo"
        Regex("""^(?:youtube|you\s+tube|यूट्यूब|यूटूब|یوٹیوب)\s+(?:par|pe|mein|me|पर|पे|में|پر|میں)\s+(.+?)\s+(chalao|chala\s+do|bajao|baja\s+do|lagao|laga\s+do|play\s+karo|play|search\s+karo|search|dhundo|talash\s+karo|dikhao|dekho|sunao|चलाओ|चला\s+दो|बजाओ|प्ले\s+करो|चला|सर्च\s+करो|खोजो|देखो|दिखाओ|چلاؤ|لگاؤ|پلے\s+کرو|سرچ\s+کرو|تلاش\s+کرو|دکھاؤ)$""", RegexOption.IGNORE_CASE)
            .find(cleaned)?.let { match ->
                val verb = match.groupValues[2].lowercase()
                val mode = if (matchesAny(verb, listOf("search", "dhundo", "talash", "सर्च", "खोजो", "سرچ", "تلاش"))) {
                    YouTubeActionMode.SEARCH
                } else {
                    YouTubeActionMode.PLAY_VIDEO
                }
                val q = cleanYouTubeQuery(match.groupValues[1])
                return ParsedCommand.PlayOnYouTube(if (isDeicticVideoReference(q)) "" else q, mode = mode)
            }

        // Reverse Roman Urdu / Hindi / Urdu: "<song> YouTube par chalao" / "<topic> YouTube par search karo"
        Regex("""^(.+?)\s+(?:youtube|you\s+tube|यूट्यूब|یوٹیوب)\s+(?:par|pe|पर|पे|پر)\s+(chalao|bajao|lagao|play\s+karo|play|search\s+karo|dhundo|dikhao|चलाओ|बजाओ|सर्च\s+करो|چلاؤ|سرچ\s+کرو)$""", RegexOption.IGNORE_CASE)
            .find(cleaned)?.let { match ->
                val verb = match.groupValues[2].lowercase()
                val mode = if (matchesAny(verb, listOf("search", "dhundo", "सर्च", "سرچ"))) {
                    YouTubeActionMode.SEARCH
                } else {
                    YouTubeActionMode.PLAY_VIDEO
                }
                val q = cleanYouTubeQuery(match.groupValues[1])
                return ParsedCommand.PlayOnYouTube(if (isDeicticVideoReference(q)) "" else q, mode = mode)
            }

        // Generic fallback: a YouTube mention plus a play verb, in any word order,
        // e.g. "Jarvis YouTube open karke ek song play kar do yaar". Filler words are stripped,
        // so an empty leftover asks the user which song to play instead of going to the AI.
        if (YOUTUBE_PLAY_VERB.containsMatchIn(cleaned)) {
            val leftover = cleaned
                .replace(YOUTUBE_FILLER_WORDS, " ")
                .replace(Regex("""[^\p{L}\p{N}\s'&-]"""), " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
            return ParsedCommand.PlayOnYouTube(query = leftover, mode = YouTubeActionMode.PLAY_VIDEO)
        }

        return null
    }

    /**
     * Last resort (runs after every other rule): any mention of YouTube, in English, Urdu or
     * Hindi spelling, opens YouTube even when the phrasing is not understood. Leftover words
     * are searched and played; an empty leftover just opens YouTube.
     */
    private fun parseYouTubeMention(cleaned: String): ParsedCommand? {
        val youtubeName = Regex(
            """(?i)you\s*tube|یو\s*ٹیوب|یوتیوب|यू\s*ट्यूब|यूटयूब|युट्यूब|यूट्यूब"""
        )
        if (!youtubeName.containsMatchIn(cleaned)) return null
        val leftover = cleaned
            .replace(youtubeName, " ")
            .replace(YOUTUBE_FILLER_WORDS, " ")
            .replace(Regex("""[^\p{L}\p{N}\s'&-]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        return if (leftover.isBlank()) {
            ParsedCommand.PlayOnYouTube(query = "", mode = YouTubeActionMode.OPEN)
        } else {
            ParsedCommand.PlayOnYouTube(query = leftover, mode = YouTubeActionMode.PLAY_VIDEO)
        }
    }

    /** "file dhoondo <naam>", "<naam> file kholo", "फाइल ढूंढो <naam>", "فائل ڈھونڈو <naam>". */
    private fun parseFindFile(cleaned: String): ParsedCommand? {
        // "YouTube par ... video search karo" belongs to YouTube, not to local file search.
        if (Regex("""(?i)you\s*tube|یو\s*ٹیوب|یوتیوب|यू\s*ट्यूब|यूटयूब|युट्यूब|यूट्यूब""").containsMatchIn(cleaned)) {
            return null
        }
        val patterns = listOf(
            Regex("""(?i)^(?:find|search|locate|dhoondo|dhundo|dhundho|khojo|ڈھونڈو|ढूंढो|खोजो)\s+(?:the\s+|my\s+|meri\s+|मेरी\s+)?(?:file|files|photo|photos|video|videos|image|document|فائل|फाइल|फ़ाइल|تصویر|ویڈیو)\s+(.+)$"""),
            Regex("""(?i)^(?:file|photo|video|document|فائل|फाइल|फ़ाइल)\s+(.+?)\s+(?:dhoondo|dhundo|dhundho|search karo|kholo|open karo|dikhao|ڈھونڈو|کھولو|ढूंढो|खोलो)$"""),
            Regex("""(?i)^(.+?)\s+(?:file|photo|video|document|فائل|फाइल|फ़ाइल)\s+(?:dhoondo|dhundo|dhundho|search karo|kholo|open karo|dikhao|ڈھونڈو|کھولو|ढूंढो|खोलो)$""")
        )
        for (pattern in patterns) {
            val query = pattern.find(cleaned)?.groupValues?.get(1)?.trim().orEmpty()
            if (query.isNotBlank()) return ParsedCommand.FindFile(query)
        }
        return null
    }

    private fun parseImplicitYouTubePlay(cleaned: String): ParsedCommand? {
        // Explicit "play <title/video>" or "search video <topic>" without saying "YouTube"
        Regex("""^(?:play|watch)\s+(.+)$""", RegexOption.IGNORE_CASE).find(cleaned)?.let { match ->
            val raw = match.groupValues[1].trim()
            val lowerRaw = raw.lowercase()
            val isGenericMediaToggle = lowerRaw in setOf("music", "song", "pause", "next", "previous", "audio", "it", "that")
            val hasMediaApp = matchesAny(lowerRaw, listOf("spotify", "gaana", "wynk", "jiosaavn"))
            if (!isGenericMediaToggle && !hasMediaApp && raw.length >= 3) {
                val q = cleanYouTubeQuery(raw)
                return ParsedCommand.PlayOnYouTube(query = q, mode = YouTubeActionMode.PLAY_VIDEO)
            }
        }
        Regex("""^(?:search|find)\s+(?:a\s+)?(?:video|videos)\s+(?:for|about|of|on)?\s*(.+)$""", RegexOption.IGNORE_CASE)
            .find(cleaned)?.let { match ->
                val q = cleanYouTubeQuery(match.groupValues[1])
                if (q.length >= 2) {
                    return ParsedCommand.PlayOnYouTube(query = q, mode = YouTubeActionMode.SEARCH)
                }
            }
        Regex("""^(.+?\s+(?:video|song|gaana|gana|naat|nasheed|highlights|trailer|वीडियो|ویڈیو))\s+(?:chalao|chala\s+do|bajao|sunao|play\s+karo|play|dikhao|search\s+karo|चलाओ|बजाओ|सुनाओ|प्ले\s+करो|दिखाओ|सर्च\s+करो|چلاؤ|دکھاؤ)$""", RegexOption.IGNORE_CASE)
            .find(cleaned)?.let { match ->
                val verbLower = cleaned.lowercase()
                val mode = if (matchesAny(verbLower, listOf("search", "सर्च", "سرچ"))) YouTubeActionMode.SEARCH else YouTubeActionMode.PLAY_VIDEO
                val q = cleanYouTubeQuery(match.groupValues[1])
                if (q.length >= 2) {
                    return ParsedCommand.PlayOnYouTube(query = q, mode = mode)
                }
            }
        return null
    }

    private fun parseMapsOrWebSearch(cleaned: String): ParsedCommand? {
        Regex("""^(?:navigate\s+to|directions\s+to|route\s+to|take\s+me\s+to|find\s+location|search\s+maps?\s+for)\s+(.+)$""", RegexOption.IGNORE_CASE)
            .find(cleaned)?.let { match ->
                val q = match.groupValues[1].trim()
                if (q.isNotEmpty()) return ParsedCommand.OpenMaps(q)
            }
        Regex("""^(?:open\s+maps?|launch\s+maps?|maps?\s+kholo|google\s+maps?\s+kholo)(?:\s+(?:for|to|par|pe))?\s*(.*)$""", RegexOption.IGNORE_CASE)
            .find(cleaned)?.let { match ->
                val q = match.groupValues[1].trim()
                return ParsedCommand.OpenMaps(q)
            }
        Regex("""^(?:google\s+search|search\s+google\s+for|search\s+web\s+for|web\s+search)\s+(.+)$""", RegexOption.IGNORE_CASE)
            .find(cleaned)?.let { match ->
                val q = match.groupValues[1].trim()
                if (q.isNotEmpty()) return ParsedCommand.WebSearch(q)
            }
        Regex("""^search\s+(.+?)\s+on\s+google$""", RegexOption.IGNORE_CASE)
            .find(cleaned)?.let { match ->
                val q = match.groupValues[1].trim()
                if (q.isNotEmpty()) return ParsedCommand.WebSearch(q)
            }
        return null
    }

    private fun cleanYouTubeQuery(raw: String): String {
        val trimmed = raw
            .replace(Regex("""^(?:for|a|an|some|any|koi|ek|कोई|एक|the\s+video\s+of|video\s+of)\s+""", RegexOption.IGNORE_CASE), "")
            .replace(youtubeConnectedChainCutRegex, "")
            .replace(youtubeBareChainCutRegex, "")
            .replace(trailingPunctuationRegex, "")
            .replace(youtubeDanglingConnectorRegex, "")
            .replace(trailingPunctuationRegex, "")
            .trim()
        return when (trimmed.lowercase()) {
            "", "gana", "gaana", "गाना", "گانا" -> "song"
            else -> trimmed
        }
    }

    private fun parseV3UniversalIntents(cleaned: String, text: String): ParsedCommand? {
        // YouTube Creator Command Center & official vidIQ MCP intents (must run before generic YouTube/video matches)
        parseCreatorAndVidIqIntents(cleaned, text)?.let { return it }

        // Module 12: JARVIS TAKE OVER THIS TASK
        if (matchesAny(text, listOf(
                "take over this task", "take over task", "take over",
                "ye kaam khud complete karo", "yeh kaam khud complete karo",
                "ye task khud complete karo", "yeh task khud complete karo",
                "ye kaam complete karo", "handle this for me",
                "complete the whole project", "khud complete karo",
                "یہ کام خود مکمل کرو", "यह काम खुद पूरा करो"
            ))
        ) {
            return ParsedCommand.TakeOverTask(cleaned)
        }

        // Module 13: Screen Intelligence (explicit request only)
        if (matchesAny(text, listOf(
                "meri screen par kya likha hai", "screen par kya likha hai",
                "what is on my screen", "read my screen", "analyze my screen",
                "ye button kis kaam ka hai", "is error ko samjho",
                "yahan mujhe kya karna hai", "screen samjho", "screen dekho",
                "google ai studio mein project open karne mein meri help",
                "میری سکرین پر کیا لکھا ہے", "मेरी स्क्रीन पर क्या लिखा है"
            ))
        ) {
            return ParsedCommand.AnalyzeScreen(cleaned)
        }

        // Module 14: Image Generation & Editing
        if (matchesAny(text, listOf(
                "image banao", "image generate karo", "tasveer banao", "photo banao",
                "generate image", "generate an image", "create image", "create an image",
                "background change karo", "realistic style mein banao", "edit image",
                "امیج بناؤ", "تصویر بناؤ", "इमेज बनाओ"
            ))
        ) {
            return ParsedCommand.GenerateImage(cleaned)
        }

        // Module 15: Photo to Real 3D Printable Model
        if (matchesAny(text, listOf(
                "3d model banao", "is photo ka 3d model", "photo to 3d",
                "image to 3d", "stl banao", "3mf banao", "printable 3d",
                "create a 3d model", "generate 3d model", "3d model generate",
                "تھری ڈی ماڈل بناؤ", "3डी मॉडल बनाओ"
            ))
        ) {
            return ParsedCommand.PhotoTo3D(cleaned)
        }

        // Module 16: AI Website & App Creator
        if (matchesAny(text, listOf(
                "website banao", "web site banao", "create a website", "build a website",
                "make a website", "website create karo", "app banao", "build an app",
                "ویب سائٹ بناؤ", "वेबसाइट बनाओ"
            ))
        ) {
            return ParsedCommand.CreateWebsite(cleaned)
        }

        // Module 5: AI Video Production Studio
        if (matchesAny(text, listOf(
                "video banao", "video generate karo", "storyboard banao",
                "create a video", "generate a video", "make a video", "video script banao"
            ))
        ) {
            return ParsedCommand.GenerateVideo(cleaned)
        }

        // Module 1 & 7: Multi-Agent Intelligence Council / Research
        if (matchesAny(text, listOf(
                "internet par research karo", "research karo", "deep research",
                "research on ", "council se poocho", "multi agent", "intelligence council",
                "تحقیق کرو", "रिसर्च करो"
            ))
        ) {
            return ParsedCommand.ResearchCouncil(cleaned)
        }

        // Module 10: What-If Intelligence Engine
        if (text.startsWith("what if ") || matchesAny(text, listOf("agar aisa ho", "compare scenarios", "what-if analysis"))) {
            return ParsedCommand.WhatIfAnalysis(cleaned)
        }

        // Module 18: Female / Male holographic avatar switch
        if (matchesAny(text, listOf("female avatar", "female assistant", "female voice", "lady jarvis", "ladki ki awaaz"))) {
            return ParsedCommand.OpenV3Module("FEMALE_AVATAR")
        }

        // Direct module launchers
        if (matchesAny(text, listOf("digital twin", "robotics command", "engineering workshop", "code lab", "sound intelligence"))) {
            val key = when {
                text.contains("twin") -> "DIGITAL_TWIN"
                text.contains("robot") -> "ROBOTICS"
                text.contains("workshop") -> "WORKSHOP"
                text.contains("code") -> "CODE_LAB"
                else -> "AUDIO_INTEL"
            }
            return ParsedCommand.OpenV3Module(key)
        }
        return null
    }

    
    private fun parseIronManSuiteIntent(text: String): ParsedCommand? {
        val t = text.lowercase()
        if (matchesAny(t, listOf(
                "iron man mode", "iron man suite", "ironman mode", "suite kholo", "suite open",
                "hud on", "futuristic suite", "mission control kholo"
            ))) {
            return ParsedCommand.OpenIronManModule("CORE")
        }
        val pairs = listOf(
            "RADAR" to listOf("radar dikhao", "radar kholo", "global radar", "map kholo", "globe dikhao", "satellite map", "radar on"),
            "NAV" to listOf("live nav", "navigation kholo", "rasta batao", "navigate karo", "mujhe jana hai", "route dikhao", "live navigation"),
            "CCTV" to listOf("live cctv", "cctv dikhao", "cctv kholo", "cameras dhoondo", "live cams", "surveillance cameras"),
            "AVATAR" to listOf("avatar dikhao", "avatar kholo", "3d avatar", "jarvis avatar"),
            "GESTURE" to listOf("gesture mode", "gest on", "gestures kholo", "isharon se control"),
            "AR_VISION" to listOf("ar vision", "xray mode", "x-ray mode", "x ray mode", "xray dikhao", "hand vision", "vision mode kholo"),
            "NEURAL" to listOf("neural brain", "brain module", "ai brain dikhao"),
            "CORE" to listOf("core module", "3d core", "open core"),
            "SURVEILLANCE" to listOf("surveillance module", "surveillance kholo"),
            "PLACES" to listOf("places module", "places and route"),
        )
        for ((key, phrases) in pairs) {
            if (matchesAny(t, phrases)) return ParsedCommand.OpenIronManModule(key)
        }
        return null
    }

    private fun parseCreatorAndVidIqIntents(cleaned: String, text: String): ParsedCommand? {
        // 1. Connect vidIQ (EN / Roman Urdu / Urdu / Hindi)
        if (matchesAny(text, listOf(
                "vidiq connect", "connect vidiq", "vid iq connect", "connect vid iq",
                "link vidiq", "vidiq login", "vidiq authorize", "vidiq auth",
                "vidiq mcp", "vidiq jodo", "vidiq lagao", "vidiq ko connect",
                "وڈ آئی کیو کنیکٹ", "विदआईक्यू कनेक्ट", "विडआईक्यू कनेक्ट"
            ))
        ) {
            return ParsedCommand.CreatorAction("CONNECT_VIDIQ", cleaned)
        }

        // 2. YouTube channel growth / analytics report
        if (matchesAny(text, listOf(
                "growth report", "channel ki growth", "channel growth", "youtube analytics",
                "channel analytics", "channel report", "channel stats", "channel ka stats",
                "channel performance", "subscribers report", "watch time report",
                "youtube channel ki report", "mere youtube channel", "mera youtube channel",
                "گروتھ رپورٹ", "چینل رپورٹ", "चैनल ग्रोथ", "ग्रोथ रिपोर्ट", "यूट्यूब एनालिटिक्स"
            ))
        ) {
            return ParsedCommand.CreatorAction("GROWTH_REPORT", cleaned)
        }

        // 3. SEO / title / description / tag / thumbnail audit
        if (matchesAny(text, listOf(
                "seo check", "check seo", "seo analyze", "analyze seo", "seo audit",
                "seo score", "video ka seo", "latest video ka seo", "title optimize",
                "description optimize", "tags check", "thumbnail analysis", "thumbnail check",
                "ایس ای او چیک", "ایس ای او", "एसईओ चेक", "एसईओ एनालाइज", "एसईओ"
            ))
        ) {
            return ParsedCommand.CreatorAction("SEO_CHECK", cleaned)
        }

        // 4. Competitor & trending video research
        if (matchesAny(text, listOf(
                "competitors ki trending", "competitor trending", "competitor analysis",
                "competitors analysis", "trending videos find", "find trending videos",
                "competitor video", "competitors video", "outlier videos", "trending topics",
                "کمپیٹیٹر ٹرینڈنگ", "ٹرینڈنگ ویڈیوز", "कंपटीटर ट्रेंडिंग", "ट्रेंडिंग वीडियो"
            ))
        ) {
            return ParsedCommand.CreatorAction("COMPETITOR_TRENDING", cleaned)
        }

        // 5. Keyword research for YouTube
        if (matchesAny(text, listOf(
                "best keywords", "keywords find", "keyword research", "find keywords",
                "video ke liye keywords", "video ke liye best keywords", "search keywords",
                "youtube keywords", "tag research", "viral keywords",
                "کی ورڈز", "بہترین کی ورڈز", "कीवर्ड रिसर्च", "बेस्ट कीवर्ड"
            ))
        ) {
            return ParsedCommand.CreatorAction("KEYWORD_RESEARCH", cleaned)
        }

        // 6. Prepare video upload / edit / schedule (always confirmation-gated in UI)
        if (matchesAny(text, listOf(
                "upload karne ki tayari", "video upload", "upload video", "prepare upload",
                "tayari karo upload", "schedule video", "video schedule", "upload draft",
                "ویڈیو اپ لوڈ", "ویڈیو اپلوڈ", "वीडियो अपलोड", "अपलोड तैयारी"
            ))
        ) {
            return ParsedCommand.CreatorAction("PREPARE_UPLOAD", cleaned)
        }

        // 7. Open YouTube Creator Command Center dashboard
        if (matchesAny(text, listOf(
                "creator command center", "creator hub", "youtube creator", "youtube dashboard",
                "creator dashboard", "creator center", "vidiq dashboard", "vidiq hub",
                "کریئیٹر ہب", "کریئیٹر ڈیش بورڈ", "क्रिएटर हब", "क्रिएटर डैशबोर्ड"
            ))
        ) {
            return ParsedCommand.CreatorAction("OPEN_DASHBOARD", cleaned)
        }

        return null
    }

    private fun parseOpenApp(cleaned: String): ParsedCommand? {
        val enRegex = Regex("""^(?:open|launch|start|ओपन|کھولو)\s+(.+?)(?:\s+(?:karo|kar\s+do|kar\s+de|करो))?$""", RegexOption.IGNORE_CASE)
        enRegex.find(cleaned)?.let { match ->
            val app = normalizeAppTarget(match.groupValues[1])
            if (isLikelyAppQuery(app)) {
                return ParsedCommand.OpenApp(app)
            }
        }
        val urHiRegex = Regex(
            """^(.+?)\s+(?:kholo|kholna|khol\s+do|khol\s+de|open\s+karo|open\s+kar\s+do|open\s+kar\s+de|chalao|chala\s+do|chala\s+de|launch\s+karo|start\s+karo|open|کھولو|کھول\s+دو|کھول\s+دے|اوپن\s+کرو|چلاؤ|खोलो|खोल\s+दो|ओपन\s+करो|चलाओ|चला\s+दो|शुरू\s+करो)$""",
            RegexOption.IGNORE_CASE
        )
        urHiRegex.find(cleaned)?.let { match ->
            val app = normalizeAppTarget(match.groupValues[1])
            if (isLikelyAppQuery(app) &&
                !app.contains("setting", ignoreCase = true) &&
                !app.contains("flashlight", ignoreCase = true) &&
                !app.contains("torch", ignoreCase = true)
            ) {
                return ParsedCommand.OpenApp(app)
            }
        }
        return null
    }

    private fun normalizeAppTarget(raw: String): String {
        val trimmed = raw.replace(trailingPunctuationRegex, "").trim()
        val directAlias = normalizeAppAlias(trimmed)
        if (directAlias != trimmed) return directAlias
        val stripped = trimmed
            .replace(Regex("""(?i)\s+(?:app|application|ko|کو|को|ایپ|ऐप)$"""), "")
            .replace(trailingPunctuationRegex, "")
            .trim()
        return normalizeAppAlias(stripped)
    }

    private fun normalizeAppAlias(raw: String): String = when (raw.lowercase().trim()) {
        "व्हाट्सएप", "व्हाट्सएप्प", "व्हाट्स ऐप", "واٹس ایپ", "wa", "whats app" -> "WhatsApp"
        "यूट्यूब", "यूटूब", "यू ट्यूब", "یوٹیوب", "yt", "you tube" -> "YouTube"
        "क्रोम", "کروم" -> "Chrome"
        "इंस्टाग्राम", "insta", "انسٹاگرام" -> "Instagram"
        "फेसबुक", "fb", "فیس بک" -> "Facebook"
        "टेलीग्राम", "ٹیلیگرام" -> "Telegram"
        "स्पॉटिफाई", "spotify" -> "Spotify"
        else -> raw
    }

    private fun isLikelyAppQuery(app: String): Boolean {
        val lower = app.lowercase().trim()
        if (lower.length !in 2..40) return false
        if (lower.contains("settings") || lower.contains("?")) return false
        if (lower.split(Regex("\\s+")).size > 4) return false
        val blocked = setOf("the door", "a business", "a bank account", "your eyes", "a new chat", "conversation", "music")
        return lower !in blocked
    }

    private fun parseCall(cleaned: String, text: String): ParsedCommand? {
        val enCall = Regex("""^(?:call|dial|phone)\s+(.+)$""", RegexOption.IGNORE_CASE).find(cleaned)
        if (enCall != null) {
            val target = enCall.groupValues[1].trim()
            val targetLower = target.lowercase()
            val isNonContactPhonePhrase = targetLower in setOf(
                "dialer", "setting", "settings", "info", "status", "battery", "storage",
                "vibrate", "silent", "ring", "mute", "unmute", "app", "ki setting", "ki settings"
            ) || targetLower.contains("setting") || targetLower.contains("permission")
            if (target.isNotEmpty() && !isNonContactPhonePhrase) {
                return ParsedCommand.CallContact(target)
            }
        }
        val urCall = Regex("""^(.+?)\s+ko\s+(?:call\s+karo|call\s+karna\s+hai|call\s+lagao|phone\s+karo|call)$""", RegexOption.IGNORE_CASE).find(cleaned)
        if (urCall != null) {
            return ParsedCommand.CallContact(urCall.groupValues[1].trim())
        }
        if (text.contains("call ") && text.contains("ko call")) {
            val target = cleaned.substringBefore("ko call").trim()
            if (target.isNotEmpty()) return ParsedCommand.CallContact(target)
        }
        return null
    }

    private fun cleanRecipient(raw: String): String =
        raw.replace(Regex("""^[\s,:;.\-،।]+|[\s,:;.\-،।]+$"""), "").trim()

    private fun extractMessagePreservingPunct(source: String, afterWakeRaw: String, parsedMsg: String): String {
        val trimmedMsg = parsedMsg.trim()
        if (trimmedMsg.isEmpty()) return ""
        val idx = afterWakeRaw.lastIndexOf(trimmedMsg, ignoreCase = true)
        if (idx >= 0) {
            val tail = afterWakeRaw.substring(idx)
            // Keep '?' or '!' when it was explicitly dictated after a colon/saying delimiter
            val hasExplicitDelimiter = source.contains(":") || source.contains("saying", ignoreCase = true)
            return if (hasExplicitDelimiter) {
                tail.replace(Regex("""[\s.,،।;]+$"""), "").trim()
            } else {
                tail.replace(trailingPunctuationRegex, "").trim()
            }
        }
        return trimmedMsg
    }

    private fun parseWhatsApp(cleaned: String, afterWakeRaw: String = cleaned): ParsedCommand? {
        val lower = cleaned.lowercase().replace(trailingPunctuationRegex, "").trim()
        val pureOpenPhrases = setOf(
            "open whatsapp", "open whats app", "whatsapp kholo", "whatsapp khol do",
            "whatsapp open karo", "whatsapp open", "launch whatsapp", "start whatsapp",
            "open whatsapp app", "whatsapp app kholo", "whatsapp app", "whatsapp",
            "व्हाट्सएप खोलो", "व्हाट्सएप ओपन करो", "व्हाट्सएप्प खोलो", "व्हाट्सएप खोल दो",
            "واٹس ایپ کھولو", "واٹس ایپ اوپن کرو", "واٹس ایپ"
        )
        if (lower in pureOpenPhrases) return null

        val mentionsWa = cleaned.contains("whatsapp", ignoreCase = true) ||
            cleaned.contains("whats app", ignoreCase = true) ||
            cleaned.contains("واٹس ایپ") ||
            cleaned.contains("व्हाट्सएप") ||
            cleaned.contains("व्हाट्सएप्प")

        val waWord = """(?:whatsapp|whats\s+app|واٹس\s*ایپ|व्हाट्स\s*एप|व्हाट्सएप्प)"""
        // Accepts optional spaces around ":" or "-", or explicit connector words like "ke"/"saying"
        val msgSep = """(?:\s*[:\-]\s*|\s+(?:ke|keh|ki|saying|that|कि|کہ)\s+|\s+)"""

        if (!mentionsWa) {
            // Roman Urdu / Hindi / Urdu indirect WhatsApp phrasing: "Sajjad ko bolo main ghar aa raha hoon"
            val tellRegex = Regex(
                """^(.+?)\s+(?:ko|को|کو)\s+(?:bolo|bol\s*do|batao|bata\s*do|kaho|keh\s*do|बोलो|बताओ|कहो|بولو|بتاؤ|کہو)(?:\s*[:\-]\s*|\s+(?:ke|keh|ki|that|कि|کہ)\s+|\s+)(.+)$""",
                RegexOption.IGNORE_CASE
            )
            tellRegex.find(cleaned)?.let { match ->
                val recipient = cleanRecipient(match.groupValues[1])
                val message = extractMessagePreservingPunct(cleaned, afterWakeRaw, match.groupValues[2])
                val badRecipients = setOf("mujhe", "me", "jarvis", "मुझे", "مجھے", "sab")
                if (recipient.isNotEmpty() && message.isNotEmpty() && recipient.lowercase() !in badRecipients) {
                    return ParsedCommand.SendWhatsApp(recipient = recipient, message = message)
                }
            }
            return null
        }

        // Recipient-less WhatsApp draft: "WhatsApp par message karo: Main baad mein call karunga"
        val draftOnlyRegex = Regex(
            """^$waWord\s*(?:par|pe|mein|me|पर|पे|में|پر|میں)?\s*(?:message|msg|sms|likho|मैसेज|मेसेज|میسج)\s*(?:bhejo|bhej\s*do|karo|kar\s*do|send\s*karo|likho|भेजो|करो|लिखो|بھیجو|کرو|لکھو)?\s*[:\-]\s*(.+)$""",
            RegexOption.IGNORE_CASE
        )
        draftOnlyRegex.find(cleaned)?.let { match ->
            val msg = extractMessagePreservingPunct(cleaned, afterWakeRaw, match.groupValues[1])
            if (msg.isNotEmpty()) {
                return ParsedCommand.SendWhatsApp(recipient = "", message = msg)
            }
        }

        // "WhatsApp kholo aur Hussain ko message karo: Assalamualaikum" / "WhatsApp khol ke Hussain ko message bhejo"
        val openAndMsgUrRegex = Regex(
            """^(?:$waWord\s+(?:kholo|khol\s*do|khol\s*ke|open\s*karo|खोलो|खोल\s*के|کھولو)|(?:open|launch)\s+$waWord)(?:\s+(?:aur|and|और|اور))?\s+(.+?)\s+(?:ko|को|کو)\s+(?:message|msg|मैसेज|मेसेज|میسج)?\s*(?:bhejo|bhej\s*do|karo|kar\s*do|send\s*karo|send\s*karna\s*hai|likho|भेजो|करो|بھیجو|کرو|لکھو)(?:$msgSep(.+))?$""",
            RegexOption.IGNORE_CASE
        )
        openAndMsgUrRegex.find(cleaned)?.let { match ->
            val recipient = cleanRecipient(match.groupValues[1])
            val message = extractMessagePreservingPunct(cleaned, afterWakeRaw, match.groupValues[2])
            if (recipient.isNotEmpty()) {
                return ParsedCommand.SendWhatsApp(recipient = recipient, message = message)
            }
        }

        val openAndMsgEnRegex = Regex(
            """^(?:open|launch)\s+$waWord\s+and\s+(?:send\s+)?(?:a\s+)?(?:message|msg|text)\s+to\s+(.+?)(?:$msgSep(.+))?$""",
            RegexOption.IGNORE_CASE
        )
        openAndMsgEnRegex.find(cleaned)?.let { match ->
            val recipient = cleanRecipient(match.groupValues[1])
            val message = extractMessagePreservingPunct(cleaned, afterWakeRaw, match.groupValues[2])
            if (recipient.isNotEmpty()) {
                return ParsedCommand.SendWhatsApp(recipient = recipient, message = message)
            }
        }

        // Message before verb: "Hussain ko WhatsApp par Assalamualaikum bhejo"
        val msgBeforeVerbRegex = Regex(
            """^(.+?)\s+(?:ko|को|کو)\s+$waWord\s+(?:par|pe|mein|me|पर|पे|में|پر|میں)\s+(?!(?:message|msg|sms|मैसेज|मेसेज|میسج)\b)(.+?)\s+(?:bhejo|bhej\s*do|send\s*karo|bol\s*do|भेजो|भेज\s*दो|بھیجو|بھیج\s*دو)$""",
            RegexOption.IGNORE_CASE
        )
        msgBeforeVerbRegex.find(cleaned)?.let { match ->
            val recipient = cleanRecipient(match.groupValues[1])
            val message = match.groupValues[2].replace(trailingPunctuationRegex, "").trim()
            if (recipient.isNotEmpty() && message.isNotEmpty() && recipient.lowercase() !in setOf("open", "launch", "start")) {
                return ParsedCommand.SendWhatsApp(recipient = recipient, message = message)
            }
        }

        // Roman Urdu / Urdu / Hindi: "Hussain ko WhatsApp message karo: Assalamualaikum" / "Sajjad ko WhatsApp message bhejo."
        val urHiRegex = Regex(
            """^(.+?)\s+(?:ko|को|کو)\s+$waWord\s*(?:par|pe|mein|me|पर|पे|में|پر|میں)?\s*(?:message|msg|sms|मैसेज|मेसेज|میسج)?\s*(?:bhejo|bhej\s*do|karo|kar\s*do|send\s*karo|send\s*karna\s*hai|send|likho|karna\s*hai|भेजो|भेज\s*दो|करो|कर\s*दो|लिखो|بھیجو|بھیج\s*دو|کرو|کر\s*دو|لکھو)?(?:$msgSep(.+))?$""",
            RegexOption.IGNORE_CASE
        )
        urHiRegex.find(cleaned)?.let { match ->
            val recipient = cleanRecipient(match.groupValues[1])
            val message = extractMessagePreservingPunct(cleaned, afterWakeRaw, match.groupValues[2])
            if (recipient.isNotEmpty() && recipient.lowercase() !in setOf("open", "launch", "start")) {
                return ParsedCommand.SendWhatsApp(recipient = recipient, message = message)
            }
        }

        // Reverse: "WhatsApp par Hussain ko message karo: Assalamualaikum, kaise ho?" / "व्हाट्सएप पर हुसैन को मैसेज भेजो नमस्ते"
        val waFirstUrHiRegex = Regex(
            """^$waWord\s+(?:par|pe|mein|me|पर|पे|में|پر|میں)\s+(.+?)\s+(?:ko|को|کو)\s+(?:message|msg|sms|मैसेज|मेसेज|میسج)?\s*(?:bhejo|bhej\s*do|karo|kar\s*do|send\s*karo|send\s*karna\s*hai|send|likho|karna\s*hai|भेजो|भेज\s*दो|करो|कर\s*दो|लिखो|بھیجو|بھیج\s*دو|کرو|کر\s*دو|لکھو)(?:$msgSep(.+))?$""",
            RegexOption.IGNORE_CASE
        )
        waFirstUrHiRegex.find(cleaned)?.let { match ->
            val recipient = cleanRecipient(match.groupValues[1])
            val message = extractMessagePreservingPunct(cleaned, afterWakeRaw, match.groupValues[2])
            if (recipient.isNotEmpty()) {
                return ParsedCommand.SendWhatsApp(recipient = recipient, message = message)
            }
        }

        // Reverse: "Hussain ko message bhejo WhatsApp par: Assalamualaikum"
        val msgFirstUrRegex = Regex(
            """^(.+?)\s+(?:ko|को|کو)\s+(?:message|msg|मैसेज|मेसेज|میسج)\s+(?:bhejo|bhej\s*do|karo|kar\s*do|send\s*karo|likho|भेजो|करो|بھیجو|کرو|لکھو)\s+$waWord\s*(?:par|pe|mein|me|पर|पे|में|پر|میں)?(?:$msgSep(.+))?$""",
            RegexOption.IGNORE_CASE
        )
        msgFirstUrRegex.find(cleaned)?.let { match ->
            val recipient = cleanRecipient(match.groupValues[1])
            val message = extractMessagePreservingPunct(cleaned, afterWakeRaw, match.groupValues[2])
            if (recipient.isNotEmpty()) {
                return ParsedCommand.SendWhatsApp(recipient = recipient, message = message)
            }
        }

        // English: "send WhatsApp message to Hussain saying hello" / "send WhatsApp message to Hussain: hello"
        val enSendRegex = Regex(
            """^(?:send\s+)?(?:a\s+)?$waWord(?:\s+(?:message|msg|text))?\s+to\s+(.+?)(?:\s*[:\-]\s*(.+)|\s+(?:saying|that)\s+(.+))?$""",
            RegexOption.IGNORE_CASE
        )
        enSendRegex.find(cleaned)?.let { match ->
            val recipient = cleanRecipient(match.groupValues[1])
            val rawMsg = match.groupValues[2].ifEmpty { match.groupValues[3] }
            val message = extractMessagePreservingPunct(cleaned, afterWakeRaw, rawMsg)
            if (recipient.isNotEmpty()) {
                return ParsedCommand.SendWhatsApp(recipient = recipient, message = message)
            }
        }

        // English: "send a message to Hussain on WhatsApp saying hello" / "message Hussain on WhatsApp: hello"
        val enMsgOnWaRegex = Regex(
            """^(?:send\s+)?(?:a\s+)?(?:message|msg|text)\s+(?:to\s+)?(.+?)\s+(?:on|via|in)\s+$waWord(?:\s*[:\-]\s*(.+)|\s+(?:saying|that)\s+(.+))?$""",
            RegexOption.IGNORE_CASE
        )
        enMsgOnWaRegex.find(cleaned)?.let { match ->
            val recipient = cleanRecipient(match.groupValues[1])
            val rawMsg = match.groupValues[2].ifEmpty { match.groupValues[3] }
            val message = extractMessagePreservingPunct(cleaned, afterWakeRaw, rawMsg)
            if (recipient.isNotEmpty()) {
                return ParsedCommand.SendWhatsApp(recipient = recipient, message = message)
            }
        }

        // Short form: "WhatsApp Hussain hello" / "WhatsApp Hussain: hello" / "WhatsApp message Hussain hello"
        val shortRegex = Regex(
            """^$waWord\s+(?:message\s+|msg\s+)?([a-zA-Z0-9+\u0600-\u06FF\u0900-\u097F]+)(?:[:\s]+(.+))?$""",
            RegexOption.IGNORE_CASE
        )
        shortRegex.find(cleaned)?.let { match ->
            val recipient = cleanRecipient(match.groupValues[1])
            val lowerRec = recipient.lowercase()
            if (lowerRec !in setOf("kholo", "khol", "open", "on", "chat", "message", "msg", "app", "par", "pe", "me", "mein", "खोलो", "کھولو", "पर", "पे")) {
                val message = extractMessagePreservingPunct(cleaned, afterWakeRaw, match.groupValues[2])
                return ParsedCommand.SendWhatsApp(recipient = recipient, message = message)
            }
        }

        return null
    }

    private fun parseSms(cleaned: String): ParsedCommand? {
        val enSms = Regex("""^(?:send\s+)?(?:sms|text|message)\s+(?:to\s+)?(.+?)\s+(?:saying|that|:)\s+(.+)$""", RegexOption.IGNORE_CASE).find(cleaned)
        if (enSms != null) {
            return ParsedCommand.SendSms(
                recipient = enSms.groupValues[1].trim(),
                message = enSms.groupValues[2].trim()
            )
        }
        val urSms = Regex("""^(.+?)\s+ko\s+(?:sms|message)\s+(?:bhejo|likho|send\s+karo)\s+(.+)$""", RegexOption.IGNORE_CASE).find(cleaned)
        if (urSms != null) {
            return ParsedCommand.SendSms(
                recipient = urSms.groupValues[1].trim(),
                message = urSms.groupValues[2].trim()
            )
        }
        return null
    }

    private fun parseShare(cleaned: String): ParsedCommand? {
        val match = Regex("""^share\s+(?:this|text)?\s*:?\s*(.+)$""", RegexOption.IGNORE_CASE).find(cleaned)
            ?: return null
        val text = match.groupValues[1].trim()
        return if (text.isNotEmpty()) ParsedCommand.ShareText(text) else null
    }

    private fun parseSaveMemory(cleaned: String, text: String): ParsedCommand? {
        val match = Regex("""^(?:remember|save\s+(?:this|to\s+memory|note)|yaad\s+rakho|note\s+karlo|note\s+karo)\s*(?:that|:)?\s+(.+)$""", RegexOption.IGNORE_CASE)
            .find(cleaned) ?: return null
        val content = match.groupValues[1].trim()
        if (content.length < 3) return null
        val category = when {
            matchesAny(text, listOf("prefer", "like", "favorite", "favourite", "pasand")) -> MemoryCategory.PREFERENCE
            matchesAny(text, listOf("task", "todo", "do ", "kaam")) -> MemoryCategory.TASK
            matchesAny(text, listOf("my name", "i live", "birthday", "mera naam")) -> MemoryCategory.FACT
            else -> MemoryCategory.NOTE
        }
        return ParsedCommand.SaveMemory(content, category)
    }

    private fun parseCalendar(cleaned: String, text: String, nowMillis: Long): ParsedCommand? {
        if (!matchesAny(text, listOf("calendar", "schedule meeting", "add event", "event bana"))) return null
        val title = cleaned
            .replace(Regex("""(?i)(add|create|schedule)?\s*(to\s+calendar|calendar\s+event|event|meeting)\s*(:|for|called)?"""), "")
            .trim()
            .ifEmpty { "JARVIS Event" }
        val startMillis = computeFutureTimeMillis(text, nowMillis, defaultOffsetMinutes = 60)
        return ParsedCommand.CreateCalendarEvent(title, startMillis)
    }

    private fun parseAlarmOrReminder(cleaned: String, text: String, nowMillis: Long): ParsedCommand? {
        val isAlarm = matchesAny(text, listOf("alarm", "الارم"))
        val isReminder = matchesAny(text, listOf("remind", "reminder", "yaad dila", "yaad karwa", "یاد دلا"))
        if (!isAlarm && !isReminder) return null

        val repeat = when {
            matchesAny(text, listOf("every day", "daily", "har roz", "rozana")) -> RepeatInterval.DAILY
            matchesAny(text, listOf("every week", "weekly", "har hafte")) -> RepeatInterval.WEEKLY
            else -> RepeatInterval.ONCE
        }

        val relativeMinutes = extractRelativeMinutes(text)
        val explicitTime = extractClockTime(text)

        if (isAlarm && explicitTime != null) {
            val label = cleaned
                .replace(Regex("""(?i)(set|laga\s+do|lagao|alarm|for|at|kal|subah|shaam|raat|morning|evening|tomorrow|daily|every\s+day|\d{1,2}(:\d{2})?\s*(am|pm)?|baje)"""), "")
                .trim()
                .ifEmpty { "JARVIS Alarm" }
            return ParsedCommand.SetAlarm(explicitTime.first, explicitTime.second, label)
        }

        if (isAlarm && explicitTime == null && matchesAny(text, listOf("kal subah", "tomorrow morning", "subah"))) {
            return ParsedCommand.SetAlarm(7, 0, "Morning Alarm")
        }

        val triggerAt = when {
            relativeMinutes != null -> nowMillis + relativeMinutes * 60_000L
            explicitTime != null -> computeClockTimeMillis(explicitTime.first, explicitTime.second, text, nowMillis)
            else -> computeFutureTimeMillis(text, nowMillis, defaultOffsetMinutes = 30)
        }

        val title = cleaned
            .replace(Regex("""(?i)(remind\s+me|set\s+(?:a\s+)?(?:reminder|alarm)|mujhe|yaad\s+dila\s+do|yaad\s+dila|in\s+\d+\s*(?:min|minute|minutes|hour|hours|hr|hrs)|after\s+\d+\s*(?:min|minute|minutes|hour|hours)|at\s+\d{1,2}(:\d{2})?\s*(?:am|pm)?|tomorrow|kal|subah|shaam|raat|daily|every\s+day|weekly|every\s+week|to\s+|for\s+|laga\s+do)"""), "")
            .trim()
            .replace(Regex("""\s+"""), " ")
            .ifEmpty { if (isAlarm) "JARVIS Alarm" else "JARVIS Reminder" }

        return ParsedCommand.CreateReminder(
            title = title,
            triggerAtMillis = triggerAt,
            repeatInterval = repeat,
            isAlarm = isAlarm
        )
    }

    private fun extractPercent(text: String): Int? {
        // Speech recognition commonly expands "%" to the spoken word "percent".
        // Accept both forms (including the spaced "per cent") for volume,
        // brightness and flashlight commands.
        val match = Regex(
            """\b(\d{1,3})\s*(?:%|percent(?:age)?\b|per\s+cent\b)""",
            RegexOption.IGNORE_CASE
        ).find(text)
            ?: Regex("""(?:to|set)\s+(\d{1,3})\b""", RegexOption.IGNORE_CASE).find(text)
        return match?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(0, 100)
    }

    private fun extractRelativeMinutes(text: String): Long? {
        Regex("""(?:in|after)\s+(\d{1,3})\s*(?:min|mins|minute|minutes)""").find(text)?.let {
            return it.groupValues[1].toLongOrNull()
        }
        Regex("""(\d{1,3})\s*(?:min|mins|minute|minutes)\s*(?:baad|mein)""").find(text)?.let {
            return it.groupValues[1].toLongOrNull()
        }
        Regex("""(?:in|after)\s+(\d{1,2})\s*(?:hour|hours|hr|hrs)""").find(text)?.let {
            return it.groupValues[1].toLongOrNull()?.times(60L)
        }
        Regex("""(\d{1,2})\s*(?:ghante|ghanta)\s*(?:baad|mein)""").find(text)?.let {
            return it.groupValues[1].toLongOrNull()?.times(60L)
        }
        return null
    }

    private fun extractClockTime(text: String): Pair<Int, Int>? {
        val match = Regex("""\b(\d{1,2})(?::(\d{2}))?\s*(am|pm|baje)?\b""").find(text) ?: return null
        val rawHour = match.groupValues[1].toIntOrNull() ?: return null
        val minute = match.groupValues[2].toIntOrNull() ?: 0
        val suffix = match.groupValues[3]
        if (suffix.isEmpty() && match.groupValues[2].isEmpty()) return null
        if (rawHour !in 0..23 || minute !in 0..59) return null

        var hour = rawHour
        when {
            suffix == "pm" && hour in 1..11 -> hour += 12
            suffix == "am" && hour == 12 -> hour = 0
            (matchesAny(text, listOf("shaam", "evening", "raat", "night")) && hour in 1..11) -> hour += 12
        }
        return hour to minute
    }

    private fun computeClockTimeMillis(hour: Int, minute: Int, text: String, nowMillis: Long): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (matchesAny(text, listOf("tomorrow", "kal")) && cal.timeInMillis <= nowMillis) {
            cal.add(Calendar.DAY_OF_YEAR, 1)
        } else if (matchesAny(text, listOf("tomorrow", "kal"))) {
            val nowCal = Calendar.getInstance().apply { timeInMillis = nowMillis }
            if (cal.get(Calendar.DAY_OF_YEAR) == nowCal.get(Calendar.DAY_OF_YEAR)) {
                cal.add(Calendar.DAY_OF_YEAR, 1)
            }
        } else if (cal.timeInMillis <= nowMillis) {
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        return cal.timeInMillis
    }

    private fun computeFutureTimeMillis(text: String, nowMillis: Long, defaultOffsetMinutes: Int): Long {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        return when {
            matchesAny(text, listOf("kal subah", "tomorrow morning")) -> {
                cal.add(Calendar.DAY_OF_YEAR, 1)
                cal.set(Calendar.HOUR_OF_DAY, 7)
                cal.set(Calendar.MINUTE, 0)
                cal.set(Calendar.SECOND, 0)
                cal.timeInMillis
            }
            matchesAny(text, listOf("kal", "tomorrow")) -> {
                cal.add(Calendar.DAY_OF_YEAR, 1)
                cal.set(Calendar.HOUR_OF_DAY, 9)
                cal.set(Calendar.MINUTE, 0)
                cal.set(Calendar.SECOND, 0)
                cal.timeInMillis
            }
            else -> nowMillis + defaultOffsetMinutes * 60_000L
        }
    }

    private fun matchesAny(text: String, phrases: List<String>): Boolean =
        phrases.any { text.contains(it) }
}
