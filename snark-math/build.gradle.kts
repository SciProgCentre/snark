plugins {
    id("space.kscience.gradle.mpp")
    `maven-publish`
}

description = "Formulas and diagrams rendered at build time: MathML and SVG instead of client scripts"

kscience {
    jvm()
    jvmMain {
        // renderers are provided by context plugins and used by passes over a resolved document
        api(projects.snarkDocuments)
    }
    jvmTest {
        implementation(kotlin("test"))
    }
}

readme {
    maturity = space.kscience.gradle.Maturity.EXPERIMENTAL
}
