-keepattributes Signature
-keepattributes *Annotation*

-keep class com.elvora.farmmanager.data.backup.** { *; }
-keep class com.elvora.farmmanager.data.cloud.** { *; }
-keep class com.elvora.farmmanager.data.local.entity.** { *; }

-keepclassmembers class * {
    @com.google.gson.annotations.SerializedName <fields>;
}
