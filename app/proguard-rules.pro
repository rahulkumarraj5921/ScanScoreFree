# ScanScore Free R8 / ProGuard rules
-keepattributes Signature,*Annotation*,EnclosingMethod,InnerClasses,SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Gson generic TypeToken preservation (required by JsonCodec & BackupRestoreManager)
-keep class com.google.gson.reflect.TypeToken { *; }
-keep class * extends com.google.gson.reflect.TypeToken { *; }
-keep class * implements com.google.gson.TypeAdapterFactory
-keep class * implements com.google.gson.JsonSerializer
-keep class * implements com.google.gson.JsonDeserializer

# Keep serialized data models, Room entities/DAOs, and JSON Backup payload field names intact
-keep class com.freeomr.scanscore.domain.model.** { *; }
-keep class com.freeomr.scanscore.data.local.** { *; }
-keep class com.freeomr.scanscore.data.export.FullBackupPayload { *; }
-keep class com.freeomr.scanscore.data.export.ReportOptions { *; }

# Keep Room generated database implementations safe
-keep class * extends androidx.room.RoomDatabase { *; }

# Strip verbose/debug logging from release binaries
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}
