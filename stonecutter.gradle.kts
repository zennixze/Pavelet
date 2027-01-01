stonecutter active "26.4.1"

stonecutter parameters {
    swaps["mod_version"] = "\"${properties["mod.version"]}\";"
    swaps["minecraft"] = "\"${current.version}\";"
    targets["fapi"] = properties["deps.fabric_api"]
}

stonecutter tasks {
    order("publishCurseforge", versionComparator)
    order("publishModrinth", versionComparator)
    order("publishMods", versionComparator)
}

tasks.register("chiseledTest") {
    group = "verification"
    description = "Runs unit tests for all configured Minecraft versions."
    dependsOn(stonecutter.tasks.names("test"))
}

tasks.register("chiseledBuild") {
    group = "build"
    description = "Builds and collects release JARs for all configured Minecraft versions."
    dependsOn(stonecutter.tasks.names("buildAndCollect"))
}

tasks.register("chiseledCompileGametest") {
    group = "verification"
    description = "Compiles Client GameTest sources for all configured Minecraft versions."
    dependsOn(stonecutter.tasks.names("compileGametestJava"))
}

tasks.register("chiseledCheck") {
    group = "verification"
    description = "Runs unit tests and builds release JARs for all configured Minecraft versions."
    dependsOn("chiseledTest", "chiseledBuild")
}

tasks.register("chiseledPublishCurseforge") {
    group = "publishing"
    description = "Publishes all configured Minecraft versions to CurseForge."
    dependsOn(stonecutter.tasks.names("publishCurseforge"))
}

tasks.register("chiseledPublishModrinth") {
    group = "publishing"
    description = "Publishes all configured Minecraft versions to Modrinth."
    dependsOn(stonecutter.tasks.names("publishModrinth"))
}

tasks.register("chiseledPublishMods") {
    group = "publishing"
    description = "Publishes all configured Minecraft versions to all configured store platforms."
    dependsOn(stonecutter.tasks.names("publishMods"))
}
