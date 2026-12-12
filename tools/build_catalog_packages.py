#!/usr/bin/env python3
"""Build every imported-glyph catalog package Ars 'n' Spells ships for one loader (3.4.1 review CATALOG-01).

Shared, unchanged, by the Forge 1.20.1 and NeoForge 1.21.1 builds (tools/verify_loader_parity.py checks
that). Each package is a directory catalogs/<name>/ in the loader's tree holding:

  package.json    {"name": ..., "mod_id": ..., "mod_version": ..., "envelope": 10, "namespaces": [...],
                   "inventory": "inventory.json", "adapters": "adapters.json", "description": "..."}
  inventory.json  the native spell inventory exported with the addon loaded (/ans glyph inventory export,
                  or the GameTest dump), trimmed to the package's namespaces
  adapters.json   the adapter assignments, with a reason for every spell (and the reason a spell is left
                  unsupported)

and is built by tools/glyph_catalog_pack.py into <out>/<mod_id>-<mod_version>.jar (a catalog-only mod) and
<out>/<name>.json (the same catalog as a loose config file), validated against the loader's own rules.

Usage: build_catalog_packages.py --loader forge|neoforge --catalogs DIR --out DIR [--only NAME ...] [--bundled]
"""
import argparse
import contextlib
import io
import json
from pathlib import Path
import re
import sys

sys.path.insert(0, str(Path(__file__).resolve().parent))
import glyph_catalog_pack  # noqa: E402

PACKAGE_FIELDS = {"name", "mod_id", "mod_version", "envelope", "namespaces", "inventory", "adapters", "previous", "strict",
                  "description", "when_mod_loaded", "verified_mod_versions"}
MOD_ID_RE = re.compile(r"[a-z][a-z0-9_]{1,63}\Z")


def build(loader, catalogs, out, only=None, bundled=False):
    out_dir = Path(out)
    built = []
    index_entries = []
    for definition in sorted(Path(catalogs).glob("*/package.json")):
        package = glyph_catalog_pack.read_json(definition, "package")
        unknown = set(package) - PACKAGE_FIELDS
        if unknown:
            raise glyph_catalog_pack.PackError(f"{definition}: unknown field(s) {sorted(unknown)}")
        when_mod_loaded = package.get("when_mod_loaded")
        if when_mod_loaded is not None and (not isinstance(when_mod_loaded, str) or not MOD_ID_RE.match(when_mod_loaded)):
            raise glyph_catalog_pack.PackError(
                f"{definition}: 'when_mod_loaded' must be null or a valid mod id (found {when_mod_loaded!r})")
        verified = package.get("verified_mod_versions", [])
        if (not isinstance(verified, list) or any(not isinstance(v, str) or not v.strip() for v in verified)
                or len(set(verified)) != len(verified)):
            raise glyph_catalog_pack.PackError(f"{definition}: invalid verified_mod_versions list")
        if bundled and when_mod_loaded is not None and not verified:
            raise glyph_catalog_pack.PackError(f"{definition}: bundled add-ons require verified_mod_versions")
        if only and package["name"] not in only:
            continue
        here = definition.parent
        name = package["name"]
        argv = ["--inventory", str(here / package.get("inventory", "inventory.json")),
                "--adapters", str(here / package.get("adapters", "adapters.json")),
                "--name", name, "--out", str(out_dir), "--loader", loader,
                "--envelope", str(package.get("envelope", glyph_catalog_pack.ENVELOPE_FLOOR)),
                "--mod-version", package["mod_version"]]
        if not bundled:
            argv += ["--jar", "--mod-id", package["mod_id"]]
        if "previous" in package:
            argv += ["--previous", str(here / glyph_catalog_pack.text(package["previous"], f"{definition} 'previous'"))]
        if "strict" in package and glyph_catalog_pack.flag(package["strict"], f"{definition} 'strict'"):
            argv += ["--strict"]
        for namespace in package.get("namespaces", []):
            argv += ["--namespace", namespace]
        with contextlib.redirect_stdout(io.StringIO()) as printed:
            glyph_catalog_pack.main(argv)
        if bundled:
            (out_dir / f"{name}-report.txt").unlink(missing_ok=True)
            index_entries.append({
                "name": name,
                "resource": f"ars_n_spells/bundled_catalogs/{name}.json",
                "when_mod_loaded": when_mod_loaded,
                "verified_mod_versions": verified,
                "inventory_irons_version": glyph_catalog_pack.read_json(
                    here / package.get("inventory", "inventory.json"), "inventory").get("irons_spellbooks"),
            })
        built.append((name, printed.getvalue().strip().replace("\n", "; ")))
    if bundled and not only:
        out_dir.mkdir(parents=True, exist_ok=True)
        index_entries.sort(key=lambda entry: entry["name"])
        index = {"schema_version": 1, "catalogs": index_entries}
        (out_dir / "index.json").write_text(json.dumps(index, indent=1, sort_keys=True) + "\n", encoding="utf-8")
    return built


def main(argv):
    parser = argparse.ArgumentParser(prog="build_catalog_packages.py")
    parser.add_argument("--loader", choices=sorted(glyph_catalog_pack.FAMILIES), required=True)
    parser.add_argument("--catalogs", required=True, help="the loader's catalogs/ directory")
    parser.add_argument("--out", required=True)
    parser.add_argument("--only", action="append", help="build only these package names (repeatable)")
    parser.add_argument("--bundled", action="store_true", help="emit bundled JSON manifests and index.json without catalog jars")
    args = parser.parse_args(argv)
    try:
        built = build(args.loader, args.catalogs, Path(args.out), args.only, bundled=args.bundled)
    except glyph_catalog_pack.PackError as refused:
        sys.exit(f"refused: {refused}")
    for name, summary in built:
        print(f"{name}: {summary}")
    if args.only and len(built) != len(set(args.only)):
        sys.exit(f"unknown package name(s): {sorted(set(args.only) - {name for name, _ in built})}")


if __name__ == "__main__":
    main(sys.argv[1:])
