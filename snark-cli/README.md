# Module snark-cli

The snark command line: create, check, build and preview an article package

## Installation

The command needs only a Java runtime (Java 23 or newer, as the whole project targets), not Gradle. Build the distribution and put its `bin`
directory on the `PATH`:

```shell
./gradlew :snark-cli:installDist
snark-cli/build/install/snark/bin/snark --version
```

`bin` has the `snark` script for Linux and macOS and `snark.bat` for Windows.

## Usage

```text
snark [--verbose] [--quiet] [--version] [--help] <command>
```

Messages are in English. Exit codes:

| Code | Meaning |
|------|---------|
| 0 | Success, no errors |
| 1 | A check or a build found an `ERROR` |
| 2 | Wrong arguments |
| 3 | An internal error or a required external tool is not available |

## External tools

`snarkContext()` creates the DataForge context of a package build: pages, citations, formulas and diagrams, and
the check catalog. Pandoc (formulas) is taken from the `PATH`, or from `tools/pandoc` in the SNARK home directory,
where it is downloaded when missing; `mmdc` (diagrams) is taken from the `PATH`. The SNARK home directory is
`SNARK_HOME`, or `.snark` in the user's home directory.
