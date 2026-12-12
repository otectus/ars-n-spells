#!/usr/bin/env python3
"""Fail closed when ForgeGradle exits zero without completing the requested GameTests.

Only parses ANS/Minecraft evidence; dependency-owned recipe warnings are not gameplay
failures. Scenario counts are optional-mod integration cases, not the total test count.
"""
import argparse
import json
from pathlib import Path
import re
import sys


FAILURE_PATTERNS = (
    r"No test functions were given",
    r"Mixin apply failed",
    r"Failed to decode",
    r"\b[1-9]\d* required tests failed\b",
    r"Encountered an unexpected exception",
    r"Failed to start the minecraft server",
    r"StackOverflowError",
    r"OutOfMemoryError",
    r"Cannot read the recovery journal",
    r"Recovery checkpoint failed",
    r"Cannot invoke .*watchedDir",
    r"Failed to apply Ars 'n' Spells settings",
    r"Rejected an unrepresentable behaviour generation",
)


def verify(text: str, *, required: int, executed: int, skipped: int,
           present=(), absent=(), versions=None, scenarios=None, require_shutdown=False) -> list[str]:
    errors = []
    passed = re.findall(r"\bAll (\d+) required tests passed\b", text)
    if passed != [str(required)]:
        errors.append(f"Expected one completion of {required} required tests; found {passed}")
    counts = re.findall(r"ANS-GAMETEST executed=(\d+) skipped=(\d+)\b", text)
    if counts != [(str(executed), str(skipped))]:
        errors.append(f"Expected one scenario report ({executed} executed, {skipped} skipped); found {counts}")
    for pattern in FAILURE_PATTERNS:
        if re.search(pattern, text, re.IGNORECASE):
            errors.append(f"GameTest log contains failure signature: {pattern}")
    profiles = re.findall(r"ANS-PROFILE mod=(\S+) expected=(present|absent) version=(\S+)", text)
    for mod, expected in [(m, "present") for m in present] + [(m, "absent") for m in absent]:
        matches = [(state, version) for name, state, version in profiles if name == mod]
        if len(matches) != 1 or matches[0][0] != expected:
            errors.append(f"Expected one {expected} profile assertion for {mod}; found {matches}")
        elif (matches[0][1] == "<absent>") != (expected == "absent"):
            errors.append(f"Runtime identity contradicts {mod}={expected}: {matches[0][1]}")
    for mod, version in (versions or {}).items():
        matches = [(state, actual) for name, state, actual in profiles if name == mod]
        if matches != [("present", version)]:
            errors.append(f"Expected {mod} pinned at {version}; found {matches}")
    observed = re.findall(r"ANS-SCENARIO id=(\S+) verdict=(executed|skipped)\b", text)
    for test, expected in (scenarios or {}).items():
        matches = [state for name, state in observed if name == test]
        if matches != [expected]:
            errors.append(f"Expected scenario {test}={expected}; found {matches}")
    if require_shutdown:
        intentional = (
            r"ANS GameTest (?:linkage )?fault (?:after |at the cast event of )irons_spellbooks:",
            r"ANS GameTest linkage fault: irons_spellbooks:magma_bomb released entity\.irons_spellbooks\.magma_ball",
            r"ANS GameTest linkage fault: entity\.irons_spellbooks\.(?:firebolt|magma_ball)",
            r"ANS GameTest injected second-glyph level failure",
            r"Expected injected cost listener failure",
        )
        for line in text.splitlines():
            if "/ERROR]" not in line and "/FATAL]" not in line:
                continue
            if "Exception caught during firing event:" in line:
                message = line.split("Exception caught during firing event:", 1)[1].strip()
                if not any(re.search(pattern, message) for pattern in intentional):
                    errors.append(f"Unexpected gameplay event error: {line}")
            elif "[SelfCheck] Imported glyph execution disabled" in line:
                errors.append(f"Critical hook error: {line}")
        started = list(re.finditer(r"Stopping server", text))
        finished = list(re.finditer(r"ANS-GAMETEST shutdown=complete", text))
        if len(started) != 1 or len(finished) != 1 or started[0].start() >= finished[0].start():
            errors.append("Missing or out-of-order GameTest shutdown evidence")
        if started:
            for line in text[started[0].start():].splitlines():
                if re.search(r"/(?:ERROR|FATAL)\]|\[(?:ERROR|FATAL)\]", line):
                    errors.append(f"Unexpected error during shutdown: {line}")
    return errors


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("log", type=Path)
    parser.add_argument("--required", type=int)
    parser.add_argument("--executed", type=int)
    parser.add_argument("--skipped", type=int)
    parser.add_argument("--present", action="append", default=[])
    parser.add_argument("--absent", action="append", default=[])
    parser.add_argument("--profiles", type=Path)
    parser.add_argument("--profile")
    args = parser.parse_args()
    profile = {}
    if args.profiles and args.profile:
        try:
            profile = json.loads(args.profiles.read_text(encoding="utf-8"))[args.profile]
        except (OSError, KeyError, ValueError) as error:
            parser.error(f"cannot load profile: {error}")
    elif args.profiles or args.profile:
        parser.error("--profiles and --profile must be used together")
    for field in ("required", "executed", "skipped"):
        value = profile.get(field, getattr(args, field))
        if value is None:
            parser.error(f"missing {field} count")
        setattr(args, field, value)
    try:
        text = args.log.read_text(encoding="utf-8", errors="replace")
    except OSError as error:
        print(f"GameTest evidence unavailable: {error}", file=sys.stderr)
        return 1
    errors = verify(text, required=args.required, executed=args.executed, skipped=args.skipped,
                    present=profile.get("present", args.present), absent=profile.get("absent", args.absent),
                    versions=profile.get("versions"), scenarios=profile.get("scenarios"),
                    require_shutdown=bool(profile))
    if errors:
        print("\n".join(errors), file=sys.stderr)
        return 1
    print(f"Verified {args.required} required tests; optional scenarios: "
          f"{args.executed} executed, {args.skipped} not exercised")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
