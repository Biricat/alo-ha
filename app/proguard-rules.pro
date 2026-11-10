# MediaPipe and secp256k1 are reached through JNI and reflection, which R8 can't see.
-keep class com.google.mediapipe.** { *; }
-keep class com.google.protobuf.** { *; }
-dontwarn com.google.mediapipe.**
-dontwarn com.google.protobuf.**
-keep class fr.acinq.secp256k1.** { *; }
# MediaPipe logs through Flogger, which finds its caller by class name on the stack; renamed, MediaPipe's Graph
# fails to load ("no caller found on the stack") and on-device topic, tone and For you models never start.
-keep class com.google.common.flogger.** { *; }
-dontwarn com.google.common.flogger.**

# ML Kit's native language-ID and translation code looks Java classes up by name; renaming them makes
# detection quietly return "undetermined" in release builds.
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.internal.mlkit_** { *; }
-dontwarn com.google.mlkit.**

# LiteRT (TensorFlow Lite) binds its Java classes from native code.
-keep class org.tensorflow.lite.** { *; }
-keep class com.google.ai.edge.litert.** { *; }
-dontwarn org.tensorflow.lite.**
