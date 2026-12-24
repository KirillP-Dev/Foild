#!/bin/sh
# Makes both zips of the extension, in build/: one for personal use, and one for the Chrome Web Store.
# The store version leaves out shared/assets-personal, which has the logos on embossed cards.
set -eu

# pack out.zip file...
pack() {
  # Git for Windows has no zip, but the tar that comes with Windows can make one.
  if command -v zip >/dev/null; then zip -qr "$@"; else "$SYSTEMROOT/System32/tar.exe" -a -cf "$@"; fi
}

cd "$(dirname "$0")"
../gradlew -q -p .. -Pextension :shared:compileProductionExecutableKotlinJs
version=$(sed -n 's/.*"version": "\([^"]*\)".*/\1/p' manifest.json)
rm -rf build
for kind in "" -store; do
  out="build/unpacked$kind/foild-chrome"
  mkdir -p "$out"
  cp -r manifest.json about.html src ../LICENSE.md ../NOTICE "$out"
  cp ../shared/build/compileSync/js/main/productionExecutable/kotlin/foild.js "$out/src/"
  cp -r ../shared/assets "$out/assets"
  cp icon*.png "$out/assets/"
  if [ -z "$kind" ]; then
    # Not in Git, so only some computers have it.
    if [ -d ../shared/assets-personal ]; then cp -r ../shared/assets-personal/. "$out/assets/"; fi
    cp README.md "$out"
    (cd "build/unpacked$kind" && pack "../foild-chrome-$version.zip" foild-chrome)
  else
    (cd "$out" && pack "../../foild-chrome-$version$kind.zip" *)
  fi
done
ls build/*.zip
