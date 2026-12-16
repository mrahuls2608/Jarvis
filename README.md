# Jarvis – voice driving mode for Android

Tap the **mic** (or the glowing orb) before you drive — or long-press the Jarvis icon → **Start driving** — then just talk. Everything you say and Jarvis's replies show up as a chat (kept in memory only; cleared when the app closes). When parked you can also type commands or tap the quick-action cards and chips. Jarvis keeps listening, even with the screen off, and does what you say.

| Say | Jarvis does |
|---|---|
| "next song" / "skip" / "previous song" | Changes the song in whatever app is playing (Spotify, YouTube Music, ...) |
| "pause" / "play" / "volume up" / "volume down" | Controls the music |
| "what song is this" | Reads out the song and artist |
| "call Mom" | Asks "SIM 1 or SIM 2?" — say **"SIM 1"** or **"SIM 2"** and it calls |
| "call Mom on SIM 2" | Calls straight away from SIM 2 |
| "cancel" | Cancels a call it's waiting to make |
| "what's the time" / "what's the date" | Says it |
| "when is the next turn" | Reads the next instruction from Google Maps (Maps must be navigating) |
| "help" | Lists what you can say |
| "stop driving mode" | Turns Jarvis off |

You can start with "Jarvis…" or not — both work. Anything that isn't a command (talking to passengers, the radio) is ignored.

## Get the app on your phone

1. On GitHub, open this repo → **Actions** tab → the latest green **Build APK** run.
2. Under **Artifacts**, download **Jarvis-apk** (a zip). Unzip it to get `Jarvis.apk`.
3. Open the APK on your phone. Android will ask you to allow installing from your browser/files app — allow it once.
4. Updating: once the permanent signing key is set up (GitHub secrets `JARVIS_KEYSTORE_B64` and `JARVIS_KEYSTORE_PASSWORD`), new versions install over the old one. Without it, uninstall the old Jarvis first.

## One-time setup (inside the app)

1. **Allow microphone, contacts and calls.**
2. **Turn on notification access** — needed to control other apps' music and to read Google Maps directions.
3. **Let Jarvis run with the screen off** (battery optimisation). On Xiaomi / Oppo / Vivo / Realme phones also set Jarvis to "No restrictions" / "Allow background activity" in the app's battery settings.

## Privacy

- Jarvis has **no internet permission**, so the app itself cannot send anything anywhere.
- Nothing is saved: no history, no recordings, no files. The last few lines on screen live in memory only and disappear when the app closes.
- Contacts are looked up only at the moment you say "call …".
- From Google Maps it reads only the current direction, and forgets it when navigation ends.
- Speech-to-text is done by your phone's built-in recogniser (usually the Google app). Jarvis asks it to work offline; for best privacy, download your language for offline speech in *Settings → Google → Voice → Offline speech recognition*.

## Known limits

- It listens all the time while driving mode is on, so the phone may beep each time it restarts listening (depends on the phone).
- Listening pauses during a phone call and resumes when the call ends.
- "Next turn" depends on what Google Maps shows in its notification; wording varies by Maps version.

## Build it yourself

Open the folder in Android Studio and press Run, or run `./gradlew assembleDebug`. Tests: `./gradlew testDebugUnitTest`.
