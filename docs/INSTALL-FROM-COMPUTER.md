# Install the full Jarvis from a computer (USB cable)

<img src="media/steps-install.svg" alt="Steps: platform-tools, USB debugging, download, adb install, allow access" width="100%">

The full version reads Google Maps (next turn, time to reach), the song name and WhatsApp/SMS
messages. Your phone's Play Protect blocks it when you install the APK on the phone itself.
Installing it from a computer with a USB cable usually gets past that block.
If your phone's **work policy** still blocks it, use the Basic version; don't try to get around the policy.

## 1. On the computer (once)
1. Download **Android SDK Platform-Tools** for Windows, Mac or Linux:
   https://developer.android.com/tools/releases/platform-tools
2. Unzip it, for example to `C:\platform-tools` (Windows) or `~/platform-tools` (Mac or Linux).

## 2. On the phone (once): turn on USB debugging
1. **Settings → About phone → Software information** (on vivo, **Version**).
   Tap **Software version** 7 times until it says "You are now a developer".
2. **Settings → System → Developer options** → turn on **USB debugging**.
3. Plug the phone into the computer. Choose **File transfer** when the phone asks,
   then tap **Allow** when it asks "Allow USB debugging?".

## 3. Download the full app
1. Open the latest build: https://github.com/mrahuls2608/Jarvis/actions/workflows/build-apk.yml
   → newest green run → **Artifacts** → **Jarvis-apk** (not Jarvis-Basic-apk).
2. Unzip it. You get `Jarvis.apk`. Put it in the platform-tools folder.

## 4. Install
Open a terminal in the platform-tools folder:
- Windows: open the folder, type `cmd` in the address bar and press Enter.
- Mac or Linux: open Terminal, then `cd ~/platform-tools`.

```
adb devices          # should list your phone as "device"
adb install -r Jarvis.apk
```
(Mac or Linux: `./adb` instead of `adb`.) `Success` means it's installed.
If it says *INSTALL_FAILED_UPDATE_INCOMPATIBLE*, run `adb uninstall com.jarvis.drive` and install again.

## 5. Allow notification access (once)
1. Open Jarvis and tap **Allow notification access**.
2. If Android says **Restricted setting**: go to **Settings → Apps → Jarvis**, tap the **⋮** menu
   (top right) → **Allow restricted settings**, then try again.
3. Then also set **Settings → Apps → Jarvis → Battery → Unrestricted**.

You can now unplug the phone and turn **USB debugging** off again.

<p align="center"><img src="media/android.gif" alt="Jarvis running on Android: tap the cloud, then talk" width="240"></p>
