#!/bin/bash
# v3.7.3：Android 构建入口已迁移到内嵌 CoursePilot 的 Tauri 工程。
set -euo pipefail
cd "$(dirname "$0")/../coursepilot/course-ai"
export ANDROID_HOME="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
export NDK_HOME="${NDK_HOME:-${ANDROID_NDK_HOME:-}}"
exec pnpm tauri android build --apk --target aarch64 "$@"
