# Design systems

Design systems for Compose Multiplatform, as a standalone Amper project: seven systems, each
in a module of its own, over one shared contract:

| Module | What it is | Maven coordinates |
|---|---|---|
| `designsystem` | The contract every system speaks: roles, `DesignSystem` (the tokens), `ComponentRules` (how each control looks) and `DesignTheme` (what the rules read) | `org.thisisthepy.compose.designsystem:designsystem` |
| `designsystem-liquid-glass` | Liquid Glass, Apple's current look, and its material: concentric shapes, glass fills, contrast and reduced transparency | `org.thisisthepy.compose.designsystem:designsystem-liquid-glass` |
| `designsystem-material3` | Material 3, delegating to `androidx.compose.material3` | `org.thisisthepy.compose.designsystem:designsystem-material3` |
| `designsystem-cupertino` | Cupertino (iOS), implemented here | `org.thisisthepy.compose.designsystem:designsystem-cupertino` |
| `designsystem-fluent` | Fluent 2, implemented here | `org.thisisthepy.compose.designsystem:designsystem-fluent` |
| `designsystem-gnome` | GNOME 50 (Adwaita) | `org.thisisthepy.compose.designsystem:designsystem-gnome` |
| `designsystem-breeze` | KDE Breeze | `org.thisisthepy.compose.designsystem:designsystem-breeze` |
| `designsystem-deepin` | Deepin (DDE) | `org.thisisthepy.compose.designsystem:designsystem-deepin` |
| `designsystem-adaptive` | The layer above them: picks a system for the platform | `org.thisisthepy.compose.designsystem:designsystem-adaptive` |

## How a system is put together

A `DesignSystem` is one scheme's tokens (`color`, `type`, `shape`, `space`) and its `rules`. A
`ComponentRules` answers how a button, a field, a sheet or a code editor looks, and reads every
value through the `DesignTheme` it is given. `SystemTheme(system)` is that theme for a system as it
stands, with the platform, the window's width and an application's own colours where there are
some:

    val theme = SystemTheme(FluentDesignSystem.Dark, platform = HostPlatform.Windows)
    val button = theme.rules.button(ButtonVariant.Filled, theme)

A toolkit that resolves its own themes implements `DesignTheme` instead, so the same rules draw
from its tokens.

Each directory is named as its artifact (`project.yaml` says why). The Kotlin packages are
unchanged (`org.thisisthepy.compose.designsystem`, `org.thisisthepy.compose.material3` and so on).

The project came here from
[compose-rust](https://github.com/darkpyonix/compose-rust), where it lived as
`design-systems/`. It is plain Compose code with nothing Rust specific in it, and it lives
in this fork so that any project built on Compose can use it.

It depends on published Compose artifacts only: this fork's Compose
(`org.thisisthepy.compose.runtime`, `foundation`, `ui` and `material3`), at the fork's version
line, for every target. Never JetBrains' `org.jetbrains.compose.*`: next to the fork's that would
put the same classes on a consumer's path twice, under two groups no resolver merges. On
Android the fork's roots send a consumer to androidx's Compose. It does not depend on the
Compose sources in this repository, nor on any renderer that uses it, and nothing may be added
that would make it do so: that is what lets it be published on its own.

## Published

Every module is published to Maven Central with the rest of this fork, on its one version line
(`1.11.1-ext.N`, the version in the root `gradle.properties`), for `jvm`, `android`, `iosArm64`,
`iosSimulatorArm64`, `macosArm64`, `linuxX64`, `linuxArm64`, `mingwX64` and `wasmJs`. A consumer names the root; each target
finds its own component (`<artifact>-jvm`, `-android`, `-iosarm64`, `-iossimulatorarm64`,
`-macosarm64`, `-linuxx64`, `-linuxarm64`, `-mingwx64`, `-wasmjs`) through the root's Gradle module metadata:

    implementation("org.thisisthepy.compose.designsystem:designsystem-material3:1.11.1-ext.N")

The version is written in two places here, `version` in `publish.module-template.yaml` (what
is published) and `compose-fork` in `libs.versions.toml` (the fork's Compose it is built
against); a release raises both with `gradle.properties`, and `scripts/check-version.sh` fails
when they differ. The POM fields and the compiler plugin come from that template too.

`../publish-local-all.sh` publishes them to the local Maven repository on macOS, for the targets
it published Compose for; `.github/workflows/extended-publish.yml` builds them for every target
against the Compose the same run built, and puts them in the one Central bundle with it.
`extended/COORDINATES.md` lists them.

## Build and test

The project carries its own Amper wrapper, so a JDK is all it needs. From this directory:

    ./kotlin build                      # every platform the host can build
    ./kotlin test -p jvm                # tests on the JVM
    ./kotlin build -p iosSimulatorArm64 # one platform: jvm, android, iosArm64,
                                        # iosSimulatorArm64, macosArm64, linuxX64,
                                        # linuxArm64, mingwX64 or wasmJs

On Windows use `kotlin.bat`. The Gradle build at the root of this repository does not see
this project, and this project does not see it.

The fork's Compose at the version in `libs.versions.toml` has to be in the local Maven
repository (`../compose/publish-local.sh`) or on Maven Central, for every platform built.
`.github/workflows/design-systems.yml` publishes it per platform, then builds every platform and
runs the tests on each change under this directory.

## Coming next

The neutral components of the adaptive layer beyond the button, the text, the surface and the
divider come with
[darkpyonix/compose-rust#39](https://github.com/darkpyonix/compose-rust/issues/39), which also
moves compose-rust's renderer onto these modules.
