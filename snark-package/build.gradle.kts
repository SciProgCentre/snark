plugins {
    id("space.kscience.gradle.mpp")
    `maven-publish`
}

description = "Article packages: the publication manifest and the version hash of a document directory"

kscience {
    jvm()
    useSerialization()
    jvmMain {
        api(projects.snarkDocuments)
    }
    jvmTest {
        implementation(kotlin("test"))
    }
}

readme {
    maturity = space.kscience.gradle.Maturity.EXPERIMENTAL
}
