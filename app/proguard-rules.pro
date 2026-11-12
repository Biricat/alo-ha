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

# libmarumaru_bergamot.so and libmarumaru_lid.so bind these by name (Java_app_marumaru_*).
-keep class app.marumaru.FastText { native <methods>; }
-keep class app.marumaru.Bergamot { native <methods>; }

# LiteRT (TensorFlow Lite) binds its Java classes from native code.
-keep class org.tensorflow.lite.** { *; }
-keep class com.google.ai.edge.litert.** { *; }
-dontwarn org.tensorflow.lite.**

# LiteRT's AiPackModelProvider (Play-delivered models) needs Play services, which the app leaves out; it's never used.
-dontwarn com.google.android.gms.tasks.**
-dontwarn com.google.android.play.core.aipacks.**

# Ktor and coroutines (shared networking, Nostr WebSockets): shrunk by R8, WebSocket frames never arrive
# ("no relay answered"). Keeping Ktor alone isn't enough; both whole works.
-keep class io.ktor.** { *; }
-keep class kotlinx.coroutines.** { *; }
-dontwarn java.lang.management.**
