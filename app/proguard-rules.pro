# Echoic ProGuard / R8 release optimization rules

# Preserve line numbers for clean crash stack traces
-keepattributes SourceFile,LineNumberTable,*Annotation*,Signature,InnerClasses,EnclosingMethod

# Kotlinx Serialization
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.example.data.**$$serializer { *; }
-keepclassmembers class com.example.data.** {
    *** Companion;
}
-keepclasseswithmembers class com.example.data.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.example.jam.**$$serializer { *; }
-keepclassmembers class com.example.jam.** {
    *** Companion;
}
-keepclasseswithmembers class com.example.jam.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class com.example.service.** { *; }
-dontwarn com.google.zxing.**

# Room Database & DAOs
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-dontwarn androidx.room.paging.**

# Media3 / ExoPlayer & Session
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**

# OkHttp & Coroutines
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# AppWidget & RemoteViews reflection calls (e.g. setColorFilter)
-keepclassmembers class android.widget.ImageView {
    public void setColorFilter(int);
}
-keepclassmembers class android.widget.ImageButton {
    public void setColorFilter(int);
}
