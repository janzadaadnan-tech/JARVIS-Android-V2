from pathlib import Path
import re

# 1) NaturalCommandParser
p = Path('app/src/main/java/com/jarvis/assistant/domain/NaturalCommandParser.kt')
text = p.read_text()
if 'OpenIronManModule' not in text:
    text = text.replace(
        'data class OpenV3Module(val moduleKey: String) : ParsedCommand()\n',
        'data class OpenV3Module(val moduleKey: String) : ParsedCommand()\n'
        '    /** Iron Man Suite modules: RADAR, NAV, CCTV, AVATAR, CORE, GESTURE, AR_VISION, etc. */\n'
        '    data class OpenIronManModule(val moduleKey: String) : ParsedCommand()\n',
    )
if 'parseIronManSuiteIntent' not in text:
    marker = '        if (text in setOf("stop", "jarvis stop"'
    suite_block = (
        '\n        // Iron Man Suite / internal modules (voice must never claim these are missing)\n'
        '        parseIronManSuiteIntent(text)?.let { return it }\n\n'
    )
    text = text.replace(marker, suite_block + marker, 1)
    helper = '''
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

'''
    if 'private fun parseCreatorAndVidIqIntents' in text:
        text = text.replace('private fun parseCreatorAndVidIqIntents', helper + '    private fun parseCreatorAndVidIqIntents', 1)
    else:
        idx = text.rfind('\n}\n')
        text = text[:idx] + '\n' + helper + text[idx:]
p.write_text(text)
print('NaturalCommandParser', 'OpenIronManModule' in p.read_text())

# 2) ViewModel
vm = Path('app/src/main/java/com/jarvis/assistant/ui/JarvisViewModel.kt')
vtext = vm.read_text()
if 'OpenIronManModule' not in vtext:
    insert = '''is ParsedCommand.OpenIronManModule -> {
                val module = runCatching {
                    com.jarvis.assistant.futuristic.FuturisticModule.valueOf(command.moduleKey)
                }.getOrDefault(com.jarvis.assistant.futuristic.FuturisticModule.CORE)
                openFuturisticSuite(module)
                appendAssistantReply(
                    when (module) {
                        com.jarvis.assistant.futuristic.FuturisticModule.RADAR -> "Opening Global Radar."
                        com.jarvis.assistant.futuristic.FuturisticModule.NAV -> "Opening Live Navigation."
                        com.jarvis.assistant.futuristic.FuturisticModule.CCTV -> "Opening Live CCTV."
                        com.jarvis.assistant.futuristic.FuturisticModule.AVATAR -> "Opening 3D Avatar."
                        com.jarvis.assistant.futuristic.FuturisticModule.AR_VISION -> "Opening AR / X-ray vision."
                        else -> "Opening ${module.label}."
                    }
                )
            }
            is ParsedCommand.OpenV3Module -> {'''
    vtext = vtext.replace('is ParsedCommand.OpenV3Module -> {', insert, 1)
    vm.write_text(vtext)
print('ViewModel', 'OpenIronManModule' in vm.read_text())

# 3) ApiClient
ap = Path('app/src/main/java/com/jarvis/assistant/network/JarvisApiClient.kt')
at = ap.read_text()
if 'JarvisCapabilityRegistry' not in at:
    at = at.replace(
        'import com.jarvis.assistant.config.JarvisConfig\n',
        'import com.jarvis.assistant.config.JarvisConfig\nimport com.jarvis.assistant.domain.JarvisCapabilityRegistry\n',
        1,
    )
old = (
    '                val safeContext = memoryContext?.trim()?.take(JarvisConfig.MAX_MEMORY_CONTEXT_LENGTH)\n'
    '                if (!safeContext.isNullOrEmpty()) {\n'
    '                    put("memoryContext", safeContext)\n'
    '                }'
)
new = (
    '                val capabilityBlock = JarvisCapabilityRegistry.systemPromptManifest()\n'
    '                val mergedContext = listOfNotNull(\n'
    '                    capabilityBlock.take(900),\n'
    '                    memoryContext?.trim()?.takeIf { it.isNotEmpty() }\n'
    '                ).joinToString("\\n\\n")\n'
    '                val safeContext = mergedContext.take(JarvisConfig.MAX_MEMORY_CONTEXT_LENGTH)\n'
    '                if (safeContext.isNotEmpty()) {\n'
    '                    put("memoryContext", safeContext)\n'
    '                }'
)
if 'capabilityBlock' not in at and old in at:
    at = at.replace(old, new, 1)
ap.write_text(at)
print('ApiClient', 'capabilityBlock' in ap.read_text())

# 4) HandVision
hv = Path('app/src/main/java/com/jarvis/assistant/vision/hand/HandVisionScreen.kt')
ht = hv.read_text()
hv.write_text(ht.replace('alpha = 96', 'alpha = 130', 1).replace('alpha = 200', 'alpha = 220', 1))
print('HandVision', 'alpha = 130' in hv.read_text())

# 5) Worker
wp = Path('worker/index.js')
wt = wp.read_text()
new_lang = '''function buildLanguageInstruction(rawLang) {
  // Product rule: only ENGLISH and ROMAN ENGLISH (Latin-script Roman Urdu).
  // Map legacy ur/hi/auto to ROMAN ENGLISH. Never answer in Urdu or Hindi script.
  const code = typeof rawLang === "string" ? rawLang.trim().toLowerCase() : "auto";
  switch (code) {
    case "en":
    case "en-us":
    case "english":
      return "\\n\\nActive language: ENGLISH only. Reply in pure natural English. Never mix Urdu script, Hindi script, or Roman English. No trailing filler questions.";
    case "roman-ur":
    case "ur":
    case "hi":
    case "ur-latn":
    case "auto":
    default:
      return "\\n\\nActive language: ROMAN ENGLISH only (Latin letters; Roman Urdu style). Reply in clear natural Roman English. NEVER use Urdu script or Hindi/Devanagari script. Keep technical terms in English when needed. No trailing filler questions.";
  }
}'''
if 'Active language: ENGLISH only' not in wt:
    pattern = r'function buildLanguageInstruction\(rawLang\) \{[\s\S]*?\n\}'
    m = re.search(pattern, wt)
    if m:
        wt = wt[:m.start()] + new_lang + wt[m.end():]
        print('worker language replaced')
if 'Do NOT end replies with filler questions' not in wt:
    marker = 'CONVERSATIONAL PERSONALITY (IMPORTANT):'
    if marker in wt:
        insert = (
            'CONVERSATIONAL PERSONALITY (IMPORTANT):\n'
            '- Do NOT end replies with filler questions such as "Do you want to say something about that?", '
            '"Is there anything else?", "Kya main iske ilawa kisi aur cheez mein aapki madad karoon?", or similar closers. Answer directly and stop.\n'
            '- Prefer concise spoken-ready replies. Ask a follow-up only when the user must choose something required to finish the task.\n\n'
            'INTERNAL MODULES (ALWAYS TRUE FOR THIS APP):\n'
            '- This Android app includes Iron Man Suite modules: CORE, RADAR (map/globe/search/weather), Live NAV (OSRM routes + Google Maps link), '
            'CCTV/Live cams (worldwide public discovery + private user cameras), GEST, AVATAR, 3D WORLD, Hands-Free/FFL, Memory, Tasks, '
            'phone/app automation via AccessibilityService, and vision/X-ray camera modes.\n'
            '- Never claim these modules are absent. Never tell the user to rely only on external Google Maps when internal NAV/RADAR can help. '
            'If GPS is off, say only: enable location.\n\n'
            'CONVERSATIONAL PERSONALITY (IMPORTANT):'
        )
        wt = wt.replace(marker, insert, 1)
if 'emotionally intelligent personal companion' not in wt and "You are J.A.R.V.I.S." in wt:
    wt = wt.replace(
        "You are J.A.R.V.I.S. (Just A Rather Very Intelligent System), Adnan's personal AI assistant.",
        "You are J.A.R.V.I.S. (Just A Rather Very Intelligent System), Adnan's personal AI assistant — a warm, emotionally intelligent personal companion.",
        1,
    )
wp.write_text(wt)
print('worker', 'Active language: ENGLISH only' in wp.read_text(), 'Do NOT end replies with filler' in wp.read_text())
print('PATCH SCRIPT COMPLETE')
