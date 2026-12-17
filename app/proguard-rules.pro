# SocialLite ProGuard rules
-keepattributes *Annotation*
-keepclassmembers class * extends androidx.room.RoomDatabase {
    public abstract ** *();
}
