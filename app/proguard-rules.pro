# Git Dailer R8 rules. Hilt, Room, Compose and AndroidX ship their own consumer rules.

# Telecom/receivers/services are referenced from the manifest (kept by AAPT rules automatically).

# Backup format uses org.json from the platform: nothing to keep.

# Keep enum names used for persisted settings, Room columns and the backup format.
-keepclassmembers enum com.gitdailer.core.model.** {
    <fields>;
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# libphonenumber loads metadata resources by name.
-keep class com.google.i18n.phonenumbers.** { *; }
-dontwarn com.google.i18n.phonenumbers.**

# Keep stack traces useful in exported diagnostics.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
