# Keep Room entities, DAOs, engine, updater, usage, calls & wellbeing classes
-keep class com.notifocus.app.data.** { *; }
-keep class com.notifocus.app.engine.** { *; }
-keep class com.notifocus.app.updater.** { *; }
-keep class com.notifocus.app.usage.** { *; }
-keep class com.notifocus.app.calls.** { *; }
-keep class com.notifocus.app.wellbeing.** { *; }

# OkHttp optional annotations
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
