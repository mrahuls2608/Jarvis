// Expo config. Values that differ per setup (Firebase, Google sign-in) come from EXPO_PUBLIC_* env vars.
const iosUrlScheme = process.env.EXPO_PUBLIC_GOOGLE_IOS_URL_SCHEME;

module.exports = {
  expo: {
    name: "Jarvis",
    slug: "jarvis",
    scheme: "jarvis",
    version: "6.0.0",
    orientation: "portrait",
    icon: "./assets/icon.png",
    userInterfaceStyle: "automatic",
    ios: {
      bundleIdentifier: "com.jarvis.app",
      supportsTablet: false,
      infoPlist: { ITSAppUsesNonExemptEncryption: false },
    },
    android: {
      package: "com.jarvis.app",
      versionCode: 1,
      adaptiveIcon: {
        backgroundColor: "#3366FF",
        foregroundImage: "./assets/android-icon-foreground.png",
        backgroundImage: "./assets/android-icon-background.png",
        monochromeImage: "./assets/android-icon-monochrome.png",
      },
      predictiveBackGestureEnabled: false,
    },
    web: { favicon: "./assets/favicon.png", name: "Jarvis" },
    plugins: [
      "expo-web-browser",
      ["expo-build-properties", { android: { minSdkVersion: 26 } }],
      ["expo-speech-recognition", {
        microphonePermission: "Jarvis listens for your voice commands while driving mode is on.",
        speechRecognitionPermission: "Jarvis turns what you say into commands. Nothing is saved.",
      }],
      ["expo-calendar", { calendarPermission: "Jarvis reads today's events when you ask what's on your calendar." }],
      ["expo-contacts", { contactsPermission: "Jarvis finds the person you ask it to call." }],
      ...(iosUrlScheme ? [["@react-native-google-signin/google-signin", { iosUrlScheme }]] : []),
    ],
  },
};
