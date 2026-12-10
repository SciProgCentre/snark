plugins {
    id("space.kscience.gradle.jvm")
    `kotlin-dsl`
    `java-gradle-plugin`
    `maven-publish`
}

description = "Gradle plugin for SNARK-based sites"

repositories {
    gradlePluginPortal()
}

dependencies {
    implementation("org.jetbrains.kotlin:kotlin-gradle-plugin:${spclibs.versions.kotlin.asProvider().get()}")
    implementation(libs.jsch)
    implementation(projects.snarkKtor)
    // snarkPackageMcp: the package server of the operation catalog
    implementation(projects.snarkAgents)
    implementation("io.ktor:ktor-server-cio")
    testImplementation(kotlin("test"))
}

tasks.compileKotlin {
    compilerOptions {
        freeCompilerArgs.add("-Xcontext-parameters")
    }
}

gradlePlugin {
    plugins {
        create("snark-gradle") {
            id = "space.kscience.snark"
            description = "A plugin for snark-based websites"
            implementationClass = "space.kscience.snark.plugin.SnarkGradlePlugin"
        }
    }
}