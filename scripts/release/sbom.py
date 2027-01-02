"""Export the three resolved Android release runtime graphs as one CycloneDX BOM."""

import argparse
import json
from pathlib import Path
import subprocess
import tempfile
from urllib.parse import quote


ROOT = Path(__file__).resolve().parents[2]
CLASSPATHS = {
    "releaseRuntimeClasspath": ":app-mobile",
    "playstoreReleaseRuntimeClasspath": ":app-tv",
    "amazonReleaseRuntimeClasspath": ":app-tv",
}


def component(coordinate, root, version, configuration):
    # A shared module can select different children in each configuration.
    # Keep its package identity stable and scope the graph reference separately.
    ref = f"{configuration}/{coordinate}"
    if coordinate == root:
        return {"bom-ref": ref, "type": "application", "version": version,
                "name": f"{root}:{configuration}"}
    if coordinate.startswith(":"):
        return {"bom-ref": ref, "type": "library", "version": version,
                "name": coordinate}
    group, name, selected = coordinate.split(":")
    if not all((group, name, selected)):
        raise ValueError(f"Incomplete Maven coordinate: {coordinate}")
    namespace, artifact, release = (quote(value, safe="") for value in (group, name, selected))
    return {"bom-ref": ref, "type": "library", "group": group, "name": name,
            "version": selected, "purl": f"pkg:maven/{namespace}/{artifact}@{release}"}


def cyclonedx(directory):
    components = []
    dependencies = []
    versions = set()
    roots = []
    for configuration, project in CLASSPATHS.items():
        header, *rows = (directory / configuration).read_text(encoding="utf-8").splitlines()
        root, version = header.split("\t")
        if root != project or not version:
            raise ValueError(f"Unexpected release identity for {configuration}")
        versions.add(version)
        graph = {}
        for row in rows:
            source, *targets = row.split("\t")
            if source in graph:
                raise ValueError(f"Duplicate component in {configuration}: {source}")
            graph[source] = sorted(set(targets))
        if not any(not key.startswith(":") for key in graph):
            raise ValueError(f"Empty runtime graph for {configuration}")
        reached = set()
        pending = [root]
        while pending:
            key = pending.pop()
            if key in reached:
                continue
            if key not in graph:
                raise ValueError(f"Missing component {key} in {configuration}")
            reached.add(key)
            pending.extend(graph[key])
        if reached != graph.keys():
            raise ValueError(f"Disconnected runtime graph for {configuration}")
        nodes = {key: component(key, root, version, configuration) for key in sorted(graph)}
        roots.append(nodes[root]["bom-ref"])
        components.extend(nodes.values())
        for key, node in nodes.items():
            dependencies.append({"ref": node["bom-ref"],
                                 "dependsOn": [nodes[target]["bom-ref"] for target in graph[key]]})
    if len(versions) != 1:
        raise ValueError("Inconsistent Android release versions")
    product = {"type": "application", "name": "mariner-android-clients",
               "bom-ref": "mariner-android-clients", "version": versions.pop()}
    dependencies.append({"ref": product["bom-ref"], "dependsOn": roots})
    return {"bomFormat": "CycloneDX", "specVersion": "1.6", "version": 1,
            "metadata": {"component": product}, "components": components,
            "dependencies": dependencies}


def generate(output):
    output.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=output.parent) as tmp:
        directory = Path(tmp).resolve()
        subprocess.run([
            "./gradlew", "--offline", "--no-configuration-cache",
            "--init-script", "scripts/release/sbom.init.gradle.kts",
            f"-Pmariner.sbomDir={directory}",
            ":app-mobile:exportReleaseGraphs", ":app-tv:exportReleaseGraphs",
        ], cwd=ROOT, check=True)
        result = directory / "bom.json"
        result.write_text(json.dumps(cyclonedx(directory), indent=2) + "\n", encoding="utf-8")
        result.replace(output)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("output", type=Path)
    generate(parser.parse_args().output)
