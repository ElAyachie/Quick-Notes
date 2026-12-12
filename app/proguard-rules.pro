# Keep line numbers for readable crash stack traces.
-keepattributes SourceFile,LineNumberTable

# MediaPipe Tasks Text (Universal Sentence Encoder) uses JNI and protobuf reflection.
-keep class com.google.mediapipe.** { *; }
-dontwarn com.google.mediapipe.**
-keep class com.google.protobuf.** { *; }
-dontwarn com.google.protobuf.**
-keep class com.google.flogger.** { *; }
-dontwarn com.google.flogger.**

# Opening hours evaluator uses generated parser/AST classes.
-keep class io.leonard.** { *; }
-keep class ch.poole.openinghoursparser.** { *; }
-dontwarn io.leonard.**
-dontwarn ch.poole.openinghoursparser.**

# App widgets, Quick Settings tile, and manifest-referenced components.
-keep public class com.myapp.quicknotes.widget.** { *; }
-keep public class com.myapp.quicknotes.reminders.** { *; }
-keep public class com.myapp.quicknotes.ui.MainActivity { *; }
-keep public class com.myapp.quicknotes.ui.**.*Fragment { *; }
-keep public class com.myapp.quicknotes.ui.**.*ViewModel { *; }
