#!/usr/bin/env python3
"""Writes the wild-homes biome modifiers from the mod's own scarcity.txt and economy.txt.

Usage: python3 -I tools/gen-wild-homes.py
Re-run after tools/sync-economy.py whenever an animal's homes change; WildHomesDataTest checks the files match.

- spawns_remove_<animal>.json: a homed animal stops spawning in every listed biome that isn't one of its homes.
- spawns_add_<animal>.json: spawns added where an animal is homed but vanilla has few or none (the design's list).
- wild_patches.json: the wild crop patches, melons and cocoa (Java features that read the homes at run time).
Every modifier is wrapped in dominion:in_dominion_worlds, so other worlds keep vanilla spawns.
"""
import json, os

ROOT = os.path.join(os.path.dirname(__file__), "..", "src/main/resources/data/dominion")
ECO = os.path.join(ROOT, "economy")
OUT = os.path.join(ROOT, "neoforge/biome_modifier")

# Spawns added where a home has few or none in vanilla: animal -> [(biome, weight, min, max)].
ADD = {
    "minecraft:sheep": [("minecraft:stony_peaks", 12, 2, 3), ("minecraft:pale_garden", 4, 1, 2)],
    "minecraft:goat": [("minecraft:stony_peaks", 5, 1, 3)],
    "minecraft:pig": [("minecraft:mangrove_swamp", 10, 2, 4)],
    "minecraft:cow": [("minecraft:meadow", 6, 2, 3)],
    "minecraft:rabbit": [("minecraft:savanna", 4, 2, 3), ("minecraft:badlands", 4, 2, 3)],
}
# Animals homed through an item they make rather than a line of their own.
BREEDS_AS = {"minecraft:armadillo": "minecraft:armadillo_scute"}


def wrap(modifier):
    return {"type": "dominion:in_dominion_worlds", "modifier": modifier}


def write(name, data):
    with open(os.path.join(OUT, name + ".json"), "w") as f:
        f.write(json.dumps(data, indent=2) + "\n")


def main():
    biomes = {}  # biome id -> band, for every land, island and sea biome the economy lists
    for line in open(os.path.join(ECO, "economy.txt")):
        p = line.split()
        if p and p[0] == "biome":
            biomes[p[1]] = p[2]
    homes, items = {}, {}
    for line in open(os.path.join(ECO, "scarcity.txt")):
        p = line.split()
        if not p or p[0].startswith("#"):
            continue
        if p[0] in ("animal", "breeder"):
            homes[p[1]] = p[2:]
        elif p[0] == "item":
            items[p[1]] = p[2:]
    for animal, item in BREEDS_AS.items():
        if item in items:
            homes[animal] = items[item]

    def at_home(hs, biome):
        return biome in hs or ("band:" + biomes[biome]) in hs

    for f in os.listdir(OUT):
        if f.startswith("spawns_"):
            os.remove(os.path.join(OUT, f))
    for animal, hs in sorted(homes.items()):
        away = [b for b in biomes if not at_home(hs, b)]
        if not away:
            continue
        short = animal.split(":")[1]
        write("spawns_remove_" + short, wrap({"type": "neoforge:remove_spawns", "biomes": away, "entity_types": animal}))
    for animal, adds in ADD.items():
        short = animal.split(":")[1]
        for biome, weight, lo, hi in adds:
            if not at_home(homes.get(animal, [biome]), biome):
                raise SystemExit(f"{animal} is added to {biome}, which isn't one of its homes")
            write(f"spawns_add_{short}_{biome.split(':')[1]}", wrap({
                "type": "neoforge:add_spawns",
                "biomes": biome,
                "spawners": {"type": animal, "count": {"type": "minecraft:uniform", "min_inclusive": lo, "max_inclusive": hi}, "weight": weight},
            }))
    write("wild_patches", wrap({
        "type": "neoforge:add_features",
        "biomes": "#minecraft:is_overworld",
        "features": ["dominion:wild_carrot", "dominion:wild_potato", "dominion:wild_beetroot", "dominion:wild_sweet_berries",
                     "dominion:wild_melon", "dominion:wild_cocoa"],
        "step": "vegetal_decoration",
    }))
    print("wrote", len([f for f in os.listdir(OUT) if f.startswith("spawns_")]), "spawn modifiers and wild_patches.json")


main()
