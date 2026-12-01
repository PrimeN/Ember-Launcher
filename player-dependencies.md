# Player dependencies and verification

JVM tests and native-file inspection do not establish hardware playback results.

## Playback architecture

- **A second internal engine:** Media3 and the TV decoder remain the normal route.
  Automatic mode can try libmpv for remaining container/decoder/output failures and
  selected styled ASS subtitles. Legacy WMV/ASF/RM/VOB-class files can start there.
  The same Ember controls, resume position and server reporting owner remain in use.
  Standard and Compatibility can also be selected explicitly. This broadens the
  playback routes without requiring a separate player app.
- **Sound recovery:** An encoded HDMI-output failure can try decoded PCM. Audio and
  video have independent, bounded recovery choices, reset for the next item. One
  bad file does not force software video on the following episode. Compatibility
  also has a bounded decoded-audio retry after a parsed-audio failure.
- **Safer HDR decisions:** DV7 or DV8 with explicit HDR10 metadata can use a compatible
  base-layer route. DV5 is not treated as ordinary HDR10 HEVC. This avoids an incorrect
  fallback; it does not create Dolby Vision support on an unsupported display.
- **Better captions:** Known subtitles appear before slower providers finish. Manual
  selections/Off survive part changes. Embedded and external timing/speed controls
  use the same meaning across engines. TTML and frame-rate-aware MicroDVD, bounded
  ZIP matching, UTF-16 text, authored styles, system caption style, native libass,
  manual SRT/VTT/ASS/TTML/SAMI and paired IDX+SUB or SUP files are included. Compatibility
  has a secondary subtitle track and its own delay, with an explicit private
  fontconfig file pointing to Android system fonts. No font files are copied or
  redistributed. Normal text files retain the
  Media3 overlay when that is the appropriate parser.
- **Files and folders:** Quick settings → Open media opens Android's file/USB picker
  or saved SMB3, WebDAV, SFTP, FTP and FTPS folders. Multi-file playback has queue
  editing, previous/next, repeat item/queue and a repeat range. Local files retain
  positions and track preferences under hashed identities. Local seek thumbnails
  use small, on-demand frames on Android 8.1+; Android 8.0 skips that preview.
- **Finding a NAS:** Open media → Network folders → Add network folder can find
  SMB servers advertised on the local network and browse authenticated disk shares.
  Discovery lasts at most 15 seconds, stops when the dialog closes, and never runs
  during launcher startup. Manual addresses remain available for servers without
  discovery or share-enumeration support. Credentials stay encrypted; enumeration
  uses the same signing/encryption policy as playback.
- **Scene bookmarks:** Playback options → Bookmarks saves named timestamps, with
  rename, remove and precise seek. Bookmarks follow the current activity/profile
  scope and are included in backups. Limits are 50 per title and 512 titles; reaching
  a limit does not delete saved bookmarks. Live channels and trailers omit this menu.
- **Decoder memory:** After stable Standard video playback, optional device-local
  hints remember a working decoder for that codec/resolution/HDR profile. Manual
  rules take priority. Hints expire after seven days and are invalidated by app,
  firmware or codec-module changes. Remembered software video shortcuts are limited
  to SDR up to 1080p. Settings → Player provides a reset; hints are not backed up.
- **Efficiency:** Normal playback keeps the hardware-first route. Indexed cue lookup
  avoids scanning every earlier subtitle every tick; parsing runs off the UI thread.
  Picture debanding, smoothing and higher-quality scalers are optional and off or
  inexpensive by default. The native demux cache is bounded (48 MiB forward/16 MiB back).
  A movie is streamed with byte ranges rather than downloaded as one large file.
- **Private transport:** Network accounts use verified Keystore-backed encryption,
  with no new plaintext fallback. SMB3 requests encryption/signing, SFTP requires a
  verified SHA256 host key, and FTPS uses system certificate/hostname verification.
  WebDAV blocks cross-origin credential redirects. Compatibility HTTP is relayed
  on loopback through OkHttp, verifies TLS, refuses HTTPS downgrades, strips private
  headers across origins and rewrites adaptive references/templates. The relay uses
  random tokens, bounded workers/headers, read-only methods and no disk body cache.
  Streams/calls/descriptors/temp subtitles close with the owning session. Remote
  protocol cleanup runs off the UI thread so a slow server cannot block closing
  the player. Phone setup
  is unrelated and is not enabled by opening a media file.

## Direct dependencies

All versions are pinned in `app/build.gradle.kts`.
No new API key, account, repository secret, NDK installation or manually supplied
native binary is required for an ordinary Gradle build.

| Dependency | Version | Purpose |
|---|---|---|
| Nuvio Media3 fork (`app/libs/*.aar`) | 1.8.0 | Built-in engine: common, extractor, datasource, ExoPlayer, HLS |
| Nuvio FFmpeg audio / libgav1 (`app/libs`) | n7.0.2 LGPL / 1.8.0 | Software audio decoders, AV1 |
| AndroidX Media3 DASH, RTSP, SmoothStreaming, UI, Effect | 1.8.0 | Stock modules the fork leaves out |
| Nuvio nuvio-libass and IAMF decoder (`app/libs`) | NuvioTV main | Styled subtitles on their own layer, immersive audio |
| `io.github.abdallahmehiz:mpv-android-lib` | 0.2.2 | Compatibility engine (Nuvio's) and native libass captions |
| `com.hierynomus:smbj` | 0.15.0 | Encrypted/signed SMB3 file access |
| `com.rapid7.client:dcerpc` | 0.12.13 | Authenticated SMB share enumeration |
| `commons-io:commons-io` / `org.apache.commons:commons-lang3` | 2.21.0 / 3.22.0 | RPC I/O and value helpers |
| `com.github.mwiede:jsch` | 2.28.8 | SFTP with a pinned host key |
| `commons-net:commons-net` | 3.13.0 | FTP and certificate-verified FTPS |

The built-in engine is [Nuvio](https://github.com/NuvioMedia/NuvioTV)'s (GPL v3), by NuvioMedia, taken through the
Nuvio KE fork: its Media3 1.8.0 fork replaces the stock core modules,
whose provenance and rebuild steps are in Nuvio's `app/libs/README.md`.
Media3 includes an AVI extractor; the compatibility
engine provides another route for variants the normal pipeline cannot handle.

SMBJ's runtime dependencies include SLF4J API 2.0.9, Bouncy Castle 1.79, mbassador
1.3.0 and asn-one 0.6.0. Commons IO is pinned to 2.21.0. SMBJ-RPC uses the existing SMBJ 0.15.0 transport; its older transitive dependencies are not imported. Gradle resolves these;
no logging backend that records private requests was added.

### Android SMB RPC adaptation and rebuild

`PrepareSmbRpc` in `app/build.gradle.kts` downloads the unmodified Maven Central
`com.rapid7.client:dcerpc:0.12.13` JAR, verifies SHA256
`ea3f970d4b6f5bedbca843551b9c4fe250de34942aa02e02a7f957a402f5cbb8`,
then rewrites constant-pool references from desktop-only
`java.rmi.UnmarshalException` and `java.rmi.MarshalException` to Ember's
`RpcParseException` (`IOException`).
Both constructor signatures, protocol instructions and upstream resource files
remain intact. This is an Ember modification, not an upstream Android release.
It does not suppress missing-class warnings or bundle a desktop RMI runtime.
The source for the exact dependency is available from
[SMBJ-RPC tag dcerpc-0.12.13](https://github.com/rapid7/smbj-rpc/tree/dcerpc-0.12.13)
and the matching Maven `-sources.jar`; its complete license is bundled in
`app/src/main/assets/licenses/SMBJ-RPC-BSD.txt` and shown in Legal.

An ordinary `gradle :app:assembleRelease` rebuilds the adapted JAR automatically
under `app/build/android-smb-rpc/`. No generated JAR is committed. Removing that
directory and rebuilding reproduces it from the pinned artifact. A unit test
exercises a malformed RPC response through the adapted exception path.

## Native libraries

The compatibility engine is Nuvio's: [mpv-android-lib 0.2.2](https://github.com/abdallahmehiz/mpv-android/tree/v0.2.2)
(`io.github.abdallahmehiz:mpv-android-lib`), loaded unmodified. Its FFmpeg is shared (`libav*.so`);
the built-in engine's FFmpeg audio decoder links its own statically (`libffmpegJNI.so`), so the two
never share a library name. mpv's log is switched off (`msg-level=all=no`) because it can carry links.

- `app/proguard-rules.pro` preserves JNI observers/classes, reflective SFTP/crypto
  implementations and SMB event handlers for release shrinking. Optional desktop
  Kerberos/agent/logging/EL references are scoped out; SMB explicitly uses NTLM
  password authentication. An APK/device load remains part of later acceptance.

Example checks (Python 3 / `readelf` for the native audit):

```sh
gradle :app:compileDebugKotlin :app:testDebugUnitTest :app:lintDebug :app:mergeDebugNativeLibs
```

These commands do not assemble an APK. Inspect lint's XML error severities too:
this repository's existing configuration does not abort automatically on lint errors.

## Source and license inventory

The Android wrapper is MIT; that does not describe the whole native stack. The
pinned build enables FFmpeg GPL/version3 and carries GPL obligations. License texts
are bundled in `app/src/main/assets/licenses/`, and Settings → Legal links this
inventory. When distributing binaries, provide the corresponding source, upstream
sources/build scripts and Ember's local transformations together; an MIT label on
the wrapper does not remove that requirement.

- [mpv-android-lib v0.2.2 source](https://github.com/abdallahmehiz/mpv-android/tree/v0.2.2), including
  `buildscripts/` (mpv, FFmpeg with GPL/version3, libass, dav1d, libplacebo, mbedTLS, FreeType, HarfBuzz,
  FriBidi, libunibreak, libxml2, Lua).
- [Nuvio](https://github.com/NuvioMedia/NuvioTV), GPLv3: Media3 1.8.0 fork AARs (sources at
  halibiram/media, branch `feature/nuvio-engine-config-api`), FFmpeg n7.0.2 LGPL audio decoder, libgav1.
- [Media3](https://github.com/androidx/media), Apache 2.0;
  [SMBJ](https://github.com/hierynomus/smbj), Apache 2.0;
  [JSch](https://github.com/mwiede/jsch), BSD style;
  [Commons Net](https://github.com/apache/commons-net), Apache 2.0.

## Limits that still require device acceptance

IntroDB provides optional read-only skip markers. VVC/H.266 routing uses the
bundled compatibility decoder. Support and output still require device testing.

Compilation, JVM fixtures and ELF inspection do not prove actual hardware decoding,
HDR/color accuracy, HDMI passthrough, surface recreation, D-pad behavior or projector
performance. Test the matrix on both capable and constrained TV devices, including
server multipart transitions, receiver changes, USB providers and real network shares.
There is no “all formats” guarantee: DRM/provider licenses, unsupported Dolby Vision
layers, HDMI limits and CPU/GPU capacity remain real boundaries.

Standard playback integrates Media3's Java/JNI extension and
Fraunhofer r3.0.2 for ARM64/ARM32 only. No new Maven artifact is required. The
complete unmodified Fraunhofer source archive, full license, native checksums,
rebuild steps and wrapper changes are recorded in
[the MPEG-H native directory](app/native/mpegh/README.md). The Standard player
can decode supported unencrypted MPEG-H to stereo PCM; Compatibility/libmpv does
not use this extension. Software preference changes renderer priority instead of
forcing an FFmpeg-only gate, so it retains MPEG-H and device-only AC-4
fallbacks. TV decoders only continues to exclude software extensions. AC-4 still
requires device support; no software AC-4 or IAMF decoder is bundled.

Software HDR
preservation/tone mapping is not advertised as equivalent to the TV's HDR pipeline.
mpv-android-lib's FFmpeg includes the BWDIF/YADIF, scale/format and audio filters (including `acompressor` for Night listening). Compatibility
playback exposes Off (default), Automatic and Always deinterlacing. Automatic uses
frame flags; the decoder-copy path makes CPU filter inputs readable. Progressive
frames bypass the automatic filter, although enabled copying can still add cost.
Host tests cover field order/frame counts and combing; real HDR/interlaced and
device performance acceptance is still required.
Playback uses foreground video and picture-in-picture.
