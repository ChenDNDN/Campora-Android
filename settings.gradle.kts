pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement { repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS); repositories { google(); mavenCentral() } }
rootProject.name = "Campora"
include(":app")
if(providers.gradleProperty("campusBenchmark").orNull=="true") include(":macrobenchmark")

val glasmioSource = file("third_party/glasmio")
check(glasmioSource.resolve("settings.gradle.kts").isFile) {
    "Initialize Glasmio: git submodule update --init --recursive"
}
// Stage glasmio-ui outside the pinned submodule so the tab-icon patch applies
// reproducibly without dirtying third_party/glasmio.
val staged = file(".gradle/campora-glasmio")
fun stageText(path: String, value: String) {
    val output = staged.resolve(path)
    if (!output.isFile || output.readText() != value) {
        output.parentFile.mkdirs()
        output.writeText(value)
    }
}
fun copyInput(path: String) = stageText(path, glasmioSource.resolve(path).readText())
listOf(
    "build.gradle.kts", "gradle.properties", "LICENSE", "THIRD_PARTY_NOTICES.md",
    "licenses/Apache-2.0.txt", "scripts/package_sfcompose.py", "scripts/generate_sf_symbol_catalog.py",
    "glasmio-ui/build.gradle.kts"
).forEach { copyInput(it) }

stageText("settings.gradle.kts", glasmioSource.resolve("settings.gradle.kts").readText() + """
    |rootProject.children.filterNot { it.name == "glasmio-ui" }.forEach {
    |    it.projectDir = file("../../third_party/glasmio").resolve(it.name)
    |}
    |""".trimMargin().let { "\n" + it + "\n" })

fun syncModuleSources(moduleRoot: String, skipPaths: Set<String>): Map<String, File> {
    val files = glasmioSource.resolve(moduleRoot).walkTopDown().filter { it.isFile }
        .associateBy { it.relativeTo(glasmioSource).invariantSeparatorsPath }
    val stagedRoot = staged.resolve(moduleRoot)
    if (stagedRoot.isDirectory) {
        stagedRoot.walkTopDown().filter { it.isFile }.forEach { output ->
            if (output.relativeTo(staged).invariantSeparatorsPath !in files) output.delete()
        }
    }
    files.forEach { (path, source) ->
        if (path !in skipPaths) {
            val output = staged.resolve(path)
            if (!output.isFile || !output.readBytes().contentEquals(source.readBytes())) {
                output.parentFile.mkdirs()
                source.copyTo(output, overwrite = true)
            }
        }
    }
    return files
}

// --- Patch: glasmio-ui custom tab icons ---
val uiRoot = "glasmio-ui/src/main"
val bar = "$uiRoot/java/io/github/neoruaa/glasmio/ui/GlassBottomBar.kt"
val uiFiles = syncModuleSources(uiRoot, setOf(bar))
val patchPath = "gradle/glasmio-tab-icons.patch"
val patchText = file(patchPath).readText().replace("\r\n", "\n")
val original = uiFiles.getValue(bar).readText().replace("\r\n", "\n")
val stamp = staged.resolve("tab-icons.inputs")
val inputs = original + patchText
if (!staged.resolve(bar).isFile || !stamp.isFile || stamp.readText() != inputs) {
    stamp.delete()
    stageText(bar, original)
    stageText("icons.patch", patchText)
    providers.exec {
        workingDir(settingsDir)
        commandLine("git", "apply", "--no-index", "--directory=.gradle/campora-glasmio",
            ".gradle/campora-glasmio/icons.patch")
    }.result.get().assertNormalExitValue()
    check(staged.resolve(bar).readText().contains("val LocalNavigationLensIcon"))
    stageText("tab-icons.inputs", inputs)
}

includeBuild(staged) {
    dependencySubstitution {
        listOf("core", "glass", "ui", "scaffold", "preference", "icons").forEach { name ->
            substitute(module("io.github.neoruaa.glasmio:glasmio-$name")).using(project(":glasmio-$name"))
        }
    }
}
