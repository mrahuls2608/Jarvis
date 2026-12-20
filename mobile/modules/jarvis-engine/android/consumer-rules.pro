# The offline speech model (Vosk) talks to native code through JNA, which uses reflection.
-dontwarn java.awt.**
-keep class com.sun.jna.** { *; }
-keepclassmembers class * extends com.sun.jna.** { public *; }
-keep class org.vosk.** { *; }
# The Jarvis engine is started by name (service) and called from React Native.
-keep class com.jarvis.drive.** { *; }
-keep class expo.modules.jarvisengine.** { *; }
