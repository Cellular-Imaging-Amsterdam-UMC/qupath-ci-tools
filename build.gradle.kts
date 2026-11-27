plugins {
    java
}

group = "nl.amsterdamumc"
version = file("version.txt").readText().trim()

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(25))
}

repositories {
    mavenCentral()
    maven("https://maven.scijava.org/content/repositories/releases")
}

dependencies {
    compileOnly("io.github.qupath:qupath-gui-fx:0.7.0")
    compileOnly("org.slf4j:slf4j-api:2.0.17")
    compileOnly("org.controlsfx:controlsfx:11.2.2")
    compileOnly("net.java.dev.jna:jna:5.17.0")
    for (module in listOf("base", "graphics", "controls")) {
        compileOnly("org.openjfx:javafx-$module:25.0.2:linux")
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
}

tasks.jar {
    manifest.attributes(
        "Automatic-Module-Name" to "nl.amsterdamumc.qupath.extension.citools",
        "Implementation-Version" to project.version
    )
    from("LICENSE") { into("META-INF/licenses/citools") }
    from("licenses") { into("META-INF/licenses/citools") }
}
