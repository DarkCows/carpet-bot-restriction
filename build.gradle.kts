plugins {
    id("net.fabricmc.fabric-loom")
    `maven-publish`
}

val minecraftVersion = providers.gradleProperty("minecraftVersion").get()
val loaderVersion = providers.gradleProperty("loaderVersion").get()
val fabricVersion = providers.gradleProperty("fabricVersion").get()
val carpetVersion = providers.gradleProperty("carpetVersion").get()
val permissionsVersion = providers.gradleProperty("permissionsVersion").get()
val modVersion = providers.gradleProperty("modVersion").get()

version = "$modVersion-$minecraftVersion"
group = "carpetbotrestriction"

repositories {
    maven("https://api.modrinth.com/maven") {
        content { includeGroup("maven.modrinth") }
    }
    mavenCentral()
}

dependencies {
    minecraft("com.mojang:minecraft:$minecraftVersion")
    implementation("net.fabricmc:fabric-loader:$loaderVersion")
    implementation("net.fabricmc.fabric-api:fabric-api:$fabricVersion")
    implementation("maven.modrinth:carpet:$carpetVersion")
    implementation("me.lucko:fabric-permissions-api:$permissionsVersion")
    include("me.lucko:fabric-permissions-api:$permissionsVersion")
    testImplementation(platform("org.junit:junit-bom:6.0.1"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test { useJUnitPlatform() }

fabricApi {
    configureTests {
        createSourceSet.set(true)
        modId.set("carpet-bot-restriction-test")
        enableClientGameTests.set(false)
    }
}

tasks.processResources {
    val modVersion = project.version
    inputs.property("version", modVersion)
    filesMatching("fabric.mod.json") { expand("version" to modVersion) }
}

java {
    sourceCompatibility = JavaVersion.VERSION_25
    targetCompatibility = JavaVersion.VERSION_25
    withSourcesJar()
}

tasks.withType<JavaCompile>().configureEach {
    options.release = 25
}

tasks.jar {
    from("LICENSE") { rename { "${it}_${project.name}" } }
}

publishing {
    publications {
        create<MavenPublication>("mavenJava") { from(components["java"]) }
    }
}
