import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.targets.jvm.KotlinJvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile

plugins {
    id("com.vanniktech.maven.publish")
    id("org.jetbrains.kotlin.multiplatform")
}

// JDK 21 compiles; published bytecode stays at the Java 17 baseline.
kotlin {
    jvmToolchain(21)
    targets.withType<KotlinJvmTarget>().configureEach {
        compilerOptions.freeCompilerArgs.add("-Xjdk-release=17")
    }
}

// Covers the jvm() and Android targets.
tasks.withType<KotlinJvmCompile>().configureEach {
    compilerOptions.jvmTarget.set(JvmTarget.JVM_17)
}

// Disable browser tests — tests run via nodejs() instead
tasks.matching { it.name == "jsBrowserTest" }.configureEach {
    enabled = false
}
