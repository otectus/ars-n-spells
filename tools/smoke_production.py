#!/usr/bin/env python3
"""Boot the distribution JAR in disposable dedicated servers with Ars, with and without Iron's."""
import argparse
import hashlib
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile
import time

from verify_release_artifact import properties


def installer_coordinate(props):
    if "neoforge_version" in props:
        version = props["neoforge_version"]
        return ("neoforged/neoforge", "https://maven.neoforged.net/releases",
                f"net/neoforged/neoforge/{version}/neoforge-{version}-installer.jar")
    version = f"{props['minecraft_version']}-{props['forge_version']}"
    return ("minecraftforge/forge", "https://maven.minecraftforge.net",
            f"net/minecraftforge/forge/{version}/forge-{version}-installer.jar")


def install(directory, loader_path, maven, artifact, java, report):
    directory.mkdir()
    installer = directory / "installer.jar"
    with (report / "installer.log").open("w", encoding="utf-8") as output:
        subprocess.run(["curl", "--fail", "--silent", "--show-error", "--location", "--max-time", "90",
                        "--output", str(installer), f"{maven}/{artifact}"], stdout=output,
                       stderr=subprocess.STDOUT, timeout=100, check=True)
        subprocess.run([java, "-jar", str(installer), "--installServer"], cwd=directory,
                       stdout=output, stderr=subprocess.STDOUT, timeout=480, check=True)
    args = sorted((directory / "libraries/net" / loader_path).glob("*/unix_args.txt"))
    if len(args) != 1:
        raise ValueError(f"Expected one loader argument file under {directory}, found {args}")
    return args[0].relative_to(directory)


def boot(directory, base, flags, jar, mods, loaded, java, report):
    directory.mkdir()
    (directory / "libraries").symlink_to(base / "libraries", target_is_directory=True)
    (directory / "eula.txt").write_text("eula=true\n", encoding="utf-8")
    (directory / "server.properties").write_text(
        "server-ip=127.0.0.1\nserver-port=0\nonline-mode=false\nlevel-type=minecraft:flat\n"
        "view-distance=3\nsimulation-distance=3\n", encoding="utf-8")
    for source in [jar, *mods]:
        (directory / "mods").mkdir(exist_ok=True)
        shutil.copy2(source, directory / "mods")
    log = report / ("irons-loaded.log" if loaded else "irons-absent.log")
    with log.open("w", encoding="utf-8") as output:
        for path in sorted((directory / "mods").glob("*.jar")):
            print(f"{hashlib.sha256(path.read_bytes()).hexdigest()}  {path.name}", file=output)
        output.flush()
        cmd = [java, "-Xmx2G", "-XX:ActiveProcessorCount=4", f"@{flags}", "nogui"]
        process = subprocess.Popen(cmd, cwd=directory, stdin=subprocess.PIPE, stdout=output,
                                   stderr=subprocess.STDOUT, text=True)
        def wait_for(marker, timeout=120):
            deadline = time.monotonic() + timeout
            while process.poll() is None and time.monotonic() < deadline:
                if marker in log.read_text(errors="replace"):
                    return
                time.sleep(.3)
            raise ValueError(f"Missing {marker!r} in {log}")
        def send(*commands):
            process.stdin.write("".join(command + "\n" for command in commands))
            process.stdin.flush()
        try:
            wait_for("For help, type")
            send("ans diagnose", "ans glyph_identities preflight", "ans payment_recovery status", "reload")
            wait_for("All recorded glyph identities are registered")
            wait_for("Payment recovery available")
            wait_for("Reloading!")
            if loaded:
                wait_for("AbstractSpell.payment=OK")
                wait_for("MagicManager.ticker=OK")
            send("stop")
            code = process.wait(timeout=60)
            body = log.read_text(errors="replace")
            if code or "Stopping server" not in body or re.search(
                r"StackOverflowError|Could not synchronize imported glyphs|Imported glyph execution disabled", body
            ):
                raise ValueError(f"Server did not complete its production smoke check ({code}), see {log}")
            after_stop = body[body.rindex("Stopping server"):]
            if re.search(r"/(?:ERROR|FATAL)\]", after_stop):
                raise ValueError(f"Shutdown logged an error, see {log}")
        finally:
            if process.poll() is None:
                process.terminate()
                try:
                    process.wait(timeout=15)
                except subprocess.TimeoutExpired:
                    process.kill()
                    process.wait()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("jar", type=Path)
    parser.add_argument("--mods", type=Path, required=True, help="staged base/ and irons/ game JARs")
    parser.add_argument("--report", type=Path, required=True)
    parser.add_argument("--server-base", type=Path, help="reuse a provisioned loader installation")
    parser.add_argument("--java", default="java")
    parser.add_argument("--accept-eula", action="store_true", help="accept the Minecraft EULA for disposable test servers")
    args = parser.parse_args()
    if not args.accept_eula:
        parser.error("the disposable test server requires --accept-eula")
    args.report = args.report.resolve()
    args.report.mkdir(parents=True, exist_ok=True)
    loader, maven, artifact = installer_coordinate(properties())
    try:
        with tempfile.TemporaryDirectory(prefix="ans-production-") as temp:
            root = Path(temp)
            base = args.server_base.resolve() if args.server_base else root / "installation"
            if args.server_base:
                flags = next((base / "libraries/net" / loader).glob("*/unix_args.txt")).relative_to(base)
            else:
                flags = install(base, loader, maven, artifact, args.java, args.report)
            common = sorted((args.mods / "base").glob("*.jar"))
            irons = sorted((args.mods / "irons").glob("*.jar"))
            if not common or not irons:
                raise ValueError("Missing staged base or Iron's release dependencies")
            boot(root / "absent", base, flags, args.jar.resolve(), common, False, args.java, args.report)
            boot(root / "loaded", base, flags, args.jar.resolve(), common + irons, True, args.java, args.report)
        print(f"Verified production startup, reload and shutdown with and without Iron's. Logs in {args.report}")
        return 0
    except (OSError, ValueError, StopIteration, subprocess.SubprocessError) as error:
        print(f"Production smoke check failed: {error}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
