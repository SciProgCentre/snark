plugins {
    id("space.kscience.gradle.mpp")
    `maven-publish`
}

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
