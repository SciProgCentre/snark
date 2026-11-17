plugins {
    id("space.kscience.gradle.jvm")
    application
}

description = "The snark command line: create, check, build and preview an article package"

kscience {
    // the --json documents of the commands
    useSerialization {
        json()
    }
}

dependencies {
    // the command logic and the operation catalog
    implementation(projects.snarkAgents)
    implementation(libs.clikt)
    // snark mcp --http: the HTTP server of the package server
    implementation(platform(spclibs.ktor.bom))
    implementation("io.ktor:ktor-server-cio")
    testImplementation(kotlin("test"))
    // the MCP client that talks to `snark mcp` in tests
    testImplementation(libs.mcp.client)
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

tasks.test {
    // -Dsnark.updateSchemas=true rewrites the schemas of the --json documents in docs/schemas
    systemProperty("snark.updateSchemas", providers.systemProperty("snark.updateSchemas").getOrElse("false"))
}
