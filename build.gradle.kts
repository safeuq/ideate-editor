import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassWriter
import org.objectweb.asm.Opcodes
import org.objectweb.asm.commons.ClassRemapper
import org.objectweb.asm.commons.Remapper

buildscript {
  repositories { mavenCentral() }
  dependencies {
    classpath("org.ow2.asm:asm:9.9")
    classpath("org.ow2.asm:asm-commons:9.9")
  }
}

plugins {
  alias(libs.plugins.kotlin.jvm) apply false
  alias(libs.plugins.kotlin.compose) apply false
  alias(libs.plugins.kotlin.multiplatform) apply false
  alias(libs.plugins.kotlin.serialization) apply false
  alias(libs.plugins.compose.multiplatform) apply false
  alias(libs.plugins.compose.hot.reload) apply false
  alias(libs.plugins.android.application) apply false
  alias(libs.plugins.android.kotlin.multiplatform) apply false
  alias(libs.plugins.spotless)
}

// The rd library and the generated protocol models are taken from JetBrains Client itself. They
// must be the same build as the backend (263.7307.200): both sides compare a schema hash per model.
// Example:
// ~/Library/Caches/JetBrains/JetBrainsClientDist/JetBrainsClient-263.7307.200-aarch64.sit-…/IntelliJ IDEA.app/Contents/lib
// Set by the io.github.safeuq.ideate.jetbrains-client plugin (settings.gradle.kts,
// ideate-gradle/): the folder named by -Pjetbrains.client.lib, local.properties or
// JETBRAINS_CLIENT_LIB, or else a client it downloads.
val jetbrainsClientLib: String by extra

/**
 * File names in [jetbrainsClientLib]. compose compiles against them; each app adds them at run time
 * (android: patched for ART).
 */
val protocolJars by
  extra(
    listOf(
      "intellij.libraries.rd.core.jar",
      "intellij.libraries.rd.framework.jar",
      "intellij.libraries.rd.text.jar",
      // The terminal emulator (docs/terminal-and-consoles-spec.md section 4); no UI classes. Its
      // only AWT use is TtyConnector.resize(java.awt.Dimension), which nothing here calls.
      "intellij.libraries.jediterm.core.jar",
      // IntelliJ's name matcher (NameUtil, MinusculeMatcher, WordPrefixMatcher) for Search
      // Everywhere's actions (docs/plans/search-everywhere-actions.md) and the util jars it uses,
      // cut down to the classes the matcher reaches (sliceUtilJars, [protocolJarFiles]).
      "intellij.platform.util.text.matching.jar",
      "util-8.jar",
      "util_rt.jar",
      "intellij.platform.split.protocol.jar",
      "intellij.rd.ide.model.generated.jar",
      // The diff viewer's rd types (com.jetbrains.rd.ide.model.diffViewer.*,
      // DiffMarkHighlighterModel)
      // and their serializers (docs/plans/diff-viewer.md). Without them a Show Diff composite's
      // editor list can't be read. 820 KB, 49 classes. It sits in the VCS plugin, not in lib/.
      "../plugins/platform-vcs-plugin/lib/modules/intellij.platform.vcs.protocol.split.generated.jar",
      // The contexts of the branches popup's actions (GitSelectedReferenceTimestampModel) and their
      // serializers.
      "../plugins/vcs-git/lib/modules/intellij.vcs.git.model.generated.jar",
      // JetBrains Client's own Java lexer, which colours breakpoint expression fields as the
      // client does (JavaSyntaxHighlighterFactory → JavaFileHighlighter; the backend sends no
      // highlighters for those documents, docs/plans/breakpoint-expression-editor.md). The lexer
      // and its platform syntax API; their util-8 classes come through sliceUtilJars.
      "../plugins/java-plugin/lib/intellij.java.syntax.jar",
      // The JSON, YAML and XML lexers of the same kind, for files without a tab.
      "../plugins/json/lib/intellij.json.syntax.jar",
      "../plugins/yaml/lib/intellij.yaml.syntax.jar",
      "../plugins/xml-plugin/lib/modules/intellij.xml.syntax.jar",
      "intellij.platform.syntax.jar",
      "intellij.platform.syntax.util.jar",
      "intellij.platform.syntax.i18n.jar",
      "intellij.platform.syntax.extensions.jar",
      // The line comparison and merge of IntelliJ's diff viewer (ByLineRt, MergeRangeUtil), to put
      // unconfirmed edits back into a changed file (docs/plans/unconfirmed-edits.md). 562 KB, 125
      // classes, no UI; its util-8 classes come through sliceUtilJars.
      "intellij.platform.util.diff.jar",
    ),
  )

/**
 * Cuts [SLICED_JARS] down to the classes [SLICE_ROOT_JARS]' classes reach, directly or through each
 * other, e.g. `com/intellij/openapi/util/text/Strings`. util-8.jar is IntelliJ's whole util library
 * (16.6 MB) and carries its own copies of slf4j and the Kotlin standard library, which clash with
 * the app's: on Android as duplicate classes (the build fails), on desktop as two copies on the
 * class path. Names outside `com/intellij/` (the JDK, fastutil, annotations) aren't followed: the
 * matcher never runs the fastutil maps util-8 refers to. Fails on a reached `com/intellij/` class
 * no jar has, or past [SLICE_LIMIT] kept classes, so a new IntelliJ build can't pull half of util-8
 * in unseen. With 263.7307.200 it keeps 175 classes of util-8.jar and util_rt.jar (126 for the
 * matcher alone; the root jars' own classes come on top, unchanged).
 *
 * [followedPrefix] and [classLimit] make the same cut for other jars: sliceIjentProtoJar keeps the
 * IJent messages Ideate's own classes reach ([rootJars] may also be class folders).
 */
abstract class SliceUtilJars : DefaultTask() {
  @get:InputFiles abstract val rootJars: ConfigurableFileCollection
  @get:InputFiles abstract val slicedJars: ConfigurableFileCollection
  @get:OutputDirectory abstract val outputDirectory: DirectoryProperty
  @get:Input abstract val followedPrefix: Property<String>
  @get:Input abstract val classLimit: Property<Int>

  @TaskAction
  fun slice() {
    val output =
      outputDirectory.get().asFile.apply {
        deleteRecursively()
        mkdirs()
      }
    val rootClasses = rootJars.files.flatMap { classesOf(it).entries }.associate { it.toPair() }
    val available =
      slicedJars.files.flatMap { jar -> classesOf(jar).entries }.associate { it.toPair() }
    val kept = mutableSetOf<String>()
    val pending = ArrayDeque(rootClasses.values.toList())
    while (pending.isNotEmpty()) {
      for (name in referencedClasses(pending.removeFirst())) {
        if (!name.startsWith(followedPrefix.get()) || name in rootClasses || name in kept) continue
        val data =
          checkNotNull(available[name]) {
            "$name, reached from ${rootJars.files}, is in none of ${slicedJars.files}"
          }
        kept += name
        check(kept.size <= classLimit.get()) {
          "More than ${classLimit.get()} classes of ${slicedJars.files} reached (last: $name)"
        }
        pending += data
      }
    }
    for (jar in slicedJars.files) {
      val classes = classesOf(jar).filterKeys { it in kept }
      ZipOutputStream(output.resolve(jar.name).outputStream()).use { zip ->
        for ((name, data) in classes) {
          zip.putNextEntry(ZipEntry("$name.class"))
          zip.write(data)
          zip.closeEntry()
        }
      }
    }
    logger.lifecycle("${slicedJars.files.map { it.name }}: kept ${kept.size} classes")
  }

  private fun classesOf(jar: File): Map<String, ByteArray> =
    if (jar.isDirectory)
      jar
        .walk()
        .filter { it.isFile && it.name.endsWith(".class") }
        .associate {
          it.relativeTo(jar).invariantSeparatorsPath.removeSuffix(".class") to it.readBytes()
        }
    else
      ZipFile(jar).use { zip ->
        zip
          .entries()
          .asSequence()
          .filter { it.name.endsWith(".class") && !it.name.startsWith("META-INF/") }
          .associate { entry ->
            entry.name.removeSuffix(".class") to zip.getInputStream(entry).use { it.readBytes() }
          }
      }

  /** Every class name [data] mentions: its own, supertypes, fields, methods and code. */
  private fun referencedClasses(data: ByteArray): Set<String> {
    val names = mutableSetOf<String>()
    val recorder =
      object : Remapper(Opcodes.ASM9) {
        override fun map(internalName: String): String {
          names += internalName
          return internalName
        }
      }
    // A ClassWriter underneath, so the remapper also walks fields, methods and their code.
    ClassReader(data).accept(ClassRemapper(ClassWriter(0), recorder), 0)
    return names
  }

  companion object {
    val SLICE_ROOT_JARS =
      listOf(
        "intellij.platform.util.text.matching.jar",
        "../plugins/java-plugin/lib/intellij.java.syntax.jar",
        "../plugins/json/lib/intellij.json.syntax.jar",
        "../plugins/yaml/lib/intellij.yaml.syntax.jar",
        "../plugins/xml-plugin/lib/modules/intellij.xml.syntax.jar",
        "intellij.platform.syntax.jar",
        "intellij.platform.syntax.util.jar",
        "intellij.platform.syntax.i18n.jar",
        "intellij.platform.syntax.extensions.jar",
        "intellij.platform.util.diff.jar",
      )
    val SLICED_JARS = setOf("util-8.jar", "util_rt.jar")
    const val SLICE_LIMIT = 400
  }
}

val sliceUtilJars by
  tasks.registering(SliceUtilJars::class) {
    rootJars.from(SliceUtilJars.SLICE_ROOT_JARS.map { "$jetbrainsClientLib/$it" })
    slicedJars.from(SliceUtilJars.SLICED_JARS.map { "$jetbrainsClientLib/$it" })
    outputDirectory = layout.buildDirectory.dir("util-slice")
    followedPrefix = "com/intellij/"
    classLimit = SliceUtilJars.SLICE_LIMIT
  }

/**
 * JetBrains Client's generated Kotlin lexer, which colours Kotlin breakpoint expression fields: 3
 * classes, 27 KB, of the 29 MB compiler jar. Ideate has the few types they use
 * (org.jetbrains.kotlin.lexer.KotlinTokens in compose).
 */
val kotlinLexerJar by
  tasks.registering(Jar::class) {
    from(
      zipTree(
        "$jetbrainsClientLib/../plugins/Kotlin/lib/" +
          "intellij.libraries.kotlinc.kotlin.compiler.common.jar",
      ),
    ) {
      include(
        "org/jetbrains/kotlin/lexer/_JetLexer.class",
        "org/jetbrains/kotlin/lexer/_JetLexer\$State.class",
        "org/jetbrains/kotlin/lexer/KotlinLexerException.class",
      )
    }
    archiveFileName = "kotlin-lexer.jar"
    destinationDirectory = layout.buildDirectory.dir("kotlin-lexer")
  }

/**
 * [protocolJars] as files for every module: from [jetbrainsClientLib], except util-8.jar and
 * util_rt.jar, which come cut down from sliceUtilJars.
 */
val protocolJarFiles by
  extra(
    protocolJars.map { name ->
      if (name in SliceUtilJars.SLICED_JARS) sliceUtilJars.flatMap { it.outputDirectory.file(name) }
      else file("$jetbrainsClientLib/$name")
    } + kotlinLexerJar.flatMap { it.archiveFile },
  )

/**
 * JetBrains Client's IJent gRPC messages and stubs (`IjentGrpcGrpc`, docs/plans/ijent.md, step 3):
 * only the generated `proto` package of intellij.platform.ijent.impl.jar, 1,372 classes, not the
 * rest of the jar. They run on io.grpc and protobuf-java 3.25 (the compose module's dependencies).
 */
val ijentProtoJar by
  tasks.registering(Jar::class) {
    from(zipTree("$jetbrainsClientLib/intellij.platform.ijent.impl.jar")) {
      include("com/intellij/platform/ijent/impl/proto/**")
    }
    archiveFileName = "ijent-proto.jar"
    destinationDirectory = layout.buildDirectory.dir("ijent-proto")
  }

/** [ijentProtoJar]'s file, for the compose module (compiling and tests). */
val ijentProtoJarFile by extra(ijentProtoJar.flatMap { it.archiveFile })

/**
 * [ijentProtoJar] cut down to the messages Ideate reaches, through the `IjentGrpcGrpc` stub
 * (docs/plans/ijent.md, step 8). With 263.7307.200: 674 of 1,372 classes, 5.6 of 7.9 MB. The roots
 * are the compose module's JVM classes; its Android classes use the same common code.
 */
val sliceIjentProtoJar by
  tasks.registering(SliceUtilJars::class) {
    rootJars.from(
      files("compose/build/classes/kotlin/jvm/main").builtBy(":compose:compileKotlinJvm"),
    )
    slicedJars.from(ijentProtoJar)
    outputDirectory = layout.buildDirectory.dir("ijent-proto-slice")
    followedPrefix = "com/intellij/platform/ijent/impl/proto/"
    // shortcut: a fixed class count, as SLICE_LIMIT; raise it when a new IJent call needs more.
    classLimit = 720
  }

/** [sliceIjentProtoJar]'s jar, for the apps. */
val ijentProtoSliceFile by
  extra(sliceIjentProtoJar.flatMap { it.outputDirectory.file("ijent-proto.jar") })

/**
 * JetBrains' Fleet RPC client and Rhizome database (the kernel spike, docs/feature-parity-plan.md
 * section 5), file names in [jetbrainsClientLib], used like [protocolJars].
 */
val fleetJars by
  extra(
    listOf(
      "fleet.rpc.jar",
      "fleet.rhizomedb.jar",
      "fleet.rhizomedb.transactor.jar",
      "fleet.rhizomedb.transactor.rebase.jar",
      "fleet.util.core.jar",
      "fleet.util.serialization.jar",
      "fleet.util.logging.api.jar",
      "fleet.util.codepoints.jar",
      "fleet.multiplatform.shims.jar",
      "fleet.reporting.api.jar",
      "fleet.reporting.shared.jar",
      "fleet.bifurcan.jar",
      "fleet.fastutil.jar",
      "fleet.openmap.jar",
      "fleet.radixTrie.jar",
      "intellij.libraries.kotlinx.collections.immutable.jar",
    ),
  )

subprojects {
  apply(plugin = "com.diffplug.spotless")

  spotless {
    kotlin {
      target("src/**/*.kt")
      ktfmt().googleStyle()
    }
  }

  // Many tests leave their temporary folders behind; the next run empties this one (issue 960).
  tasks.withType<Test>().configureEach {
    val temporaryFiles = layout.buildDirectory.dir("test-tmp/$name").get().asFile
    systemProperty("java.io.tmpdir", temporaryFiles.path)
    doFirst {
      // Gradle's delete doesn't follow links.
      delete(temporaryFiles)
      mkdir(temporaryFiles)
    }
  }
}

allprojects {
  spotless {
    format("misc") {
      target("*.md")
      trimTrailingWhitespace()
      endWithNewline()
    }
    kotlinGradle { ktfmt().googleStyle() }
  }
}
