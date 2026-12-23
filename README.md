<p align="center">
  <img src="docs/media/banner.svg" alt="Jarvis: hands on the wheel, Jarvis handles your calls, music, maps and day" width="100%">
</p>

<p align="center">
  <b>Jarvis</b> is a hands-free voice co-pilot for driving. Start it once, lock the phone, and just talk.<br>
  It answers out loud, works offline and stores nothing.
</p>

<p align="center">
  <a href="#get-the-app-on-your-phone"><img alt="Android" src="https://img.shields.io/badge/Android-full%20app-FF5A4E?style=for-the-badge&labelColor=171B21"></a>
  <a href="mobile/README.md"><img alt="iPhone and web" src="https://img.shields.io/badge/iPhone%20%26%20web-React%20Native-9CD4FF?style=for-the-badge&labelColor=171B21"></a>
  <a href="#privacy"><img alt="Privacy" src="https://img.shields.io/badge/privacy-stores%20nothing-2FA866?style=for-the-badge&labelColor=171B21"></a>
</p>

<table>
  <tr>
    <th>Website</th>
    <th>App</th>
    <th>On Android</th>
  </tr>
  <tr>
    <td><img src="docs/media/website.gif" alt="The animated landing page: loading screen, then the hero with a voice orb and live transcript" width="520"></td>
    <td><img src="docs/media/app.gif" alt="The app: tap the cloud, ask the time, navigate, change the wake word" width="220"></td>
    <td><img src="docs/media/android.gif" alt="The same app running on an Android emulator" width="200"></td>
  </tr>
</table>

**Watch:** [full demo film (2½ min, with music)](docs/demo/jarvis-demo.mp4) · [website tour](docs/demo/jarvis-website.mp4) · [app walkthrough](docs/demo/jarvis-app-web.mp4) · [real Android run](docs/demo/jarvis-app-android.mp4) · [all screenshots](docs/demo/screenshots) · [contact sheet](docs/demo/jarvis-contact-sheet.png)

<sub>In the website and app videos the voice is simulated in the browser; Jarvis's replies are real. The Android video is a real emulator run with typed commands.</sub>

## What you can say

Tap the big **START** button (or the cloud face) before you drive — or long-press the Jarvis icon → **Start driving** — then just talk. Jarvis answers **out loud** every time, so you never need to read the screen. It keeps listening with the screen off.

| Say | Jarvis does |
|---|---|
| "next song" / "skip" / "previous song" | Changes the song in whatever app is playing (Spotify, YouTube Music, ...) |
| "pause" / "play" / "volume up" / "volume down" | Controls the music (during a call, volume changes the call volume) |
| "what song is this" | Reads out the song and artist |
| "call" … then the name | Asks "Who should I call?", then "SIM 1 or SIM 2?" — say **"SIM 1"** or **"SIM 2"** and it calls |
| "Jarvis" … then anything | Jarvis says "Yes?" and listens to a full sentence, e.g. "call Amma on SIM 2" |
| "cancel" | Cancels a call it's waiting to make |
| "what's the time" / "what's the date" | Says it |
| "when is the next turn" | Reads the next instruction from Google Maps (Maps must be navigating) |
| **"stop"** | Jarvis goes quiet and **forgets the conversation**. While stopped it reacts only to "start" and remembers nothing |
| **"start"** | Jarvis wakes up and starts remembering the conversation again (in memory only) |
| "help" | Lists what you can say |
| "stop driving mode" / "goodbye" | Turns Jarvis off completely |

"Call Amma" calls exactly Amma — it only asks "which one?" when two contacts match equally well. Anything that isn't a command (talking to passengers, the radio) is ignored. Turn on **Only when I say "Jarvis"** if you want it to react only when you start with "Jarvis".

## What's in this repo

| Folder | What it is |
|---|---|
| `app/` | The original Android app (Kotlin). Builds **Jarvis-apk** (full) and **Jarvis-Basic-apk**. |
| `mobile/` | **Jarvis 6**: the React Native app for Android, iPhone and web, with Google sign-in, settings sync and AI answers. On Android it runs the same Kotlin engine. Builds **Jarvis-App-apk** and **Jarvis-web**. |
| `website/` | The animated landing page (open `website/index.html` in a browser). |
| `backend/` | Firebase: your settings (Firestore) and AI answers (a Cloud Function that asks Claude). |
| `docs/` | [Install the full APK from a computer](docs/INSTALL-FROM-COMPUTER.md) · [Turn on sign-in and AI answers](docs/SETUP-ACCOUNTS.md) · [demo videos and screenshots](docs/demo) |

<p align="center"><img src="docs/demo/jarvis-contact-sheet.png" alt="Screens of the website, the app on the web and the app on Android" width="100%"></p>

All three (Android app, React Native app and website) share the **Night Drive** look: near-black background, red accent `#FF5A4E`, sky blue `#9CD4FF`, Inter Tight headings. The cloud is still green when Jarvis is off and red when it's on.

## Get the app on your phone

<img src="docs/media/steps-phone.svg" alt="Steps: Actions tab, download, install, allow permissions, drive" width="100%">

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
- Nothing is saved: no history, no recordings, no files. The conversation lives in memory only, is wiped when you say "stop" or close the app, and is not kept at all while stopped. The only thing saved is the on/off position of the "Only when I say Jarvis" switch.
- Contacts are looked up only at the moment you say "call …".
- From Google Maps it reads only the current direction, and forgets it when navigation ends.
- Commands are recognised fully offline by a speech model built into the app. Names after "call" / "Jarvis" use your phone's built-in recogniser (usually the Google app), asked to work offline; for best privacy, download your language in *Settings → Google → Voice → Offline speech recognition*.

## Known limits

- Names can't be said in one go with "call" — say "call", then the name, or "Jarvis", then the full sentence.
- Android may mute the mic for other apps during a call, so "volume up" by voice may not work mid-call; calls start at full volume anyway.
- "Next turn" depends on what Google Maps shows in its notification; wording varies by Maps version.

## Build it yourself

Open the folder in Android Studio and press Run, or run `./gradlew assembleDebug`. Tests: `./gradlew testDebugUnitTest`.
