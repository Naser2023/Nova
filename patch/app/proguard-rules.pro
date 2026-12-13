-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.nova.stream.**$$serializer { *; }
-keepclassmembers class com.nova.stream.** { *** Companion; }
-keepclasseswithmembers class com.nova.stream.** { kotlinx.serialization.KSerializer serializer(...); }
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# --- Embedded torrent engine (libtorrent4j uses JNI/SWIG and TorrentStream uses reflection) ---
-keep class org.libtorrent4j.** { *; }
-keep class com.frostwire.jlibtorrent.** { *; }
-keep class com.github.se_bastiaan.torrentstream.** { *; }
-keepclasseswithmembernames class * { native <methods>; }
-dontwarn org.libtorrent4j.**
-dontwarn com.frostwire.jlibtorrent.**
-dontwarn com.github.se_bastiaan.torrentstream.**
