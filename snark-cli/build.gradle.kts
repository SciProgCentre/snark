plugins {
    id("space.kscience.gradle.jvm")
    application
}

description = "The snark command line: create, check, build and preview an article package"

dependencies {
    // the command logic and the operation catalog
    implementation(projects.snarkAgents)
    // the plugins of a package build: citations, formulas and diagrams, PDF and JATS
    implementation(projects.snarkCite)
    implementation(projects.snarkMath)
    implementation(projects.snarkPdf)
    implementation(projects.snarkJats)
    implementation(libs.clikt)
    testImplementation(kotlin("test"))
}

application {
    applicationName = "snark"
    mainClass.set("space.kscience.snark.cli.MainKt")
}

tasks.startScripts {
    // the list of all jars is longer than a cmd.exe line allows; Java expands the wildcard itself
    doLast {
        windowsScript.writeText(
            windowsScript.readText().replace(Regex("""set CLASSPATH=.*"""), """set CLASSPATH=%APP_HOME%\\lib\\*""")
        )
    }
}

readme {
    maturity = space.kscience.gradle.Maturity.EXPERIMENTAL
}
