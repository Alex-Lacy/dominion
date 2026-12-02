# Visual review tools

Offline renders of Dominion's visuals, for reviewing them without a client.

    MC_JAR_DIR=<an unpacked 26.3 client jar> python3 tools/review/sheets.py <out dir> [tokens biome scale items blocks keepers border]
    MC_JAR_DIR=<an unpacked 26.3 client jar> python3 tools/review/gui.py <out dir>

- `r3d.py`: the renderer (boxes, one quad per texel, depth buffer) and block models.
- `mobs.py`: vanilla mob box layouts, copied by hand from the 26.3 model classes, and the Keeper of the Sea's.
- `sheets.py`: contact sheets, and two rough measures: how alike two token mobs look, and how close a token's colours sit to its biome's blocks.
- `gui.py`: the screens, laid out by the same arithmetic as the classes in `client/`. When a screen's layout changes, change its twin here.

Needs numpy and Pillow. Nothing from the client jar is stored in the repository. Screens, the border and moonlight are approximations: check in game before trusting a close call.
