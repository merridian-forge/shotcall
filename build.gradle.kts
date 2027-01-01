plugins {
    kotlin("multiplatform") version "2.5.0"
    kotlin("plugin.serialization") version "2.5.0"
}

group = "gg.shotcall"
version = "0.1.0"

/**
 * Turns the files under content/ into a Kotlin source file, so the game carries its situations
 * with it and runs without a server, and the tests check the very content that ships.
 */
abstract class BundleContent : DefaultTask() {
    @get:InputFile
    abstract val map: RegularFileProperty

    @get:InputFiles
    abstract val packs: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        fun literal(text: String): String = buildString {
            append('"')
            for (c in text) {
                when (c) {
                    '\\' -> append("\\\\")
                    '"' -> append("\\\"")
                    '$' -> append("\\$")
                    '\n' -> append("\\n")
                    '\r' -> Unit
                    '\t' -> append("\\t")
                    else -> append(c)
                }
            }
            append('"')
        }

        // A string constant is limited to 65,535 bytes in a class file, so long files are cut into pieces.
        fun pieces(text: String): String = text.chunked(8_000).joinToString(",\n        ", "listOf(\n        ", ",\n    ).joinToString(\"\")") { literal(it) }

        val source = buildString {
            appendLine("// Generated from the content directory. Do not edit.")
            appendLine("package shotcall.content")
            appendLine()
            appendLine("object Bundled {")
            appendLine("    val map: String = ${pieces(map.get().asFile.readText())}")
            appendLine()
            appendLine("    val packs: List<String> = listOf(")
            packs.files.sortedBy { it.name }.forEach { appendLine("    ${pieces(it.readText())},") }
            appendLine("    )")
            appendLine("}")
        }
        val target = outputDir.get().asFile.resolve("shotcall/content/Bundled.kt")
        target.parentFile.mkdirs()
        target.writeText(source)
    }
}

val bundleContent by tasks.registering(BundleContent::class) {
    map.set(layout.projectDirectory.file("content/foundry.map.json"))
    packs.from(fileTree("content/scenarios") { include("*.json") })
    outputDir.set(layout.buildDirectory.dir("generated/content"))
}

kotlin {
    jvmToolchain(21)

    jvm()
    js {
        browser {
            commonWebpackConfig {
                outputFileName = "shotcall.js"
            }
            // The logic is tested on the JVM and on Node; no browser is needed to run the tests.
            testTask { enabled = false }
        }
        nodejs()
        binaries.executable()
    }

    sourceSets {
        commonMain {
            kotlin.srcDir(bundleContent)
            dependencies {
                implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
            }
        }
        jsMain.dependencies {
            // Draws the pairing codes of the two-phone duel. MIT licence, no dependencies of its own.
            implementation(npm("qrcode-generator", "1.4.4"))
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}
