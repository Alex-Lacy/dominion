#!/usr/bin/env python3
"""Writes the files each token mob needs, from data/dominion/token_mobs/token_mobs.txt:
loot tables (base mob's loot + a 50% emerald when a player kills it), English names, and vanilla
entity tags (zombies, skeletons, arthropods) so Smite, Bane of Arthropods and mob behaviour treat
tokens like their base. Run after editing the table."""
import json, os, re, sys
root = os.path.join(os.path.dirname(__file__), '..', 'src', 'main', 'resources')
table = os.path.join(root, 'data', 'dominion', 'token_mobs', 'token_mobs.txt')
tokens = []
for line in open(table):
    line = line.strip()
    if not line or line.startswith('#'): continue
    f = line.split()
    drops = next((kv.split('=', 1)[1] for kv in f[5:] if kv.startswith('drops=')), None)
    if drops and ':' not in drops: drops = 'minecraft:' + drops
    natural = 'natural=false' not in f[5:]
    tokens.append((f[1], f[3], drops, natural))
loot_dir = os.path.join(root, 'data', 'dominion', 'loot_table', 'entities')
os.makedirs(loot_dir, exist_ok=True)
for name in os.listdir(loot_dir):
    os.remove(os.path.join(loot_dir, name))
def counted(item):
    # 0-2, plus 0-1 per level of Looting: vanilla's bone and arrow rolls.
    return {"rolls": 1, "entries": [{"type": "minecraft:item", "name": item, "modifier": [
        {"type": "minecraft:set_count", "count": {"type": "minecraft:uniform", "min": 0, "max": 2}},
        {"type": "minecraft:enchanted_count_increase", "enchantment": "minecraft:looting",
         "count": {"type": "minecraft:uniform", "min": 0, "max": 1}}]}]}
for tid, base, drops, natural in tokens:
    if drops and base == 'zombie':
        # drops= replaces a zombie's whole loot (no rotten flesh, no rare iron or crops).
        first = [counted(drops)]
    elif drops:
        # drops= stands in for the bones: a skeleton's arrows, then the item.
        assert base == 'skeleton', tid + ': drops= is only for skeletons and zombies'
        first = [counted('minecraft:arrow'), counted(drops)]
    else:
        first = [{"rolls": 1, "entries": [{"type": "minecraft:loot_table", "value": "minecraft:entities/" + base}]}]
    # Split-offs (natural=false) give no emerald: their parent already rolled for one.
    loot = {"type": "minecraft:entity", "pools": first + ([
        {"rolls": 1, "condition": {"type": "minecraft:all_of", "terms": [  # 26.3 format: one condition, typed
             {"type": "minecraft:killed_by_player"}, {"type": "minecraft:random_chance", "chance": 0.5}]},
         "entries": [{"type": "minecraft:item", "name": "minecraft:emerald"}]}] if natural else []),
        "random_sequence": "dominion:entities/" + tid}
    json.dump(loot, open(os.path.join(loot_dir, tid + '.json'), 'w'), indent=2)
lang_path = os.path.join(root, 'assets', 'dominion', 'lang', 'en_us.json')
lang = json.load(open(lang_path))
lang = {k: v for k, v in lang.items() if not k.startswith('entity.dominion.')}
for tid, *_ in tokens:
    lang['entity.dominion.' + tid] = ' '.join(w.capitalize() for w in tid.split('_'))
json.dump(dict(sorted(lang.items())), open(lang_path, 'w'), indent=2, ensure_ascii=False)
open(lang_path, 'a').write('\n')
groups = {'zombies': {'zombie', 'husk', 'drowned'}, 'skeletons': {'skeleton', 'stray', 'bogged'}, 'arthropod': {'spider'}}
tag_dir = os.path.join(root, 'data', 'minecraft', 'tags', 'entity_type')
os.makedirs(tag_dir, exist_ok=True)
for tag, bases in groups.items():
    json.dump({"replace": False, "values": ["dominion:" + t for t, b, *_ in tokens if b in bases]},
              open(os.path.join(tag_dir, tag + '.json'), 'w'), indent=2)
print(len(tokens), 'tokens')
