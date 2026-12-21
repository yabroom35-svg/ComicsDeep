#!/usr/bin/env bash
set -e

TARGET_DIR="android/app/src/main/java/com/comicreader/app"
mkdir -p "$TARGET_DIR"

cp android-patch/MainActivity.java "$TARGET_DIR/MainActivity.java"
cp android-patch/ComicReaderLayout.java "$TARGET_DIR/ComicReaderLayout.java"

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
