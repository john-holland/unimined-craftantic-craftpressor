plugins {
    java
    application
}

group = "com.unimined"
version = "0.1.0"

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(17))
    }
}

repositories {
    mavenCentral()
}

dependencies {
    implementation("org.xerial:sqlite-jdbc:3.47.1.0")
    implementation("com.google.code.gson:gson:2.11.0")
    testImplementation("org.junit.jupiter:junit-jupiter:5.11.3")
}

application {
    mainClass.set("com.unimined.craftpressor.CraftpressorMain")
}

tasks.named<JavaExec>("run") {
    workingDir = rootDir
}

tasks.test {
    useJUnitPlatform()
}

tasks.register<JavaExec>("initDb") {
    group = "craftpressor"
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("com.unimined.craftpressor.CraftpressorMain")
    args("init", "--db", "minecraftuuuum.db")
    workingDir = rootDir
}
