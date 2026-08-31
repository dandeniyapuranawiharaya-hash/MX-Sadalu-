#!/bin/sh
set -eu

mkdir -p app/src/main/java/com/sadalu/media321
mkdir -p app/src/main/res/values

cp app_build.gradle app/build.gradle
cp AndroidManifest.xml app/src/main/AndroidManifest.xml
cp MainActivity.java app/src/main/java/com/sadalu/media321/MainActivity.java
cp styles.xml app/src/main/res/values/styles.xml

rm -f app_build.gradle AndroidManifest.xml MainActivity.java styles.xml
