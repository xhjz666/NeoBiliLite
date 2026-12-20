#!/usr/bin/env bash
# 一次装好构建所需：JDK 17 + Android SDK（platform 36 / build-tools 36）。
# 沙箱重建后执行本脚本即可，不再重复摸索。
set -euo pipefail
SDK=${ANDROID_SDK_ROOT:-/tmp/android-sdk}
JDK=${JAVA17_HOME:-/tmp/jdk17}

if [ ! -x "$JDK/bin/java" ]; then
  echo "== JDK 17"
  mkdir -p /tmp/jdk17
  curl -L --retry 3 -o /tmp/jdk17.tar.gz \
    "https://api.adoptium.net/v3/binary/latest/17/ga/linux/x64/jdk/hotspot/normal/eclipse"
  tar -xzf /tmp/jdk17.tar.gz -C /tmp/jdk17 --strip-components=1
fi

if [ ! -d "$SDK/cmdline-tools/latest/bin" ]; then
  echo "== cmdline-tools"
  mkdir -p "$SDK/cmdline-tools"
  curl -L --retry 3 -o /tmp/cmdline-tools.zip \
    https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip
  unzip -q -o /tmp/cmdline-tools.zip -d "$SDK/cmdline-tools"
  mv "$SDK/cmdline-tools/cmdline-tools" "$SDK/cmdline-tools/latest" || true
fi

export JAVA_HOME="$JDK"
export PATH="$JAVA_HOME/bin:$PATH"
if [ ! -d "$SDK/platforms/android-36" ]; then
  echo "== sdkmanager platform 36"
  yes | "$SDK/cmdline-tools/latest/bin/sdkmanager" --sdk_root="$SDK" --licenses >/dev/null
  "$SDK/cmdline-tools/latest/bin/sdkmanager" --sdk_root="$SDK" \
    "platform-tools" "platforms;android-36" "build-tools;36.0.0"
fi

echo "sdk.dir=$SDK" > /project/NeoBiliLite-v3.1.0/android/local.properties
echo "JAVA_HOME=$JDK"
echo "OK"
