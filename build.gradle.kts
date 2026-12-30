buildscript {
    repositories {
        google()
        mavenCentral()
    }
    // AGP compiles Kotlin itself; this pins the compiler to the Compose plugin's version.
    dependencies { classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.21") }
}
plugins {
    id("com.android.application") version "9.5.0" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
}
