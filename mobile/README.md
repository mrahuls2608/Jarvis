# Jarvis app (React Native / Expo)

<p align="center"><img src="../docs/media/app.gif" alt="The app: loading screen, tap the cloud, ask the time, navigate" width="260"></p>

One app for Android, iPhone and web. Adds Google sign-in, settings sync and AI answers.

| | Android | iPhone | Web |
|---|---|---|---|
| Voice engine | The original Kotlin engine (`modules/jarvis-engine`, built from `../app/src`): offline listening with the screen off, SIM 1/2 calls, music and volume, calendar | Phone speech recognition while the app is open | Browser speech recognition (Chrome) while the tab is open |
| Commands | All | Time, date, calls (you confirm), navigation, calendar, wake word, sleep/start | Time, date, navigation, wake word |
| Sign-in, sync, AI answers | ✓ | ✓ | ✓ |

## Layout
- `App.tsx`: the screens (home with the cloud, chat and START; settings)
- `src/useJarvis.ts`: driving mode. Uses the Android engine when present, else the JavaScript brain.
- `src/brain/`: command parser (the same rules as `CommandParser.kt`) and assistant
- `src/services/`: Firebase, Google sign-in, settings sync, AI answers, contacts/maps/calendar
- `modules/jarvis-engine/`: Expo module wrapping the Kotlin engine (Android only)

## Develop
```
npm install
npm run typecheck && npm test
npx expo start --web                  # web
npx expo run:android                  # needs Android Studio
```
CI (`.github/workflows/mobile.yml`) builds `Jarvis-App-apk` and `Jarvis-web` on every push.
To turn on sign-in and AI, follow `../docs/SETUP-ACCOUNTS.md`.
