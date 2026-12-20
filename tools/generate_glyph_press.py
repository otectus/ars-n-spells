#!/usr/bin/env python3
"""Author the Glyph Press and imported-glyph assets (3.5.1, NeoForge 1.21.1).

Writes, from scratch and deterministically:
  * the Press's shipped 3.5.1 cuboid models (idle and working, using neoforge_data emissivity),
    blockstate, and item model;
  * the Press's shipped 3.5.1 16x16 block textures (glyph_press_{stone,wood,plate,plate_active}.png
    plus glyph_press_plate_active.png.mcmeta), reusing Spell Loom brass/crystal/weave trim;
  * the blank glyph plate item texture and model;
  * the NeoForge imported-glyph item art: frame, dormant frame, fallback icon, and Roman numerals I..X;
  * one item model per catalogued spell level, plus one dormant model per level.

The imported-glyph item models layer the spell's icon under an ANS frame. The icon sprite
``ars_n_spells:item/iron_glyph_icon/<namespace>/<spell>`` is supplied at atlas build time by the
``ars_n_spells:iron_glyph_icons`` sprite source, which uses Iron's own spell icon when its
resource exists and the ANS fallback icon otherwise, so no model ever names a missing sprite.

Run from any directory: python3 -I tools/generate_glyph_press.py
"""
import argparse
import json
import math
import random
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "src/main/resources/assets/ars_n_spells"
CATALOG = ROOT / "src/main/resources/ans_glyph_catalog/irons_spellbooks.json"
ELEMENTS = []

# ---- Press block palettes (aligned with Forge 3.5.1 shipped Press geometry & textures) ----
PRESS_WOOD = [(67, 44, 26), (73, 48, 28), (88, 59, 34), (99, 66, 37), (101, 68, 39), (103, 69, 39), (112, 77, 45)]
PRESS_STONE = [(36, 35, 44), (42, 41, 51), (47, 46, 57), (52, 51, 63), (57, 56, 69), (63, 62, 76), (72, 71, 86)]
PRESS_SLATE = [(58, 60, 74), (64, 66, 81), (70, 72, 88), (77, 79, 95), (84, 86, 103)]
PRESS_GOLD = [(132, 98, 38), (169, 131, 57), (194, 155, 72), (222, 183, 92), (246, 214, 128)]
PRESS_LAVENDER = [(84, 49, 136), (107, 68, 165), (144, 102, 200), (194, 153, 229), (232, 214, 250)]

# ---- NeoForge item-art palettes (preserved for blank_glyph_plate and iron_glyph layers) ----
BRASS = [(96, 66, 26), (128, 92, 38), (160, 121, 50), (190, 150, 66), (214, 178, 88), (236, 206, 122)]
PLATE = [(118, 116, 128), (136, 134, 146), (152, 150, 161), (168, 166, 176), (183, 181, 190), (198, 196, 204)]
SOURCE = [(76, 14, 104), (98, 24, 124), (126, 62, 190), (156, 98, 220), (190, 128, 236), (236, 170, 246)]
OUTLINE = (34, 26, 20)
GOLD = (255, 214, 96)


def pick(palette, value):
    """Map 0..1 to a palette entry."""
    return palette[max(0, min(len(palette) - 1, int(value * len(palette))))]


def canvas(size=16):
    return Image.new("RGBA", (size, size), (0, 0, 0, 0))


def put(im, x, y, rgb, alpha=255):
    if 0 <= x < im.width and 0 <= y < im.height:
        im.putpixel((x, y), tuple(rgb) + (alpha,))


def press_noise_fill(image, palette, rng, weights=None, box=(0, 0, 16, 16)):
    x0, y0, x1, y1 = box
    for y in range(y0, y1):
        for x in range(x0, x1):
            image.putpixel((x, y), rng.choices(palette, weights=weights)[0] + (255,))


def save(im, path):
    path.parent.mkdir(parents=True, exist_ok=True)
    im.save(path)


# ---- Block materials (3.5.1 Press geometry) ----

def stone():
    """Dressed dark stone: two courses of blocks, offset seams, a lit top-left edge on each block."""
    rng = random.Random(3401)
    image = Image.new("RGBA", (16, 16))
    press_noise_fill(image, PRESS_STONE[2:6], rng, weights=[2, 4, 4, 2])
    for y in (7, 15):
        for x in range(16):
            image.putpixel((x, y), PRESS_STONE[0] + (255,))
    for x, (top, bottom) in ((4, (0, 7)), (12, (8, 15))):
        for y in range(top, bottom):
            image.putpixel((x, y), PRESS_STONE[0] + (255,))
    for (bx0, bx1, by) in ((0, 4, 0), (5, 16, 0), (0, 12, 8), (13, 16, 8)):
        for x in range(bx0, bx1):
            image.putpixel((x, by), PRESS_STONE[6] + (255,))
    for (bx, by0, by1) in ((5, 0, 7), (0, 8, 15), (13, 8, 15)):
        for y in range(by0, by1):
            image.putpixel((bx, y), PRESS_STONE[5] + (255,))
    return image


def wood():
    """Archwood beam: vertical grain streaks and one small knot."""
    rng = random.Random(3402)
    image = Image.new("RGBA", (16, 16))
    press_noise_fill(image, PRESS_WOOD[3:6], rng)
    for x in range(16):
        if rng.random() < 0.45:
            shade = PRESS_WOOD[rng.choice((0, 1, 2))]
            start, length = rng.randrange(16), rng.randrange(4, 12)
            for y in range(start, start + length):
                image.putpixel((x, y % 16), shade + (255,))
    for x in (0, 15):
        for y in range(16):
            image.putpixel((x, y), PRESS_WOOD[1] + (255,))
    for dx, dy, c in ((10, 5, 0), (11, 5, 1), (10, 6, 1), (11, 6, 0), (9, 5, 2), (12, 6, 2)):
        image.putpixel((dx, dy), PRESS_WOOD[c] + (255,))
    for y in range(16):
        image.putpixel((1, y), PRESS_WOOD[6] + (255,))
    return image


PRESS_RUNE = [
    # The plate face is sampled at uv 3..13, so the rune is drawn inside that 10x10 window.
    "..........",
    "....##....",
    "...#..#...",
    "..#.##.#..",
    ".#.#..#.#.",
    ".#.#..#.#.",
    "..#.##.#..",
    "...#..#...",
    "....##....",
    "..........",
]


def plate_frame(rng, rune_color, engraved=False):
    image = Image.new("RGBA", (16, 16))
    press_noise_fill(image, PRESS_SLATE[1:4], rng)
    for i in range(3, 13):
        for j in (3, 12):
            image.putpixel((i, j), PRESS_GOLD[1] + (255,))
            image.putpixel((j, i), PRESS_GOLD[1] + (255,))
    for (x, y) in ((3, 3), (12, 3), (3, 12), (12, 12)):
        image.putpixel((x, y), PRESS_GOLD[3] + (255,))
    cut = {(3 + col, 3 + row) for row, line in enumerate(PRESS_RUNE) for col, cell in enumerate(line) if cell == "#"}
    for (x, y) in cut:
        image.putpixel((x, y), rune_color + (255,))
        if engraved and (x + 1, y + 1) not in cut and x + 1 < 12 and y + 1 < 12:
            image.putpixel((x + 1, y + 1), PRESS_SLATE[4] + (255,))
    return image


def plate():
    """The idle rune plate: the rune is cut into the slate, dark and quiet."""
    return plate_frame(random.Random(3403), PRESS_STONE[1], engraved=True)


def plate_active():
    """Working: the cut rune fills with Source light and pulses (8 frames, interpolated)."""
    frames = []
    for frame in range(8):
        pulse = 0.5 + 0.5 * math.sin(frame / 8 * 2 * math.pi)
        low, high = PRESS_LAVENDER[2], PRESS_LAVENDER[4]
        color = tuple(round(low[i] + (high[i] - low[i]) * pulse) for i in range(3))
        frames.append(plate_frame(random.Random(3403), color))
    sheet = Image.new("RGBA", (16, 16 * len(frames)))
    for i, frame in enumerate(frames):
        sheet.paste(frame, (0, 16 * i))
    return sheet


# ---- NeoForge item sprites (preserved) ----

def rune_points():
    """A ring with a vertical stroke and two ticks: used by the NeoForge fallback glyph icon."""
    pts = set()
    for a in range(0, 360, 8):
        r = 5.0
        pts.add((int(round(7.5 + r * math.cos(math.radians(a)))), int(round(7.5 + r * math.sin(math.radians(a))))))
    for y in range(4, 12):
        pts.add((7, y)); pts.add((8, y))
    for i in range(3):
        pts.add((5 - i, 6 + i)); pts.add((10 + i, 6 + i))
    return sorted(pts)


def blank_plate():
    im = canvas()
    for y in range(3, 14):
        for x in range(2, 14):
            corner = (x in (2, 13)) and (y in (3, 13))
            if not corner:
                put(im, x, y, pick(PLATE, 0.35 + 0.4 * (13 - y) / 10))
    for x in range(3, 13):  # gold rim
        put(im, x, 3, BRASS[4]); put(im, x, 13, BRASS[1])
    for y in range(4, 13):
        put(im, 2, y, BRASS[3]); put(im, 13, y, BRASS[1])
    put(im, 7, 8, SOURCE[4]); put(im, 8, 8, SOURCE[3]); put(im, 7, 7, SOURCE[5]); put(im, 8, 7, SOURCE[4])
    for x in range(1, 15):  # outline
        put(im, x, 2, OUTLINE); put(im, x, 14, OUTLINE)
    for y in range(3, 14):
        put(im, 1, y, OUTLINE); put(im, 14, y, OUTLINE)
    return im


def glyph_frame(dormant=False):
    im = canvas()
    rim = [(90, 90, 96), (120, 120, 126), (150, 150, 156)] if dormant else [BRASS[1], BRASS[3], BRASS[5]]
    for i in range(16):
        put(im, i, 0, OUTLINE); put(im, i, 15, OUTLINE); put(im, 0, i, OUTLINE); put(im, 15, i, OUTLINE)
    for i in range(1, 15):
        put(im, i, 1, rim[2]); put(im, 1, i, rim[1]); put(im, i, 14, rim[0]); put(im, 14, i, rim[0])
    for x, y in ((1, 1), (14, 1), (1, 14), (14, 14)):
        put(im, x, y, rim[2])
    if dormant:
        for i in range(3, 13):  # a cold crack across the face
            put(im, i, 15 - i, (60, 60, 66), 200)
            put(im, i + 1, 15 - i, (150, 150, 158), 120)
    return im


def fallback_icon():
    im = canvas()
    for y in range(16):
        for x in range(16):
            put(im, x, y, pick(SOURCE, 0.15 + 0.25 * (y / 15)))
    for x, y in rune_points():
        put(im, x, y, (236, 226, 255))
    return im


FONT = {
    "I": ["X", "X", "X", "X", "X"],
    "V": ["X.X", "X.X", "X.X", "X.X", ".X."],
    "X": ["X.X", "X.X", ".X.", "X.X", "X.X"],
}


def roman(n):
    out = ""
    for value, sym in ((10, "X"), (9, "IX"), (5, "V"), (4, "IV"), (1, "I")):
        while n >= value:
            out += sym
            n -= value
    return out


def level_marker(n):
    """Roman numerals in the bottom-right corner, gold with a dark outline."""
    im = canvas()
    text = roman(n)
    width = sum(len(FONT[c][0]) for c in text) + len(text) - 1
    x0, y0 = 14 - width, 9
    pixels = []
    x = x0
    for c in text:
        glyph = FONT[c]
        for gy, row in enumerate(glyph):
            for gx, cell in enumerate(row):
                if cell == "X":
                    pixels.append((x + gx, y0 + gy))
        x += len(glyph[0]) + 1
    for px, py in pixels:
        for dx in (-1, 0, 1):
            for dy in (-1, 0, 1):
                put(im, px + dx, py + dy, OUTLINE)
    for px, py in pixels:
        put(im, px, py, GOLD)
    return im


# ---- Press geometry (3.5.1 shipped cuboid model, NeoForge neoforge_data emissivity) ----

def box(name, start, end, material, *, faces=None, rotation=None, shade=True, glow=False):
    x0, y0, z0 = start
    x1, y1, z1 = end
    uv = {
        "down": [x0, 16 - z1, x1, 16 - z0], "up": [x0, z0, x1, z1],
        "north": [16 - x1, 16 - y1, 16 - x0, 16 - y0],
        "south": [x0, 16 - y1, x1, 16 - y0],
        "west": [z0, 16 - y1, z1, 16 - y0],
        "east": [16 - z1, 16 - y1, 16 - z0, 16 - y0],
    }
    element = {"name": name, "from": list(start), "to": list(end),
               "faces": {side: {"uv": coords, "texture": "#" + material} for side, coords in uv.items()}}
    if faces:
        element["faces"].update(faces)
    if rotation:
        element["rotation"] = rotation
    if not shade:
        element["shade"] = False
    if glow:
        element["neoforge_data"] = {"block_light": 15, "sky_light": 15}
    ELEMENTS.append(element)
    return element


def trim_hidden_faces(elements):
    """Drop faces fully buried in another opaque cuboid; keep partially covered faces intact."""
    solids = [e for e in elements if "rotation" not in e and e["name"] != "rune_glow"
              and all(a < b for a, b in zip(e["from"], e["to"]))]
    directions = {"west": (0, False), "east": (0, True), "down": (1, False),
                  "up": (1, True), "north": (2, False), "south": (2, True)}
    for element in solids:
        for side in list(element["faces"]):
            axis, positive = directions[side]
            plane = element["to" if positive else "from"][axis]
            spans = [i for i in range(3) if i != axis]
            for other in solids:
                if other is element:
                    continue
                crosses = (other["from"][axis] <= plane < other["to"][axis] if positive
                           else other["from"][axis] < plane <= other["to"][axis])
                if crosses and all(other["from"][i] <= element["from"][i]
                                   and other["to"][i] >= element["to"][i] for i in spans):
                    del element["faces"][side]
                    break
            if side in element["faces"] and plane == (16 if positive else 0):
                element["faces"][side]["cullface"] = side
    return elements


def press_elements(working):
    ELEMENTS.clear()
    box("plinth", [0.5, 0, 0.5], [15.5, 1.5, 15.5], "stone")
    box("worktable", [1.5, 1.5, 1.5], [14.5, 4, 14.5], "wood")
    box("brass_band_front", [1.25, 3, 1.25], [14.75, 3.5, 1.5], "brass")
    box("brass_band_back", [1.25, 3, 14.5], [14.75, 3.5, 14.75], "brass")
    plate_faces = {"up": {"uv": [3, 3, 13, 13], "texture": "#plate"}}
    rune_plate = box("rune_plate", [3, 4, 3], [13, 5.5, 13], "stone", faces=plate_faces)
    rune_plate["to"][2] = 12.98
    if working:
        rune_plate["neoforge_data"] = {"block_light": 15, "sky_light": 15}
    for x0, x1, side in ((1.5, 3.5, "left"), (12.5, 14.5, "right")):
        box(f"upright_{side}", [x0, 4, 11], [x1, 13, 13], "wood")
        box(f"collar_{side}", [x0 - 0.25, 5, 10.75], [x1 + 0.25, 6, 13.25], "brass")
        box(f"collar_top_{side}", [x0 - 0.25, 11.5, 10.75], [x1 + 0.25, 12.25, 13.25], "brass")
    box("crossbar", [1.5, 13, 11], [14.5, 14.5, 13], "wood")
    box("crossbar_cap", [1.25, 14.5, 10.75], [14.75, 15, 13.25], "brass")
    box("arm", [7, 13.5, 7], [9, 14.5, 11], "brass")
    box("stylus", [7.5, 9.5, 7.5], [8.5, 13.5, 8.5], "brass")
    tip_rotation = {"origin": [8, 9, 8], "axis": "y", "angle": 45}
    box("crystal_tip", [7.3, 8.5, 7.3], [8.7, 9.5, 8.7], "crystal", rotation=tip_rotation, shade=False, glow=working)
    box("cradle", [3, 4, 1], [13, 5, 3], "wood")
    box("cradle_lining", [4, 5, 1.25], [12, 5.25, 2.75], "weave")
    box("cradle_cheek_left", [3, 5, 1], [4, 7, 3], "brass")
    box("cradle_cheek_right", [12, 5, 1], [13, 7, 3], "brass")
    return trim_hidden_faces(list(ELEMENTS))


DISPLAY = {
    "gui": {"rotation": [30, 225, 0], "translation": [0, 0, 0], "scale": [.625, .625, .625]},
    "ground": {"rotation": [0, 0, 0], "translation": [0, 3, 0], "scale": [.3, .3, .3]},
    "fixed": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [.6, .6, .6]},
    "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [.375, .375, .375]},
    "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 0, 0], "scale": [.4, .4, .4]},
    "firstperson_lefthand": {"rotation": [0, 225, 0], "translation": [0, 0, 0], "scale": [.4, .4, .4]},
}


def write_json(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, indent=2) + "\n")


def press_models():
    counts = []
    for working, name in ((False, "glyph_press"), (True, "glyph_press_working")):
        textures = {
            "stone": "ars_n_spells:block/glyph_press_stone",
            "wood": "ars_n_spells:block/glyph_press_wood",
            "plate": "ars_n_spells:block/glyph_press_plate_active" if working else "ars_n_spells:block/glyph_press_plate",
            "brass": "ars_n_spells:block/spell_loom_brass",
            "crystal": "ars_n_spells:block/spell_loom_crystal",
            "weave": "ars_n_spells:block/spell_loom_weave",
            "particle": "ars_n_spells:block/glyph_press_stone",
        }
        elements = press_elements(working)
        counts.append(len(elements))
        write_json(ASSETS / f"models/block/{name}.json", {
            "parent": "minecraft:block/block",
            "ambientocclusion": True,
            "textures": textures,
            "display": DISPLAY,
            "elements": elements,
        })
    write_json(ASSETS / "models/item/glyph_press.json", {"parent": "ars_n_spells:block/glyph_press"})
    variants = {}
    for facing, y in (("north", 0), ("east", 90), ("south", 180), ("west", 270)):
        for working_state in ("false", "true"):
            model = "ars_n_spells:block/" + ("glyph_press_working" if working_state == "true" else "glyph_press")
            entry = {"model": model}
            if y:
                entry["y"] = y
            variants[f"facing={facing},working={working_state}"] = entry
    write_json(ASSETS / "blockstates/glyph_press.json", {"variants": variants})
    return counts[0], counts[1]


def glyph_models():
    catalog = json.loads(CATALOG.read_text())
    entries = catalog.get("spells") or catalog.get("entries")
    count = 0
    top = 1
    for entry in entries:
        namespace, path = entry["spell"].split(":", 1)
        levels = entry.get("levels")
        low, high = (levels["min"], levels["registered_max"]) if levels else (entry["min_level"], entry["max_level"])
        for level in range(low, high + 1):
            top = max(top, level)
            model = {
                "parent": "minecraft:item/generated",
                "textures": {
                    "layer0": f"ars_n_spells:item/iron_glyph_icon/{namespace}/{path}",
                    "layer1": "ars_n_spells:item/iron_glyph/frame",
                    "layer2": f"ars_n_spells:item/iron_glyph/level_{level}",
                },
                "overrides": [
                    {"predicate": {"ars_n_spells:dormant": 1}, "model": f"ars_n_spells:item/glyph_iron_dormant/level_{level}"}
                ],
            }
            write_json(ASSETS / f"models/item/glyph_iron/{namespace}/{path}/level_{level}.json", model)
            count += 1
    for level in range(1, top + 1):
        write_json(ASSETS / f"models/item/glyph_iron_dormant/level_{level}.json", {
            "parent": "minecraft:item/generated",
            "textures": {
                "layer0": "ars_n_spells:item/iron_glyph/fallback_icon",
                "layer1": "ars_n_spells:item/iron_glyph/frame_dormant",
                "layer2": f"ars_n_spells:item/iron_glyph/level_{level}",
            },
        })
    return count, top


def textures(top_level):
    block = ASSETS / "textures/block"
    item = ASSETS / "textures/item"
    save(stone(), block / "glyph_press_stone.png")
    save(wood(), block / "glyph_press_wood.png")
    save(plate(), block / "glyph_press_plate.png")
    save(plate_active(), block / "glyph_press_plate_active.png")
    (block / "glyph_press_plate_active.png.mcmeta").write_text(
        json.dumps({"animation": {"frametime": 3, "interpolate": True}}, indent=2) + "\n")
    save(blank_plate(), item / "blank_glyph_plate.png")
    # Layer sprites live in a subfolder: they are parts of the generated glyph models, not item textures.
    layers = item / "iron_glyph"
    save(glyph_frame(False), layers / "frame.png")
    save(glyph_frame(True), layers / "frame_dormant.png")
    save(fallback_icon(), layers / "fallback_icon.png")
    for level in range(1, top_level + 1):
        save(level_marker(level), layers / f"level_{level}.png")
    write_json(ASSETS / "models/item/blank_glyph_plate.json",
               {"parent": "minecraft:item/generated", "textures": {"layer0": "ars_n_spells:item/blank_glyph_plate"}})


def main(argv=None):
    global ASSETS
    parser = argparse.ArgumentParser(description="Rebuild NeoForge Glyph Press and imported-glyph assets.")
    parser.add_argument("--assets-dir", type=Path, default=None,
                        help="Override output assets/ars_n_spells directory (for temp-tree verification).")
    parser.add_argument("--press-only", action="store_true",
                        help="Generate only the Glyph Press block models and block textures.")
    args = parser.parse_args(argv)
    if args.assets_dir is not None:
        ASSETS = args.assets_dir.resolve()
    idle, working = press_models()
    if args.press_only:
        block = ASSETS / "textures/block"
        save(stone(), block / "glyph_press_stone.png")
        save(wood(), block / "glyph_press_wood.png")
        save(plate(), block / "glyph_press_plate.png")
        save(plate_active(), block / "glyph_press_plate_active.png")
        (block / "glyph_press_plate_active.png.mcmeta").write_text(
            json.dumps({"animation": {"frametime": 3, "interpolate": True}}, indent=2) + "\n")
        print(f"press: {idle} idle / {working} working cuboids (press-only)")
        return
    variants, top = glyph_models()
    textures(top)
    print(f"press: {idle} idle / {working} working cuboids; glyph item models: {variants}; level markers: 1..{top}")


if __name__ == "__main__":
    main()
