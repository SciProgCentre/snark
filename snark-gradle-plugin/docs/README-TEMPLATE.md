<#-- LLM generated code: README template for snark-gradle-plugin -->
# Module ${name}

${description}

## Usage

```kotlin
// settings.gradle.kts
pluginManagement {
    repositories {
        maven("https://repo.kotlin.link")
        gradlePluginPortal()
    }
}

// build.gradle.kts
plugins {
    id("space.kscience.snark") version "${version}"
}

snark {
    dataDirectory = file("data") // default: `data` in the root project directory
    mcpPort = 3000               // default
    // snarkPackageMcp
    packageDirectory = file("data/article") // default: dataDirectory
    profileDirectory = file("profiles/my-journal") // default: the profile the manifest names
    packageMcpPort = 3001        // default: null, serve over stdio
    // snarkCheck and snarkBuild
    checkOffline = true          // default: network checks are not run
    reportDirectory = null       // default: build/snark of the package
    buildFormats = listOf("html", "pdf", "jats") // default
    buildStrict = true           // default
    buildDirectory = null        // default: build/snark of the package
    failOnErrors = true          // default: errors fail the task
}
```

## Article repository

An article repository needs only this plugin: `snarkCheck` and `snarkBuild` work on `packageDirectory` as
`snark check` and `snark build` do. They run the same operations, write the same reports and files and the same
event log (`.snark/events.jsonl`, actor `gradle`), and fail the build when the package has errors.

```kotlin
plugins {
    id("space.kscience.snark") version "${version}"
}

snark {
    packageDirectory = file(".")
}
```

```shell
./gradlew snarkCheck snarkBuild
```

`snarkCheck` writes `check-report.json` and `check-report.html`; `snarkBuild` writes `html/`, `article.pdf`,
`article.xml`, `MANIFEST.sha256` and `build-manifest.json`. Without Chrome, Chromium or Edge for the PDF the build
fails with a message; leave `pdf` out of `buildFormats` to build without it.

## Tasks and build changes

| Applied with             | Effect                                                                                    |
|--------------------------|-------------------------------------------------------------------------------------------|
| always                   | `snarkCheck` and `snarkBuild` check and build the article package (see above)            |
| Kotlin JVM plugin        | `snarkMcpServer` task serves the data directory as an [MCP server](../snark-ktor/docs/mcp.md) over HTTP |
| Kotlin JVM plugin        | `snarkMcpStd` task runs the same MCP server over standard input and output                |
| Kotlin JVM plugin        | `snarkPackageMcp` task serves the article package as `snark mcp` does: the tools are the operations of [snark-agents](../snark-agents), over stdio or, with `packageMcpPort`, over HTTP at `http://127.0.0.1:<port>/mcp`. For stdio run Gradle with `-q --console=plain` |
| Kotlin JVM plugin        | `writeBuildDate` runs before `processResources` and writes the build time to the `buildDate` resource |
| `application` plugin     | The data directory is added to the `data` folder of the main distribution                 |

The distribution layout matches the default data path of [snark-ktor](../snark-ktor), so an installed application
finds its data when started from the distribution directory.

## Deploying over SFTP

The plugin provides helpers based on [JSch](https://github.com/mwiede/jsch) for deploy tasks in build scripts:

```kotlin
tasks.register("deploy") {
    dependsOn("installDist")
    doLast {
        JSch {
            addIdentity(System.getProperty("user.home") + "/.ssh/id_rsa")
        }.useSession(host = "example.com", user = "deploy") {
            uploadDirectory(layout.buildDirectory.dir("install/my-site").get().asFile, "/opt")
            println(execute("systemctl restart my-site"))
        }
    }
}
```

`uploadDirectory` skips files and directories starting with `.`. Host key checking is disabled for these sessions.
