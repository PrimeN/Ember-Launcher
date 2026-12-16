# Ember TV release build: R8 shrinks and optimises the code, which makes Compose start and scroll
# noticeably faster on TV boxes. Most libraries ship their own rules; these cover the rest.

# Keep line numbers so crash logs (Settings > About > Crash log) point at the right place.
-keepattributes SourceFile,LineNumberTable,*Annotation*,Signature,InnerClasses,EnclosingMethod
-renamesourcefileattribute SourceFile

# Temporary, for Settings > Storage & diagnostics > Scroll timing: Ember's own class and method names stay readable
# so its samples name the code (R8 still shrinks and optimises it). Remove once scrolling is settled.
-keepnames class app.ember.tv.** { *; }

# kotlinx.serialization: our @Serializable models and their generated serializers.
-keepclassmembers @kotlinx.serialization.Serializable class app.ember.tv.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class app.ember.tv.**$$serializer { *; }
-keepclassmembers class app.ember.tv.** {
    *** Companion;
}
-keepclasseswithmembers class app.ember.tv.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# NewPipe Extractor (experimental in-app trailers) runs YouTube's player JavaScript with Rhino,
# which loads classes by name.
-keep class org.schabi.newpipe.extractor.** { *; }
-keep class org.mozilla.javascript.** { *; }
-keep class org.mozilla.classfile.ClassFileWriter
-dontwarn org.mozilla.javascript.**
-dontwarn org.mozilla.classfile.**
-dontwarn java.beans.**
-dontwarn javax.script.**
-dontwarn jdk.dynalink.**
-dontwarn org.jsoup.**
-dontwarn com.google.re2j.**

# Nuvio's engine: the FFmpeg and AV1 decoders and the fork's native allocator/sample queue are
# reached by name from their .so files.
-keep class androidx.media3.decoder.ffmpeg.** { *; }
-keep class androidx.media3.decoder.av1.** { *; }
-keep class androidx.media3.exoplayer.upstream.DefaultAllocatorNative {
    native <methods>;
}
-keep class androidx.media3.exoplayer.source.SampleDataQueueNative {
    native <methods>;
}
-keep class androidx.media3.exoplayer.upstream.Allocation {
    <init>(java.nio.ByteBuffer, int, long);
    public long nativeHandle;
}
# #493: PlaybackEngine dispatches these proxy methods by their Java names.
-keepclassmembers,allowoptimization interface androidx.media3.common.Player {
    void addListener(...);
    void removeListener(...);
    void prepare();
    void release();
    void stop();
    long getCurrentPosition();
    long getContentPosition();
    void seek*(...);
    void setMediaItem*(...);
    void replaceMediaItem*(...);
    void removeMediaItem*(...);
    void clearMediaItems();
    void setTrackSelectionParameters(...);
    void setVideoSurface*(...);
    void setVideoTextureView(...);
    void clearVideo*(...);
}
-keepclassmembers,allowoptimization interface androidx.media3.exoplayer.ExoPlayer {
    *** getVideoFormat();
    *** getAudioFormat();
    void setMediaSource*(...);
}
-keepclassmembers,allowoptimization interface androidx.media3.common.Player$Listener {
    void onEvents(...);
}

# Media3 discovers the MPEG-H renderer by name; JNI also accesses decoder fields.
-keep class androidx.media3.decoder.mpegh.** { *; }
-keep class androidx.media3.decoder.SimpleDecoderOutputBuffer { *; }
-keepclasseswithmembernames class * {
    native <methods>;
}

# EncryptedSharedPreferences (Tink) and OkHttp optional platform classes.
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn com.google.api.client.**
-dontwarn org.joda.time.**

# The screensaver is started by the system by class name (also kept by the manifest).
-keep class app.ember.tv.screensaver.EmberDream { *; }

# libmpv JNI observers are called by their original class/member names.
-keep class is.xyz.mpv.** { *; }
# libass (NuvioTV's nuvio-libass): its .so builds frames and calls back by name; Ember reads the
# handler's frame listener by name. IAMF: the decoder's JNI.
-keep class com.nuvio.tv.libass.** { *; }
-keep class androidx.media3.decoder.iamf.** { *; }

# SFTP selects crypto implementations by class name; SMB's provider registers algorithms reflectively.
-keep class com.jcraft.jsch.** { *; }
-keep class org.bouncycastle.** { *; }
# SMBJ's event bus invokes annotated handlers, which need to survive release shrinking.
-keepattributes *Annotation*
-keepclassmembers class * {
    @net.engio.mbassy.listener.Handler <methods>;
}

# Not offered by Ember: desktop Kerberos/SSH agents, Log4j or event-bus EL conditions.
# SMB uses NTLM password authentication; SFTP explicitly selects password/keyboard authentication.
-dontwarn com.sun.jna.**
-dontwarn org.ietf.jgss.**
-dontwarn org.newsclub.net.unix.**
-dontwarn org.apache.logging.log4j.**
-dontwarn javax.el.**

# System access (#408): libadb-android and its SPAKE2 pairing use JNI and Conscrypt by name.
-keep class io.github.muntashirakon.** { *; }
-keep class org.conscrypt.** { *; }

# Nuvio's Dolby Vision bridge: JNI functions are bound by class and method name.
-keep class app.ember.tv.player.nuvio.DoviBridge { native <methods>; }
