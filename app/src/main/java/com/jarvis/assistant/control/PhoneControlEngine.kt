package com.jarvis.assistant.control

import android.Manifest
import android.app.NotificationManager
import android.app.SearchManager
import android.content.ClipData
import android.content.ContentUris
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import com.jarvis.assistant.data.model.ContactMatch
import com.jarvis.assistant.data.model.DeviceInfo
import com.jarvis.assistant.data.model.InstalledAppInfo
import com.jarvis.assistant.data.model.PendingConfirmation
import com.jarvis.assistant.data.model.PhoneActionResult
import com.jarvis.assistant.domain.AppNameMatcher
import com.jarvis.assistant.domain.MediaAction
import com.jarvis.assistant.domain.SystemSettingType
import com.jarvis.assistant.domain.YouTubeActionMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

class PhoneControlEngine(private val context: Context) {

    private val cameraManager: CameraManager? =
        context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
    private val audioManager: AudioManager? =
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private var cachedTorchCameraId: String? = null
    private var maxTorchLevel: Int = 1
    var isFlashlightOn: Boolean = false
        private set

    init {
        findTorchCamera()
    }

    private fun findTorchCamera() {
        val manager = cameraManager ?: return
        try {
            for (id in manager.cameraIdList) {
                val chars = manager.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                if (hasFlash) {
                    cachedTorchCameraId = id
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        maxTorchLevel = chars.get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL) ?: 1
                    }
                    break
                }
            }
        } catch (_: Exception) {
            cachedTorchCameraId = null
        }
    }

    fun supportsTorchBrightness(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && maxTorchLevel > 1

    fun setFlashlight(enabled: Boolean, brightnessPercent: Int? = null): PhoneActionResult {
        val manager = cameraManager ?: return PhoneActionResult.Failed("Camera service is unavailable on this device.")
        if (cachedTorchCameraId == null) findTorchCamera()
        val cameraId = cachedTorchCameraId
            ?: return PhoneActionResult.Failed("No flashlight hardware detected on this device.")

        return try {
            if (enabled && brightnessPercent != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && maxTorchLevel > 1) {
                val level = ((brightnessPercent.coerceIn(1, 100) / 100f) * maxTorchLevel)
                    .roundToInt()
                    .coerceIn(1, maxTorchLevel)
                manager.turnOnTorchWithStrengthLevel(cameraId, level)
                isFlashlightOn = true
                PhoneActionResult.Success("Flashlight turned ON at ${brightnessPercent.coerceIn(1, 100)}% brightness.")
            } else {
                manager.setTorchMode(cameraId, enabled)
                isFlashlightOn = enabled
                val note = if (enabled && brightnessPercent != null && !supportsTorchBrightness()) {
                    " (Brightness control isn't supported on this hardware.)"
                } else ""
                PhoneActionResult.Success(
                    if (enabled) "Flashlight turned ON.$note" else "Flashlight turned OFF."
                )
            }
        } catch (e: Exception) {
            PhoneActionResult.Failed("Could not change flashlight: ${e.localizedMessage ?: "Camera unavailable or busy."}")
        }
    }

    fun getMediaVolumePercent(): Int {
        val manager = audioManager ?: return 0
        val max = manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val current = manager.getStreamVolume(AudioManager.STREAM_MUSIC)
        return ((current.toFloat() / max) * 100).roundToInt().coerceIn(0, 100)
    }

    fun setMediaVolumePercent(percent: Int): PhoneActionResult {
        val manager = audioManager ?: return PhoneActionResult.Failed("Audio service unavailable.")
        val clamped = percent.coerceIn(0, 100)
        return try {
            val max = manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val target = ((clamped / 100f) * max).roundToInt().coerceIn(0, max)
            manager.setStreamVolume(AudioManager.STREAM_MUSIC, target, AudioManager.FLAG_SHOW_UI)
            val actual = getMediaVolumePercent()
            PhoneActionResult.Success("Media volume set to $actual%.")
        } catch (e: SecurityException) {
            PhoneActionResult.Failed("Do Not Disturb or system policy blocked volume change.")
        } catch (e: Exception) {
            PhoneActionResult.Failed("Could not adjust volume: ${e.localizedMessage ?: "Unknown error"}")
        }
    }

    fun adjustMediaVolumeBy(deltaSteps: Int): PhoneActionResult {
        val manager = audioManager ?: return PhoneActionResult.Failed("Audio service unavailable.")
        return try {
            val max = manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val current = manager.getStreamVolume(AudioManager.STREAM_MUSIC)
            val next = (current + deltaSteps).coerceIn(0, max)
            manager.setStreamVolume(AudioManager.STREAM_MUSIC, next, AudioManager.FLAG_SHOW_UI)
            PhoneActionResult.Success("Media volume adjusted to ${getMediaVolumePercent()}%.")
        } catch (e: Exception) {
            PhoneActionResult.Failed("Could not adjust volume: ${e.localizedMessage ?: "Unknown error"}")
        }
    }

    fun canWriteSystemSettings(): Boolean = Settings.System.canWrite(context)

    fun setScreenBrightness(percent: Int): PhoneActionResult {
        if (!canWriteSystemSettings()) {
            val intent = Intent(
                Settings.ACTION_MANAGE_WRITE_SETTINGS,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivitySafe(intent)
            return PhoneActionResult.NeedsPermission(
                Manifest.permission.WRITE_SETTINGS,
                "Grant 'Modify system settings' permission in the screen that opened to adjust brightness."
            )
        }
        return try {
            val clamped = percent.coerceIn(5, 100)
            val value = ((clamped / 100f) * 255).roundToInt().coerceIn(10, 255)
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            )
            Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, value)
            PhoneActionResult.Success("Screen brightness set to $clamped%.")
        } catch (e: Exception) {
            PhoneActionResult.Failed("Could not update screen brightness: ${e.localizedMessage ?: "Permission denied"}")
        }
    }

    /**
     * Wi-Fi and Bluetooth: Android 10 and later do not let apps switch these on or off, so JARVIS
     * opens the system panel (or the settings page on older devices) and says so.
     */
    private fun openRadioPanel(type: SystemSettingType): PhoneActionResult {
        val (intent, label) = if (type == SystemSettingType.WIFI) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                Intent(Settings.Panel.ACTION_WIFI) to "Wi-Fi panel"
            } else {
                Intent(Settings.ACTION_WIFI_SETTINGS) to "Wi-Fi settings"
            }
        } else {
            Intent(Settings.ACTION_BLUETOOTH_SETTINGS) to "Bluetooth settings"
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val opened = startActivitySafe(intent) || tryStartDirect(intent)
        val limitation = " Android 10 and later do not let apps turn Wi-Fi or Bluetooth on or off, so switch it there."
        return if (opened) {
            PhoneActionResult.Success("Opened $label.$limitation")
        } else {
            PhoneActionResult.Failed("Could not open $label on this device.$limitation")
        }
    }

    fun openSetting(type: SystemSettingType): PhoneActionResult {
        if (type == SystemSettingType.APP_INFO) {
            return openAppSettings()
        }
        if (type == SystemSettingType.WIFI || type == SystemSettingType.BLUETOOTH) {
            return openRadioPanel(type)
        }
        val (action, label) = when (type) {
            SystemSettingType.WIFI -> Settings.ACTION_WIFI_SETTINGS to "Wi-Fi settings"
            SystemSettingType.BLUETOOTH -> Settings.ACTION_BLUETOOTH_SETTINGS to "Bluetooth settings"
            SystemSettingType.SOUND -> Settings.ACTION_SOUND_SETTINGS to "Sound settings"
            SystemSettingType.LOCATION -> Settings.ACTION_LOCATION_SOURCE_SETTINGS to "Location settings"
            SystemSettingType.DISPLAY -> Settings.ACTION_DISPLAY_SETTINGS to "Display settings"
            SystemSettingType.HOTSPOT -> Settings.ACTION_WIRELESS_SETTINGS to "Hotspot & Network settings"
            SystemSettingType.MOBILE_DATA -> Settings.ACTION_DATA_ROAMING_SETTINGS to "Mobile Data settings"
            SystemSettingType.AIRPLANE -> Settings.ACTION_AIRPLANE_MODE_SETTINGS to "Airplane Mode settings"
            SystemSettingType.DND -> Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS to "Do Not Disturb settings"
            SystemSettingType.CAMERA -> {
                val camPkg = resolveDefaultCameraPackage()
                if (camPkg != null) {
                    val camDetails = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$camPkg"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    if (startActivitySafe(camDetails) || tryStartDirect(camDetails)) {
                        return PhoneActionResult.Success("Opened Camera app settings & permissions.")
                    }
                }
                Settings.ACTION_PRIVACY_SETTINGS to "Camera & Privacy settings"
            }
            SystemSettingType.PRIVACY -> Settings.ACTION_PRIVACY_SETTINGS to "Privacy settings"
            SystemSettingType.BATTERY -> Intent.ACTION_POWER_USAGE_SUMMARY to "Battery settings"
            SystemSettingType.STORAGE -> Settings.ACTION_INTERNAL_STORAGE_SETTINGS to "Storage settings"
            SystemSettingType.NOTIFICATIONS -> Settings.ACTION_APP_NOTIFICATION_SETTINGS to "Notification settings"
            SystemSettingType.ACCESSIBILITY -> Settings.ACTION_ACCESSIBILITY_SETTINGS to "Accessibility settings"
            SystemSettingType.DEVELOPER -> Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS to "Developer options"
            SystemSettingType.APP_INFO,
            SystemSettingType.GENERAL -> Settings.ACTION_SETTINGS to "Android settings"
        }
        val primaryIntent = Intent(action).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (type == SystemSettingType.NOTIFICATIONS && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
        }
        val fallbackIntent = Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val opened = startActivitySafe(primaryIntent) ||
            tryStartDirect(primaryIntent) ||
            startActivitySafe(fallbackIntent) ||
            tryStartDirect(fallbackIntent)
        return if (opened) {
            PhoneActionResult.Success("Opened $label.")
        } else {
            PhoneActionResult.Failed("Could not open $label on this device.")
        }
    }

    private fun resolveDefaultCameraPackage(): String? = try {
        val camIntent = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
        context.packageManager.resolveActivity(camIntent, PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.packageName
    } catch (_: Exception) {
        null
    }

    private fun tryStartDirect(intent: Intent): Boolean = try {
        context.startActivity(intent)
        true
    } catch (_: Exception) {
        false
    }

    fun openAppSettings(): PhoneActionResult {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}")
        )
        return if (startActivitySafe(intent)) {
            PhoneActionResult.Success("Opened JARVIS App Settings so you can manage permissions.")
        } else {
            openSetting(SystemSettingType.GENERAL)
        }
    }

    fun openCamera(): PhoneActionResult {
        val intent = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
        return if (startActivitySafe(intent)) {
            PhoneActionResult.Success("Camera launched.")
        } else {
            PhoneActionResult.Failed("No camera app found on this device.")
        }
    }

    fun openGallery(): PhoneActionResult {
        val viewIntent = Intent(Intent.ACTION_VIEW).apply { type = "image/*" }
        val categoryIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_GALLERY)
        return if (startActivitySafe(viewIntent) || startActivitySafe(categoryIntent)) {
            PhoneActionResult.Success("Gallery opened.")
        } else {
            PhoneActionResult.Failed("No gallery app found on this device.")
        }
    }

    /** Finds the most recently modified media file whose name contains [query] and opens it. */
    fun findAndOpenFile(query: String): PhoneActionResult {
        val hasMediaAccess = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        }
        if (!hasMediaAccess) {
            return PhoneActionResult.Failed("File dhoondhne ke liye Photos/Videos ki permission do (Settings → Apps → JARVIS → Permissions).")
        }
        return try {
            val collection = MediaStore.Files.getContentUri("external")
            val projection = arrayOf(
                MediaStore.Files.FileColumns._ID,
                MediaStore.Files.FileColumns.DISPLAY_NAME,
                MediaStore.Files.FileColumns.MIME_TYPE
            )
            val selection = "${MediaStore.Files.FileColumns.DISPLAY_NAME} LIKE ?"
            val args = arrayOf("%$query%")
            val order = "${MediaStore.Files.FileColumns.DATE_MODIFIED} DESC"
            val cursor = context.contentResolver.query(collection, projection, selection, args, order)
                ?: return PhoneActionResult.Failed("File search abhi available nahi.")
            cursor.use {
                if (!it.moveToFirst()) {
                    return PhoneActionResult.Failed("\"$query\" naam ki koi file nahi mili.")
                }
                val id = it.getLong(it.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID))
                val name = it.getString(it.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DISPLAY_NAME))
                val mime = it.getString(it.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MIME_TYPE)) ?: "*/*"
                val fileUri = ContentUris.withAppendedId(collection, id)
                val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(fileUri, mime)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                if (startActivitySafe(viewIntent)) {
                    PhoneActionResult.Success("$name khol di.")
                } else {
                    PhoneActionResult.Failed("\"$name\" kholne wali app nahi mili.")
                }
            }
        } catch (_: Exception) {
            PhoneActionResult.Failed("File search mein masla aaya.")
        }
    }

    fun vibratePhone(durationMs: Long = 350L): PhoneActionResult {
        return try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            } ?: return PhoneActionResult.Failed("Vibrator service unavailable on this device.")

            if (!vibrator.hasVibrator()) {
                return PhoneActionResult.Failed("This device does not have vibration hardware.")
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(durationMs)
            }
            PhoneActionResult.Success("Vibrated phone.")
        } catch (e: Exception) {
            PhoneActionResult.Failed("Could not vibrate phone: ${e.localizedMessage ?: "Unavailable"}")
        }
    }

    fun getTimeAndDateMessage(): String {
        val now = Date()
        val time = SimpleDateFormat("h:mm a", Locale.getDefault()).format(now)
        val date = SimpleDateFormat("EEEE, d MMMM yyyy", Locale.getDefault()).format(now)
        return "It is $time on $date."
    }

    fun copyToClipboard(text: String): PhoneActionResult {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: return PhoneActionResult.Failed("Clipboard service unavailable.")
        return try {
            clipboard.setPrimaryClip(ClipData.newPlainText("JARVIS", text))
            PhoneActionResult.Success("Copied to clipboard: \"$text\"")
        } catch (e: Exception) {
            PhoneActionResult.Failed("Could not copy to clipboard: ${e.localizedMessage ?: "Error"}")
        }
    }

    fun readClipboard(): PhoneActionResult {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: return PhoneActionResult.Failed("Clipboard service unavailable.")
        return try {
            val clipText = clipboard.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty()
            if (clipText.isEmpty()) {
                PhoneActionResult.Success("Your clipboard is currently empty.")
            } else {
                PhoneActionResult.Success("Clipboard content: \"$clipText\"")
            }
        } catch (e: Exception) {
            PhoneActionResult.Failed("Android restricted reading clipboard right now. Open JARVIS in foreground and try again.")
        }
    }

    fun setRingerMode(mode: String): PhoneActionResult {
        val manager = audioManager ?: return PhoneActionResult.Failed("Audio service unavailable.")
        val targetMode = when (mode.lowercase()) {
            "silent" -> AudioManager.RINGER_MODE_SILENT
            "vibrate" -> AudioManager.RINGER_MODE_VIBRATE
            else -> AudioManager.RINGER_MODE_NORMAL
        }
        val label = when (targetMode) {
            AudioManager.RINGER_MODE_SILENT -> "Silent"
            AudioManager.RINGER_MODE_VIBRATE -> "Vibrate"
            else -> "Normal ring"
        }
        return try {
            if (targetMode == AudioManager.RINGER_MODE_SILENT && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                if (nm != null && !nm.isNotificationPolicyAccessGranted) {
                    startActivitySafe(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
                    return PhoneActionResult.Failed("Grant Do Not Disturb access in the screen that opened to switch to Silent mode.")
                }
            }
            manager.ringerMode = targetMode
            PhoneActionResult.Success("Ringer mode set to $label.")
        } catch (_: SecurityException) {
            startActivitySafe(Intent(Settings.ACTION_SOUND_SETTINGS))
            PhoneActionResult.Failed("Android blocked changing ringer mode directly. Opened Sound settings instead.")
        } catch (e: Exception) {
            PhoneActionResult.Failed("Could not change ringer mode: ${e.localizedMessage ?: "Error"}")
        }
    }

    fun openMaps(query: String): PhoneActionResult {
        val clean = query.trim()
        val uri = if (clean.isNotEmpty()) {
            Uri.parse("geo:0,0?q=${Uri.encode(clean)}")
        } else {
            Uri.parse("geo:0,0")
        }
        val geoIntent = Intent(Intent.ACTION_VIEW, uri)
        if (startActivitySafe(geoIntent)) {
            return PhoneActionResult.Success(
                if (clean.isNotEmpty()) "Opened Maps for \"$clean\"." else "Opened Maps."
            )
        }
        val webUrl = if (clean.isNotEmpty()) {
            "https://www.google.com/maps/search/?api=1&query=${Uri.encode(clean)}"
        } else {
            "https://maps.google.com"
        }
        return if (startActivitySafe(Intent(Intent.ACTION_VIEW, Uri.parse(webUrl)))) {
            PhoneActionResult.Success(
                if (clean.isNotEmpty()) "Opened Google Maps in your browser for \"$clean\"." else "Opened Google Maps in your browser."
            )
        } else {
            PhoneActionResult.Failed("No Maps app or browser could open this location.")
        }
    }

    fun webSearch(query: String): PhoneActionResult {
        val clean = query.trim()
        if (clean.isEmpty()) return PhoneActionResult.Failed("Please tell me what to search on Google.")
        val webSearchIntent = Intent(Intent.ACTION_WEB_SEARCH).apply {
            putExtra(SearchManager.QUERY, clean)
        }
        val browserSearchIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://www.google.com/search?q=${Uri.encode(clean)}")
        )
        return if (startActivitySafe(webSearchIntent) || startActivitySafe(browserSearchIntent)) {
            PhoneActionResult.Success("Opened Google search results for \"$clean\".")
        } else {
            PhoneActionResult.Failed("No browser or search app available.")
        }
    }

    /**
     * Opens Google Chrome directly on a Google results page for [query]. If Chrome is not installed,
     * falls back to the normal web search. Opening the page is checked; the results themselves are not.
     */
    fun openChromeSearch(query: String): PhoneActionResult {
        val clean = query.trim()
        if (clean.isEmpty()) return PhoneActionResult.Failed("Tell me what to search for in Chrome.")
        val chromeIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://www.google.com/search?q=${Uri.encode(clean)}")
        ).apply {
            setPackage(CHROME_PACKAGE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (startActivitySafe(chromeIntent)) {
            return PhoneActionResult.Success("Opened Chrome and searched Google for \"$clean\". The results page is not checked.")
        }
        return when (val fallback = webSearch(clean)) {
            is PhoneActionResult.Success ->
                PhoneActionResult.Success("Chrome is not available on this phone, so ${fallback.message.replaceFirstChar { it.lowercase() }}")
            else -> fallback
        }
    }

    fun openCalculator(): PhoneActionResult {
        val calcIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALCULATOR)
        return if (startActivitySafe(calcIntent)) {
            PhoneActionResult.Success("Opened Calculator.")
        } else {
            launchAppByQuery("Calculator")
        }
    }

    fun openDialer(number: String = ""): PhoneActionResult {
        val uri = if (number.isNotBlank()) Uri.parse("tel:${Uri.encode(number)}") else null
        val intent = Intent(Intent.ACTION_DIAL, uri)
        return if (startActivitySafe(intent)) {
            PhoneActionResult.Success(if (number.isNotBlank()) "Dialer opened for $number." else "Dialer opened.")
        } else {
            PhoneActionResult.Failed("No phone dialer app available on this device.")
        }
    }

    fun prepareConfirmedCall(target: String): PhoneActionResult {
        val cleanedNumber = target.filter { it.isDigit() || it == '+' }
        if (cleanedNumber.length >= 3 && target.all { it.isDigit() || it in "+- ()" }) {
            return PhoneActionResult.RequiresConfirmation(
                PendingConfirmation.PhoneCall(contactLabel = target, phoneNumber = cleanedNumber)
            )
        }
        val resolved = resolveContactNumber(target)
        return if (resolved != null) {
            PhoneActionResult.RequiresConfirmation(
                PendingConfirmation.PhoneCall(contactLabel = resolved.first, phoneNumber = resolved.second)
            )
        } else if (!hasPermission(Manifest.permission.READ_CONTACTS)) {
            PhoneActionResult.NeedsPermission(
                Manifest.permission.READ_CONTACTS,
                "Grant Contacts permission so JARVIS can look up \"$target\", or provide the phone number."
            )
        } else {
            PhoneActionResult.Failed("Could not find a contact matching \"$target\".")
        }
    }

    fun executeConfirmedCall(phoneNumber: String): PhoneActionResult {
        if (!hasPermission(Manifest.permission.CALL_PHONE)) {
            openDialer(phoneNumber)
            return PhoneActionResult.NeedsPermission(
                Manifest.permission.CALL_PHONE,
                "Phone call permission isn't granted, so I opened the dialer with $phoneNumber instead."
            )
        }
        val intent = Intent(Intent.ACTION_CALL, Uri.parse("tel:${Uri.encode(phoneNumber)}"))
        return if (startActivitySafe(intent)) {
            PhoneActionResult.Success("Calling $phoneNumber.")
        } else {
            PhoneActionResult.Failed("Unable to start the call on this device.")
        }
    }

    fun prepareSmsConfirmation(recipient: String, message: String): PhoneActionResult {
        val isNumber = recipient.all { it.isDigit() || it in "+- ()" } && recipient.count { it.isDigit() } >= 3
        val resolved = if (isNumber) recipient to recipient.filter { it.isDigit() || it == '+' }
        else resolveContactNumber(recipient)

        return PhoneActionResult.RequiresConfirmation(
            PendingConfirmation.PrepareSms(
                recipientLabel = resolved?.first ?: recipient,
                phoneNumber = resolved?.second.orEmpty(),
                messageBody = message
            )
        )
    }

    fun findWhatsAppPackage(): String? {
        val pm = context.packageManager
        val candidates = listOf("com.whatsapp", "com.whatsapp.w4b")
        return candidates.firstOrNull { pkg -> isPackageVisibleAndInstalled(pm, pkg) }
    }

    private fun isPackageVisibleAndInstalled(pm: PackageManager, pkg: String): Boolean {
        return try {
            if (pm.getLaunchIntentForPackage(pkg) != null) return true
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(pkg, 0)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun isWhatsAppInstalled(): Boolean = findWhatsAppPackage() != null

    fun prepareWhatsAppConfirmation(recipient: String, message: String): PhoneActionResult {
        if (!isWhatsAppInstalled()) {
            return PhoneActionResult.Failed(
                "WhatsApp is not installed on this device. Please install WhatsApp or WhatsApp Business first."
            )
        }

        val cleanedRecipient = recipient.trim()
        val trimmedMessage = message.trim()

        // Recipient-less draft: let the user pick the contact directly inside WhatsApp with text prefilled.
        if (cleanedRecipient.isEmpty()) {
            if (trimmedMessage.isEmpty()) {
                return PhoneActionResult.Failed(
                    "Please say who you want to message on WhatsApp or dictate the message text."
                )
            }
            return PhoneActionResult.RequiresConfirmation(
                PendingConfirmation.SendWhatsApp(
                    recipientLabel = "Choose contact in WhatsApp",
                    phoneNumber = "",
                    messageBody = trimmedMessage
                )
            )
        }

        val isPhoneInput = cleanedRecipient.all { it.isDigit() || it in "+- ()" } &&
            cleanedRecipient.count { it.isDigit() } >= 7

        if (isPhoneInput) {
            val normalized = normalizePhoneForWhatsApp(cleanedRecipient)
            if (!isValidWhatsAppNumber(normalized)) {
                return PhoneActionResult.Failed(
                    "The phone number \"$cleanedRecipient\" looks invalid. Please provide 7 to 15 digits with country code."
                )
            }
            return PhoneActionResult.RequiresConfirmation(
                PendingConfirmation.SendWhatsApp(
                    recipientLabel = cleanedRecipient,
                    phoneNumber = normalized,
                    messageBody = trimmedMessage
                )
            )
        }

        if (!hasPermission(Manifest.permission.READ_CONTACTS)) {
            return PhoneActionResult.NeedsPermission(
                Manifest.permission.READ_CONTACTS,
                "Contacts permission is needed to find \"$cleanedRecipient\" for WhatsApp. Please allow Contacts permission or say the phone number."
            )
        }

        val matches = resolveContactMatches(cleanedRecipient)
        return when (val resolution = selectContactResolution(matches, cleanedRecipient)) {
            is ContactResolution.Single -> {
                val match = resolution.contact
                if (!isValidWhatsAppNumber(match.normalizedPhone)) {
                    PhoneActionResult.Failed(
                        "The saved number for ${match.displayName} (${match.phoneNumber}) looks invalid for WhatsApp."
                    )
                } else {
                    PhoneActionResult.RequiresConfirmation(
                        PendingConfirmation.SendWhatsApp(
                            recipientLabel = match.displayName,
                            phoneNumber = match.normalizedPhone,
                            messageBody = trimmedMessage
                        )
                    )
                }
            }
            is ContactResolution.Multiple -> {
                PhoneActionResult.RequiresConfirmation(
                    PendingConfirmation.SelectWhatsAppContact(
                        query = cleanedRecipient,
                        matches = resolution.contacts,
                        messageBody = trimmedMessage
                    )
                )
            }
            ContactResolution.None -> {
                PhoneActionResult.Failed(
                    "I couldn't find a contact named \"$cleanedRecipient\" with a phone number. Check the name or say the phone number directly."
                )
            }
        }
    }

    fun executeOpenWhatsAppChat(
        recipientLabel: String,
        rawPhoneNumber: String,
        messageBody: String
    ): PhoneActionResult {
        val waPackage = findWhatsAppPackage()
            ?: return PhoneActionResult.Failed(
                "WhatsApp is not installed on this device. Nothing was sent."
            )

        val trimmedMsg = messageBody.trim()

        // Recipient-less flow: open WhatsApp's contact picker with the drafted message prefilled.
        if (rawPhoneNumber.isBlank()) {
            if (trimmedMsg.isEmpty()) {
                return PhoneActionResult.Failed("No message text was provided to draft in WhatsApp. Nothing was sent.")
            }
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, trimmedMsg)
                setPackage(waPackage)
            }
            return if (startActivitySafe(sendIntent)) {
                PhoneActionResult.Success(
                    "Opened WhatsApp with your drafted message ready. Choose a contact, review it, and press Send — JARVIS has not sent it automatically."
                )
            } else {
                PhoneActionResult.Failed(
                    "Android could not open WhatsApp compose screen. Nothing was sent."
                )
            }
        }

        val digits = normalizePhoneForWhatsApp(rawPhoneNumber)
        if (!isValidWhatsAppNumber(digits)) {
            return PhoneActionResult.Failed(
                "Please provide a valid phone number (7 to 15 digits with country code, e.g. 923001234567) for $recipientLabel. Nothing was sent."
            )
        }

        val encodedPhone = Uri.encode(digits)
        val encodedMsg = Uri.encode(trimmedMsg)

        val webUrl = buildString {
            append("https://api.whatsapp.com/send?phone=").append(encodedPhone)
            if (trimmedMsg.isNotEmpty()) append("&text=").append(encodedMsg)
        }
        val schemeUrl = buildString {
            append("whatsapp://send?phone=").append(encodedPhone)
            if (trimmedMsg.isNotEmpty()) append("&text=").append(encodedMsg)
        }

        val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse(webUrl)).apply {
            setPackage(waPackage)
        }
        val schemeIntent = Intent(Intent.ACTION_VIEW, Uri.parse(schemeUrl)).apply {
            setPackage(waPackage)
        }

        val opened = startActivitySafe(webIntent) || startActivitySafe(schemeIntent)
        if (opened) {
            val statusDetail = if (trimmedMsg.isNotEmpty()) {
                "with your drafted message prefilled"
            } else {
                "ready for your message"
            }
            return PhoneActionResult.Success(
                "Opened WhatsApp chat for $recipientLabel (+$digits) $statusDetail. Please review and press Send in WhatsApp — JARVIS has not sent it automatically."
            )
        }

        // Fallback for OEM Android builds that block deep-link resolution to WhatsApp
        if (trimmedMsg.isNotEmpty()) {
            val fallbackSend = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, trimmedMsg)
                setPackage(waPackage)
            }
            if (startActivitySafe(fallbackSend)) {
                return PhoneActionResult.Success(
                    "Direct chat link was blocked by Android, so I opened WhatsApp with your drafted message ready. Select $recipientLabel, review it, and press Send — JARVIS has not sent it automatically."
                )
            }
        }
        return PhoneActionResult.Failed(
            "Android could not open the WhatsApp chat for $recipientLabel. Please make sure WhatsApp is enabled and try again. Nothing was sent."
        )
    }

    /**
     * Blocking network call: must run off the main thread. Finds the first video ID on the
     * YouTube results page for [query], so a "play <song>" request can open that exact video.
     * Returns null on any failure, and the caller falls back to the search flow.
     */
    fun resolveFirstYouTubeVideoId(query: String): String? {
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) return null
        return try {
            val url = java.net.URL("https://www.youtube.com/results?search_query=${Uri.encode(cleanQuery)}")
            val connection = (url.openConnection() as java.net.HttpURLConnection).apply {
                connectTimeout = 6_000
                readTimeout = 6_000
                setRequestProperty(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36"
                )
                setRequestProperty("Accept-Language", "en-US,en;q=0.9")
            }
            val html = try {
                connection.inputStream.bufferedReader().use { it.readText() }
            } finally {
                connection.disconnect()
            }
            VIDEO_ID_IN_RESULTS_PAGE.find(html)?.groupValues?.getOrNull(1)
                ?.takeIf { SAFE_YOUTUBE_VIDEO_ID.matches(it) }
        } catch (_: Exception) {
            null
        }
    }

    fun openYouTube(
        query: String? = null,
        mode: YouTubeActionMode = YouTubeActionMode.PLAY_VIDEO,
        videoId: String? = null
    ): PhoneActionResult {
        val cleanQuery = query?.trim().orEmpty()
        val safeVideoId = videoId?.trim()?.takeIf { SAFE_YOUTUBE_VIDEO_ID.matches(it) }
        val ytPackage = listOf(
            "com.google.android.youtube",
            "com.google.android.apps.youtube.music",
            "app.revanced.android.youtube",
            "com.vanced.android.youtube"
        ).firstOrNull { isPackageVisibleAndInstalled(context.packageManager, it) }
        val isOnline = getNetworkStatus().second

        if (mode == YouTubeActionMode.OPEN) {
            if (ytPackage != null) {
                val launch = context.packageManager.getLaunchIntentForPackage(ytPackage)
                if (launch != null && (startActivitySafe(launch) || tryStartDirect(launch))) {
                    return PhoneActionResult.Success("Opened YouTube.")
                }
                val directMain = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com")).apply {
                    setPackage(ytPackage)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (startActivitySafe(directMain) || tryStartDirect(directMain)) {
                    return PhoneActionResult.Success("Opened YouTube.")
                }
            }
            val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return if (startActivitySafe(webIntent) || tryStartDirect(webIntent)) {
                PhoneActionResult.Success("YouTube app isn't installed, so I opened YouTube in your browser.")
            } else {
                PhoneActionResult.Failed("YouTube is not installed and no browser could open it.")
            }
        }

        if (cleanQuery.isEmpty() && safeVideoId == null) {
            return PhoneActionResult.Failed(
                if (mode == YouTubeActionMode.SEARCH) {
                    "Please tell me what you want to search for on YouTube."
                } else {
                    "Which video would you like to play? Please say the video title or share a YouTube link."
                }
            )
        }

        // Direct verified video launch when an exact YouTube video ID is available.
        if (safeVideoId != null) {
            val offlineNote = if (!isOnline) " (Note: your device appears offline, so the video may not load.)" else ""
            val watchUrl = "https://www.youtube.com/watch?v=${Uri.encode(safeVideoId)}"
            if (ytPackage != null) {
                val vndIntent = Intent(Intent.ACTION_VIEW, Uri.parse("vnd.youtube:$safeVideoId")).apply {
                    setPackage(ytPackage)
                }
                if (startActivitySafe(vndIntent)) {
                    return PhoneActionResult.Success("Launched YouTube video ($safeVideoId).$offlineNote")
                }
                val targetedWatchIntent = Intent(Intent.ACTION_VIEW, Uri.parse(watchUrl)).apply {
                    setPackage(ytPackage)
                }
                if (startActivitySafe(targetedWatchIntent)) {
                    return PhoneActionResult.Success("Launched YouTube video ($safeVideoId).$offlineNote")
                }
            }
            val browserWatchIntent = Intent(Intent.ACTION_VIEW, Uri.parse(watchUrl))
            return if (startActivitySafe(browserWatchIntent)) {
                val appNote = if (ytPackage == null) " in your browser (YouTube app isn't installed)" else ""
                PhoneActionResult.Success("Launched YouTube video ($safeVideoId)$appNote.$offlineNote")
            } else {
                PhoneActionResult.Failed("Could not open YouTube or a browser to launch that video.")
            }
        }

        val searchUrl = "https://www.youtube.com/results?search_query=${Uri.encode(cleanQuery)}"
        val offlineNote = if (!isOnline) " (Note: your device appears offline, so results may not load.)" else ""
        val honestyPrefix = if (mode == YouTubeActionMode.PLAY_VIDEO) {
            "No exact video ID was matched, so I opened YouTube search results"
        } else {
            "Opened YouTube search results"
        }

        if (ytPackage != null) {
            // For PLAY_VIDEO requests, try Android's native MEDIA_PLAY_FROM_SEARCH intent first
            // so YouTube can auto-start the best matching song/video where supported.
            if (mode == YouTubeActionMode.PLAY_VIDEO) {
                val playFromSearchIntent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
                    setPackage(ytPackage)
                    putExtra(SearchManager.QUERY, cleanQuery)
                    putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
                }
                if (startActivitySafe(playFromSearchIntent)) {
                    return PhoneActionResult.Success(
                        "Opened YouTube to search and play \"$cleanQuery\" (if playback doesn't start automatically on this device, tap the top result).$offlineNote"
                    )
                }
            }

            val searchIntent = Intent(Intent.ACTION_SEARCH).apply {
                setPackage(ytPackage)
                putExtra(SearchManager.QUERY, cleanQuery)
            }
            if (startActivitySafe(searchIntent)) {
                return PhoneActionResult.Success(
                    "$honestyPrefix for \"$cleanQuery\". Tap a video to start playing.$offlineNote"
                )
            }

            val targetedWebIntent = Intent(Intent.ACTION_VIEW, Uri.parse(searchUrl)).apply {
                setPackage(ytPackage)
            }
            if (startActivitySafe(targetedWebIntent)) {
                return PhoneActionResult.Success(
                    "$honestyPrefix for \"$cleanQuery\". Tap a video to start playing.$offlineNote"
                )
            }
        }

        val fallbackIntent = Intent(Intent.ACTION_VIEW, Uri.parse(searchUrl))
        return if (startActivitySafe(fallbackIntent)) {
            val appNote = if (ytPackage == null) " in your browser (YouTube app isn't installed)" else ""
            PhoneActionResult.Success(
                "$honestyPrefix for \"$cleanQuery\"$appNote. Tap a video to start playing.$offlineNote"
            )
        } else {
            PhoneActionResult.Failed("Could not open YouTube or a browser to search for \"$cleanQuery\".")
        }
    }

    fun isIgnoringBatteryOptimizations(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager
            pm?.isIgnoringBatteryOptimizations(context.packageName) ?: false
        } else {
            true
        }
    }

    fun openBatteryOptimizationSettings(): PhoneActionResult {
        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        return if (startActivitySafe(intent)) {
            PhoneActionResult.Success("Opened Battery Optimization settings. Set JARVIS to 'Unrestricted' so Hands-Free wake word stays reliable.")
        } else {
            openSetting(SystemSettingType.GENERAL)
        }
    }

    fun executePreparedSms(phoneNumber: String, messageBody: String): PhoneActionResult {
        val uri = Uri.parse("smsto:${Uri.encode(phoneNumber)}")
        val intent = Intent(Intent.ACTION_SENDTO, uri).apply {
            putExtra("sms_body", messageBody)
        }
        return if (startActivitySafe(intent)) {
            PhoneActionResult.Success("SMS app opened with your drafted message. Please review and tap Send in your SMS app.")
        } else {
            PhoneActionResult.Failed("No SMS app available on this device.")
        }
    }

    fun openContacts(): PhoneActionResult {
        val intent = Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.CONTENT_URI)
        return if (startActivitySafe(intent)) {
            PhoneActionResult.Success("Contacts opened.")
        } else {
            PhoneActionResult.Failed("Could not open Contacts app.")
        }
    }

    fun setSystemAlarm(hour: Int, minute: Int, label: String): PhoneActionResult {
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour.coerceIn(0, 23))
            putExtra(AlarmClock.EXTRA_MINUTES, minute.coerceIn(0, 59))
            putExtra(AlarmClock.EXTRA_MESSAGE, label.ifBlank { "JARVIS Alarm" })
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        }
        return if (startActivitySafe(intent)) {
            val formatted = String.format("%02d:%02d", hour.coerceIn(0, 23), minute.coerceIn(0, 59))
            PhoneActionResult.Success("Opened Clock app to set alarm \"$label\" for $formatted.")
        } else {
            PhoneActionResult.Failed("No Clock app available to create an alarm.")
        }
    }

    fun executeCalendarEvent(title: String, startMillis: Long, endMillis: Long, description: String): PhoneActionResult {
        val intent = Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, title)
            putExtra(CalendarContract.Events.DESCRIPTION, description)
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMillis)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMillis)
        }
        return if (startActivitySafe(intent)) {
            PhoneActionResult.Success("Calendar opened with event \"$title\".")
        } else {
            PhoneActionResult.Failed("No Calendar app found on this device.")
        }
    }

    fun seekMedia(seconds: Int, forward: Boolean): PhoneActionResult {
        val manager = audioManager ?: return PhoneActionResult.Failed("Media controls are unavailable.")
        val keyCode = if (forward) KeyEvent.KEYCODE_MEDIA_FAST_FORWARD else KeyEvent.KEYCODE_MEDIA_REWIND
        return try {
            manager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            manager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
            val direction = if (forward) "forward" else "backward"
            PhoneActionResult.Success("Sent the requested $seconds-second $direction seek to the active media session. The exact jump length depends on the player; 10 seconds cannot be guaranteed.")
        } catch (_: Exception) {
            PhoneActionResult.Failed("The active player does not expose a seek command. Try its on-screen seek controls.")
        }
    }

    fun dispatchMediaAction(action: MediaAction): PhoneActionResult {
        val manager = audioManager ?: return PhoneActionResult.Failed("Audio service unavailable.")
        val keyCode = when (action) {
            MediaAction.PLAY_PAUSE -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            MediaAction.NEXT -> KeyEvent.KEYCODE_MEDIA_NEXT
            MediaAction.PREVIOUS -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
        }
        return try {
            manager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            manager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
            val label = when (action) {
                MediaAction.PLAY_PAUSE -> "Play/Pause"
                MediaAction.NEXT -> "Next track"
                MediaAction.PREVIOUS -> "Previous track"
            }
            PhoneActionResult.Success("Sent media command: $label.")
        } catch (e: Exception) {
            PhoneActionResult.Failed("Could not send media command: ${e.localizedMessage ?: "Unsupported"}")
        }
    }

    fun shareText(text: String): PhoneActionResult {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        val chooser = Intent.createChooser(sendIntent, "Share via JARVIS")
        return if (startActivitySafe(chooser)) {
            PhoneActionResult.Success("Share menu opened.")
        } else {
            PhoneActionResult.Failed("Unable to open share menu.")
        }
    }

    fun getInstalledApps(): List<InstalledAppInfo> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return try {
            val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(intent, 0)
            }
            resolveInfos
                .mapNotNull { info ->
                    val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                    if (pkg == context.packageName) return@mapNotNull null
                    val label = info.loadLabel(pm)?.toString()?.trim().orEmpty()
                    if (label.isEmpty()) return@mapNotNull null
                    InstalledAppInfo(label = label, packageName = pkg)
                }
                .distinctBy { it.packageName }
                .sortedBy { it.label.lowercase() }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun launchAppByQuery(query: String): PhoneActionResult {
        val cleanQuery = query.trim().trimEnd('.', '?', '!', ',', '،', '।', ';', ':').trim()
        if (cleanQuery.isEmpty()) {
            return PhoneActionResult.Failed("Please tell me which app you want to open.")
        }

        val normalizedQuery = normalizeAppKey(cleanQuery)
        if (normalizedQuery in setOf("youtube", "yt", "you")) {
            return openYouTube(mode = YouTubeActionMode.OPEN)
        }
        if (normalizedQuery in setOf("settings", "phonesettings", "mobilesettings", "androidsettings")) {
            return openSetting(SystemSettingType.GENERAL)
        }
        if (normalizedQuery in setOf("camera", "cam")) {
            return openCamera()
        }
        val pm = context.packageManager

        // 1. Check well-known app aliases directly (reliable even if launcher labels are localized)
        val knownCandidates = KNOWN_APP_PACKAGES[normalizedQuery].orEmpty()
        for (pkg in knownCandidates) {
            val intent = try {
                pm.getLaunchIntentForPackage(pkg)
            } catch (_: Exception) {
                null
            }
            if (intent != null && (startActivitySafe(intent) || tryStartDirect(intent))) {
                return PhoneActionResult.Success("Opened ${cleanQuery.replaceFirstChar { it.uppercase() }}.")
            }
        }

        // 2. Match against all visible installed launcher apps
        val apps = getInstalledApps()
        val match = if (knownCandidates.isNotEmpty()) {
            // A well-known app that is missing must not turn into a look-alike app.
            apps.firstOrNull { normalizeAppKey(it.label) == normalizedQuery }
        } else {
            selectBestAppMatch(apps, cleanQuery)
                ?: AppNameMatcher.indexOfSoundMatch(apps.map { it.label }, cleanQuery)?.let { apps[it] }
        }
        if (match != null) {
            return launchApp(match.packageName, match.label)
        }

        // 3. Web fallback for popular services if native app isn't installed
        val webFallback = WEB_APP_FALLBACKS[normalizedQuery]
        if (webFallback != null) {
            val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse(webFallback)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (startActivitySafe(webIntent) || tryStartDirect(webIntent)) {
                return PhoneActionResult.Success("${cleanQuery.replaceFirstChar { it.uppercase() }} app isn't installed, so I opened it in your browser.")
            }
        }

        // 4. Friendly honest error if not installed or hidden
        return if (knownCandidates.isNotEmpty()) {
            PhoneActionResult.Failed("${cleanQuery.replaceFirstChar { it.uppercase() }} doesn't appear to be installed on this device.")
        } else {
            PhoneActionResult.Failed("I couldn't find an installed app matching \"$cleanQuery\" on this device.")
        }
    }

    /** Installed package for a spoken app name, or null. Known apps resolve only to their own package. */
    fun resolveAppPackage(name: String): String? {
        val key = normalizeAppKey(name)
        val known = KNOWN_APP_PACKAGES[key].orEmpty()
        if (known.isNotEmpty()) {
            return known.firstOrNull { isPackageVisibleAndInstalled(context.packageManager, it) }
        }
        return selectBestAppMatch(getInstalledApps(), name)?.packageName
    }

    fun launchApp(packageName: String, label: String): PhoneActionResult {
        val launchIntent = try {
            context.packageManager.getLaunchIntentForPackage(packageName)
        } catch (_: Exception) {
            null
        } ?: return PhoneActionResult.Failed("Cannot launch $label on this device.")
        return if (startActivitySafe(launchIntent)) {
            PhoneActionResult.Success("Opened $label.")
        } else {
            PhoneActionResult.Failed("Failed to launch $label.")
        }
    }

    fun getDeviceInfo(): DeviceInfo {
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val batteryPercent = if (level >= 0 && scale > 0) ((level * 100f) / scale).roundToInt() else -1
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        val plugged = batteryIntent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val source = when (plugged) {
            BatteryManager.BATTERY_PLUGGED_AC -> "AC Charger"
            BatteryManager.BATTERY_PLUGGED_USB -> "USB"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
            else -> if (isCharging) "Charging" else "Battery"
        }

        val statFs = try {
            StatFs(Environment.getDataDirectory().path)
        } catch (_: Exception) {
            null
        }
        val gb = 1024.0 * 1024.0 * 1024.0
        val totalGb = statFs?.totalBytes?.div(gb) ?: 0.0
        val freeGb = statFs?.availableBytes?.div(gb) ?: 0.0

        val (networkStatus, isOnline) = getNetworkStatus()

        return DeviceInfo(
            batteryPercent = batteryPercent,
            isCharging = isCharging,
            chargingSource = source,
            manufacturer = Build.MANUFACTURER.replaceFirstChar { it.uppercase() },
            model = Build.MODEL,
            androidVersion = Build.VERSION.RELEASE ?: "Unknown",
            sdkInt = Build.VERSION.SDK_INT,
            totalStorageGb = totalGb,
            freeStorageGb = freeGb,
            networkStatus = networkStatus,
            isOnline = isOnline
        )
    }

    fun getNetworkStatus(): Pair<String, Boolean> {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return "Unavailable" to false

            val activeCaps = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) }
            classifyCapabilities(activeCaps)?.let { return it }

            // Fallback: some VPN, dual-SIM, or OEM builds return null activeNetwork while another network is connected.
            @Suppress("DEPRECATION")
            val allNetworks = cm.allNetworks
            for (network in allNetworks) {
                val caps = try {
                    cm.getNetworkCapabilities(network)
                } catch (_: Exception) {
                    null
                }
                classifyCapabilities(caps)?.let { return it }
            }

            @Suppress("DEPRECATION")
            val legacyInfo = cm.activeNetworkInfo
            @Suppress("DEPRECATION")
            if (legacyInfo != null && legacyInfo.isConnected) {
                return (legacyInfo.typeName?.takeIf { it.isNotBlank() } ?: "Connected") to true
            }
            "Offline" to false
        } catch (_: SecurityException) {
            // Do not falsely block network requests if an OEM denies ConnectivityManager inspection.
            "Unknown" to true
        } catch (_: Exception) {
            "Unknown" to true
        }
    }

    private fun classifyCapabilities(caps: NetworkCapabilities?): Pair<String, Boolean>? {
        if (caps == null) return null
        val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        if (!hasInternet) return null
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi Connected" to true
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile Data" to true
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet" to true
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN Connected" to true
            else -> "Connected" to true
        }
    }

    fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    internal fun resolveContactMatches(nameQuery: String): List<ContactMatch> {
        if (!hasPermission(Manifest.permission.READ_CONTACTS)) return emptyList()
        val sanitizedQuery = nameQuery.trim().trim(':', ',', '.', '?', '!', ';', '-', '،', '।').trim()
        if (sanitizedQuery.isEmpty()) return emptyList()

        val direct = queryContactsByLike(sanitizedQuery)
        if (direct.isNotEmpty()) return direct

        // Fallback: strip spoken honorifics (e.g., "Hussain bhai" -> "Hussain") and retry
        val cleanedTokens = sanitizedQuery
            .split(Regex("""\s+"""))
            .filter { it.lowercase() !in CONTACT_HONORIFICS && it.length >= 2 }
        if (cleanedTokens.isNotEmpty()) {
            val fallbackQuery = cleanedTokens.joinToString(" ")
            if (!fallbackQuery.equals(sanitizedQuery, ignoreCase = true)) {
                val strippedMatches = queryContactsByLike(fallbackQuery)
                if (strippedMatches.isNotEmpty()) return strippedMatches
            }
            if (cleanedTokens.size > 1) {
                val firstTokenMatches = queryContactsByLike(cleanedTokens.first())
                val multiMatches = firstTokenMatches.filter { match ->
                    cleanedTokens.all { tok -> match.displayName.contains(tok, ignoreCase = true) }
                }
                if (multiMatches.isNotEmpty()) return multiMatches
            }
        }
        return emptyList()
    }

    private fun queryContactsByLike(query: String): List<ContactMatch> {
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        val selection = "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?"
        val selectionArgs = arrayOf("%$query%")
        return try {
            val matches = mutableListOf<ContactMatch>()
            val seen = mutableSetOf<String>()
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                null
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val name = cursor.getString(0)?.trim().orEmpty()
                    val number = cursor.getString(1)?.trim().orEmpty()
                    val normalized = normalizePhoneForWhatsApp(number)
                    if (name.isNotEmpty() && number.count { it.isDigit() } >= 3) {
                        val dedupeKey = "${name.lowercase()}|$normalized"
                        if (seen.add(dedupeKey)) {
                            matches.add(ContactMatch(displayName = name, phoneNumber = number, normalizedPhone = normalized))
                        }
                    }
                }
            }
            matches
        } catch (_: Exception) {
            emptyList()
        }
    }

    internal fun resolveContactNumber(nameQuery: String): Pair<String, String>? {
        val matches = resolveContactMatches(nameQuery).map { it.displayName to it.phoneNumber }
        return selectBestContactMatch(matches, nameQuery)
    }

    private fun startActivitySafe(intent: Intent): Boolean {
        return try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (intent.resolveActivity(context.packageManager) != null) {
                context.startActivity(intent)
                true
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    companion object {
        private const val CHROME_PACKAGE = "com.android.chrome"

        private val WEB_APP_FALLBACKS: Map<String, String> = mapOf(
            "youtube" to "https://www.youtube.com",
            "yt" to "https://www.youtube.com",
            "instagram" to "https://www.instagram.com",
            "facebook" to "https://www.facebook.com",
            "gmail" to "https://mail.google.com",
            "googleaistudio" to "https://aistudio.google.com",
            "aistudio" to "https://aistudio.google.com",
            "github" to "https://github.com",
            "chatgpt" to "https://chatgpt.com"
        )

        private val KNOWN_APP_PACKAGES: Map<String, List<String>> = mapOf(
            "whatsapp" to listOf("com.whatsapp", "com.whatsapp.w4b"),
            "wa" to listOf("com.whatsapp", "com.whatsapp.w4b"),
            "whatsappmessenger" to listOf("com.whatsapp"),
            "whatsappbusiness" to listOf("com.whatsapp.w4b"),
            "youtube" to listOf("com.google.android.youtube", "app.revanced.android.youtube", "com.vanced.android.youtube"),
            "yt" to listOf("com.google.android.youtube", "app.revanced.android.youtube"),
            "youtubemusic" to listOf("com.google.android.apps.youtube.music"),
            "ytmusic" to listOf("com.google.android.apps.youtube.music"),
            "youtubestudio" to listOf("com.google.android.apps.youtube.creator"),
            "chrome" to listOf("com.android.chrome"),
            "googlechrome" to listOf("com.android.chrome"),
            "gmail" to listOf("com.google.android.gm"),
            "maps" to listOf("com.google.android.apps.maps"),
            "playstore" to listOf("com.android.vending"),
            "tiktok" to listOf("com.zhiliaoapp.musically"),
            "instagram" to listOf("com.instagram.android"),
            "insta" to listOf("com.instagram.android"),
            "ig" to listOf("com.instagram.android"),
            "facebook" to listOf("com.facebook.katana", "com.facebook.lite"),
            "fb" to listOf("com.facebook.katana", "com.facebook.lite"),
            "telegram" to listOf("org.telegram.messenger"),
            "tg" to listOf("org.telegram.messenger"),
            "spotify" to listOf("com.spotify.music"),
            "maps" to listOf("com.google.android.apps.maps"),
            "googlemaps" to listOf("com.google.android.apps.maps"),
            "gmail" to listOf("com.google.android.gm"),
            "tiktok" to listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill")
        )

        internal fun normalizeAppKey(raw: String): String =
            raw.lowercase()
                .replace(Regex("""[\s._\-?!,،।;:]+"""), "")
                .trim()

        internal fun selectBestAppMatch(apps: List<InstalledAppInfo>, rawQuery: String): InstalledAppInfo? {
            val clean = rawQuery.trim().trimEnd('.', '?', '!', ',', '،', '।', ';', ':').lowercase()
            val compact = normalizeAppKey(rawQuery)
            if (compact.isEmpty()) return null

            return apps.firstOrNull { it.label.lowercase() == clean }
                ?: apps.firstOrNull { normalizeAppKey(it.label) == compact }
                // Partial matches count only when exactly one app fits; a guess opens the wrong app.
                ?: apps.singleOrNull { compact.length >= 3 && it.label.lowercase().startsWith(clean) }
                ?: apps.singleOrNull { compact.length >= 4 && normalizeAppKey(it.label).contains(compact) }
                ?: apps.singleOrNull { compact in it.packageName.lowercase().split('.') }
        }

        private val CONTACT_HONORIFICS = setOf(
            "bhai", "bhaiya", "ji", "sahab", "saab", "sir", "maam", "madam",
            "uncle", "aunty", "auntie", "baji", "api", "apa", "भाई", "जी", "بھائی", "جی"
        )

        private val SAFE_YOUTUBE_VIDEO_ID = Regex("""^[A-Za-z0-9_-]{11}$""")
        private val VIDEO_ID_IN_RESULTS_PAGE = Regex("\"videoId\":\"([A-Za-z0-9_-]{11})\"")

        internal fun isValidWhatsAppNumber(normalizedDigits: String): Boolean =
            normalizedDigits.length in 7..15 && normalizedDigits.all { it.isDigit() }

        sealed class ContactResolution {
            data class Single(val contact: ContactMatch) : ContactResolution()
            data class Multiple(val contacts: List<ContactMatch>) : ContactResolution()
            data object None : ContactResolution()
        }

        internal fun stripContactHonorifics(rawQuery: String): String {
            val cleanedTokens = rawQuery.trim()
                .split(Regex("""\s+"""))
                .filter { it.lowercase() !in CONTACT_HONORIFICS && it.length >= 2 }
            return cleanedTokens.joinToString(" ").trim()
        }

        internal fun selectContactResolution(
            candidates: List<ContactMatch>,
            rawQuery: String
        ): ContactResolution {
            val valid = candidates
                .filter { it.displayName.isNotBlank() && it.phoneNumber.count { ch -> ch.isDigit() } >= 3 }
                .distinctBy { "${it.displayName.trim().lowercase()}|${it.normalizedPhone}" }
            if (valid.isEmpty()) return ContactResolution.None

            val rawQ = rawQuery.trim().lowercase()
            val queries = listOfNotNull(
                rawQ.takeIf { it.isNotEmpty() },
                stripContactHonorifics(rawQuery).lowercase().takeIf { it.isNotEmpty() && it != rawQ }
            )

            for (q in queries) {
                val exact = valid.filter { it.displayName.trim().lowercase() == q }
                if (exact.size == 1) return ContactResolution.Single(exact.first())
                if (exact.size > 1) return ContactResolution.Multiple(exact.take(6))

                val prefix = valid.filter { it.displayName.trim().lowercase().startsWith(q) }
                if (prefix.size == 1) return ContactResolution.Single(prefix.first())
                if (prefix.size > 1) return ContactResolution.Multiple(prefix.take(6))

                val contains = valid.filter { it.displayName.trim().lowercase().contains(q) }
                if (contains.size == 1) return ContactResolution.Single(contains.first())
                if (contains.size > 1) return ContactResolution.Multiple(contains.take(6))
            }
            return ContactResolution.None
        }

        internal fun selectBestContactMatch(
            candidates: List<Pair<String, String>>,
            rawQuery: String
        ): Pair<String, String>? {
            val valid = candidates.filter { it.first.isNotBlank() && it.second.count { ch -> ch.isDigit() } >= 3 }
            if (valid.isEmpty()) return null
            val rawQ = rawQuery.trim().lowercase()
            val queries = listOfNotNull(
                rawQ.takeIf { it.isNotEmpty() },
                stripContactHonorifics(rawQuery).lowercase().takeIf { it.isNotEmpty() && it != rawQ }
            )
            for (q in queries) {
                val match = valid.firstOrNull { it.first.trim().lowercase() == q }
                    ?: valid.firstOrNull { it.first.trim().lowercase().startsWith(q) }
                    ?: valid.firstOrNull { it.first.trim().lowercase().contains(q) }
                if (match != null) return match
            }
            return null
        }

        /**
         * Normalizes phone numbers to digits-only international format expected by WhatsApp deep links.
         * Example: "+92 300-1234567" -> "923001234567", "00923001234567" -> "923001234567",
         * "03001234567" (Pakistan mobile local) -> "923001234567".
         */
        fun normalizePhoneForWhatsApp(raw: String): String {
            var digits = raw.filter { it.isDigit() }
            if (digits.startsWith("00")) {
                digits = digits.drop(2)
            } else if (digits.length == 11 && digits.startsWith("03")) {
                digits = "92" + digits.drop(1)
            }
            return digits
        }
    }
}
