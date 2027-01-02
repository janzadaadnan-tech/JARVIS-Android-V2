# Phase 1 branch status (`feat/ultimate-v2-phase1-2`)

## CRITICAL: SettingsScreen.kt on branch is currently broken
An accidental placeholder overwrite reduced the remote file. **Restore before merge.**

### Restore SettingsScreen (from a machine with git write access)
```bash
git fetch origin
git checkout feat/ultimate-v2-phase1-2
git checkout origin/main -- app/src/main/java/com/jarvis/assistant/ui/screens/SettingsScreen.kt
# Apply language chip patch:
# Replace VoiceLanguage.entries.forEach with VoiceLanguage.selectableModes.forEach
# Replace selected = settings.voiceLanguage == lang
#   with selected = VoiceLanguage.coerceToSelectable(settings.voiceLanguage) == lang
git add app/src/main/java/com/jarvis/assistant/ui/screens/SettingsScreen.kt
git commit -m "Restore SettingsScreen; ENGLISH + ROMAN ENGLISH chips only"
git push origin feat/ultimate-v2-phase1-2
```

## Already on branch (verified via API commits)
- `Models.kt` — ENGLISH + ROMAN ENGLISH labels + `selectableModes`
- `LanguageDetector.kt` — coerce to two modes
- `JarvisCapabilityRegistry.kt` — module manifest
- `CameraDirectory.kt` — 15km radius + broader Overpass tags

## Still needed on branch
- SettingsScreen restore + language chips (blocked by file size / accidental overwrite)
- `JarvisApiClient.kt` capability injection into chat context
- `worker/index.js` language lock + no-filler prompts

## Broader V2 requirements (existing codebase modules; Phase 2+ wiring)
- AI Brain / emotions / conversation style (worker + app)
- Universal installed-app automation (AppLaunchResolver, ScreenAgent)
- Phone controls + action verification
- X-ray hand/face vision (vision/hand/*)
- Avatar realism + cinematic HUD (already present modules)
- Iron Man Suite routing from voice/chat

Do **not** merge to main until SettingsScreen is restored and CI is green.
