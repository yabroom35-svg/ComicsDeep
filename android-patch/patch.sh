#!/usr/bin/env bash
set -e

TARGET_DIR="android/app/src/main/java/com/comicreader/app"
mkdir -p "$TARGET_DIR"

FILES="MainActivity.java CharacterSelectView.java BubbleZoomDialog.java ComicProcessor.java ComicReaderLayout.java"

for f in $FILES; do
  if [ ! -s "android-patch/$f" ]; then
    echo "ERROR: Missing or empty android-patch/$f"
    exit 1
  fi
  tail -n 5 "android-patch/$f" | grep -q "}" || {
    echo "ERROR: File android-patch/$f looks truncated!"
    exit 1
  }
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
