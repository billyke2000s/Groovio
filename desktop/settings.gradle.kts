pluginManagement { repositories { gradlePluginPortal(); mavenCentral() } }
dependencyResolutionManagement {
    repositories {
        mavenCentral()
        maven("https://jitpack.io") { content { includeGroupByRegex("com\\.github\\.(?i)teamnewpipe.*") } }
    }
}
rootProject.name = "groovio-desktop"
