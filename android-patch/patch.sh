#!/usr/bin/env bash
set -e

TARGET_DIR="android/app/src/main/java/com/comicreader/app"
ASSETS_DIR="android/app/src/main/assets"
mkdir -p "$TARGET_DIR" "$ASSETS_DIR"

curl -fL --retry 3 -o "$ASSETS_DIR/comic_font.ttf" "https://raw.githubusercontent.com/google/fonts/main/ofl/balsamiqsans/BalsamiqSans-Bold.ttf" || \
curl -fL --retry 3 -o "$ASSETS_DIR/comic_font.ttf" "https://raw.githubusercontent.com/google/fonts/main/ofl/pangolin/Pangolin-Regular.ttf" || \
curl -fL --retry 3 -o "$ASSETS_DIR/comic_font.ttf" "https://raw.githubusercontent.com/google/fonts/main/ofl/underdog/Underdog-Regular.ttf" || true
if [ ! -s "$ASSETS_DIR/comic_font.ttf" ]; then echo "ERROR: font download failed"; exit 1; fi

FILES="MainActivity.java Models.java ComicDrawer.java BubbleZoomDialog.java CharacterSelectView.java ZoomablePageView.java GoogleTranslator.java ComicLineGrouper.java ComicTextUtils.java ComicTranslator.java SummaryProviders.java CbzLoader.java ComicActions.java ComicReaderLayout.java"

for f in $FILES; do
  if [ ! -s "android-patch/$f" ]; then echo "ERROR: Missing android-patch/$f"; exit 1; fi
  LAST=$(tail -n 1 "android-patch/$f" | tr -d '[:space:]')
  if [ "$LAST" != "}" ]; then echo "ERROR: File android-patch/$f truncated! Last line: $LAST"; exit 1; fi
  cp "android-patch/$f" "$TARGET_DIR/$f"
done

cat >> android/app/build.gradle << 'EOF'

dependencies {
    implementation "com.google.mlkit:text-recognition:16.0.1"
    implementation "com.google.mlkit:translate:17.0.3"
}
EOF

if ! grep -q "android.permission.INTERNET" android/app/src/main/AndroidManifest.xml; then
  sed -i 's/<application/<uses-permission android:name="android.permission.INTERNET" \/>\n    <uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" \/>\n    <application/' android/app/src/main/AndroidManifest.xml
fi

echo "Patch applied successfully."
