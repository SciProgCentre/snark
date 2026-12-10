plugins {
    id("space.kscience.gradle.mpp")
    alias(spclibs.plugins.ktor)
}

description = "A Ktor application rendering scientific documents from a data directory"

kscience {
    jvm{
        binaries {
            executable {
                mainClass.set("center.sciprog.snark.documents.MainKt")

                val isDevelopment: Boolean = ext.has("development")
                applicationDefaultJvmArgs = listOf("-Dio.ktor.development=$isDevelopment", "-Xmx200M")
            }
        }
    }


    jvmMain {
        implementation(projects.snarkDocuments)
        implementation(projects.snarkPackage)
        implementation(projects.snarkCite)
        // formulas and diagrams drawn at build time
        implementation(projects.snarkMath)
        implementation(projects.snarkKtor)
        implementation("io.ktor:ktor-server-cio")
        implementation(spclibs.logback.classic)
    }

    jvmTest {
        implementation("io.ktor:ktor-server-test-host")
        // the golden test is skipped without Pandoc
        implementation(projects.snarkPandoc)
        // the PDF agreement test prints the article and reads the PDF
        implementation(projects.snarkPdf)
        implementation(libs.pdfbox)
        // the JATS conformance test writes the article as JATS XML
        implementation(projects.snarkJats)
    }
}

kotlin {
    explicitApi = org.jetbrains.kotlin.gradle.dsl.ExplicitApiMode.Disabled
}

tasks.withType<Test>().configureEach {
    // -Dsnark.updateGolden=true rewrites the golden files in src/jvmTest/resources/golden
    systemProperty("snark.updateGolden", providers.systemProperty("snark.updateGolden").getOrElse("false"))
}
