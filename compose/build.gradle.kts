import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
  kotlin("multiplatform")
  kotlin("plugin.compose")
  kotlin("plugin.serialization")
  id("com.android.kotlin.multiplatform.library")
}

val jetbrainsClientLib: String by rootProject.extra
val protocolJars: List<String> by rootProject.extra
val fleetJars: List<String> by rootProject.extra
val ijentProtoJarFile: Any by rootProject.extra

// util-8.jar and util_rt.jar come cut down from the root's sliceUtilJars (a provider).
@Suppress("UNCHECKED_CAST")
val protocolJarFiles =
  (rootProject.extra["protocolJarFiles"] as List<Any>).onEach { jar ->
    if (jar is File)
      check(jar.isFile) {
        "Missing $jar: is jetbrains.client.lib (local.properties) the client's Contents/lib folder?"
      }
  }

kotlin {
  jvm {
    compilerOptions { jvmTarget = JvmTarget.JVM_21 }
  }
  android {
    namespace = "io.github.safeuq.ideate.client.compose"
    compileSdk = 37
    // java.util.HexFormat (client certificate fingerprints) needs 34.
    minSdk = 34
    compilerOptions { jvmTarget = JvmTarget.JVM_17 }
  }

  sourceSets {
    commonMain.dependencies {
      compileOnly(files(protocolJarFiles))
      compileOnly(files(fleetJars.map { "$jetbrainsClientLib/$it" }))
      // 1.84: the version SSHJ 0.41.2 is built against (it brings bcprov 1.84 itself).
      implementation("org.bouncycastle:bcpkix-jdk18on:1.84")
      // IJent's gRPC channel (docs/plans/ijent.md, step 3): the version JetBrains Client 263 ships,
      // on the OkHttp transport (head's call: Android can't take JBC's 24 MB netty jar). The
      // common protos are left out: ProtoUtils, all the IJent stubs use, doesn't need them.
      compileOnly(files(ijentProtoJarFile))
      api("io.grpc:grpc-okhttp:1.73.0")
      api("io.grpc:grpc-stub:1.73.0")
      api("io.grpc:grpc-protobuf:1.73.0") {
        exclude(group = "com.google.api.grpc", module = "proto-google-common-protos")
      }
      // SSH connections (docs/ssh-connections.md): the library JetBrains Gateway uses.
      implementation("com.hierynomus:sshj:0.41.2")
      implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
      // The HTML parser android.text.Html uses (HtmlText.kt ports its converter).
      implementation("org.ccil.cowan.tagsoup:tagsoup:1.2.1")
      // The version IntelliJ 263.7307.200 has (lib/MODULE.bazel).
      implementation("org.jetbrains:markdown:0.7.16")
      implementation("org.jetbrains.compose.foundation:foundation:1.13.0")
      // The coroutines JetBrains' Fleet jars are built against, as the apps use (desktop and
      // android
      // build scripts); Compose alone resolves 1.9, which lacks SendChannel.close's
      // default-argument
      // bridge they call (issue 366).
      implementation(libs.kotlinx.coroutines.core)
    }
    jvmTest.dependencies {
      implementation(files(protocolJarFiles))
      // FakeBackendTest runs the whole createModels, which reaches the Fleet RPC classes the app
      // has at run time (docs/plans/protocol-replay-tests.md, "Found while building").
      implementation(files(fleetJars.map { "$jetbrainsClientLib/$it" }))
      implementation(files(ijentProtoJarFile))
      implementation(kotlin("test"))
      // Compose UI tests of internal composables (issue 365): ui-test plus Skia for this machine,
      // as the desktop module's compose.desktop.currentOs.
      implementation(libs.compose.ui.test)
      // Dispatchers.Main as in the desktop app, for work that comes after a test's resetMain.
      implementation(libs.kotlinx.coroutines.swing)
      implementation("org.jetbrains.compose.desktop:desktop-jvm-$desktopTarget:1.13.0")
    }
  }
}

/** compose.desktop.currentOs's suffix, e.g. `macos-arm64`. */
val desktopTarget: String
  get() {
    val os = System.getProperty("os.name").lowercase()
    val arch = if (System.getProperty("os.arch") in setOf("aarch64", "arm64")) "arm64" else "x64"
    val name = if ("mac" in os) "macos" else if ("win" in os) "windows" else "linux"
    return "$name-$arch"
  }

tasks.named<Test>("jvmTest") {
  useJUnitPlatform()
  // WelcomeFeatureGridTest reads the client's icons jar.
  systemProperty("jetbrainsClientLib", jetbrainsClientLib)
  // Screenshot tests (UiTestSupport.assertScreenshot): stored images, and -PrecordScreenshots=true
  // to write them.
  systemProperty("screenshotDir", file("src/jvmTest/resources/screenshots").path)
  systemProperty(
    "recordScreenshots",
    providers.gradleProperty("recordScreenshots").getOrElse("false"),
  )
}
