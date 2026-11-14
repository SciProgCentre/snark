plugins {
    id("space.kscience.gradle.mpp")
    `maven-publish`
}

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
