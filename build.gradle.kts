// ToxissRegen.jar: regenerates arenas from FastAsyncWorldEdit schematics on a timer.
plugins {
    java
}

group = "site.mrmacaw.toxiss"

val coreVersion = providers.gradleProperty("toxissCoreVersion").get()

dependencies {
    compileOnly("io.papermc.paper:paper-api:26.3.build.200-stable")
    compileOnly("site.mrmacaw.toxiss:toxiss-core-api:$coreVersion")
    // GPL-3.0, provided by the server's FastAsyncWorldEdit; never shipped (TOXISS_ARCHITECTURE.md §13).
    compileOnly(platform("com.intellectualsites.bom:bom-newest:1.56"))
    compileOnly("com.fastasyncworldedit:FastAsyncWorldEdit-Core")
    compileOnly("com.fastasyncworldedit:FastAsyncWorldEdit-Bukkit") { isTransitive = false }

    testImplementation(platform("org.junit:junit-bom:6.1.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<JavaCompile>().configureEach {
    // Minecraft 26.x and its API need Java 25.
    options.release.set(25)
    options.encoding = "UTF-8"
    options.compilerArgs.addAll(listOf("-parameters", "-Xlint:all,-processing,-classfile,-serial"))
}

tasks.processResources {
    val tokens = mapOf("version" to project.version.toString())
    inputs.properties(tokens)
    filesMatching("plugin.yml") { expand(tokens) }
}

base { archivesName.set("ToxissRegen") }

tasks.test { useJUnitPlatform() }
