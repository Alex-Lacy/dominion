#!/usr/bin/env bash
# Fails if any of our block/item models names a texture that neither vanilla nor Dominion has
# (in game that shows as the pink and black missing-texture checkerboard).
set -u
JAR=""
for j in $(find build .gradle "$HOME/.gradle" -name '*.jar' -size +5M 2>/dev/null); do
  if unzip -Z1 "$j" 2>/dev/null | grep -q '^assets/minecraft/textures/block/stone.png$'; then JAR="$j"; break; fi
done
[ -n "$JAR" ] || { echo "No jar with vanilla textures found; cannot check"; exit 1; }
echo "Vanilla textures from $JAR"
VANILLA=$(mktemp)
unzip -Z1 "$JAR" | grep '^assets/minecraft/textures/.*\.png$' > "$VANILLA"
bad=0
for ref in $(grep -rhoE '"[a-z0-9_]+:(block|item|entity)/[a-z0-9_/]+"' src/main/resources/assets/dominion/models | tr -d '"' | sort -u); do
  ns=${ref%%:*}; path=${ref#*:}
  # Model parents (minecraft:block/block, item/generated) are models, not textures.
  case "$ref" in minecraft:block/block|minecraft:block/cube*|minecraft:item/generated|minecraft:item/handheld) continue ;; esac
  if [ "$ns" = minecraft ]; then
    grep -qx "assets/minecraft/textures/$path.png" "$VANILLA" || { echo "MISSING vanilla texture: $ref"; bad=1; }
  else
    [ -f "src/main/resources/assets/$ns/textures/$path.png" ] || [ -f "src/main/resources/assets/$ns/models/$path.json" ] || { echo "MISSING texture: $ref"; bad=1; }
  fi
done
[ $bad = 0 ] && echo "All model textures exist"
exit $bad
