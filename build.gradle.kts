import me.modmuss50.mpp.ReleaseType
import org.gradle.jvm.tasks.Jar

plugins {
    id("net.fabricmc.fabric-loom")
    id("me.modmuss50.mod-publish-plugin")
}

val modId = sc.properties["mod.id"]
val modName = sc.properties["mod.name"]
val modVersion = sc.properties["mod.version"]
val mcSuffix = sc.properties["mod.mc_suffix"]
val mcCompat = sc.properties["mod.mc_compat"]
val loaderVersion = sc.properties["deps.fabric_loader"]
val compatibleVersions: List<String> = sc.properties.rawOrNull("mod", "mc_releases")
    ?.asList().orEmpty().map { it.toString() }

group = sc.properties["mod.group"]
version = "$modVersion+$mcSuffix"
base.archivesName.set(modId)

repositories {
    mavenCentral()
    maven("https://maven.fabricmc.net/") {
        name = "Fabric"
    }
    maven("https://maven.terraformersmc.com/") {
        name = "TerraformersMC"
    }
}

dependencies {
    minecraft("com.mojang:minecraft:${sc.current.version}")
    implementation("net.fabricmc:fabric-loader:$loaderVersion")

    // Fabric API
    implementation("net.fabricmc.fabric-api:fabric-api:${sc.properties["deps.fabric_api"]}")

    // Mod Menu
    implementation("com.terraformersmc:modmenu:${sc.properties["deps.modmenu"]}")

    // Unit Testing
    testImplementation("org.junit.jupiter:junit-jupiter:${sc.properties["deps.junit"]}")
    testImplementation("org.assertj:assertj-core:${sc.properties["deps.assertj"]}")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

loom {
    fabricModJsonPath.set(rootProject.file("src/main/resources/fabric.mod.json"))
}

fabricApi {
    configureTests {
        createSourceSet.set(true)
        modId.set("pavelet-gametest")
        enableGameTests.set(false)
        enableClientGameTests.set(true)
        eula.set(true)
        clearRunDirectory.set(true)
    }
}

tasks.withType<ProcessResources>().configureEach {
    val props = mapOf(
        "version" to project.version.toString(),
        "minecraft_range" to mcCompat,
        "loader_version" to loaderVersion,
    )
    inputs.properties(props)

    filesMatching("fabric.mod.json") {
        expand(props)
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(25)
    options.encoding = "UTF-8"
}

java {
    withSourcesJar()
    sourceCompatibility = JavaVersion.VERSION_25
    targetCompatibility = JavaVersion.VERSION_25
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(25))
    }
}

tasks.jar {
    val archiveBaseName = base.archivesName.get()
    from(rootProject.file("COPYING")) {
        rename { "${it}_$archiveBaseName" }
    }
    from(rootProject.file("COPYING.LESSER")) {
        rename { "${it}_$archiveBaseName" }
    }
}

tasks.named<Jar>("sourcesJar") {
    val archiveBaseName = base.archivesName.get()
    from(rootProject.file("COPYING")) {
        rename { "${it}_$archiveBaseName" }
    }
    from(rootProject.file("COPYING.LESSER")) {
        rename { "${it}_$archiveBaseName" }
    }
}

tasks.test {
    useJUnitPlatform()
}

tasks.register<Copy>("buildAndCollect") {
    group = "build"
    description = "Builds mod JARs and copies them to root build/libs/."
    dependsOn(tasks.build)
    from(
        tasks.jar.flatMap { it.archiveFile },
        tasks.named<Jar>("sourcesJar").flatMap { it.archiveFile },
    )
    into(rootProject.layout.buildDirectory.dir("libs"))
}

fun extractChangelogSection(versionCandidates: List<String>): String {
    val changelogFile = rootProject.file("CHANGELOG.md")
    if (!changelogFile.exists()) {
        return "See GitHub Releases for details."
    }
    val text = changelogFile.readText(Charsets.UTF_8)
    for (candidate in versionCandidates) {
        val pattern = Regex(
            """^## \[${Regex.escape(candidate)}\][^\r\n]*\r?\n(.*?)(?=^## \[|\z)""",
            setOf(RegexOption.MULTILINE, RegexOption.DOT_MATCHES_ALL),
        )
        val match = pattern.find(text)
        val body = match?.groupValues?.get(1)?.trim()
        if (!body.isNullOrEmpty()) {
            return body
        }
    }
    return "See GitHub Releases for details."
}

val releaseType = when {
    modVersion.contains("-alpha", ignoreCase = true) -> ReleaseType.ALPHA
    modVersion.contains("-beta", ignoreCase = true) || modVersion.contains("-rc", ignoreCase = true) -> ReleaseType.BETA
    else -> ReleaseType.STABLE
}

val releaseChangelog = providers.environmentVariable("RELEASE_CHANGELOG")
    .orElse(provider { extractChangelogSection(listOf(modVersion, project.version.toString(), "Unreleased")) })

val publishDryRun = providers.gradleProperty("publish.dryRun")
    .map { it.equals("true", ignoreCase = true) }
    .orElse(false)

val configuredModrinthId = sc.properties["publish.modrinth_id"]
val resolvedModrinthId = providers.environmentVariable("MODRINTH_PROJECT_ID")
    .orElse(configuredModrinthId)
    .map { it.ifBlank { "PENDING_APPROVAL" } }

val mcDisplayLabel = when {
    compatibleVersions.size > 1 -> "${compatibleVersions.first()}-${compatibleVersions.last()}"
    compatibleVersions.size == 1 -> compatibleVersions.first()
    else -> mcSuffix
}

publishMods {
    file.set(tasks.jar.flatMap { it.archiveFile })
    changelog.set(releaseChangelog)
    version.set(project.version.toString())
    displayName.set("$modName $modVersion (MC $mcDisplayLabel)")
    type.set(releaseType)
    modLoaders.add("fabric")
    dryRun.set(publishDryRun)

    curseforge {
        projectId.set(sc.properties["publish.curseforge_id"])
        projectSlug.set(sc.properties["publish.curseforge_slug"])
        accessToken.set(providers.environmentVariable("CURSEFORGE_TOKEN"))
        minecraftVersions.addAll(compatibleVersions)
        javaVersions.add(JavaVersion.VERSION_25)
        client.set(true)
        server.set(true)
        requires("fabric-api")
        optional("modmenu")
    }

    modrinth {
        projectId.set(resolvedModrinthId)
        accessToken.set(providers.environmentVariable("MODRINTH_TOKEN"))
        minecraftVersions.addAll(compatibleVersions)
        requires("fabric-api")
        optional("modmenu")
    }
}
