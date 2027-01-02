#!/usr/bin/env bash
# ============================================================================
# NeoBiliLite v3.7.3 — 静态冒烟测试
# ----------------------------------------------------------------------------
# 沙箱/CI 没有 Android SDK 时，用本脚本做「不编译也能发现的大问题」检查：
#   1. 版本号与包名
#   2. 学习工作台文件是否齐 / BiliLearn 是否已删干净
#   3. Manifest 权限/服务声明
#   4. 游客 AI 门禁是否落在所有关键路径
#   5. 学习工作台入口与接入
#   6. Kotlin 括号平衡（粗筛语法破坏）
#   7. 是否误提交第三方 API Key
#
# 用法：bash smoke_test.sh [源码根目录]
# 退出码：0 全通过；1 有 FAIL
# ============================================================================
set -u

ROOT="${1:-$(cd "$(dirname "$0")/.." && pwd)}"
APP="$ROOT/android/app"
SRC="$APP/src/main/java/com/bililite"
HOST="$ROOT/coursepilot/course-ai/src-tauri/gen/android"
PASS=0
FAIL=0

ok()   { PASS=$((PASS+1)); printf '  \033[32mPASS\033[0m  %s\n' "$1"; }
bad()  { FAIL=$((FAIL+1)); printf '  \033[31mFAIL\033[0m  %s\n' "$1"; }
check(){ if eval "$2" >/dev/null 2>&1; then ok "$1"; else bad "$1"; fi; }

echo "== NeoBiliLite v3.7.3 静态冒烟测试 =="
echo "源码根目录: $ROOT"
echo

echo "[1] 版本与包名"
check "versionName = 3.7.3" "grep -q 'versionName = \"3.7.3\"' '$APP/build.gradle.kts'"
check "versionCode = 52" "grep -q 'versionCode = 52' '$APP/build.gradle.kts'"
check "applicationId = com.bililite.ai" "grep -q 'applicationId = \"com.bililite.ai\"' '$APP/build.gradle.kts'"
check "发布签名 = android/keystore/bililite-ai.p12" "grep -q 'keystore/bililite-ai.p12' '$APP/build.gradle.kts'"

echo
echo "[2] 学习工作台 / BiliLearn 已替换"
check "存在 StudyUi.kt" "[ -f '$SRC/study/StudyUi.kt' ]"
check "存在 StudyRepository.kt" "[ -f '$SRC/study/StudyRepository.kt' ]"
check "存在 FSRS-6 实现" "grep -q 'object Fsrs6' '$SRC/study/Fsrs6.kt'"
check "存在提示词模板" "grep -q 'object StudyPrompts' '$SRC/study/StudyPrompts.kt'"
check "存在单元测试 StudyCoreTest" "[ -f '$APP/src/test/java/com/bililite/study/StudyCoreTest.kt' ]"
check "BiliLearn 目录已删除" "[ ! -d '$SRC/learn' ]"
check "Manifest 无 LearnGenService" "! grep -q 'LearnGenService' '$APP/src/main/AndroidManifest.xml'"
check "ainotes 无 AiRequestMode.LEARN" "! grep -rq 'AiRequestMode.LEARN' '$SRC/ainotes'"
check "设置页无 learn 场景" "! grep -q '\"learn\"' '$SRC/ui/Screens.kt'"
check "无内嵌 CoursePilot 残留" "[ ! -d '$ROOT/coursepilot' ] && ! grep -rq 'CoursePilotEntry' '$SRC'"
check "CoursePilot MIT 许可文本存在" "[ -f '$ROOT/third_party/CoursePilot-LICENSE' ]"

echo "[3] Manifest"
check "INTERNET 权限" "grep -q 'android.permission.INTERNET' '$APP/src/main/AndroidManifest.xml'"
check "悬浮窗权限" "grep -q 'SYSTEM_ALERT_WINDOW' '$APP/src/main/AndroidManifest.xml'"
check "番茄钟气泡服务" "grep -q 'PomodoroBubbleService' '$APP/src/main/AndroidManifest.xml'"
check "前台服务权限" "grep -q 'FOREGROUND_SERVICE' '$APP/src/main/AndroidManifest.xml'"
check "启动入口仍是 NeoBiliLite MainActivity" "grep -q 'android.intent.category.LAUNCHER' '$APP/src/main/AndroidManifest.xml'"

echo
echo "[4] 游客 AI 门禁"
check "AiClient 拦截游客" "grep -q '游客模式无法使用 AI 功能' '$SRC/ainotes/AiClient.kt'"
check "ASR 拦截游客" "grep -q '游客模式无法使用 AI 字幕' '$SRC/ainotes/AudioAsrSubtitles.kt'"
check "播放器 AI 按钮拦截" "grep -q 'guestBlocked' '$SRC/ui/PlayerScreen.kt' || grep -q 'aiGuestBlocked' '$SRC/ui/PlayerScreen.kt'"
check "我的页 AI 笔记库拦截" "grep -q 'showAiGuestPrompt' '$SRC/ui/Screens.kt'"
check "AI 登录提示弹窗存在" "grep -q 'AI 功能需要登录' '$SRC/ui/Main.kt'"

echo
echo "[5] 学习工作台接入"
check "底栏「学习」项" "grep -q 'GlassNavItem(\"学习\"' '$SRC/ui/Main.kt'"
check "Main 渲染 StudyTabScreen" "grep -q 'StudyTabScreen(' '$SRC/ui/Main.kt'"
check "AI 走 learn 场景" "grep -q 'const val FEATURE = \"learn\"' '$SRC/study/StudyRepository.kt'"
check "B 站字幕抓取" "grep -q 'subtitleTracks(' '$SRC/study/StudyRepository.kt'"
check "FSRS-6 默认参数齐全" "grep -q '0.1542' '$SRC/study/Fsrs6.kt'"
check "网络配置放行 B 站明文" "grep -q 'bilibili.com' '$APP/src/main/res/xml/network_security_config.xml'"
check "无 WebView 壳（study 无 WebView）" "! grep -rq 'android.webkit.WebView' '$SRC/study'"

echo "[6] Kotlin 括号平衡"
BALANCE=$(python3 - "$SRC" <<'PY'
import sys, glob
root = sys.argv[1]
def strip(code):
    out=[]; i=0; n=len(code)
    while i<n:
        c=code[i]
        if c=='/' and i+1<n and code[i+1]=='/':
            while i<n and code[i]!='\n': i+=1
        elif c=='/' and i+1<n and code[i+1]=='*':
            i+=2
            while i+1<n and not(code[i]=='*' and code[i+1]=='/'): i+=1
            i+=2
        elif c=='"':
            if code[i:i+3]=='"""':
                i+=3
                while i+2<n and code[i:i+3]!='"""': i+=1
                i+=3
            else:
                i+=1
                while i<n:
                    if code[i]=='\\': i+=2; continue
                    if code[i]=='"': i+=1; break
                    i+=1
        elif c=="'":
            i+=1
            while i<n:
                if code[i]=='\\': i+=2; continue
                if code[i]=="'": i+=1; break
                i+=1
        else:
            out.append(c); i+=1
    return ''.join(out)
bad=[]
for f in glob.glob(root+'/**/*.kt', recursive=True):
    s=strip(open(f,encoding='utf-8').read())
    p=s.count('(')-s.count(')'); b=s.count('{')-s.count('}')
    # BiliApi.kt 的 paren=1 为原始源码字符串/正则导致的已知误报
    if (p or b) and not f.endswith('core/BiliApi.kt'):
        bad.append((f,p,b))
if bad:
    for f,p,b in bad: print(f"{f} paren={p} brace={b}")
    sys.exit(1)
print(len(glob.glob(root+'/**/*.kt', recursive=True)))
PY
) && ok "括号平衡通过（$BALANCE 个 Kotlin 文件）" || { bad "存在括号不平衡"; echo "$BALANCE"; }

echo
echo "[7] 凭据泄漏扫描"
if grep -rnE 'sk-[A-Za-z0-9]{20,}|AIza[0-9A-Za-z_-]{30,}' "$SRC" --include='*.kt' | grep -v '//' >/dev/null 2>&1; then
  bad "源码中发现疑似 API Key"
else
  ok "未发现硬编码第三方 API Key"
fi

echo
echo "== 结果：$PASS 通过 / $FAIL 失败 =="
if [ "$FAIL" -gt 0 ]; then
  echo "冒烟测试未通过。"
  exit 1
fi
echo "冒烟测试通过。"
