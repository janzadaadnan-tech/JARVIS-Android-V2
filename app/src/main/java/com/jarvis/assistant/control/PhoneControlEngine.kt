package com.jarvis.assistant.control

import android.Manifest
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
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import com.jarvis.assistant.data.model.DeviceInfo
import com.jarvis.assistant.data.model.InstalledAppInfo
import com.jarvis.assistant.data.model.PendingConfirmation
import com.jarvis.assistant.data.model.PhoneActionResult
import com.jarvis.assistant.domain.MediaAction
import com.jarvis.assistant.domain.SystemSettingType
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

    fun openSetting(type: SystemSettingType): PhoneActionResult {
        val (action, label) = when (type) {
            SystemSettingType.WIFI -> Settings.ACTION_WIFI_SETTINGS to "Wi-Fi settings"
            SystemSettingType.BLUETOOTH -> Settings.ACTION_BLUETOOTH_SETTINGS to "Bluetooth settings"
            SystemSettingType.SOUND -> Settings.ACTION_SOUND_SETTINGS to "Sound settings"
            SystemSettingType.LOCATION -> Settings.ACTION_LOCATION_SOURCE_SETTINGS to "Location settings"
            SystemSettingType.DISPLAY -> Settings.ACTION_DISPLAY_SETTINGS to "Display settings"
            SystemSettingType.GENERAL -> Settings.ACTION_SETTINGS to "Android settings"
        }
        return if (startActivitySafe(Intent(action))) {
            PhoneActionResult.Success("Opened $label.")
        } else {
            PhoneActionResult.Failed("Could not open $label on this device.")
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
        val intent = Intent(Intent.ACTION_VIEW).apply {
            type = "image/*"
        }
        return if (startActivitySafe(intent)) {
            PhoneActionResult.Success("Gallery opened.")
        } else {
            PhoneActionResult.Failed("No gallery app found on this device.")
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
        return candidates.firstOrNull { pkg ->
            try {
                pm.getLaunchIntentForPackage(pkg) != null
            } catch (_: Exception) {
                false
            }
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
        val isPhoneInput = cleanedRecipient.all { it.isDigit() || it in "+- ()" } &&
            cleanedRecipient.count { it.isDigit() } >= 7

        if (isPhoneInput) {
            val normalized = normalizePhoneForWhatsApp(cleanedRecipient)
            if (normalized.length < 7) {
                return PhoneActionResult.Failed(
                    "The phone number \"$cleanedRecipient\" looks invalid. Please include a valid number with country code."
                )
            }
            return PhoneActionResult.RequiresConfirmation(
                PendingConfirmation.SendWhatsApp(
                    recipientLabel = cleanedRecipient,
                    phoneNumber = normalized,
                    messageBody = message.trim()
                )
            )
        }

        val resolved = resolveContactNumber(cleanedRecipient)
        return when {
            resolved != null -> {
                val normalized = normalizePhoneForWhatsApp(resolved.second)
                PhoneActionResult.RequiresConfirmation(
                    PendingConfirmation.SendWhatsApp(
                        recipientLabel = resolved.first,
                        phoneNumber = normalized,
                        messageBody = message.trim()
                    )
                )
            }
            !hasPermission(Manifest.permission.READ_CONTACTS) -> {
                PhoneActionResult.NeedsPermission(
                    Manifest.permission.READ_CONTACTS,
                    "Contacts permission is needed to find \"$cleanedRecipient\" for WhatsApp. Please grant Contacts permission or say the phone number."
                )
            }
            else -> {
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

        val digits = normalizePhoneForWhatsApp(rawPhoneNumber)
        if (digits.length < 7) {
            return PhoneActionResult.Failed(
                "Please provide a valid phone number (with country code, e.g. 923001234567) for $recipientLabel. Nothing was sent."
            )
        }

        val trimmedMsg = messageBody.trim()
        val urlBuilder = StringBuilder("https://api.whatsapp.com/send?phone=").append(Uri.encode(digits))
        if (trimmedMsg.isNotEmpty()) {
            urlBuilder.append("&text=").append(Uri.encode(trimmedMsg))
        }

        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(urlBuilder.toString())).apply {
            setPackage(waPackage)
        }

        return if (startActivitySafe(intent)) {
            val statusDetail = if (trimmedMsg.isNotEmpty()) {
                "with your drafted message prefilled"
            } else {
                "ready for your message"
            }
            PhoneActionResult.Success(
                "Opened WhatsApp chat for $recipientLabel (+$digits) $statusDetail. Please review and press Send in WhatsApp — JARVIS has not sent it automatically."
            )
        } else {
            PhoneActionResult.Failed(
                "Android could not open the WhatsApp chat for $recipientLabel. Please make sure WhatsApp is enabled and try again."
            )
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
        val q = query.trim().lowercase()
        val apps = getInstalledApps()
        val exact = apps.firstOrNull { it.label.lowercase() == q }
        val match = exact ?: apps.firstOrNull { it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q) }
            ?: return PhoneActionResult.Failed("I couldn't find an installed app matching \"$query\".")
        return launchApp(match.packageName, match.label)
    }

    fun launchApp(packageName: String, label: String): PhoneActionResult {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(packageName)
            ?: return PhoneActionResult.Failed("Cannot launch $label on this device.")
        return if (startActivitySafe(launchIntent)) {
            PhoneActionResult.Success("Launched $label.")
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
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return "Unavailable" to false
        val network = cm.activeNetwork ?: return "Offline" to false
        val caps = cm.getNetworkCapabilities(network) ?: return "Offline" to false
        val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) && hasInternet -> "Wi-Fi Connected" to true
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) && hasInternet -> "Mobile Data" to true
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) && hasInternet -> "Ethernet" to true
            hasInternet -> "Connected" to true
            else -> "Offline" to false
        }
    }

    fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    private fun resolveContactNumber(nameQuery: String): Pair<String, String>? {
        if (!hasPermission(Manifest.permission.READ_CONTACTS)) return null
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        val selection = "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?"
        val selectionArgs = arrayOf("%$nameQuery%")
        return try {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val name = cursor.getString(0) ?: nameQuery
                    val number = cursor.getString(1) ?: return null
                    name to number
                } else {
                    null
                }
            }
        } catch (_: Exception) {
            null
        }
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
