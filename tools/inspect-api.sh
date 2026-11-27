#!/usr/bin/env bash
# Usage: tools/inspect-api.sh <class or package/> ...   Prints javap for classes, or the class list for a package (trailing /).
set -uo pipefail
JAR=$(find build/moddev/artifacts -name 'minecraft-patched-*.jar' | head -1)
NEO=$(find "$HOME/.gradle" build -name 'neoforge-*-universal.jar' 2>/dev/null | head -1)
for a in "$@"; do
  if [[ "$a" == */ ]]; then echo "### ls $a"; unzip -Z1 "$JAR" | grep "^$a[^/]*\.class$" | grep -v '\$[0-9]' ; continue; fi
  echo "### $a"; javap -p -cp "$JAR:$NEO" "$a" 2>&1 | grep -v 'lambda\$' | sed 's/net\.minecraft\.[a-z.]*\.//g' | head -80
done
