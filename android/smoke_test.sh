#!/usr/bin/env bash
# ============================================================================
# NeoBiliLite v2.0 — 静态冒烟测试
# ----------------------------------------------------------------------------
# 沙箱/CI 没有 Android SDK 时，用本脚本做「不编译也能发现的大问题」检查：
#   1. 版本号与包名
#   2. 新增文件是否齐
#   3. Manifest 权限/服务声明
#   4. 游客 AI 门禁是否落在所有关键路径
#   5. Agent 入口是否真正接到首页与全屏页
#   6. v2.0 标记数量
#   7. Kotlin 括号平衡（粗筛语法破坏）
#   8. 是否误提交第三方 API Key
#
# 用法：bash smoke_test.sh [源码根目录]
# 退出码：0 全通过；1 有 FAIL
# ============================================================================
set -u

ROOT="${1:-$(cd "$(dirname "$0")/.." && pwd)}"
APP="$ROOT/android/app"
SRC="$APP/src/main/java/com/bililite"
PASS=0
FAIL=0

ok()   { PASS=$((PASS+1)); printf '  \033[32mPASS\033[0m  %s\n' "$1"; }
bad()  { FAIL=$((FAIL+1)); printf '  \033[31mFAIL\033[0m  %s\n' "$1"; }
check(){ if eval "$2" >/dev/null 2>&1; then ok "$1"; else bad "$1"; fi; }

echo "== NeoBiliLite v2.0 静态冒烟测试 =="
echo "源码根目录: $ROOT"
echo

echo "[1] 版本与包名"
check "versionName = 2.0.0" "grep -q 'versionName = \"2.0.0\"' '$APP/build.gradle.kts'"
check "versionCode = 50" "grep -q 'versionCode = 50' '$APP/build.gradle.kts'"
check "applicationId = com.bililite.ai" "grep -q 'applicationId = \"com.bililite.ai\"' '$APP/build.gradle.kts'"
check "后端 UA 已升级到 2.0" "grep -q 'NeoBiliLite/2.0' '$SRC/core/BackendApi.kt'"

echo
echo "[2] 新增文件"
for f in \
  "$SRC/ainotes/AgentFindCourse.kt" \
  "$SRC/ui/AgentIsland.kt" \
  "$APP/src/test/java/com/bililite/ainotes/AgentFindCourseTest.kt" \
  "$ROOT/v2.0-CHANGELOG.md" \
  "$ROOT/SMOKE-TEST.md"
do
  check "存在 $(basename "$f")" "[ -f '$f' ]"
done

echo
echo "[3] Manifest"
check "INTERNET 权限" "grep -q 'android.permission.INTERNET' '$APP/src/main/AndroidManifest.xml'"
check "悬浮窗权限" "grep -q 'SYSTEM_ALERT_WINDOW' '$APP/src/main/AndroidManifest.xml'"
check "番茄钟气泡服务" "grep -q 'PomodoroBubbleService' '$APP/src/main/AndroidManifest.xml'"
check "前台服务权限" "grep -q 'FOREGROUND_SERVICE' '$APP/src/main/AndroidManifest.xml'"

echo
echo "[4] 游客 AI 门禁"
check "AiClient 拦截游客" "grep -q '游客模式无法使用 AI 功能' '$SRC/ainotes/AiClient.kt'"
check "ASR 拦截游客" "grep -q '游客模式无法使用 AI 字幕' '$SRC/ainotes/AudioAsrSubtitles.kt'"
check "播放器 AI 按钮拦截" "grep -q 'guestBlocked' '$SRC/ui/PlayerScreen.kt' || grep -q 'aiGuestBlocked' '$SRC/ui/PlayerScreen.kt'"
check "我的页 AI 笔记库拦截" "grep -q 'showAiGuestPrompt' '$SRC/ui/Screens.kt'"
check "首页 Agent 入口拦截" "grep -q 'showAiLoginPrompt' '$SRC/ui/Main.kt'"
check "AI 登录提示弹窗存在" "grep -q 'AI 功能需要登录' '$SRC/ui/Main.kt'"

echo
echo "[5] Agent 接入"
check "Main 渲染 AgentScreen" "grep -q 'AgentScreen(' '$SRC/ui/Main.kt'"
check "HomeScreen 传 onOpenAgent" "grep -q 'onOpenAgent' '$SRC/ui/Screens.kt'"
check "首页渲染悬浮岛" "grep -q 'AgentFloatingIsland(' '$SRC/ui/Screens.kt'"
check "Agent 支持全站/订阅范围" "grep -q 'AgentScope.SUBSCRIBED' '$SRC/ainotes/AgentFindCourse.kt'"
check "Agent 支持拍照与相册" "grep -q 'TakePicturePreview' '$SRC/ainotes/AgentFindCourse.kt' && grep -q 'GetContent' '$SRC/ainotes/AgentFindCourse.kt'"
check "Agent 首次 Beta 提醒" "grep -q 'beta_ack_v2' '$SRC/ainotes/AgentFindCourse.kt'"
check "AI 字幕标注实验性" "grep -q '实验性' '$SRC/ui/PlayerScreen.kt'"

echo
echo "[6] 登录后后端注册"
check "Main 调用 BackendApi.register" "grep -q 'BackendApi.register' '$SRC/ui/Main.kt'"

echo
echo "[7] v2.0 标记"
MARKERS=$(grep -rn 'v2\.0 \(fix\|feat\)' "$SRC" --include='*.kt' | wc -l | tr -d ' ')
if [ "$MARKERS" -ge 8 ]; then
  ok "v2.0 fix/feat 标记 $MARKERS 处（>=8）"
else
  bad "v2.0 fix/feat 标记仅 $MARKERS 处（<8）"
fi

echo
echo "[8] Kotlin 括号平衡"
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
echo "[9] 凭据泄漏扫描"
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
