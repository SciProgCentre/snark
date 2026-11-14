plugins {
    id("space.kscience.gradle.mpp")
    `maven-publish`
}

description = "Scientific documents built from data trees with automatic numbering"

kscience {
    jvm()
    useSerialization()
    commonMain {
        api(projects.snarkHtml)
    }
    jvmMain {
        // walking the rendered HTML: label owners, later math, JATS and checks
        api(libs.jsoup)
    }

}
