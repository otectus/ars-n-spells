#!/usr/bin/env python3
"""Read-only model, texture, animation .mcmeta, and Press generator parity test (ANS-18).

Walks every blockstate and model JSON under src/main/resources/assets/ars_n_spells/,
follows parent chains and '#' texture aliases transitively to terminal textures,
validates every PNG and .png.mcmeta animation sheet's frame dimensions, checks loader-specific
face-data keys ('forge_data' vs 'neoforge_data'), and verifies regenerating Glyph Press assets
into a temporary directory reproduces the shipped Press models & textures identically.
"""
import json
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "src/main/resources/assets/ars_n_spells"
IS_NEOFORGE = (ROOT / "src/main/resources/META-INF/neoforge.mods.toml").exists()

# Explicit registered virtual sprite prefixes (not backed by static PNGs in textures/).
VIRTUAL_SPRITE_PREFIXES = (
    ("ars_n_spells:item/iron_glyph_icon/",) if IS_NEOFORGE else ()
)


def load_model(model_ref: str) -> dict | None:
    if ":" in model_ref:
        ns, rel = model_ref.split(":", 1)
    else:
        ns, rel = "minecraft", model_ref
    if ns != "ars_n_spells":
        return None
    path = ASSETS / "models" / f"{rel}.json"
    if not path.is_file():
        raise AssertionError(f"Missing referenced model: {model_ref} ({path})")
    return json.loads(path.read_text(encoding="utf-8"))


def collect_effective_textures(model_ref: str, seen: set[str] | None = None) -> dict[str, str]:
    seen = set() if seen is None else set(seen)
    if model_ref in seen:
        raise AssertionError(f"Cyclic model parent chain involving {model_ref}")
    seen.add(model_ref)
    data = load_model(model_ref)
    if data is None:
        return {}
    merged = {}
    parent = data.get("parent")
    if isinstance(parent, str):
        merged.update(collect_effective_textures(parent, seen))
    textures = data.get("textures")
    if isinstance(textures, dict):
        merged.update(textures)
    return merged


def resolve_texture_alias(value: str, textures: dict[str, str], model_path: Path) -> str:
    seen = set()
    cur = value
    while isinstance(cur, str) and cur.startswith("#"):
        key = cur[1:]
        if key in seen:
            raise AssertionError(f"Cyclic texture alias #{key} in {model_path}")
        seen.add(key)
        if key not in textures:
            raise AssertionError(f"Unresolved texture alias #{key} in {model_path}")
        cur = textures[key]
    return cur


class ModelTexturesIntegrityTest(unittest.TestCase):

    def test_every_blockstate_model_and_texture_alias_resolves(self):
        # 1. Verify every blockstate references real models.
        for bs_path in sorted((ASSETS / "blockstates").rglob("*.json")):
            bs = json.loads(bs_path.read_text(encoding="utf-8"))
            refs = []
            for v in bs.get("variants", {}).values():
                items = v if isinstance(v, list) else [v]
                for entry in items:
                    if isinstance(entry, dict) and "model" in entry:
                        refs.append(entry["model"])
            for part in bs.get("multipart", []):
                apply_val = part.get("apply")
                items = apply_val if isinstance(apply_val, list) else ([apply_val] if apply_val else [])
                for entry in items:
                    if isinstance(entry, dict) and "model" in entry:
                        refs.append(entry["model"])
            self.assertTrue(refs, f"Blockstate {bs_path} declares no models")
            for ref in refs:
                load_model(ref)

        # 2. Verify every model's parent chain, face '#alias' references, and terminal textures.
        checked_models = 0
        for model_path in sorted((ASSETS / "models").rglob("*.json")):
            rel = model_path.relative_to(ASSETS / "models").with_suffix("").as_posix()
            model_ref = f"ars_n_spells:{rel}"
            data = json.loads(model_path.read_text(encoding="utf-8"))
            textures = collect_effective_textures(model_ref)

            # Check every texture entry resolves to a real PNG (or registered virtual sprite).
            for key, raw_val in list(textures.items()):
                terminal = resolve_texture_alias(raw_val, textures, model_path)
                self._assert_terminal_texture_exists(terminal, f"{model_path} textures.{key}")

            # Check every element face's '#alias' resolves, and check loader-specific face data key.
            for element in data.get("elements", []):
                if IS_NEOFORGE:
                    self.assertNotIn("forge_data", element,
                                     f"NeoForge model {model_path} must use neoforge_data, not forge_data")
                else:
                    self.assertNotIn("neoforge_data", element,
                                     f"Forge model {model_path} must use forge_data, not neoforge_data")
                for side, face in element.get("faces", {}).items():
                    tex = face.get("texture")
                    if isinstance(tex, str):
                        terminal = resolve_texture_alias(tex, textures, model_path)
                        self._assert_terminal_texture_exists(terminal, f"{model_path} face.{side}")

            # Check item model overrides reference real models.
            for override in data.get("overrides", []):
                if isinstance(override, dict) and "model" in override:
                    load_model(override["model"])
            checked_models += 1

        self.assertGreater(checked_models, 0)

    def _assert_terminal_texture_exists(self, texture_ref: str, where: str):
        if any(texture_ref.startswith(prefix) for prefix in VIRTUAL_SPRITE_PREFIXES):
            return
        if ":" in texture_ref:
            ns, rel = texture_ref.split(":", 1)
        else:
            ns, rel = "minecraft", texture_ref
        if ns != "ars_n_spells":
            return
        png = ASSETS / "textures" / f"{rel}.png"
        self.assertTrue(png.is_file(), f"Missing texture {texture_ref} ({png}) referenced by {where}")

    def test_every_animation_mcmeta_has_valid_frame_dimensions(self):
        mcmetas = sorted((ASSETS / "textures").rglob("*.png.mcmeta"))
        self.assertTrue(mcmetas, "Expected at least one animated texture .png.mcmeta")
        for mcmeta_path in mcmetas:
            png_path = mcmeta_path.with_suffix("")
            self.assertTrue(png_path.is_file(), f"Orphan animation metadata without PNG: {mcmeta_path}")
            meta = json.loads(mcmeta_path.read_text(encoding="utf-8"))
            anim = meta.get("animation")
            self.assertIsInstance(anim, dict, f"Missing 'animation' object in {mcmeta_path}")
            if "frametime" in anim:
                self.assertGreater(anim["frametime"], 0, f"frametime must be positive in {mcmeta_path}")
            with Image.open(png_path) as img:
                w, h = img.size
            self.assertGreater(w, 0)
            self.assertGreater(h, 0)
            frame_w = anim.get("width", w)
            frame_h = anim.get("height", frame_w)
            self.assertEqual(w % frame_w, 0, f"Width {w} not divisible by frame width {frame_w} for {png_path}")
            self.assertEqual(h % frame_h, 0, f"Height {h} not divisible by frame height {frame_h} for {png_path}")
            frame_count = (w // frame_w) * (h // frame_h)
            self.assertGreaterEqual(frame_count, 2, f"Animated sheet {png_path} has fewer than 2 frames")
            for frame in anim.get("frames", []):
                idx = frame["index"] if isinstance(frame, dict) else frame
                self.assertTrue(0 <= idx < frame_count, f"Frame index {idx} out of bounds (0..{frame_count - 1}) in {mcmeta_path}")

    def test_regenerating_glyph_press_in_temp_tree_matches_shipped_files(self):
        gen = ROOT / "tools/generate_glyph_press.py"
        self.assertTrue(gen.is_file(), f"Missing generator {gen}")
        with tempfile.TemporaryDirectory() as tmp:
            tmp_assets = Path(tmp) / "assets/ars_n_spells"
            cmd = [sys.executable, str(gen), "--assets-dir", str(tmp_assets)]
            if IS_NEOFORGE:
                cmd.append("--press-only")
            proc = subprocess.run(cmd, capture_output=True, text=True, check=True)
            self.assertEqual(proc.returncode, 0, proc.stderr)
            press_files = [
                "blockstates/glyph_press.json",
                "models/block/glyph_press.json",
                "models/block/glyph_press_working.json",
                "models/item/glyph_press.json",
                "textures/block/glyph_press_stone.png",
                "textures/block/glyph_press_wood.png",
                "textures/block/glyph_press_plate.png",
                "textures/block/glyph_press_plate_active.png",
                "textures/block/glyph_press_plate_active.png.mcmeta",
            ]
            for rel in press_files:
                shipped = ASSETS / rel
                generated = tmp_assets / rel
                self.assertTrue(shipped.is_file(), f"Missing shipped file {rel}")
                self.assertTrue(generated.is_file(), f"Generator did not produce {rel}")
                if rel.endswith(".json") or rel.endswith(".mcmeta"):
                    self.assertEqual(
                        json.loads(shipped.read_text(encoding="utf-8")),
                        json.loads(generated.read_text(encoding="utf-8")),
                        f"Generated JSON differs from shipped {rel}",
                    )
                else:
                    # Compare decoded RGBA pixels rather than raw PNG bytes so zlib/libpng
                    # encoder differences across OS builds do not fail identical art
                    # (matching tools/generate_icons.py --check).
                    with Image.open(shipped) as s_img, Image.open(generated) as g_img:
                        s_rgba = s_img.convert("RGBA")
                        g_rgba = g_img.convert("RGBA")
                        self.assertEqual(
                            s_rgba.size,
                            g_rgba.size,
                            f"Generated texture size differs from shipped {rel}",
                        )
                        self.assertEqual(
                            s_rgba.tobytes(),
                            g_rgba.tobytes(),
                            f"Generated texture pixels differ from shipped {rel}",
                        )


if __name__ == "__main__":
    unittest.main()
