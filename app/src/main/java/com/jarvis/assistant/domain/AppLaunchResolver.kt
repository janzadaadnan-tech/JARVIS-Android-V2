package com.jarvis.assistant.domain

import com.jarvis.assistant.data.model.InstalledAppInfo
import java.util.Locale

/** Conservative resolver for partial spoken launcher labels. Ambiguous matches are rejected. */
object AppLaunchResolver {
    private val aliases = mapOf(
        "yt" to "youtube", "you tube" to "youtube",
        "insta" to "instagram", "ig" to "instagram",
        "fb" to "facebook", "wa" to "whatsapp",
        "tg" to "telegram", "snap" to "snapchat",
        "یوٹیوب" to "youtube", "यूट्यूब" to "youtube",
        "واٹس ایپ" to "whatsapp", "واٹسایپ" to "whatsapp", "व्हाट्सएप" to "whatsapp", "व्हाट्सऐप" to "whatsapp",
        "whats app" to "whatsapp", "watsapp" to "whatsapp",
        "انسٹاگرام" to "instagram", "इंस्टाग्राम" to "instagram",
        "فیس بک" to "facebook", "फेसबुक" to "facebook",
        "کیمرہ" to "camera", "कैमरा" to "camera",
        "گیلری" to "gallery", "गैलरी" to "gallery",
        "سیٹنگز" to "settings", "सेटिंग्स" to "settings",
        "کروم" to "chrome", "क्रोम" to "chrome"
    )

    private val filler = Regex("""(?i)\s+(?:app|application|ایپ|ऐप)$|^(?:the|my|meri|mera)\s+""")

    /** Spoken name with filler words removed and common aliases applied. */
    fun canonical(rawQuery: String): String {
        val spoken = rawQuery.trim().trimEnd('.', '?', '!', ',', '،', '।').trim()
        // Check the alias first: in "واٹس ایپ" the last word is part of the name, not the word "app".
        aliases[spoken.lowercase(Locale.ROOT)]?.let { return it }
        val trimmed = spoken.replace(filler, "").trim()
        return aliases[trimmed.lowercase(Locale.ROOT)] ?: trimmed
    }

    /** Only an app whose visible label equals the spoken name. */
    fun exact(apps: List<InstalledAppInfo>, rawQuery: String): InstalledAppInfo? {
        val query = normalize(canonical(rawQuery))
        if (query.isEmpty()) return null
        return apps.distinctBy { it.packageName }.filter { normalize(it.label) == query }.singleOrNull()
    }

    fun resolve(apps: List<InstalledAppInfo>, rawQuery: String): InstalledAppInfo? {
        val raw = rawQuery.trim()
        if (raw.isEmpty()) return null
        val query = normalize(canonical(raw))
        if (query.isEmpty()) return null

        val candidates = apps.distinctBy { it.packageName }
        val exact = candidates.filter {
            normalize(it.label) == query || normalize(it.packageName.substringAfterLast('.')) == query
        }
        if (exact.size == 1) return exact.single()
        if (exact.size > 1) return null

        val prefix = candidates.filter { normalize(it.label).startsWith(query) }
        if (prefix.size == 1) return prefix.single()
        if (prefix.size > 1) return null

        val contained = candidates.filter { normalize(it.label).contains(query) }
        if (contained.size == 1) return contained.single()
        if (contained.size > 1) return null

        // Very short names are too easy to confuse with another app.
        if (query.length < 4) return null

        val maxDistance = when {
            query.length <= 4 -> 1
            query.length <= 8 -> 2
            else -> 3
        }
        val ranked = candidates.map { it to distance(query, normalize(it.label)) }
            .filter { it.second <= maxDistance }
            .sortedBy { it.second }
        if (ranked.isEmpty()) return null
        val best = ranked.first().second
        val winners = ranked.filter { it.second == best }
        return winners.singleOrNull()?.first
    }

    private fun normalize(value: String): String =
        value.lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }

    private fun distance(a: String, b: String): Int {
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var previous = IntArray(b.length + 1) { it }
        for (i in a.indices) {
            val current = IntArray(b.length + 1)
            current[0] = i + 1
            for (j in b.indices) {
                val cost = if (a[i] == b[j]) 0 else 1
                current[j + 1] = minOf(
                    current[j] + 1,
                    previous[j + 1] + 1,
                    previous[j] + cost
                )
            }
            previous = current
        }
        return previous[b.length]
    }
}
