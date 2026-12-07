# R8 rules for the release APK. Most come with the libraries themselves: the Meta toolkit keeps all of
# com.meta.wearable / com.facebook.wearable / com.facebook.jni (its JNI), kotlinx-serialization keeps the
# generated serializers, OkHttp and Compose bring their own. The app itself uses no reflection.

# Readable stack traces in the log: line numbers stay, the file names are replaced by one word.
# Map names back with the mapping.txt kept next to the APK (CI artifact MailPilotGlance).
-keepattributes LineNumberTable,SourceFile
-renamesourcefileattribute SourceFile

# The wire messages: the plugin's serializers are reached through Companion.serializer().
-keepattributes *Annotation*, InnerClasses
-keepclassmembers @kotlinx.serialization.Serializable class io.github.jensvh.mailpilot.glance.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
