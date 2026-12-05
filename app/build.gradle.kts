import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.security.MessageDigest
import java.util.Properties
import java.security.SecureRandom
import java.time.Instant
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

/** Android has no java.rmi. Preserve RPC parsing failures through Ember's IOException
 * subtype, retaining both upstream constructor signatures and all protocol bytecode.
 */
@org.gradle.api.tasks.CacheableTask
abstract class PrepareSmbRpc : DefaultTask() {
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE)
    abstract val upstream: org.gradle.api.file.RegularFileProperty
    @get:OutputFile abstract val output: org.gradle.api.file.RegularFileProperty
    private fun androidClass(bytes:ByteArray):ByteArray {
        val result=ByteArrayOutputStream()
        DataInputStream(bytes.inputStream()).use {input->DataOutputStream(result).use {out->
            val magic=input.readInt();require(magic==0xCAFEBABE.toInt());out.writeInt(magic)
            out.writeShort(input.readUnsignedShort());out.writeShort(input.readUnsignedShort())
            val count=input.readUnsignedShort();out.writeShort(count)
            var slot=1
            while(slot<count) {
                val tag=input.readUnsignedByte();out.writeByte(tag)
                if(tag==1) {
                    val data=ByteArray(input.readUnsignedShort());input.readFully(data)
                    val value=String(data,Charsets.UTF_8)
                    val names=listOf("java/rmi/UnmarshalException","java/rmi/MarshalException")
                    require("java/rmi/" !in value || names.any {it in value}) {"Unexpected desktop RMI dependency"}
                    val patched=if(names.any {it in value})names.fold(value) {text,from->text.replace(from,"app/ember/tv/player/RpcParseException")}.toByteArray(Charsets.UTF_8) else data
                    out.writeShort(patched.size);out.write(patched)
                } else {
                    val size=when(tag) {3,4,9,10,11,12,17,18->4;5,6->8;7,8,16,19,20->2;15->3;else->error("Unknown class constant tag $tag")}
                    val data=ByteArray(size);input.readFully(data);out.write(data)
                    if(tag==5 || tag==6)slot++
                }
                slot++
            }
            input.copyTo(out)
        }}
        return result.toByteArray()
    }
    @TaskAction fun prepare() {
        val original=upstream.get().asFile
        val sha=MessageDigest.getInstance("SHA-256").digest(original.readBytes()).joinToString(""){"%02x".format(it)}
        require(sha=="ea3f970d4b6f5bedbca843551b9c4fe250de34942aa02e02a7f957a402f5cbb8") {"Unexpected SMB RPC artifact; review before upgrading."}
        val target=output.get().asFile;target.parentFile.mkdirs()
        ZipFile(original).use {source->ZipOutputStream(target.outputStream()).use {zip->
            source.entries().asSequence().forEach {entry->
                val data=source.getInputStream(entry).use {it.readBytes()}
                zip.putNextEntry(ZipEntry(entry.name).apply {time=0L})
                zip.write(if(entry.name.endsWith(".class"))androidClass(data) else data);zip.closeEntry()
            }
        }}
    }
}
val smbRpcUpstream by configurations.creating {isCanBeConsumed=false;isTransitive=false}
val prepareSmbRpc by tasks.registering(PrepareSmbRpc::class) {
    upstream.set(layout.file(provider {smbRpcUpstream.singleFile}))
    output.set(layout.buildDirectory.file("android-smb-rpc/dcerpc-0.12.13.jar"))
}

// MPEG-H is a standalone, statically linked decoder; APK support remains ARM-only.
val verifyMpeghNative by tasks.registering {
    inputs.dir(layout.projectDirectory.dir("native/mpegh"))
    inputs.files(fileTree("src/main/jniLibs") { include("**/libmpeghJNI.so") })
    doLast {
        val hashes = Properties().apply { file("native/mpegh/checksums.properties").inputStream().use { load(it) } }
        val expected = mapOf("arm64-v8a" to 183, "armeabi-v7a" to 40)
        val files = fileTree("src/main/jniLibs") { include("**/libmpeghJNI.so") }.files
        require(files.map { it.parentFile.name }.toSet() == expected.keys) { "MPEG-H must contain exactly the supported ARM ABIs" }
        for (library in files) {
            val abi = library.parentFile.name
            val bytes = library.readBytes()
            val sha = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
            require(sha == hashes.getProperty("$abi.sha256")) { "MPEG-H checksum mismatch: $abi" }
            require(ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getShort(18).toInt() == expected[abi]) { "MPEG-H CPU mismatch: $abi" }
        }
        val source = file("native/mpegh/source/mpeghdec-r3.0.2.tar.gz").readBytes()
        require(MessageDigest.getInstance("SHA-256").digest(source).joinToString("") { "%02x".format(it) } == hashes.getProperty("source.sha256")) { "MPEG-H source checksum mismatch" }
    }
}
tasks.named("preBuild") { dependsOn(verifyMpeghNative) }

// API keys live in local.properties (not committed) or in environment variables on CI.
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun key(name: String): String = System.getenv(name)?.takeIf { it.isNotBlank() }
    ?: localProps.getProperty(name).orEmpty()

// Escape values as Java string literals without logging build credentials.
fun javaString(value: String): String = "\"" + value
    .replace("\\", "\\\\").replace("\"", "\\\"")
    .replace("\r", "\\r").replace("\n", "\\n").replace("\t", "\\t") + "\""

/**
 * Your private set (API keys, addons, IPTV) from EMBER_PRIVATE_BUNDLE, encrypted with
 * EMBER_PRIVATE_PASSWORD so the APK only carries ciphertext. The TV asks for the password
 * (About: tap "0.1 First light" ten times). Format: 1 byte version, 16 bytes salt, 12 bytes IV,
 * AES-256-GCM of the JSON, key from PBKDF2-HMAC-SHA256 (210,000 rounds). Empty without both secrets.
 */
fun privateBundle(): String {
    val plain = key("EMBER_PRIVATE_BUNDLE").trim()
    val pass = key("EMBER_PRIVATE_PASSWORD")
    if (plain.isEmpty() || pass.isEmpty()) return ""
    val rnd = SecureRandom()
    val salt = ByteArray(16).also { rnd.nextBytes(it) }
    val iv = ByteArray(12).also { rnd.nextBytes(it) }
    val spec = PBEKeySpec(pass.toCharArray(), salt, 210_000, 256)
    val k = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    val c = Cipher.getInstance("AES/GCM/NoPadding")
    c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(k, "AES"), GCMParameterSpec(128, iv))
    val ct = c.doFinal(plain.toByteArray(Charsets.UTF_8))
    return Base64.getEncoder().encodeToString(byteArrayOf(1) + salt + iv + ct)
}

android {
    // libmpv and the Media3 native decoders each bring the NDK C++ runtime; one copy is packaged.
    packaging { jniLibs { pickFirsts += listOf("lib/*/libc++_shared.so") } }
    externalNativeBuild { cmake { path = file("src/main/cpp/CMakeLists.txt") } }
    namespace = "app.ember.tv"
    // API 37: needed by androidx.core 1.19, lifecycle 2.11 and Compose 1.12 (with AGP 9.1 or later).
    compileSdk = 37

    defaultConfig {
        // Nuvio's Dolby Vision bridge (libdovi from dovi_tool, prebuilt per ABI in app/native/libdovi).
        externalNativeBuild {
            cmake {
                arguments("-DDOVI_ENABLE_LIBDOVI=ON", "-DDOVI_LIBDOVI_PREBUILT_ROOT=${file("native/libdovi").absolutePath.replace('\\', '/')}")
            }
        }
        applicationId = "app.ember.tv"
        // Android TV 10 and newer (Google TV Streamer, onn boxes, current TVs and projectors).
        minSdk = 29
        targetSdk = 35
        // Seconds since 2020 keep builds ordered across repositories whose run counters differ.
        // CI pins the value for all Gradle invocations in the same build.
        val buildVersionCode = System.getenv("EMBER_VERSION_CODE")?.toInt()
            ?: Math.toIntExact(Instant.now().epochSecond - 1577836800L)
        require(buildVersionCode in 1..2100000000) { "EMBER_VERSION_CODE is outside Android's supported range" }
        versionCode = buildVersionCode
        versionName = "1.5.0"
        // ARM only: 64-bit, plus 32-bit for TV boxes that run a 32-bit Android on a 64-bit chip
        // (common on streaming boxes). x86 and x86_64 (emulators on PCs) are left out.
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }

        for (name in listOf(
            "TRAKT_CLIENT_ID", "TRAKT_CLIENT_SECRET",
            "WETRAKR_CLIENT_ID", "WETRAKR_CLIENT_SECRET",
            "SIMKL_CLIENT_ID", "MAL_CLIENT_ID", "TMDB_API_KEY", "WATCHMODE_API_KEY", "FANART_API_KEY",
            "STREAMING_AVAILABILITY_API_KEY", "MISTRAL_API_KEY",
        )) {
            buildConfigField("String", name, javaString(key(name)))
        }
        buildConfigField("String", "PRIVATE_BUNDLE", "\"${privateBundle()}\"")
        // Every update channel uses public releases, regardless of where the APK is compiled.
        buildConfigField("String", "UPDATE_REPO", "\"PrimeN/Ember-Launcher\"")
    }

    // Optional release signing, set up by the GitHub workflow from repository secrets.
    // Without it, build the debug APK instead.
    val releaseKeystore = System.getenv("EMBER_KEYSTORE_FILE")
    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = file(releaseKeystore)
                storePassword = System.getenv("EMBER_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("EMBER_KEY_ALIAS")
                keyPassword = System.getenv("EMBER_KEY_PASSWORD")
            }
        }
    }

    // Test addons: manifest links from TEST_ADDONS (local.properties or a repository secret),
    // separated by commas, spaces or new lines. Only debug builds get them; release builds never do,
    // so personal addon links cannot ship by accident.
    val testAddons = key("TEST_ADDONS").split(Regex("[\\s,]+")).filter { it.startsWith("http") }.joinToString(",")

    buildTypes {
        debug {
            buildConfigField("String", "TEST_ADDONS", "\"$testAddons\"")
        }
        release {
            // R8: smaller and faster code. Rules for libraries that need them are in proguard-rules.pro.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (releaseKeystore != null) signingConfig = signingConfigs.getByName("release")
            buildConfigField("String", "TEST_ADDONS", "\"\"")
        }
        if (providers.gradleProperty("includePerformanceTests").orNull == "true") {
            create("benchmark") {
                initWith(getByName("release"))
                // A separate, release-optimized test installation leaves the user's launcher,
                // accounts and preferences intact. It never ships in ordinary builds.
                applicationIdSuffix = ".benchmark"
                signingConfig = signingConfigs.getByName("debug")
                matchingFallbacks += listOf("release")
                if (providers.gradleProperty("generateStartupProfiles").orNull == "true") {
                    // Collect original class/method names. R8 rewrites these rules when the
                    // measured profiles are later packaged into the real release.
                    isMinifyEnabled = false
                    isShrinkResources = false
                }
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    lint {
        // Reported in the GitHub run summary; does not stop the build.
        abortOnError = false
        checkReleaseBuilds = false
        xmlReport = true
        htmlReport = true
        // Translations are added gradually.
        disable += setOf("MissingTranslation")
        lintConfig = file("lint.xml")
    }
    testOptions {
        // Android classes in plain JVM tests answer with defaults instead of throwing.
        unitTests.isReturnDefaultValues = true
        // UI regression tests run on the JVM with the app's real resources and manifest.
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.systemProperty("robolectric.dependency.repo.url", if (providers.gradleProperty("useMavenCentralMirror").orNull == "true") "https://gcp.mirrors.maven.org/maven2" else "https://repo.maven.apache.org/maven2")
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

// #408: conscrypt-android carries Android natives only; JVM unit tests use Robolectric's own Conscrypt.
configurations.matching { it.name.endsWith("UnitTestRuntimeClasspath") }.configureEach {
    exclude(group = "org.conscrypt", module = "conscrypt-android")
}

// Nuvio's playback engine: its Media3 1.8.0 fork replaces these stock modules (app/libs).
configurations.all {
    exclude(group = "androidx.media3", module = "media3-exoplayer")
    exclude(group = "androidx.media3", module = "media3-common")
    exclude(group = "androidx.media3", module = "media3-datasource")
    exclude(group = "androidx.media3", module = "media3-datasource-okhttp")
    exclude(group = "androidx.media3", module = "media3-exoplayer-hls")
    exclude(group = "androidx.media3", module = "media3-extractor")
}

dependencies {
    // Compatibility engine: Nuvio's libmpv (mpv-android-lib; MIT wrapper, GPL v3 mpv/FFmpeg build).
    implementation("io.github.abdallahmehiz:mpv-android-lib:0.2.2")
    implementation("androidx.core:core-ktx:1.19.1")
    // Installs the startup profiles shipped by Compose and the other libraries (plus Ember's own,
    // src/main/baseline-prof.txt), so code used at start is compiled ahead of time even when the
    // APK is side-loaded rather than installed from Google Play.
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
    // Background refresh of Home rows and the IPTV guide (Settings > Features).
    implementation("androidx.work:work-runtime-ktx:2.12.0")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.0")

    implementation(platform("androidx.compose:compose-bom:2026.09.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.tv:tv-material:1.1.0")
    // Google's Material icons for the Settings pages (only the icons used stay in release builds; R8 drops the rest).
    // Compose 1.12's BOM no longer lists the icon libraries, so the last release is named here.
    implementation("androidx.compose.material:material-icons-extended:1.7.8")

    implementation("androidx.security:security-crypto:1.1.0")

    // Built-in playback engine: Nuvio's Media3 1.8.0 fork (GPL v3 app, Apache 2.0 Media3 sources;
    // provenance in Nuvio's app/libs/README.md), its FFmpeg n7.0.2 LGPL audio decoder and the AV1 decoder.
    implementation(files(
        "libs/lib-common-release.aar",
        "libs/lib-datasource-release.aar",
        "libs/lib-datasource-okhttp-release.aar",
        "libs/lib-exoplayer-release.aar",
        "libs/lib-exoplayer-hls-release.aar",
        "libs/lib-extractor-release.aar",
        "libs/lib-decoder-av1-release.aar",
        "libs/lib-decoder-ffmpeg-release.aar",
    ))
    // Stock 1.8.0 modules the fork leaves out, and what the forked AARs need at runtime.
    implementation("androidx.media3:media3-exoplayer-dash:1.8.0")
    implementation("androidx.media3:media3-exoplayer-rtsp:1.8.0")
    implementation("androidx.media3:media3-exoplayer-smoothstreaming:1.8.0")
    implementation("androidx.media3:media3-ui:1.8.0")
    implementation("androidx.media3:media3-decoder:1.8.0")
    implementation("androidx.media3:media3-container:1.8.0")
    implementation("androidx.media3:media3-database:1.8.0")
    // #611: Seekr seek pictures (Apache 2.0), used only with the user's own key.
    implementation("tv.seekr:seekr-android:0.2.0")
    implementation("com.google.guava:guava:33.3.1-android")
    implementation("androidx.annotation:annotation-experimental:1.3.1")
    // Styled ASS/SSA in the built-in engine: NuvioTV's nuvio-libass (atlas overlay, from Plezy and
    // peerless2012's libass-android; ISC libass). IAMF immersive audio: NuvioTV's Media3 decoder.
    implementation(files("libs/nuvio-libass-release.aar"))
    implementation("androidx.media3:media3-effect:1.8.0")
    implementation(files("libs/lib-decoder-iamf-release.aar"))
    // Experimental: finds YouTube trailer streams so they play in the built-in player (Settings > Player).
    implementation("com.github.teamnewpipe:NewPipeExtractor:v0.26.5")
    // QR code for Settings > Phone setup.
    implementation("com.google.zxing:core:3.5.4")
    // System access (#408): adb to the TV itself and Wireless debugging pairing (TLS from Conscrypt).
    // Bouncy Castle comes once, as jdk18on (SMBJ uses it too); libadb's jdk15to18 copy would duplicate it.
    implementation("com.github.MuntashirAkon:libadb-android:3.1.1") {
        exclude(group = "org.bouncycastle")
    }
    implementation("org.conscrypt:conscrypt-android:2.5.3")
    implementation("org.bouncycastle:bcprov-jdk18on:1.81")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("io.coil-kt:coil:2.7.0") // ImageView loading for the screensaver
    implementation("io.coil-kt:coil-gif:2.7.0") // animated collection covers
    implementation("io.coil-kt:coil-svg:2.7.0") // addon logos (many manifests link an SVG)
    implementation("com.squareup.okhttp3:okhttp:5.5.1")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")

    // Authenticated network file access; passwords stay in the existing Keystore-backed store.
    implementation("com.hierynomus:smbj:0.15.0")
    smbRpcUpstream("com.rapid7.client:dcerpc:0.12.13")
    implementation(files(prepareSmbRpc.flatMap {it.output}))
    implementation("commons-io:commons-io:2.22.0")
    implementation("org.apache.commons:commons-lang3:3.22.0")
    implementation("com.github.mwiede:jsch:2.28.8")
    implementation("commons-net:commons-net:3.13.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
