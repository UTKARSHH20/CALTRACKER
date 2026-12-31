# Rules for the release build's R8 pass. Everything else is covered by the consumer rules the
# libraries ship themselves (Compose, CameraX, Health Connect, AndroidX).

# Keep the metadata a crash report needs to be readable, and the annotations some libraries look
# up by reflection at runtime.
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,MethodParameters,SourceFile,LineNumberTable

# ML Kit resolves its barcode scanner and model loader by name and reads the models from assets.
# Keeping its own classes costs a little dex and removes the one reflective path in the app that
# R8 cannot see into.
-keep class com.google.mlkit.** { *; }
-dontwarn com.google.mlkit.**

# Health Connect's client talks to the platform service through generated proxies it finds by name.
-keep class androidx.health.connect.client.** { *; }
-dontwarn androidx.health.connect.client.**

# Compose tooling types are referenced only from previews and the JVM render tests.
-dontwarn androidx.compose.ui.tooling.**
