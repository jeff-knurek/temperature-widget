// Top-level build file where you can add configuration options common to all sub-modules/projects.
buildscript {
    repositories {
        google()  // Required for Android Gradle Plugin
        mavenCentral()
    }
}

plugins {
    // AGP 9 compiles Kotlin itself, so the separate org.jetbrains.kotlin.android plugin is no longer applied
    id("com.android.application") version "9.2.1" apply false
}
