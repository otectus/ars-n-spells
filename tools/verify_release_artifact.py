#!/usr/bin/env python3
"""Verify the installable Ars 'n' Spells artifact and print reproducible build evidence."""
import argparse
import hashlib
import json
from pathlib import Path
import re
import struct
import subprocess
import sys
import tomllib
import zipfile


ROOT = Path(__file__).resolve().parents[1]
WRAPPER_SHA256 = {
    "forge": "0336f591bc0ec9aa0c9988929b93ecc916b3c1d52aed202c7381db144aa0ef15",
    "neoforge": "2db75c40782f5e8ba1fc278a5574bab070adccb2d21ca5a6e5ed840888448046",
}


def digest(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def properties() -> dict:
    return dict(line.split("=", 1) for line in (ROOT / "gradle.properties").read_text().splitlines()
                if "=" in line and not line.lstrip().startswith("#"))


def input_digest() -> str:
    ui = ["src/main", "gradle", "catalogs", "build.gradle", "settings.gradle", "gradle.properties",
          "tools/build_catalog_packages.py", "tools/glyph_catalog_pack.py"]
    files = [file for entry in ui for file in (
        (ROOT / entry).rglob("*") if (ROOT / entry).is_dir() else [ROOT / entry])
        if file.is_file() and not file.name.endswith((".orig", ".bak", "~"))]
    manifest = "".join(f"{file.relative_to(ROOT).as_posix()}\t{digest(file.read_bytes())}\n" for file in sorted(files))
    return digest(manifest.encode("utf-8"))


def verify(jar: Path, loader: str, java: str) -> dict:
    props = properties()
    expected = f"{props['mod_id']}-{props['mod_version']}.jar"
    if jar.name != expected:
        raise ValueError(f"Expected installable artifact {expected}, got {jar.name}")
    wrapper = ROOT / "gradle/wrapper/gradle-wrapper.jar"
    if digest(wrapper.read_bytes()) != WRAPPER_SHA256[loader]:
        raise ValueError("Gradle wrapper JAR does not match its published checksum")
    with zipfile.ZipFile(jar) as archive:
        names = archive.namelist()
        if len(set(names)) != len(names) or archive.testzip() is not None:
            raise ValueError("Duplicate or corrupt ZIP entries")
        stray = [name for name in names if name.endswith((".orig", ".bak", "~"))]
        if stray:
            raise ValueError(f"Backup resources in distribution: {stray}")
        metadata = "META-INF/mods.toml" if loader == "forge" else "META-INF/neoforge.mods.toml"
        parsed = tomllib.loads(archive.read(metadata).decode("utf-8"))
        mod = next(row for row in parsed["mods"] if row["modId"] == props["mod_id"])
        if mod["version"] != props["mod_version"]:
            raise ValueError(f"Artifact mod version drifted: {mod['version']}")
        entrypoint = archive.read("com/otectus/arsnspells/ArsNSpells.class")
        magic, _, class_major = struct.unpack_from(">IHH", entrypoint)
        target_java = 17 if loader == "forge" else 21
        if magic != 0xCAFEBABE or class_major != target_java + 44:
            raise ValueError(f"Expected Java {target_java} bytecode, found class version {class_major}")
        for config in ("ars_n_spells.mixins.json", "ars_n_spells.compat.mixins.json"):
            if not json.loads(archive.read(config)).get("package"):
                raise ValueError(f"Invalid mixin configuration: {config}")
        if loader == "forge":
            archive.getinfo("ars_n_spells.refmap.json")
        nested = json.loads(archive.read("META-INF/jarjar/metadata.json"))["jars"]
        mixinextras = [row for row in nested if row["identifier"]["artifact"] == f"mixinextras-{loader}"]
        if len(mixinextras) != 1:
            raise ValueError(f"Expected one nested MixinExtras for {loader}")
        archive.getinfo(mixinextras[0]["path"])
        index = json.loads(archive.read("ars_n_spells/bundled_catalogs/index.json"))
        packages = sorted(row["name"] for row in index["catalogs"])
        expected_packages = sorted(file.parent.name for file in (ROOT / "catalogs").glob("*/package.json"))
        if packages != expected_packages:
            raise ValueError(f"Bundled catalog drift: expected {expected_packages}, got {packages}")
        for row in index["catalogs"]:
            archive.getinfo(row["resource"])
            if row["when_mod_loaded"] and not row["verified_mod_versions"]:
                raise ValueError(f"Missing upstream version evidence for {row['name']}")
        tooling = (ROOT / "build.gradle").read_text()
        plugins = dict(re.findall(r"id '([^']+)' version '([^']+)'", tooling))
    return {
        "artifact": jar.name, "sha256": digest(jar.read_bytes()), "input_sha256": input_digest(),
        "loader": loader, "loader_version": props[f"{loader}_version"],
        "minecraft": props["minecraft_version"], "java": java, "target_java": target_java, "version": props["mod_version"],
        "plugins": plugins, "bundled_catalogs": packages,
    }


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("jar", type=Path)
    parser.add_argument("--compare", type=Path, help="fail unless the independent rebuild is byte-identical")
    parser.add_argument("--report", type=Path)
    parser.add_argument("--java", default="java", help="Java executable used to build the artifact")
    args = parser.parse_args()
    try:
        loader = "neoforge" if "neoforge_version" in properties() else "forge"
        java = subprocess.check_output([args.java, "-version"], stderr=subprocess.STDOUT, text=True).splitlines()[0]
        report = verify(args.jar, loader, java)
        if args.compare and report["sha256"] != digest(args.compare.read_bytes()):
            raise ValueError("Independent rebuild differs from the installable artifact")
        text = json.dumps(report, indent=2, sort_keys=True)
        if args.report:
            args.report.write_text(text + "\n", encoding="utf-8")
        print(text)
        return 0
    except (OSError, ValueError, KeyError, StopIteration, struct.error, subprocess.SubprocessError, zipfile.BadZipFile) as error:
        print(f"Invalid release artifact: {error}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
