import { Platform } from "react-native";
import { Easing } from "react-native-reanimated";
import * as Haptics from "expo-haptics";

export const EASE_OUT = Easing.bezier(0.23, 1, 0.32, 1);
export const EASE_IN_OUT = Easing.bezier(0.77, 0, 0.175, 1);

/** One haptic per user action, alongside a visual change. Silently does nothing on web. */
export function tap(kind: "light" | "medium" | "success" = "light") {
  if (Platform.OS === "web") return;
  try {
    if (kind === "success") void Haptics.notificationAsync(Haptics.NotificationFeedbackType.Success);
    else void Haptics.impactAsync(kind === "medium" ? Haptics.ImpactFeedbackStyle.Medium : Haptics.ImpactFeedbackStyle.Light);
  } catch { /* no haptics on this device */ }
}
