# JARVIS V3 Feature Checklist

Branch: `v3-upgrades-and-fixes` (based on `main` @ 354b1b1). `main` is untouched.

Status meanings:
- **Completed**: implemented AND verified by a successful build and tests. (none yet)
- **In Progress**: some code written, NOT yet verified by build or tests.
- **Blocked**: needs hardware, a permission, an external app, a real data source or a dependency that is not yet approved or installable.
- **Future**: not started.

## Environment blockers (current)

- Android SDK is not installed in the sandbox, and `dl.google.com`, `maven.google.com` and `repo1.maven.org` are blocked by the egress proxy. Nothing can be compiled or unit-tested here.
- GitHub token is invalid (`gh` login fails). The repo is attached with push access, but pushes are not yet possible.
- No commits or pushes have been made. All work is uncommitted in the working tree.

## Approved Stage 1 work (order: FRIDAY, Map, Surveillance, Device Diagnostics)

| Item | Status | Notes |
|---|---|---|
| FRIDAY multi-step planning | In Progress | Mission Control in `FridayModuleScreen`: active mission status, progress bar, step timeline, Continue / Skip this step / Cancel mission buttons, session history. Follow-ups typed in chat are routed by `MissionCommandParser`. Sensitive steps (WhatsApp, SMS, call, calendar, memory) pause for approval; their own confirmation dialog still runs. Cancel uses the real mission job. Runs through existing `executePlan`. Not done: AI (Gemini/Worker) mission planning, persona-based planning, and removing the unused `FridayExecutor` (kept because existing tests reference it). Unverified: not compiled. |
| Map and GeoFencing (World Explorer merged) | In Progress | Hub module `PLACES` (`PlacesModuleScreen` + `LocationFeed`): listens to GPS and network providers, coarse or precise permission, real coordinates with accuracy and age, loading/timeout/error states, lifecycle start/stop, save/delete places, geofence ENTER/EXIT with hysteresis and accuracy filter, OSRM driving estimate, "LIVE TRAFFIC UNAVAILABLE". Unverified (not compiled, not tested on a device). Not merged into the RADAR map. No background geofence (Play Services Geofencing not added). No live traffic source. |
| Surveillance Center | In Progress | Hub module `SURVEILLANCE` (`SurveillanceModuleScreen`): phone camera motion detection, status incl. "NO CAMERA CONNECTED", motion history. Camera runs only while the screen is open. Unverified. No live preview, no recording, history is in memory only. RTSP not added (Media3 not added). |
| Device Diagnostics Center (#9) | Future | Starts after Stage 1 is verified. |

## 60 selected features

| # | Feature | Status | Notes |
|---|---|---|---|
| 1 | Female AI Avatar | Future | Existing avatar code present; not reviewed or verified. |
| 2 | Iron Man-style main dashboard | Future | |
| 3 | Holographic 3D HUD | Future | Partial visual parts exist (HudFrame, HudEffects); not verified. |
| 4 | Intelligence Radar | Future | Existing radar code present; not verified. |
| 5 | Gesture Control System | Future | Existing gesture code present; not verified. |
| 6 | Mission Control Center | Future | |
| 7 | Reactive Voice Visualizer | Future | |
| 8 | 3D Object Scanner | Blocked | Needs ML or ARCore dependency approval. |
| 9 | Device Diagnostics Center | Future | Real Android APIs only (next phase). |
| 10 | Neural Brain Visualization | Future | Visual only unless it shows real data. |
| 11 | Invention Studio | Future | |
| 12 | AR Vision | Blocked | Needs ARCore and compatible hardware. |
| 13 | Tactical Alerts | Future | Existing TacticalAlertManager present; not verified. |
| 14 | Cyber Operations Center | Future | Existing screen present; not verified. |
| 15 | Android Security Scanner | Future | Existing SmartSecurityScanner present; not verified. |
| 16 | Network and Wi-Fi Scanner | Future | Own network only; Android scan restrictions apply. |
| 17 | TCP Port Scanner | Future | Own network only, with consent gate. |
| 18 | Website Security Scanner | Future | Only sites the user owns or has permission to test. |
| 19 | APK Analyzer | Future | User-provided APK files only. |
| 20 | Wi-Fi Security Lab | Future | Educational, own network only. |
| 21 | Password Security Lab | Future | Offline strength analysis only. No cracking. |
| 22 | Phishing and URL Intelligence | Future | |
| 23 | Vulnerability Learning Lab | Future | |
| 24 | Offline CTF Learning Environment | Future | Existing CTF code present; not verified. |
| 25 | Termux Integration | Blocked | Needs the Termux app and the RUN_COMMAND permission. |
| 26 | YouTube Intelligence Dashboard | Future | Existing YouTube commands must be preserved. |
| 27 | Adam Voice and Avatar Lip-Sync | Future | Original Adam voice files must not change. |
| 28 | Report Generation and History | Future | Existing report code present; not verified. |
| 29 | Testing and Build Verification | In Progress | Baseline build blocked by missing SDK and Maven access. |
| 30 | Free-first and offline-friendly functionality | Future | Ongoing policy. |
| 31 | Scam Shield | Future | Existing scam code present; not verified. |
| 32 | Money Intelligence | Future | |
| 33 | Warranty Vault | Future | |
| 34 | Product Intelligence | Future | Needs real data through the Worker; no invented comparisons. |
| 35 | World Intelligence | Blocked | Needs a real, verified data source. |
| 36 | Privacy and Permission Guardian | Future | Real permission checks only. |
| 37 | Screen Understanding | Blocked | Needs MediaProjection consent and an OCR dependency approval. |
| 38 | AR Tactical HUD | Blocked | Needs ARCore and compatible hardware. |
| 39 | Reactor Core Interface | Future | Can reuse JarvisOrb. |
| 40 | Voice Command Matrix | Future | Can reuse NaturalCommandParser. |
| 41 | 3D Spatial Interface | Future | |
| 42 | Visual Object Tracker | Blocked | Needs ML dependency approval and camera. |
| 43 | Live Audio Intelligence | Future | |
| 44 | Wearable Command Bridge | Blocked | Needs a compatible wearable. |
| 45 | Mission Replay | Future | Records real JARVIS activity only. |
| 46 | Predictive Command Launcher | Future | |
| 47 | AI Visual Simulator | Future | Must not produce fake results. |
| 48 | Digital Command Shield | Future | |
| 49 | AI Avatar Presence | Future | |
| 50 | Live Knowledge Universe | Blocked | Needs real information sources. |
| 51 | Command Theater | Future | |
| 52 | AR Navigation Visor | Blocked | Needs ARCore and sensors. |
| 53 | Floating Command Portal | Future | SYSTEM_ALERT_WINDOW is already in the manifest. |
| 54 | Suit Status Lock Screen | Future | Limited by Android lock screen rules. |
| 55 | Real-Time Subtitle Visor | Future | Can use SpeechRecognizer. |
| 56 | Adaptive Interface Morphing | Future | |
| 57 | 3D Command Map | In Progress | Part of the Map work. Unverified. |
| 58 | Cinematic Startup Sequence | Future | BootSequence exists; not verified. |
| 59 | Personal Mission Profiles | Future | |
| 60 | Touchless Interaction Lab | Blocked | Needs camera and ML dependency approval. |

## Summary

- Completed: 0
- In Progress (60 list): 2 (#29 Testing and Build Verification, #57 3D Command Map). Stage 1 items FRIDAY, Map and Surveillance are also In Progress, but are not counted in the 60.
- Blocked: 11 (#8, 12, 25, 35, 37, 38, 42, 44, 50, 52, 60)
- Future: 47 (all remaining items)
