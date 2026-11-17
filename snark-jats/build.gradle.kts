plugins {
    id("space.kscience.gradle.mpp")
    `maven-publish`
}

description = "JATS 1.4 XML of an article from its rendered document, the package manifest and the journal profile"

kscience {
    jvm()
    jvmMain {
        // the XML is written from the rendered document, the manifest and the journal profile
        api(projects.snarkPackage)
    }
    jvmTest {
        implementation(kotlin("test"))
    }
}

readme {
    maturity = space.kscience.gradle.Maturity.EXPERIMENTAL
}
