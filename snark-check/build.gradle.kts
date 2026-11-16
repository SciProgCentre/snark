plugins {
    id("space.kscience.gradle.mpp")
    `maven-publish`
}

description = "Package checks: one catalog for authors and editors, with JSON and HTML reports"

kscience {
    jvm()
    useSerialization {
        json()
    }
    jvmMain {
        // checks read the package, its journal profile and the rendered document
        api(projects.snarkPackage)
        // network checks (Crossref, doi.org, links); the version comes from the platform of snark-ktor
        implementation(project.dependencies.platform(spclibs.ktor.bom))
        implementation("io.ktor:ktor-client-cio")
    }
    jvmTest {
        implementation(kotlin("test"))
        // acceptance tests render packages with citations
        implementation(projects.snarkCite)
    }
}

// the report names the version of the tool; it is written into a resource, so the report stays deterministic
val generateToolVersion by tasks.registering {
    val directory = layout.buildDirectory.dir("generated/toolVersion")
    val version = project.version.toString()
    inputs.property("version", version)
    outputs.dir(directory)
    doLast {
        directory.get().file("space/kscience/snark/check/version.txt").asFile.apply { parentFile.mkdirs() }
            .writeText(version)
    }
}

kotlin.sourceSets.named("jvmMain") {
    resources.srcDir(generateToolVersion)
}

readme {
    maturity = space.kscience.gradle.Maturity.EXPERIMENTAL
}
