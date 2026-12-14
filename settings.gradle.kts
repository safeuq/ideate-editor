rootProject.name = "ideate-editor"

pluginManagement {
  // Ideate's own Gradle plugins (ideate-gradle/).
  includeBuild("ideate-gradle")
  repositories {
    gradlePluginPortal()
    mavenCentral()
    google()
  }
}

// Sets jetbrainsClientLib for every project; downloads JetBrains Client when no folder is named.
plugins { id("io.github.safeuq.ideate.jetbrains-client") }

dependencyResolutionManagement {
  repositories {
    google()
    mavenCentral()
  }
}

// The agent window control code (docs/plans/compose-control.md): a local checkout whose path is
// set once in ~/.gradle/gradle.properties.
val composeControl =
  checkNotNull(providers.gradleProperty("composeControl").orNull) {
    "Set composeControl=<path of the compose-control checkout> in ~/.gradle/gradle.properties"
  }

check(file("$composeControl/settings.gradle.kts").exists()) {
  "No compose-control at $composeControl"
}

includeBuild(composeControl)

// compose: connection, session and UI, shared by both apps. desktop: the JVM launcher. android: the
// Android app.
include("compose", "desktop", "android")
