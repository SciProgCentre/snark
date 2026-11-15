plugins {
    id("space.kscience.gradle.mpp")
    `maven-publish`
}

description = "Citations and reference lists: bibliography files and formatting by a CSL style"

kscience {
    jvm()
    useSerialization {
        json()
    }
    jvmMain {
        // template functions and the citation pass plug into documents
        api(projects.snarkDocuments)
        // CSL processor in pure Java; it also reads BibTeX (jbibtex). See docs/specs/notes/citeproc-java.md
        implementation(libs.citeproc)
    }
    jvmTest {
        implementation(kotlin("test"))
    }
}

readme {
    maturity = space.kscience.gradle.Maturity.EXPERIMENTAL
}
