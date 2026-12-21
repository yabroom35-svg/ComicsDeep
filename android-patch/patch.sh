#!/usr/bin/env bash
set -e

TARGET_DIR="android/app/src/main/java/com/comicreader/app"
mkdir -p "$TARGET_DIR"

cp android-patch/MainActivity.java "$TARGET_DIR/MainActivity.java"
cp android-patch/ComicReaderLayout.java "$TARGET_DIR/ComicReaderLayout.java"

GRADLE_FILE="android/app/build.gradle"

sed -i '/^dependencies {/a \    implementation "com.google.mlkit:text-recognition:16.0.1"\n    implementation "com.google.mlkit:text-recognition-cyrillic:16.0.1"\n    implementation "com.google.mlkit:translate:17.0.3"' "$GRADLE_FILE"

echo "Patch applied successfully."
