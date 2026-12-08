# Keep Room entities, DAOs, engine & updater classes
-keep class com.notifocus.app.data.** { *; }
-keep class com.notifocus.app.engine.** { *; }
-keep class com.notifocus.app.updater.** { *; }

# OkHttp optional annotations
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
