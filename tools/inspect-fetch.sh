#!/usr/bin/env bash
# Looks up third-party APIs for optional integrations (BlueMap, JourneyMap).
# Each line of tools/fetch-queries.txt is one of:
#   url <URL>                      print the first 6000 bytes of the page
#   jar <URL> <class-regex>        download a jar, list matching classes and print their public members
set -u
mkdir -p build/fetch
n=0
while read -r kind url rest; do
  [ -z "${kind:-}" ] && continue
  case "$kind" in \#*) continue ;; esac
  n=$((n+1))
  echo "### $kind $url $rest"
  if [ "$kind" = url ]; then
    curl -fsSL --max-time 30 "$url" | head -c 6000 || echo "(fetch failed)"
    echo
  elif [ "$kind" = snapshot ]; then
    # snapshot <maven-dir-url> <artifact> <class-regex>: resolve the newest snapshot jar in that version folder
    art=$(echo "$rest" | cut -d' ' -f1); rx=$(echo "$rest" | cut -d' ' -f2-)
    meta=$(curl -fsSL --max-time 30 "$url/maven-metadata.xml")
    ver=$(echo "$meta" | grep -o '<value>[^<]*</value>' | sed 's/<[^>]*>//g' | head -1)
    echo "resolved $art-$ver.jar"
    f="build/fetch/$n.jar"
    if ! curl -fsSL --max-time 60 -o "$f" "$url/$art-$ver.jar"; then echo "(download failed)"; continue; fi
    classes=$(unzip -Z1 "$f" | grep '\.class$' | sed 's/\.class$//' | grep -v '\$[0-9]' | grep -E "$rx" | tr / . | head -60)
    echo "$classes"
    for c in $classes; do javap -cp "$f" -public "$c" 2>/dev/null | cut -c1-400; done
  elif [ "$kind" = jar ]; then
    f="build/fetch/$n.jar"
    if ! curl -fsSL --max-time 60 -o "$f" "$url"; then echo "(download failed)"; continue; fi
    classes=$(unzip -Z1 "$f" | grep '\.class$' | sed 's/\.class$//' | grep -v '\$[0-9]' | grep -E "$rest" | tr / . | head -60)
    echo "$classes"
    for c in $classes; do javap -cp "$f" -public "$c" 2>/dev/null | cut -c1-400; done
  fi
done < tools/fetch-queries.txt
