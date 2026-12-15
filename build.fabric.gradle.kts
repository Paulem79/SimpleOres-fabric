import net.paulem.buildscript.ModBuild
import net.paulem.buildscript.VersionRangeParser
import org.gradle.api.artifacts.ExternalModuleDependency

plugins {
    // Applies the right Loom variant depending on the version
    id("dev.kikugie.loom-back-compat")

    `maven-publish`
    id("me.modmuss50.mod-publish-plugin") version "2.2.1"

    id("dev.kikugie.stonecutter")
}

// 1. Execution context (independent from the Loom plugin used by loom-back-compat)
val isDeobf = stonecutter.eval(stonecutter.current.version, ">1.21.11")
val isMojmaps = !isDeobf

ModBuild.configureBase(
    project,
    stonecutter.properties.getAs<String>("mod.id"),
    stonecutter.properties.getAs<String>("mod.version"),
    stonecutter.properties.getAs<String>("maven_group"),
    stonecutter.current.project
)

ModBuild.repositories(repositories, "https://maven.architectury.dev/", "https://maven.nucleoid.xyz/")

val hasBucketlib: Boolean = stonecutter.properties.getOrNull("deps.bucketlib") != null
val containsBucket = stonecutter.eval(stonecutter.current.version, ">1.19.4")

// 2. Conditional Access Widener name
val awSuffix = if (isDeobf) "-deobf.accesswidener" else ".accesswidener"
val accesswidener = when {
    hasBucketlib -> "hasbucketlib$awSuffix"
    containsBucket -> "nobucketlib$awSuffix"
    else -> "nobucket$awSuffix"
}

// A single Loom variant is applied, so the "loom" block resolves directly
loom {
    splitEnvironmentSourceSets()

    mods {
        register("simpleores") {
            sourceSet(sourceSets.main.get())
            sourceSet(sourceSets.getByName("client"))
        }
    }

    runConfigs.all {
        @Suppress("DEPRECATION")
        ideConfigGenerated(true)
        runDirectory.set(project.file("run")) // Syntaxe d'API Property Gradle
    }

    accessWidenerPath = project.rootProject.file("src/main/resources/accesswideners/$accesswidener")
}

val javaversion = if (stonecutter.eval(stonecutter.current.version, ">=26.1"))
    JavaVersion.VERSION_25 else if (stonecutter.eval(stonecutter.current.version, ">=1.20.5"))
    JavaVersion.VERSION_21 else JavaVersion.VERSION_17

tasks.processResources {
    duplicatesStrategy = DuplicatesStrategy.INCLUDE

    val bucketlibExpansion = "\", \"bucketlib\": \"*"
    val clientMixinExpansion = "" //"\", \"simpleores_client.mixins.json"

    val versionRangeProp = stonecutter.properties.getOrNull("version_range")
    val versionRange = if (versionRangeProp != null) {
        preToBeta(versionRangeProp)
    } else {
        ">=${preToBeta(stonecutter.properties.getAs<String>("min_version_range"))} <=${preToBeta(stonecutter.properties.getAs<String>("max_version_range"))}"
    }

    val expandProps = mapOf(
        "version" to version,
        "version_range" to versionRange,
        "fabricloader_version" to stonecutter.properties.getAs<String>("deps.fabricloader_version"),
        "bucketlib_expansion" to if (hasBucketlib) bucketlibExpansion else "",
        "aw_file" to accesswidener,
        "client_mixin_expansion" to if (hasBucketlib) "" else clientMixinExpansion,
        "compatibility_level" to "JAVA_${javaversion.ordinal + 1}",
        "fabric_api_breaks_version" to stonecutter.properties.getAs<String>("breaks.fabric_api")
    )

    // NeoForge-only files must not end up in the Fabric jar
    exclude("META-INF/neoforge.mods.toml", "META-INF/accesstransformer.cfg", "*.neoforge.mixins.json")

    filesMatching(listOf("fabric.mod.json", "*.mixins.json")) {
        expand(expandProps)
    }
    inputs.properties(expandProps)
}

sourceSets {
    all {
        // NeoForge code is only compiled by the NeoForge nodes
        java.exclude("**/neoforge/**")
    }

    main {
        resources {
            srcDirs(
                project.file("versions/${stonecutter.current.project}/src/main/generated"),
                project.file("versions/${stonecutter.current.project}/src/main/resources"),
                when {
                    hasBucketlib -> rootProject.file("sc-resources/main/hasbucketlib")
                    containsBucket -> rootProject.file("sc-resources/main/nobucketlib")
                    else -> rootProject.file("sc-resources/main/nobucket")
                }
            )
        }
    }

    get("client").resources {
        srcDirs(
            when {
                hasBucketlib -> rootProject.file("sc-resources/client/hasbucketlib")
                containsBucket -> rootProject.file("sc-resources/client/nobucketlib")
                else -> rootProject.file("sc-resources/client/nobucket")
            }
        )
    }
}

ModBuild.registerChestLoot(
    project,
    stonecutter.eval(stonecutter.current.version, ">=1.21"),
    isDeobf || stonecutter.eval(
        stonecutter.properties.getOrNull("max_version_range") ?: "1.21.8", ">1.21.8"
    )
)

// fabricApi is not statically accessible
val fabricApiExt = project.extensions.findByName("fabricApi")
if (fabricApiExt != null) {
    // Wrap it in the strict FabricApiExtension type from Loom
    configure<net.fabricmc.loom.api.fabricapi.FabricApiExtension> {
        configureDataGeneration {
            client = true
        }

        // The gametests need the Fabric Advancement API, which only exists from 26.2
        // Loom creates the "gametest" source set and "runGameTest", to run manually
        if (stonecutter.eval(stonecutter.current.version, ">=26.2")) {
            configureTests {
                createSourceSet = true
                modId = "simpleores-gametest"
                enableGameTests = true
                enableClientGameTests = false
                eula = true
            }

            // Loom hooks "runGameTest" to "check", remove it to not start a server on every build
            tasks.named("check") {
                setDependsOn(dependsOn.filterNot { dep ->
                    val name = when (dep) {
                        is Task -> dep.name
                        is TaskProvider<*> -> dep.name
                        else -> dep.toString()
                    }
                    name == "runGameTest"
                })
            }
        }
    }
}

val includesBucketlib = stonecutter.eval(stonecutter.current.version, "<=1.20.1") && hasBucketlib
val hasClothConfig: Boolean = hasBucketlib && stonecutter.properties.getOrNull("deps.cloth_config") != null

// Real Mojang id of the target version, "deps.minecraft" wins over the Stonecutter folder name
// (the folder can be "26.3-deobf" while building against "26.3-snapshot-8")
val minecraftVersion: String = stonecutter.properties.getOrNull("deps.minecraft")
    ?: stonecutter.current.version

// Derived from the Mojang id rather than the folder name, so "-snapshot" can be dropped from Stonecutter names
val isSnapshot = VersionRangeParser.isSnapshotId(minecraftVersion)

dependencies {
    add("minecraft", "com.mojang:minecraft:${minecraftVersion}")

    // loomx applies the official Mojang mappings when relevant, and does nothing otherwise
    loomx.applyMojangMappings()

    // 3. Maps modImplementation -> implementation when deobf
    fun dep(configuration: String, dependencyNotation: Any, action: ExternalModuleDependency.() -> Unit = {}) {
        val configName = if (isDeobf && configuration.startsWith("mod")) {
            configuration.substring(3).replaceFirstChar { it.lowercase() }
        } else {
            configuration
        }
        add(configName, dependencyNotation)?.apply {
            (this as? ExternalModuleDependency)?.action()
        }
    }

    depOrNull("fabric_loader")?.let {
        dep("modImplementation", "net.fabricmc:fabric-loader:$it")
    }

    // Nullable annotations used by the swaps, not shipped by Minecraft before 1.21.5
    compileOnly("org.jspecify:jspecify:1.0.1")
    add("clientCompileOnly", "org.jspecify:jspecify:1.0.1")

    // SC-Lib: multi-version helpers, embedded in the jar
    val sclib = "net.paulem.sclib:sclib-fabric:${stonecutter.properties.getAs<String>("sclib_version")}+$minecraftVersion"
    dep("modImplementation", sclib)
    dep("include", sclib)

    depOrNull("fabric_api")?.let {
        dep("modImplementation", "net.fabricmc.fabric-api:fabric-api:$it")
    }

    depOrNull("midnightlib")?.let { midnightlibVersion ->
        val isLegacyMidnightLib = isMojmaps && midnightlibVersion.endsWith("-fabric") && !midnightlibVersion.contains("+")
        val midnightlib: String = if(isLegacyMidnightLib) {
            "maven.modrinth:midnightlib:$midnightlibVersion"
        } else {
            "eu.midnightdust:midnightlib:$midnightlibVersion"
        }

        dep("modImplementation", midnightlib) {
            exclude(group = "net.fabricmc.fabric-api")
            exclude(group = "com.terraformersmc", module = "modmenu")
        }
        dep("include", midnightlib) {
            exclude(group = "net.fabricmc.fabric-api")
            exclude(group = "com.terraformersmc", module = "modmenu")
        }
    }

    // Statistics, bundled in the jar. No artifact above 26.3
    if (stonecutter.eval(stonecutter.current.version, "<=26.3")) {
        val faststats = "dev.faststats.metrics:fabric:${stonecutter.properties.getAs<String>("faststats_version")}+mc$minecraftVersion"
        dep("modImplementation", faststats)
        dep("include", faststats)
    }

    depOrNull("mod_menu")?.let {
        dep("modImplementation", "maven.modrinth:modmenu:$it")
    }

    depOrNull("bucketlib")?.let { bucketlibVersion ->
        depOrNull("cloth_config")?.let {
            dep("modApi", "me.shedaniel.cloth:cloth-config-fabric:$it") {
                exclude(group = "net.fabricmc.fabric-api")
            }
        }
        dep("modImplementation", "com.github.cech12.BucketLib:fabric:$bucketlibVersion") {
            exclude(group = "net.fabricmc.fabric-api")
        }

        if(includesBucketlib) {
            dep("include", "com.github.cech12.BucketLib:fabric:$bucketlibVersion") {
                exclude(group = "net.fabricmc.fabric-api")
            }
        }
    }
}

// A dependency missing for the current node in stonecutter.properties.toml means it is unused
fun depOrNull(depName: String): String? = stonecutter.properties.getOrNull("deps.$depName")

ModBuild.configureJava(project, javaversion)

fun preToBeta(version: String?): String? {
    version ?: return null
    return version
        .replace(Regex("-rc(\\d+)"), "-rc.$1")
        .replace(Regex("-pre(\\d+)"), "-beta.$1")
}

ModBuild.licenseInJar(project)

ModBuild.configurePublishing(project, base.archivesName.get())

val githubChangelog = ModBuild.changelog(project)

val versionRangeProperties: Map<String, String> = ModBuild.versionRangeProperties(
    stonecutter.properties.getOrNull("version_range"),
    stonecutter.properties.getOrNull("min_version_range"),
    stonecutter.properties.getOrNull("max_version_range")
)

// Based on the Mojang id rather than the folder name, so successive snapshots get distinct version numbers
fun formatPublishVersion(): String = "${stonecutter.properties.getAs<String>("mod.version")}-$minecraftVersion"

val prebuiltJar: File? = ModBuild.prebuiltJar(project)

publishMods {
    // ./gradlew publishMods -PpublishDryRun: generates the requests without sending anything
    dryRun = providers.gradleProperty("publishDryRun").isPresent

    file.set(prebuiltJar?.let { layout.file(provider { it }) } ?: loomx.modJar.flatMap { it.archiveFile })

    displayName.set("SimpleOres Fabric ${stonecutter.properties.getAs<String>("mod.version")} for $minecraftVersion")
    version.set(formatPublishVersion())
    changelog.set(githubChangelog)

    type.set(
        if (isSnapshot || !hasBucketlib) BETA
        else STABLE
    )

    modLoaders.addAll("fabric", "quilt")

    val versions = VersionRangeParser.parseVersionRange(versionRangeProperties)

    modrinth {
        projectId.set("Boe3chj8")
        accessToken.set(ModBuild.secret(project, "MODRINTH_TOKEN"))

        minecraftVersions.addAll(versions)

        // Project id of Fabric API: its slug lookup ("/project/fabric-api/check") answered 500 on Modrinth
        requires("P7dR8mSH")

        optional("midnightlib")
        optional("modmenu")
        optional("energized-power")

        if (hasBucketlib) {
            if (includesBucketlib) {
                embeds("bucketlib")
            } else {
                requires("bucketlib")
            }
        }

        if (hasClothConfig) {
            requires("cloth-config")
        }
    }

    curseforge {
        projectId.set("1092987")
        accessToken.set(ModBuild.secret(project, "CURSEFORGE_TOKEN"))

        client.set(true)
        server.set(true)

        minecraftVersions.addAll(
            ModBuild.curseforgeVersions(
                stonecutter.properties.getOrNull("curseforge_versions"), isSnapshot, minecraftVersion, versionRangeProperties
            )
        )

        requires("fabric-api")

        optional("midnightlib")
        optional("modmenu")
        optional("energized-power")

        if (hasBucketlib) {
            if (includesBucketlib) {
                embeds("bucketlib")
            } else {
                requires("bucketlib")
            }
        }

        if (hasClothConfig) {
            requires("cloth-config")
        }
    }
}
