# Keep Room generated implementations and entities.
-keep class androidx.room.** { *; }
-keep class * extends androidx.room.RoomDatabase
-keepclassmembers class * {
    @androidx.room.* <fields>;
}
# Keep kotlinx coroutines debug metadata optional.
-dontwarn kotlinx.coroutines.**
# Keep Compose compose runtime.
-keep class androidx.compose.runtime.** { *; }
