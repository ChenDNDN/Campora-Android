pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement { repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS); repositories { google(); mavenCentral() } }
rootProject.name = "Campora"
include(":app")
if(providers.gradleProperty("campusBenchmark").orNull=="true") include(":macrobenchmark")

val glasmioSource = file("third_party/glasmio")
check(glasmioSource.resolve("settings.gradle.kts").isFile) {
    "Initialize Glasmio: git submodule update --init --recursive"
}
// Stage glasmio-ui and glasmio-glass outside the pinned submodule so reviewed
// local patches apply reproducibly without dirtying third_party/glasmio.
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
    "glasmio-ui/build.gradle.kts", "glasmio-glass/build.gradle.kts",
    "glasmio-glass/consumer-rules.pro"
).forEach { copyInput(it) }

val patchedModules = setOf("glasmio-ui", "glasmio-glass")
stageText("settings.gradle.kts", glasmioSource.resolve("settings.gradle.kts").readText() + """
    |rootProject.children.filterNot { it.name in setOf("glasmio-ui", "glasmio-glass") }.forEach {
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

// --- Patch 1: glasmio-ui custom tab icons ---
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

// --- Patch 2: glasmio-glass dark smoked obsidian & restrained press highlight ---
val glassRoot = "glasmio-glass/src/main"
val navMaterial = "$glassRoot/java/io/github/neoruaa/glasmio/glass/NavigationMaterialRenderer.kt"
val pressHighlight = "$glassRoot/java/io/github/neoruaa/glasmio/glass/PressHighlightRenderer.kt"
val glassFiles = syncModuleSources(glassRoot, setOf(navMaterial, pressHighlight))
val darkPatchText = file("gradle/glasmio-dark-glass.patch").readText().replace("\r\n", "\n")
val origNavMaterial = glassFiles.getValue(navMaterial).readText().replace("\r\n", "\n")
val origPressHighlight = glassFiles.getValue(pressHighlight).readText().replace("\r\n", "\n")
val darkStamp = staged.resolve("dark-glass.inputs")
val darkInputs = origNavMaterial + origPressHighlight + darkPatchText
if (!staged.resolve(navMaterial).isFile || !staged.resolve(pressHighlight).isFile ||
    !darkStamp.isFile || darkStamp.readText() != darkInputs) {
    darkStamp.delete()
    stageText(navMaterial, origNavMaterial)
    stageText(pressHighlight, origPressHighlight)
    stageText("dark-glass.patch", darkPatchText)
    providers.exec {
        workingDir(settingsDir)
        commandLine("git", "apply", "--no-index", "--directory=.gradle/campora-glasmio",
            ".gradle/campora-glasmio/dark-glass.patch")
    }.result.get().assertNormalExitValue()
    check(staged.resolve(navMaterial).readText().contains("if (isDark) .025f"))
    check(staged.resolve(pressHighlight).readText().contains("if (isDark) .38f"))
    stageText("dark-glass.inputs", darkInputs)
}

includeBuild(staged) {
    dependencySubstitution {
        listOf("core", "glass", "ui", "scaffold", "preference", "icons").forEach { name ->
            substitute(module("io.github.neoruaa.glasmio:glasmio-$name")).using(project(":glasmio-$name"))
        }
    }
}
