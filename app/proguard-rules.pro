# These are written to and read from JSON by name.
-keep class app.cmhy.core.** { *; }
-keep class app.cmhy.Saved { *; }
-keepattributes Signature, InnerClasses, EnclosingMethod
-keep class * extends com.google.gson.reflect.TypeToken
-dontwarn org.checkerframework.**
