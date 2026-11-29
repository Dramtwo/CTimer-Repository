#!/usr/bin/env bash
# CTimer2 正式签名脚本（v1 + v2 + v3 三套方案）
# 用法：tools/sign-release.sh
# 依赖：keystore/ctimer2-release.jks + keystore.properties（两者都在 .gitignore 里）
set -euo pipefail
cd "$(dirname "$0")/.."

SDK="${ANDROID_HOME:-$HOME/android-sdk}"
BT="${BUILD_TOOLS:-$SDK/build-tools/34.0.0}"
APK_IN="app/build/outputs/apk/release/app-release.apk"
APK_OUT="${1:-CTimer2-signed.apk}"

source <(grep -E '^(storeFile|storePassword|keyAlias|keyPassword)=' keystore.properties | sed 's/^/export /')

"$BT/zipalign" -p -f 4 "$APK_IN" /tmp/ct2-align.apk
"$BT/apksigner" sign \
  --ks "$storeFile" --ks-pass "pass:$storePassword" \
  --key-pass "pass:$keyPassword" --ks-key-alias "$keyAlias" \
  --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true \
  --v4-signing-enabled false \
  --out "$APK_OUT" /tmp/ct2-align.apk

# 注意：APK 的 minSdk >= 24 时 apksigner verify 默认不检查 v1，需显式 --min-sdk-version 21 才能看到 v1 结果
"$BT/apksigner" verify -v --min-sdk-version 21 "$APK_OUT"
