pluginManagement {
    plugins { id("net.fabricmc.fabric-loom") version providers.gradleProperty("loomVersion").get() }
    repositories {
        maven("https://maven.fabricmc.net/")
        gradlePluginPortal()
    }
}

rootProject.name = "carpet-bot-restriction"
