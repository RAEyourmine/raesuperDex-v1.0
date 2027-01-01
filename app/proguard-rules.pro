# Keep AIDL interfaces and Shizuku UserService classes intact under R8
-keep class id.rae.superdex.IRaeService { *; }
-keep class id.rae.superdex.IRaeService$Stub { *; }
-keep class id.rae.superdex.IRaeService$Stub$Proxy { *; }
-keep class id.rae.superdex.shizuku.RaeUserService { *; }

# Shizuku reflection & binder preservation
-keep class rikka.shizuku.** { *; }
-dontwarn rikka.shizuku.**

# Keep parcelables and annotation metadata
-keepclassmembers class * implements android.os.Parcelable {
    public static final ** CREATOR;
}
