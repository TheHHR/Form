# App has no reflection-based serialization; defaults are enough for our own code.


# Glance widgets run through WorkManager (Room, reflection) and DataStore protobuf-lite; with R8 full mode the
# widget never left its loading layout in release builds.
# shortcut: keeps these three libraries whole (a few hundred KB); narrow to exact classes if APK size matters.
-keep class androidx.glance.** { *; }
-keep class androidx.work.** { *; }
-keep class androidx.datastore.** { *; }

# Widget buttons: Glance creates ActionCallbacks by class name. Its own keep rule has no members, and R8 full mode then
# drops the no-arg constructor, so the +250 ml water button did nothing in release builds.
-keep class * implements androidx.glance.appwidget.action.ActionCallback { <init>(); }
