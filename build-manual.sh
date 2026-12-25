#!/bin/bash
# Build manual tanpa Gradle (Gradle tidak bisa lewat proxy VM ini).
set -e
export JAVA_HOME=$HOME/workspace/tools/android/jdk17
export PATH=$JAVA_HOME/bin:$PATH
BT=$HOME/workspace/tools/android/sdk/build-tools/34.0.0
AJ=$HOME/workspace/tools/android/sdk/platforms/android-34/android.jar
P=$HOME/workspace/projects/multi-webview-ai
B=$P/build-manual
mkdir -p $B/classes $B/dex $P/final
[ -f $B/webkit/classes.jar ] || python3 -c "import zipfile; zipfile.ZipFile('$HOME/workspace/tools/android/webkit.aar').extract('classes.jar','$B/webkit')"
$BT/aapt2 compile --dir $P/app/src/main/res -o $B/res.zip
$BT/aapt2 link -o $B/unsigned.apk -I $AJ --manifest $P/app/src/main/AndroidManifest.xml \
  --min-sdk-version 26 --target-sdk-version 34 --version-code 14 --version-name 1.8.4 $B/res.zip
$HOME/workspace/tools/android/kotlinc/bin/kotlinc -classpath $AJ:$B/webkit/classes.jar \
  -d $B/classes $P/app/src/main/java/com/rogi/multiwebview/MainActivity.kt
jar cf $B/app-classes.jar -C $B/classes .
$BT/d8 --lib $AJ --min-api 26 --output $B/dex $B/app-classes.jar $B/webkit/classes.jar \
  $HOME/workspace/tools/android/kotlinc/lib/kotlin-stdlib.jar
python3 -c "
import zipfile, shutil
shutil.copy('$B/unsigned.apk', '$B/withdex.apk')
z = zipfile.ZipFile('$B/withdex.apk', 'a'); z.write('$B/dex/classes.dex', 'classes.dex'); z.close()
"
$BT/zipalign -f 4 $B/withdex.apk $B/aligned.apk
[ -f $B/debug.keystore ] || keytool -genkeypair -keystore $B/debug.keystore -storepass android \
  -keypass android -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
  -dname "CN=Android Debug,O=Android,C=US"
$BT/apksigner sign --ks $B/debug.keystore --ks-pass pass:android --key-pass pass:android \
  --out $P/final/Multi-AI-WebView.apk $B/aligned.apk
$BT/apksigner verify $P/final/Multi-AI-WebView.apk && echo BUILD-OK
ls -lh $P/final/Multi-AI-WebView.apk
