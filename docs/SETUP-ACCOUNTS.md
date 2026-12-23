# Turn on sign-in, settings sync and AI answers

<img src="media/steps-accounts.svg" alt="Steps: Firebase, GitHub variables, deploy, rebuild, sign in" width="100%">

Jarvis works without any of this. Do these steps once, on a computer, when you want:
- **Sign in with Google**, with your settings (wake word, Home/Office, theme) on every phone
- **AI answers**: say "Jarvis, …" and ask anything that isn't a command

Nothing here stores your chats, contacts or messages. The backend keeps only your settings
and a daily count of AI questions (max 300 a day, so a bug can't run up a bill).

## 1. Create the Firebase project (about 10 minutes)
1. Go to https://console.firebase.google.com → **Create a project** → name it `jarvis`.
   Google Analytics: off.
2. **Upgrade to Blaze** (bottom left, "Spark plan" → **Upgrade**). It needs a card.
   Personal use stays inside the free monthly allowance. In Google Cloud **Billing → Budgets**, set a
   budget alert of ₹100.
3. **Build → Authentication → Get started → Google → Enable**. Pick your support email → **Save**.
   Open the Google provider again and copy the **Web client ID** (ends in `.apps.googleusercontent.com`).
4. **Build → Firestore Database → Create database** → location **asia-south1 (Mumbai)** → **production mode**.
5. **Project settings (⚙) → General → Your apps → Web (</>)**. Nickname `jarvis-web` → **Register**.
   Keep the `firebaseConfig` values that appear.
6. Same page → **Add app → Android**. Package name **`com.jarvis.app`**. For **SHA-1**, open the latest
   *Jarvis app (React Native)* run in GitHub Actions → job **android** → step **Load signing key**,
   and copy the `SHA1:` line. Add the `SHA256:` line too (**Add fingerprint**). You don't need to
   download `google-services.json`.

## 2. Tell GitHub (repository Settings → Secrets and variables → Actions)
**Variables** tab → **New repository variable**, one per row:

| Name | Value (from step 1) |
|---|---|
| `FIREBASE_API_KEY` | `apiKey` |
| `FIREBASE_AUTH_DOMAIN` | `authDomain` |
| `FIREBASE_PROJECT_ID` | `projectId` |
| `FIREBASE_APP_ID` | `appId` (the web one) |
| `FIREBASE_MESSAGING_SENDER_ID` | `messagingSenderId` |
| `GOOGLE_WEB_CLIENT_ID` | the Web client ID from step 1.3 |

**Secrets** tab → **New repository secret**:

| Name | Value |
|---|---|
| `ANTHROPIC_API_KEY` | A Claude API key: https://console.anthropic.com → **API keys** → **Create key**. Paid per use: each answer costs a fraction of a rupee. |
| `FIREBASE_SERVICE_ACCOUNT` | Firebase **Project settings → Service accounts → Generate new private key**. Paste the whole JSON file. |

The Claude key goes only into Google Secret Manager, used by the backend. It is never in the app.

## 3. Deploy and rebuild
1. Recommended: add one more **variable**, `AI_ALLOWED_EMAILS`, set to your Google email
   (separate several with commas). Then only those accounts can use AI answers. Without it,
   anyone who signs in to your app can ask questions on your key, up to 300 a day each.
2. GitHub → **Actions → Deploy backend (Firebase) → Run workflow**. Wait for the green tick.
3. **Actions → Jarvis app (React Native) → Run workflow**. This rebuilds the app with sign-in turned on.
4. Install the new **Jarvis-App-apk**. Open **Settings → Sign in with Google**, then turn on
   **AI answers**.

<p align="center"><img src="demo/screenshots/web-02-welcome.png" alt="The welcome screen with Continue with Google" width="240"> <img src="demo/screenshots/web-11-settings.png" alt="Settings with Account and AI answers" width="240"></p>

## iPhone (optional, later)
An iPhone build needs an **Apple Developer account** ($99 a year) and a free **Expo account**.
With those, run `npx eas-cli build --platform ios` in `mobile/`.
For Google sign-in on iPhone, also add an iOS app in Firebase (bundle ID `com.jarvis.app`).
Then set the `GOOGLE_IOS_CLIENT_ID` and `GOOGLE_IOS_URL_SCHEME` variables (the reversed client ID).
