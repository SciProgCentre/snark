plugins {
    id("space.kscience.gradle.mpp")
    `maven-publish`
}

description = "PDF of an article from its rendered document: the print HTML and the PDF exporter interface"

kscience {
    jvm()
    jvmMain {
        // the print HTML is written from the rendered document, the manifest and the journal profile
        api(projects.snarkPackage)
        // the metadata and the fixed date of the PDF are written after printing
        implementation(libs.pdfbox)
    }
    jvmTest {
        implementation(kotlin("test"))
    }
}

readme {
    maturity = space.kscience.gradle.Maturity.EXPERIMENTAL
}
