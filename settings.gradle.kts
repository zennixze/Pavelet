pluginManagement {
    repositories {
        mavenCentral()
        gradlePluginPortal()
        maven("https://maven.fabricmc.net/") {
            name = "Fabric"
        }
        maven("https://maven.kikugie.dev/releases") {
            name = "KikuGie Releases"
        }
    }
}

plugins {
    id("dev.kikugie.stonecutter") version "0.10.2"
    id("net.fabricmc.fabric-loom") version "1.20.2" apply false
    id("me.modmuss50.mod-publish-plugin") version "2.2.1" apply false
}

stonecutter {
    create(rootProject) {
        versions("26.1.2", "26.2", "26.3", "26.4.1")
        vcsVersion = "26.4.1"
    }
}

rootProject.name = "Pavelet"
