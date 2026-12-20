import { useEffect, useState } from "react";
import { Platform } from "react-native";
import {
  GoogleAuthProvider,
  onAuthStateChanged,
  signInWithCredential,
  signInWithPopup,
  signOut as firebaseSignOut,
  type User,
} from "firebase/auth";
import { firebase } from "./firebase";

const webClientId = process.env.EXPO_PUBLIC_GOOGLE_WEB_CLIENT_ID;
const iosClientId = process.env.EXPO_PUBLIC_GOOGLE_IOS_CLIENT_ID;

let configured = false;
async function nativeGoogle() {
  const mod = await import("@react-native-google-signin/google-signin");
  if (!configured) {
    mod.GoogleSignin.configure({ webClientId, iosClientId });
    configured = true;
  }
  return mod;
}

/** Signs in with your Google account. Throws with a readable message when it can't. */
export async function signInWithGoogle(): Promise<void> {
  const fb = firebase();
  if (!fb) throw new Error("Accounts aren't set up in this build yet.");
  if (Platform.OS === "web") {
    await signInWithPopup(fb.auth, new GoogleAuthProvider());
    return;
  }
  if (!webClientId) throw new Error("Google sign-in isn't set up in this build yet.");
  const { GoogleSignin, isSuccessResponse } = await nativeGoogle();
  if (Platform.OS === "android") await GoogleSignin.hasPlayServices({ showPlayServicesUpdateDialog: true });
  const res = await GoogleSignin.signIn();
  if (!isSuccessResponse(res)) return; // cancelled
  const idToken = res.data.idToken;
  if (!idToken) throw new Error("Google didn't return a sign-in token.");
  await signInWithCredential(fb.auth, GoogleAuthProvider.credential(idToken));
}

export async function signOut(): Promise<void> {
  const fb = firebase();
  if (!fb) return;
  if (Platform.OS !== "web" && webClientId) {
    try {
      const { GoogleSignin } = await nativeGoogle();
      await GoogleSignin.signOut();
    } catch {
      /* already signed out of Google */
    }
  }
  await firebaseSignOut(fb.auth);
}

/** The signed-in user, or null. */
export function useUser(): User | null {
  const [user, setUser] = useState<User | null>(() => firebase()?.auth.currentUser ?? null);
  useEffect(() => {
    const fb = firebase();
    if (!fb) return;
    return onAuthStateChanged(fb.auth, setUser);
  }, []);
  return user;
}
