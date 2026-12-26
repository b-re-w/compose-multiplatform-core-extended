#!/usr/bin/env python3
"""Checks what publish-local.sh left in the local Maven repository.

Usage: python3 extended/compose/check-local.py [--version <version>]... [--targets "<target>..."]
           [<maven repository>]

The repository defaults to ~/.m2/repository. Only the versions being checked count: those
given with --version, or by default every jetbrains.publication.version.* gradle.properties
names, which are the ones publish-local.sh publishes. An older version left in the repository
is not looked at. These things are checked, and each failure is printed with the file that
shows it:

1. Every dependency a published module names under org.thisisthepy.compose is in the
   repository at the version it names. One that is not sends the consumer's build to the
   network for a coordinate nobody publishes.
2. No published module names a JetBrains Compose module that carries classes (anything under
   org.jetbrains.compose other than the runtime and the internal annotation and collection
   libraries, which are stubs pointing at androidx, as this fork's are). Such a dependency puts
   JetBrains' copy of the same classes next to this fork's, which no resolver can merge because
   the groups differ.
3. Nothing under org.jetbrains.compose or org.jetbrains.androidx carries a version of this
   fork (-ext.<N>). An artifact at JetBrains' coordinates that JetBrains did not build is one
   a consumer cannot tell from the real thing.
4. No jar of this fork keeps a file under META-INF/androidx/, where Google's jar of the same
   library keeps its license. A module of this fork that redirects to androidx depends on
   Google's jar, so both land on one classpath, and ProGuard and an uber jar meet the same
   entry twice.

5. With --targets (desktop, android, js, wasmJs, iosArm64 and so on, as publish-local.sh names
   them): every root of ROOTS_FOR_EVERY_TARGET lists each of those targets, and every root
   that lists one has that target's own module beside it at the version checked. A root
   written by a build that did not configure a target does not list it, and a consumer's
   shared source set then cannot see the library for that target at all, with no error until
   its own build.

Exits 1 if anything failed, 0 otherwise.
"""

import json
import os
import re
import sys
import zipfile

FORK = "org.thisisthepy.compose"
# The window modules are built by Amper and checked by their own workflows, and skiko-awt is
# built by extended/skiko/build-skiko-awt.sh; neither is part of the Gradle build checked here.
OWN_VERSIONED = ("org.thisisthepy.compose.window", "org.thisisthepy.compose.skiko")
# JetBrains groups this fork's modules may depend on: compatibility stubs with no classes,
# which point at the same androidx artifacts as this fork's own stubs do.
TAKEN_FROM_JETBRAINS = {
    "org.jetbrains.compose.runtime",
    "org.jetbrains.compose.annotation-internal",
    "org.jetbrains.compose.collection-internal",
}
FORK_VERSION = re.compile(r"-ext\.\d+(-dev)?$")
# The libraries published for every target (publish-local.sh's common modules): a root of one
# of these that misses a target is a root written without it.
ROOTS_FOR_EVERY_TARGET = (
    ("org.thisisthepy.compose.runtime", "runtime"),
    ("org.thisisthepy.compose.ui", "ui"),
    ("org.thisisthepy.compose.foundation", "foundation"),
    ("org.thisisthepy.compose.animation", "animation"),
    ("org.thisisthepy.compose.material3", "material3"),
)


def coordinates_of(repository, path):
    """group, artifact, version of a file at <group path>/<artifact>/<version>/<file>."""
    relative = os.path.relpath(path, repository).split(os.sep)
    return ".".join(relative[:-3]), relative[-3], relative[-2]


def has(repository, group, artifact, version):
    base = os.path.join(repository, *group.split("."), artifact, version, f"{artifact}-{version}")
    return os.path.isfile(base + ".pom") or os.path.isfile(base + ".module")


VARIANT_TARGET = re.compile(r"^([a-z][A-Za-z0-9]*?)(?:Api|Runtime|Sources|Metadata|Javadoc)Elements")


def variant_is_published(repository, group, artifact, name):
    """Whether a consumer can reach this variant here: a root lists a variant for every target
    the build configured, and only the targets built here have their own module beside it."""
    match = VARIANT_TARGET.match(name)
    if not match:
        return True
    target = match.group(1).lower()
    if target == "metadata" or artifact.endswith("-" + target):
        return True
    return os.path.isdir(os.path.join(repository, *group.split("."), f"{artifact}-{target}"))


def dependencies_of(path, repository=None, group=None, artifact=None):
    """(group, module, version, required, metadata) for the dependencies and constraints a
    .module or .pom names: required for a dependency, not for a constraint or a managed
    version; metadata when only the root's shared metadata variant names it."""
    found = []
    if path.endswith(".module"):
        with open(path, encoding="utf-8") as handle:
            metadata = json.load(handle)
        for variant in metadata.get("variants", []):
            if repository and not variant_is_published(repository, group, artifact, variant.get("name", "")):
                continue
            for key in ("dependencies", "dependencyConstraints"):
                for dependency in variant.get(key, []):
                    version = dependency.get("version", {})
                    found.append((
                        dependency["group"],
                        dependency["module"],
                        version.get("requires") or version.get("strictly") or version.get("prefers"),
                        key == "dependencies",
                        variant.get("name", "").startswith("metadata"),
                    ))
            # A root's variants point at every target's own module with available-at; only the
            # targets that were built are here, and a consumer reads only its own, so those are
            # not dependencies to check.
    else:
        with open(path, encoding="utf-8") as handle:
            text = handle.read()
        # A managed version names a module without asking for it (an atomic group names them all).
        text = re.sub(r"<dependencyManagement>.*?</dependencyManagement>", "", text, flags=re.S)
        for body in re.findall(r"<dependency>(.*?)</dependency>", text, re.S):
            group = re.search(r"<groupId>\s*([^<\s]+)", body)
            artifact = re.search(r"<artifactId>\s*([^<\s]+)", body)
            version = re.search(r"<version>\s*([^<\s]+)", body)
            if group and artifact:
                found.append((group.group(1), artifact.group(1), version.group(1) if version else None, True, False))
    return found


GRADLE_PROPERTIES = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "gradle.properties")


def published_versions():
    """The versions gradle.properties gives each line of this fork (jetbrains.publication.version.*)."""
    versions = set()
    with open(GRADLE_PROPERTIES, encoding="utf-8") as properties:
        for line in properties:
            match = re.match(r"\s*jetbrains\.publication\.version\.[A-Z0-9_]+\s*=\s*(\S+)", line)
            if match:
                versions.add(match.group(1))
    return versions


def targets_of_root(path):
    """What a root's .module says of each target it lists: {target in lower case: the module
    its variants are available at}. Empty for a file that is not a root."""
    try:
        with open(path, encoding="utf-8") as handle:
            variants = json.load(handle).get("variants", [])
    except (OSError, ValueError):
        return {}
    found = {}
    for variant in variants:
        match = VARIANT_TARGET.match(variant.get("name", ""))
        module = variant.get("available-at", {}).get("module")
        if match and module and match.group(1) != "metadata":
            found[match.group(1).lower()] = module
    return found


def check_targets(repository, versions, targets):
    """Check 5: the roots list every target asked for, and what they list is published."""
    problems = []
    wanted = {target.lower() for target in targets}
    fork_root = os.path.join(repository, *FORK.split("."))
    for version in sorted(versions):
        for group, artifact in ROOTS_FOR_EVERY_TARGET:
            root = os.path.join(repository, *group.split("."), artifact, version, f"{artifact}-{version}.module")
            if not os.path.isfile(root):
                problems.append(f"{group}:{artifact}:{version} has no root, so no target of it can be checked")
                continue
            for target in sorted(wanted - set(targets_of_root(root))):
                problems.append(f"{root} lists no {target} variant")
    for directory, _, files in os.walk(fork_root):
        for name in files:
            if not name.endswith(".module"):
                continue
            path = os.path.join(directory, name)
            group, artifact, version = coordinates_of(repository, path)
            if group.startswith(OWN_VERSIONED) or version not in versions:
                continue
            for target, module in sorted(targets_of_root(path).items()):
                if target in wanted and not has(repository, group, module, version):
                    problems.append(f"{group}:{module}:{version} is not published, the {target} variant of {path}")
    return problems


def parse_arguments(arguments):
    versions = set()
    targets = []
    repository = None
    index = 0
    while index < len(arguments):
        argument = arguments[index]
        if argument == "--version":
            if index + 1 >= len(arguments):
                raise SystemExit("--version needs a value")
            versions.add(arguments[index + 1])
            index += 2
            continue
        if argument == "--targets":
            if index + 1 >= len(arguments):
                raise SystemExit("--targets needs a value")
            targets.extend(arguments[index + 1].split())
            index += 2
            continue
        if argument.startswith("-"):
            raise SystemExit(f"unknown option {argument}")
        if repository is not None:
            raise SystemExit("one repository only")
        repository = argument
        index += 1
    return repository or os.path.expanduser("~/.m2/repository"), versions or published_versions(), targets


def main():
    repository, versions, targets = parse_arguments(sys.argv[1:])
    if not versions:
        print(f"no version to check: none given and none in {GRADLE_PROPERTIES}")
        return 1
    problems = []
    warnings = []
    published = 0

    fork_root = os.path.join(repository, *FORK.split("."))
    for directory, _, files in os.walk(fork_root):
        for name in files:
            if not (name.endswith(".module") or name.endswith(".pom")):
                continue
            path = os.path.join(directory, name)
            # Gradle and the Kotlin toolchain read the .module where there is one; the .pom
            # beside it is for Maven, and lists every target's dependencies in one place.
            if name.endswith(".pom") and os.path.isfile(path[: -len(".pom")] + ".module"):
                continue
            group, artifact, version = coordinates_of(repository, path)
            if group.startswith(OWN_VERSIONED) or version not in versions:
                continue
            published += 1
            for dep_group, dep_module, dep_version, required, metadata in dependencies_of(path, repository, group, artifact):
                if dep_group.startswith(FORK) and not dep_group.startswith(OWN_VERSIONED):
                    if required and dep_version and not has(repository, dep_group, dep_module, dep_version):
                        line = f"{dep_group}:{dep_module}:{dep_version} is not published, named by {path}"
                        # The shared metadata variant lists the dependencies of every source
                        # set, a target nobody built here included (ui-uikit for iOS). Whether a
                        # consumer of the built targets needs it is the consumer's build to say.
                        (warnings if metadata else problems).append(line)
                elif required and dep_group.startswith("org.jetbrains.compose") and dep_group not in TAKEN_FROM_JETBRAINS:
                    problems.append(
                        f"{dep_group}:{dep_module}:{dep_version} is JetBrains' copy of a module this fork "
                        f"publishes, named by {path}"
                    )

    for directory, _, files in os.walk(fork_root):
        for name in files:
            if not name.endswith(".jar") or name.endswith(("-sources.jar", "-javadoc.jar")):
                continue
            path = os.path.join(directory, name)
            group, _, version = coordinates_of(repository, path)
            if group.startswith(OWN_VERSIONED) or version not in versions:
                continue
            try:
                with zipfile.ZipFile(path) as jar:
                    entries = [entry for entry in jar.namelist() if entry.startswith("META-INF/androidx/")]
            except zipfile.BadZipFile:
                problems.append(f"{path} is not a jar")
                continue
            for entry in entries:
                problems.append(f"{path} keeps {entry}, where androidx's own jar of that library keeps its own")

    for jetbrains in ("org.jetbrains.compose", "org.jetbrains.androidx"):
        root = os.path.join(repository, *jetbrains.split("."))
        for directory, subdirectories, _ in os.walk(root):
            for version in subdirectories:
                if version in versions and FORK_VERSION.search(version):
                    problems.append(f"{os.path.join(directory, version)} is a fork version at JetBrains' coordinates")

    if targets:
        problems.extend(check_targets(repository, versions, targets))
    if published == 0:
        problems.append(f"nothing is published under {fork_root} at {', '.join(sorted(versions))}")
    for warning in sorted(set(warnings)):
        print(f"warning: {warning} (in the shared metadata variant only)")
    for problem in sorted(set(problems)):
        print(problem)
    if problems:
        return 1
    print(f"ok: {published} published metadata file(s) under {fork_root} at {', '.join(sorted(versions))}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
