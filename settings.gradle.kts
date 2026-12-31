pluginManagement {
    resolutionStrategy {
        eachPlugin {
            if (requested.id.id == "com.messthings.messcollection") {
                useModule("com.messthings.gradle:MessCollection:${requested.version}")
            }
        }
    }
    repositories {
        ivy {
            name = "MessCollectionReleases"
            url = uri("https://github.com/MessThings/MessCollection/releases/download")
            patternLayout { artifact("v[revision]/[artifact]-[revision](-[classifier]).[ext]") }
            metadataSources { gradleMetadata() }
            content { includeModule("com.messthings.gradle", "MessCollection") }
        }
        maven {
            // RetroFuturaGradle
            name = "GTNH Maven"
            url = uri("https://nexus.gtnewhorizons.com/repository/public/")
            mavenContent {
                includeGroup("com.gtnewhorizons")
                includeGroupByRegex("com\\.gtnewhorizons\\..+")
            }
        }
        gradlePluginPortal()
        mavenCentral()
        maven {
            name = "JitPack"
            url = uri("https://jitpack.io")
            mavenContent {
                includeGroupByRegex("com\\.github\\..+")
            }
        }
        mavenLocal()
    }
}

plugins {
    id("com.gtnewhorizons.gtnhsettingsconvention") version("2.0.34")
}
