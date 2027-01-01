# Contributing to Pavelet

Thanks for your interest in contributing to Pavelet!

## Prerequisites

- **Java 25 JDK** (Temurin / OpenJDK 25+)
- **Git**

## Getting Started

1. Fork and clone the repository:
   ```bash
   git clone https://github.com/zennixze/Pavelet.git
   cd Pavelet
   ```
2. Build all supported Minecraft versions and run unit tests:
   ```bash
   ./gradlew chiseledCheck
   ```
3. *(Optional)* Run the end-to-end Fabric Client GameTest suite for a target version (requires a graphical display):
   ```bash
   ./gradlew :26.4.1:runClientGameTest
   ```
4. *(Optional)* Switch the active IDE target when editing version-specific code (switch back to `26.4.1` before committing):
   ```bash
   ./gradlew "Set active project to 26.4.1"
   ```

> **Tip:** Do not hardcode `org.gradle.java.home` in the repository's `gradle.properties`. If your default system `JAVA_HOME` is not JDK 25, configure `org.gradle.java.home` in your personal `~/.gradle/gradle.properties` instead.

## Guidelines

- **Keep pull requests focused:** One bug fix or feature per PR makes reviews fast and clean.
- **Code style:** Write all code, identifiers, comments, and commit messages in English. Keep changes modular and well-tested.
- **Tests:** Add or update JUnit 5 unit tests under `src/test/java` for logic changes, and verify `./gradlew chiseledCheck` passes before opening a PR. For client UI, rendering, or gameplay changes, also run `:26.4.1:runClientGameTest` (and other affected versions) locally when possible.
- **Stonecutter VCS target:** Keep `stonecutter active "26.4.1"` active before committing so versioned preprocessor diffs stay clean.
- **Documentation:** Update `README.md` and `CHANGELOG.md` (`[Unreleased]`) when adding or changing user-facing features, commands, or config options.
- **Issues & Ideas:** Please use the Issue Templates for bug reports and feature requests, or start a thread in [GitHub Discussions](https://github.com/zennixze/Pavelet/discussions) for questions and custom preset sharing.

## License

By contributing to Pavelet, you agree that your contributions will be licensed under the **GNU Lesser General Public License v3.0 (`LGPL-3.0-only`)**. See [COPYING.LESSER](COPYING.LESSER) and [COPYING](COPYING).
