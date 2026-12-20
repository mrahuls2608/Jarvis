import { Platform } from "react-native";
import AsyncStorage from "@react-native-async-storage/async-storage";
import { getApp, getApps, initializeApp, type FirebaseApp } from "firebase/app";
import * as FirebaseAuth from "firebase/auth";
import { getFirestore, type Firestore } from "firebase/firestore";
import { getFunctions, type Functions } from "firebase/functions";

/**
 * The Firebase project's web config. These values are not secrets (Google says so); the
 * Firestore rules and the backend's sign-in check are what protect your data.
 * They come from EXPO_PUBLIC_* environment variables at build time (see mobile/README.md).
 */
const config = {
  apiKey: process.env.EXPO_PUBLIC_FIREBASE_API_KEY,
  authDomain: process.env.EXPO_PUBLIC_FIREBASE_AUTH_DOMAIN,
  projectId: process.env.EXPO_PUBLIC_FIREBASE_PROJECT_ID,
  appId: process.env.EXPO_PUBLIC_FIREBASE_APP_ID,
  messagingSenderId: process.env.EXPO_PUBLIC_FIREBASE_MESSAGING_SENDER_ID,
};

/** False until the Firebase project is set up: the app then works without an account. */
export const firebaseConfigured = Boolean(config.apiKey && config.projectId && config.appId);

export interface FirebaseServices {
  app: FirebaseApp;
  auth: FirebaseAuth.Auth;
  db: Firestore;
  functions: Functions;
}

let services: FirebaseServices | null = null;

export function firebase(): FirebaseServices | null {
  if (!firebaseConfigured) return null;
  if (services) return services;
  const app = getApps().length ? getApp() : initializeApp(config);
  let auth: FirebaseAuth.Auth;
  if (Platform.OS === "web") {
    auth = FirebaseAuth.getAuth(app);
  } else {
    // The React Native build of firebase/auth has this; the browser typings don't list it.
    const rnPersistence = (FirebaseAuth as unknown as {
      getReactNativePersistence: (s: typeof AsyncStorage) => FirebaseAuth.Persistence;
    }).getReactNativePersistence;
    try {
      auth = FirebaseAuth.initializeAuth(app, { persistence: rnPersistence(AsyncStorage) });
    } catch {
      auth = FirebaseAuth.getAuth(app); // already initialised (fast refresh)
    }
  }
  services = { app, auth, db: getFirestore(app), functions: getFunctions(app, "asia-south1") };
  return services;
}
