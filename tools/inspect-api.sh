#!/usr/bin/env bash
# Usage: tools/inspect-api.sh <query> ...
#   pkg/path/          list classes in a package
#   find:Name          list every class whose simple name contains Name
#   impl:Iface         list classes that implement or extend Iface (simple name), in levelgen and biome
#   code:a/b/Class     javap -c (bytecode) for a class
#   method:a/b/Class:name  calls and returns inside one method (all overloads)
#   neo:regex          list NeoForge jar files matching regex; neodata:path prints one
#   a/b/Class          javap -p signatures
set -uo pipefail
JAR=$(find build/moddev/artifacts -name 'minecraft-patched-*.jar' | head -1)
NEO=$(find "$HOME/.gradle" build -name 'neoforge-*-universal.jar' 2>/dev/null | head -1)
MIX=$(find "$HOME/.gradle" -name '*mixin*.jar' 2>/dev/null | grep -v sources | tr '\n' ':')
EXTRA=$(find "$HOME/.gradle" -name "jei-*-api-*.jar" 2>/dev/null | grep -v sources | tr '\n' ':')
CP="$JAR:$NEO:$MIX:$EXTRA"
for a in "$@"; do
  case "$a" in
    find:*) n=${a#find:}; echo "### find $n"; { unzip -Z1 "$JAR"; unzip -Z1 "$NEO"; } | grep '\.class$' | grep -v '\$[0-9]' | grep "/[^/]*$n[^/]*\.class$" | head -40 ;;
    impl:*) n=${a#impl:}; echo "### impl $n"
      unzip -Z1 "$JAR" | grep -E '^net/minecraft/world/level/(levelgen|biome)/.*\.class$' | grep -v '\$[0-9]' | sed 's/\.class$//' > /tmp/impl-classes.txt
      xargs -n 400 javap -cp "$CP" < /tmp/impl-classes.txt 2>/dev/null | grep -E "^(public |final |abstract |class |interface |record |enum ).*(implements|extends) .*\b$n\b" | head -80 ;;
    grep:*) r=${a#grep:}; c=${r%%:*}; pat=${r#*:}; echo "### grep $c $pat"; javap -p -cp "$CP" "$c" 2>&1 | grep -E "$pat" | head -60 ;;
    b64:*) f=${a#b64:}; echo "### b64 $f"; unzip -p "$JAR" "$f" | base64 -w0; echo ;;
    neo:*) r=${a#neo:}; echo "### neo $r"; unzip -Z1 "$NEO" | grep -E "$r" | head -80 ;;
    neodata:*) f=${a#neodata:}; echo "### neodata $f"; unzip -p "$NEO" "$f" 2>&1 | head -c 4000; echo ;;
    assets:*) r=${a#assets:}; echo "### assets $r"; unzip -Z1 "$JAR" | grep -E "$r" | head -80 ;;
    data:*) f=${a#data:}; echo "### data $f"; unzip -p "$JAR" "$f" 2>&1 | head -c 4000; echo ;;
    datagrep:*) r=${a#datagrep:}; echo "### datagrep $r"; for f in $(unzip -Z1 "$JAR" | grep -E "$r"); do printf '%s: ' "${f##*/}"; unzip -p "$JAR" "$f" | grep -oE '"(minecraft:[a-z0-9_/]+|#minecraft:[a-z0-9_/]+)"' | sort -u | tr -d '"' | tr '\n' ' '; echo; done ;;
    method:*) r=${a#method:}; c=${r%%:*}; m=${r#*:}; echo "### method $c $m"; javap -c -p -cp "$CP" "$c" 2>&1 | awk -v m="$m" '/^  [a-z].*\(/{p=index($0," " m "(")>0} p' | grep -E 'invoke|Method|areturn|aconst_null|^  [a-z]' | head -120 ;;
    strings:*) pk=${a#strings:}; echo "### strings $pk"; for c in $(unzip -Z1 "$NEO" | grep "^$pk/.*\.class$" | sed 's/\.class$//'); do javap -c -p -cp "$CP" "$c" 2>/dev/null | grep -oE '// String .*' | sed "s|^|${c##*/}: |"; done | sort -u | head -150 ;;
    jars:*) echo "### mixin jars"; echo "$MIX:$EXTRA" | tr ':' '\n' ;;
    full:*) r=${a#full:}; c=${r%%:*}; m=${r#*:}; echo "### full $c $m"; javap -c -p -cp "$CP" "$c" 2>&1 | awk -v m="$m" '/^  [a-z].*\(/{p=index($0," " m "(")>0} p' | head -500 ;;
    clinit:*) r=${a#clinit:}; c=${r%%:*}; pat=${r#*:}; echo "### clinit $c $pat"; javap -c -p -cp "$CP" "$c" 2>&1 | awk '/static \{\};/{p=1} p' | grep -E "$pat" | head -500 ;;
    code:*) c=${a#code:}; echo "### code $c"; javap -c -p -cp "$CP" "$c" 2>&1 | grep -v 'lambda\$' | head -400 ;;
    */) echo "### ls $a"; unzip -Z1 "$JAR" | grep "^$a[^/]*\.class$" | grep -v '\$[0-9]' ;;
    *) echo "### $a"; javap -p -cp "$CP" "$a" 2>&1 | grep -v 'lambda\$' | head -120 ;;
  esac
done
exit 0
