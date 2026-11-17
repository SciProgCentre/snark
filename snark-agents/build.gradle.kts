plugins {
    id("space.kscience.gradle.mpp")
    `maven-publish`
}

description = "Operation catalog over an article package: the base of CLI commands and MCP tools"

kscience {
    jvm()
    useSerialization {
        json()
    }
    jvmMain {
        api(projects.snarkPackage)
        // package.check and diagnostic.explain run the check catalog
        api(projects.snarkCheck)
        // package.build names the versions of the formula and diagram tools in its manifest
        implementation(projects.snarkMath)
        // package.build writes the PDF and the JATS XML; a build may be given its own PDF engine
        api(projects.snarkPdf)
        implementation(projects.snarkJats)
        // the same version as in snark-ktor; MCP tools are generated from the catalog
        implementation(libs.mcp.server)
    }
    jvmTest {
        implementation(kotlin("test"))
        // the MCP client that calls the generated tools in tests
        implementation(libs.mcp.client)
        // the article example cites its sources
        implementation(projects.snarkCite)
    }
}

readme {
    maturity = space.kscience.gradle.Maturity.EXPERIMENTAL
}
