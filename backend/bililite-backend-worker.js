var __defProp = Object.defineProperty;
var __getOwnPropNames = Object.getOwnPropertyNames;
var __name = (target, value) => __defProp(target, "name", { value, configurable: true });
var __esm = (fn, res, err2) => function __init() {
  if (err2) throw err2[0];
  try {
    return fn && (res = (0, fn[__getOwnPropNames(fn)[0]])(fn = 0)), res;
  } catch (e) {
    throw err2 = [e], e;
  }
};
var __export = (target, all) => {
  for (var name in all)
    __defProp(target, name, { get: all[name], enumerable: true });
};

// adminPage.js
var adminPage_exports = {};
__export(adminPage_exports, {
  ADMIN_PAGE: () => ADMIN_PAGE
});
var ADMIN_PAGE;
var init_adminPage = __esm({
  "adminPage.js"() {
    ADMIN_PAGE = `<!DOCTYPE html>
<html lang="zh-CN"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>NeoBiliLite \u7BA1\u7406\u53F0</title>
<style>
*{box-sizing:border-box;margin:0;padding:0}
body{font:14px/1.6 -apple-system,"PingFang SC","Microsoft YaHei",sans-serif;background:#0f1115;color:#e8eaed;min-height:100vh}
header{display:flex;align-items:center;gap:12px;padding:14px 22px;background:#161a22;border-bottom:1px solid #262b36;position:sticky;top:0;z-index:10}
header h1{font-size:16px;font-weight:600} header .tag{font-size:11px;color:#8a919e}
nav{display:flex;gap:4px;margin-left:auto}
nav button{background:none;border:none;color:#8a919e;padding:8px 14px;border-radius:8px;cursor:pointer;font-size:13px}
nav button.on{background:#2b6df6;color:#fff}
main{max-width:1080px;margin:0 auto;padding:22px}
.card{background:#161a22;border:1px solid #262b36;border-radius:12px;padding:18px;margin-bottom:16px}
h2{font-size:15px;margin-bottom:12px} h3{font-size:13px;color:#8a919e;margin:12px 0 6px}
input,select,textarea{width:100%;background:#0f1115;border:1px solid #2c3240;border-radius:8px;color:#e8eaed;padding:9px 11px;font-size:13px;margin:4px 0 10px}
input:focus,textarea:focus{outline:none;border-color:#2b6df6}
label{font-size:12px;color:#8a919e}
.row{display:flex;gap:12px}.row>*{flex:1}
button.act{background:#2b6df6;color:#fff;border:none;border-radius:8px;padding:9px 18px;cursor:pointer;font-size:13px}
button.act:hover{background:#1e5be0} button.ghost{background:#222836;color:#c8cdd8;border:1px solid #2c3240}
button.danger{background:#d64545}
table{width:100%;border-collapse:collapse;font-size:12.5px}
th,td{text-align:left;padding:9px 10px;border-bottom:1px solid #222836;vertical-align:middle}
th{color:#8a919e;font-weight:500}
.mini{padding:3px 10px;font-size:11.5px;border-radius:6px;border:none;cursor:pointer;margin-right:6px}
.ok{color:#43c06e}.warn{color:#e8b339}.dim{color:#8a919e}
#toast{position:fixed;bottom:24px;left:50%;transform:translateX(-50%);background:#2b6df6;color:#fff;padding:10px 22px;border-radius:10px;opacity:0;transition:.25s;pointer-events:none;font-size:13px}
#toast.show{opacity:1}
.loginbox{max-width:380px;margin:18vh auto}
.grid2{display:grid;grid-template-columns:1fr 1fr;gap:12px}
@media(max-width:720px){.grid2{grid-template-columns:1fr}}
</style></head><body>
<header>
  <h1>NeoBiliLite \u7BA1\u7406\u53F0</h1><span class="tag">Cloudflare Workers</span>
  <nav id="nav" style="display:none">
    <button data-t="home" class="on">\u6982\u89C8</button>
    <button data-t="models">AI \u6A21\u578B</button>
    <button data-t="keys">API Key</button>
    <button data-t="feats">\u529F\u80FD\u9ED8\u8BA4</button>
    <button data-t="rel">\u7248\u672C\u53D1\u5E03</button>
    <button data-t="users">\u7528\u6237\u79EF\u5206</button>
    <button data-t="stor">\u5BF9\u8C61\u5B58\u50A8</button>
    <button data-t="sec">\u5BC6\u94A5</button>
    <button id="logout" class="ghost">\u9000\u51FA</button>
  </nav>
</header>
<main>
  <div id="login" class="loginbox card">
    <h2>\u7BA1\u7406\u5458\u767B\u5F55</h2>
    <label>Admin Token</label>
    <input id="admintok" type="password" placeholder="\u7C98\u8D34 ADMIN_TOKEN">
    <button class="act" onclick="login()">\u8FDB\u5165\u7BA1\u7406\u53F0</button>
    <p class="dim" style="margin-top:10px;font-size:12px">Token \u5728\u90E8\u7F72\u65F6\u751F\u6210\uFF0C\u8BF7\u59A5\u5584\u4FDD\u5B58\uFF1B\u53EF\u968F\u65F6\u5728\u300C\u5BC6\u94A5\u300D\u9875\u8F6E\u6362\u3002</p>
  </div>
  <div id="app" style="display:none"></div>
</main>
<div id="toast"></div>
<script>
let T = localStorage.getItem('admintok') || '';
const $ = (s) => document.querySelector(s);
const toast = (m) => { const t = $('#toast'); t.textContent = m; t.classList.add('show'); setTimeout(() => t.classList.remove('show'), 2200); };
async function api(path, method = 'GET', body) {
  const r = await fetch(path, { method, headers: { 'x-admin-token': T, 'content-type': 'application/json' }, body: body ? JSON.stringify(body) : undefined });
  const d = await r.json().catch(() => ({}));
  if (!r.ok) { toast(d.error || ('HTTP ' + r.status)); throw new Error(d.error); }
  return d;
}
function login() { T = $('#admintok').value.trim(); localStorage.setItem('admintok', T); boot(); }
function logout() { localStorage.removeItem('admintok'); T = ''; location.reload(); }
$('#logout').onclick = logout;
let tab = 'home';
$('#nav').onclick = (e) => {
  const t = e.target.dataset.t; if (!t) return;
  tab = t;
  document.querySelectorAll('#nav button[data-t]').forEach(b => b.classList.toggle('on', b.dataset.t === tab));
  render();
};
async function boot() {
  try { await api('/api/admin/overview'); } catch { $('#login').style.display = ''; $('#app').style.display = 'none'; return; }
  $('#login').style.display = 'none'; $('#app').style.display = ''; $('#nav').style.display = '';
  render();
}
async function render() {
  const el = $('#app');
  if (tab === 'home') {
    const d = await api('/api/admin/overview');
    el.innerHTML = '<div class="card"><h2>\u6982\u89C8</h2><div class="grid2">' +
      '<div><label>\u6CE8\u518C\u7528\u6237</label><h2>' + d.users + '</h2></div>' +
      '<div><label>\u79EF\u5206\u603B\u4F59\u989D</label><h2>' + d.totalCredits + '</h2></div>' +
      '<div><label>\u6700\u65B0\u7248\u672C\uFF08Android \u6B63\u5F0F\uFF09</label><h2>v' + (d.latestRelease || '\u2014') + '</h2></div>' +
      '<div><label>\u5185\u6D4B\u7528\u6237</label><h2>' + (d.betaUsers || 0) + '</h2></div>' +
      '<div><label>Android \u6B63\u5F0F / \u5185\u6D4B</label><h2>' + ((d.latest || {})['android:stable'] || '\u2014') + ' / ' + ((d.latest || {})['android:beta'] || '\u2014') + '</h2></div>' +
      '<div><label>iOS \u6B63\u5F0F / \u5185\u6D4B</label><h2>' + ((d.latest || {})['ios:stable'] || '\u2014') + ' / ' + ((d.latest || {})['ios:beta'] || '\u2014') + '</h2></div></div></div>' +
      '<div class="card"><h2>\u5FEB\u901F\u4E0A\u624B</h2><p class="dim">1.\u300CAI \u6A21\u578B\u300D\u91CC\u6DFB\u52A0\u6A21\u578B\uFF08\u540D\u79F0 / Base URL / \u6A21\u578B\u540D / \u79EF\u5206\u500D\u7387\uFF09<br>2.\u300CAPI Key\u300D\u7ED9\u6A21\u578B\u6302 Key\u2014\u2014\u540C\u4E00\u6A21\u578B\u53EF\u586B\u591A\u4E2A Key\uFF0C\u6BCF\u4E2A Key \u586B\u89E6\u53D1\u6982\u7387\uFF08%\uFF09\uFF0C\u6309\u6982\u7387\u968F\u673A\u62BD\u4E00\u4E2A\u7528<br>3.\u300C\u529F\u80FD\u9ED8\u8BA4\u300D\u8BBE\u7F6E\u603B\u7ED3/\u95EE\u7B54\u7B49\u5404\u573A\u666F\u9ED8\u8BA4\u6A21\u578B<br>4.\u300C\u7248\u672C\u53D1\u5E03\u300D\u4E0A\u4F20 APK \u5199\u66F4\u65B0\u65E5\u5FD7<br>5. App \u7AEF\u7528\u6237\u53EF\u81EA\u9009\u6A21\u578B\uFF1B\u4F60\u6539\u9ED8\u8BA4\u53EA\u5F71\u54CD\u672A\u81EA\u9009\u7684\u7528\u6237\uFF08\u6A21\u578B\u4E0B\u67B6\u9664\u5916\uFF09</p></div>';
  }
  if (tab === 'models') {
    const d = await api('/api/admin/models');
    el.innerHTML = '<div class="card"><h2>AI \u6A21\u578B</h2><table><tr><th>\u540D\u79F0</th><th>Base URL</th><th>\u6A21\u578B</th><th>\u500D\u7387</th><th>\u72B6\u6001</th><th></th></tr>' +
      d.items.map(x => '<tr><td>' + x.name + (x.label ? ' <span style="background:#eaf1ff;color:#3b6fd4;border-radius:6px;padding:1px 6px;font-size:11px">' + x.label + '</span>' : '') + '</td><td class="dim">' + x.baseUrl + '</td><td class="dim">' + x.modelName + '</td><td>' + x.multiplier + 'x</td><td>' + (x.enabled ? '<span class="ok">\u542F\u7528</span>' : '<span class="warn">\u4E0B\u67B6</span>') + '</td><td><button class="mini ghost" onclick="editModel(&quot;' + x.id + '&quot;,&quot;' + encodeURIComponent(JSON.stringify(x)) + '&quot;)">\u7F16\u8F91</button><button class="mini danger" onclick="delModel(&quot;' + x.id + '&quot;)">\u5220\u9664</button></td></tr>').join('') +
      '</table></div>' +
      '<div class="card"><h2 id="mform">\u6DFB\u52A0 / \u7F16\u8F91\u6A21\u578B</h2>' +
      '<div class="row"><div><label>\u663E\u793A\u540D\u79F0</label><input id="m_name" placeholder="\u5982 DeepSeek-V3"></div><div><label>\u79EF\u5206\u6D88\u8017\u500D\u7387</label><input id="m_mult" type="number" step="0.01" value="1"></div></div>' +
      '<div class="row"><div><label>Base URL\uFF08OpenAI \u517C\u5BB9\uFF09</label><input id="m_url" placeholder="https://api.deepseek.com/v1"></div><div><label>\u6A21\u578B\u540D</label><input id="m_model" placeholder="deepseek-chat"></div></div>' +
      '<div class="row"><div><label>\u6807\u7B7E\u5FBD\u7AE0\uFF08\u53EF\u7A7A\uFF0C\u5982\uFF1A\u591C\u95F4\u6298\u6263\uFF09</label><input id="m_label" placeholder="\u7559\u7A7A\u5219\u4E0D\u663E\u793A"></div></div>' +
      '<input type="hidden" id="m_id"><label><input type="checkbox" id="m_en" checked style="width:auto"> \u542F\u7528\uFF08\u53D6\u6D88\u52FE\u9009 = \u4E0B\u67B6\uFF09</label><br><br>' +
      '<button class="act" onclick="saveModel()">\u4FDD\u5B58\u6A21\u578B</button></div>';
  }
  if (tab === 'keys') {
    const [kd, md] = await Promise.all([api('/api/admin/keys'), api('/api/admin/models')]);
    el.innerHTML = '<div class="card"><h2>API Key\uFF08\u5BC6\u6587\u5B58\u50A8\uFF0C\u4E0D\u56DE\u663E\uFF09</h2><table><tr><th>\u540D\u79F0</th><th>\u6240\u5C5E\u6A21\u578B</th><th>\u89E6\u53D1\u6982\u7387</th><th>\u72B6\u6001</th><th></th></tr>' +
      kd.items.map(x => '<tr><td>' + x.name + (x.label ? ' <span style="background:#eaf1ff;color:#3b6fd4;border-radius:6px;padding:1px 6px;font-size:11px">' + x.label + '</span>' : '') + '</td><td class="dim">' + ((md.items.find(m => m.id === x.modelId) || {}).name || x.modelId) + '</td><td>' + (x.weight != null ? x.weight + '%' : '\u2014') + '</td><td>' + (x.enabled ? '<span class="ok">\u542F\u7528</span>' : '<span class="warn">\u505C\u7528</span>') + '</td><td><button class="mini ghost" onclick="editKey(&quot;' + x.id + '&quot;,&quot;' + encodeURIComponent(JSON.stringify(x)) + '&quot;)">\u7F16\u8F91</button><button class="mini danger" onclick="delKey(&quot;' + x.id + '&quot;)">\u5220\u9664</button></td></tr>').join('') +
      '</table></div>' +
      '<div class="card"><h2 id="kform">\u6DFB\u52A0 / \u7F16\u8F91 Key</h2>' +
      '<div class="row"><div><label>\u5907\u6CE8\u540D</label><input id="k_name" placeholder="\u4E3B\u53F7 / \u5907\u7528\u53F71"></div><div><label>\u6240\u5C5E\u6A21\u578B</label><select id="k_model">' + md.items.map(m => '<option value="' + m.id + '">' + m.name + '</option>').join('') + '</select></div></div>' +
      '<div class="row"><div><label>API Key\uFF08\u53EA\u5199\u4E0D\u8BFB\uFF0C\u7F16\u8F91\u65F6\u7559\u7A7A = \u4E0D\u6539\uFF09</label><input id="k_key" type="password" placeholder="sk-..."></div><div><label>\u89E6\u53D1\u6982\u7387\uFF08%\uFF09\uFF1A\u5982 30 \u2248 30% \u88AB\u62BD\u4E2D</label><input id="k_weight" type="number" value="100" min="1"></div></div>' +
      '<input type="hidden" id="k_id"><label><input type="checkbox" id="k_en" checked style="width:auto"> \u542F\u7528\uFF08\u53D6\u6D88\u52FE\u9009 = \u505C\u7528\uFF09</label><br><br>' +
      '<button class="act" onclick="saveKey()">\u4FDD\u5B58 Key</button> <button class="act ghost" onclick="resetKey()">\u53D6\u6D88\u7F16\u8F91</button></div>';
  }
  if (tab === 'feats') {
    const [fd, md] = await Promise.all([api('/api/admin/features'), api('/api/admin/models')]);
    const feats = ['summary', 'learn', 'ask', 'asr', 'translate', 'quiz'];
    el.innerHTML = '<div class="card"><h2>\u5404\u529F\u80FD\u9ED8\u8BA4\u6A21\u578B</h2><p class="dim">\u7528\u6237\u5728 App \u91CC\u81EA\u9009\u4E86\u6A21\u578B\u7684\u573A\u666F\u4E0D\u53D7\u6B64\u8BBE\u7F6E\u5F71\u54CD\uFF08\u9664\u975E\u6240\u9009\u6A21\u578B\u88AB\u4E0B\u67B6\uFF09\u3002summary=\u89C6\u9891\u603B\u7ED3 learn=BiliLearn \u7B14\u8BB0\u751F\u6210 ask=\u8FFD\u95EE asr=\u8BED\u97F3\u8BC6\u522B</p>' +
      feats.map(f => { const cur = (fd.items.find(x => x.feature === f) || {}).defaultModelId || ''; return '<h3>' + f + '</h3><select id="f_' + f + '">' + md.items.map(m => '<option value="' + m.id + '"' + (m.id === cur ? ' selected' : '') + '>' + m.name + '</option>').join('') + '</select>'; }).join('') +
      '<br><button class="act" onclick="saveFeats()">\u4FDD\u5B58\u9ED8\u8BA4\u6A21\u578B</button></div>';
  }
  if (tab === 'rel') {
    const d = await api('/api/admin/releases');
    const nxt = d.next || {};
    REL_NEXT = { android: nxt.android || 1, ios: nxt.ios || 1 };
    el.innerHTML = '<div class="card"><h2>\u53D1\u5E03\u65B0\u7248\u672C</h2>' +
      '<p class="dim">versionCode \u5DF2\u6309\u5E73\u53F0\u81EA\u52A8\u5206\u914D\uFF08\u5F53\u524D\u6700\u5927\u53F7+1\uFF09\uFF0C\u4E00\u822C\u4E0D\u7528\u624B\u586B\uFF1B\u5982\u679C\u4F60\u7684\u5B89\u88C5\u5305\u5B9E\u9645 versionCode \u66F4\u9AD8\uFF08\u5386\u53F2\u7248\u672C\u6CA1\u5168\u90E8\u5165\u5E93\u65F6\uFF09\uFF0C\u8BF7\u624B\u52A8\u6539\u6210\u5305\u91CC\u7684\u90A3\u4E2A\u53F7\uFF0C\u5426\u5219\u7528\u6237\u6536\u4E0D\u5230\u66F4\u65B0\u3002<b>\u6B63\u5F0F\u901A\u9053</b>\u63A8\u7ED9\u6240\u6709\u7528\u6237\uFF1B<b>\u5185\u6D4B\u901A\u9053</b>\u53EA\u63A8\u7ED9\u5728 App \u91CC\u5F00\u4E86\u300C\u6210\u4E3A\u5185\u6D4B\u7528\u6237\u300D\u7684\u4EBA\uFF08\u4ED6\u4EEC\u540C\u65F6\u4E5F\u80FD\u770B\u5230\u6B63\u5F0F\u7248\uFF09\u3002</p>' +
      '<div class="row"><div><label>\u5E73\u53F0</label><select id="r_platform" onchange="onRelPlatform()"><option value="android">Android</option><option value="ios">iOS</option></select></div>' +
      '<div><label>\u901A\u9053</label><select id="r_channel"><option value="stable">\u6B63\u5F0F\uFF08\u6240\u6709\u7528\u6237\uFF09</option><option value="beta">\u5185\u6D4B beta\uFF08\u4EC5\u5185\u6D4B\u7528\u6237\uFF09</option></select></div>' +
      '<div><label>\u7248\u672C\u540D</label><input id="r_name" placeholder="v3.7.0"></div></div>' +
      '<div class="row"><div><label>versionCode\uFF08\u5DF2\u81EA\u52A8\u5206\u914D\uFF0C\u4E00\u822C\u4E0D\u7528\u6539\uFF09</label><input id="r_vc" type="number"></div>' +
      '<div><label>\u6700\u4F4E\u652F\u6301 versionCode</label><input id="r_min" type="number" value="1"></div></div>' +
      '<label>\u66F4\u65B0\u65E5\u5FD7\uFF08App \u5185\u5C55\u793A\uFF09</label><textarea id="r_notes" rows="4" placeholder="1. \u4FEE\u590D\u89C6\u9891\u65E0\u6CD5\u64AD\u653E\u95EE\u9898&#10;2. \u65B0\u589E\u6DB2\u6001\u73BB\u7483\u754C\u9762&#10;3. ..."></textarea>' +
      '<label>\u5B89\u88C5\u5308\u6587\u4EF6\uFF08Android \u4F20 .apk\uFF0CiOS \u4F20 .ipa\uFF09</label><input id="r_apk" type="file" accept=".apk,.ipa">' +
      '<button class="act" onclick="publish()">\u53D1\u5E03</button><span id="r_prog" class="dim"></span></div>' +
      '<div class="card"><h2>\u5386\u53F2\u7248\u672C</h2><table><tr><th>\u5E73\u53F0</th><th>\u901A\u9053</th><th>vCode</th><th>\u7248\u672C\u540D</th><th>\u66F4\u65B0\u65E5\u5FD7</th><th>\u5927\u5C0F</th><th></th></tr>' +
      (d.items.length ? d.items.map(x => '<tr><td>' + x.platform + '</td><td>' + (x.channel === 'beta' ? '<span class="warn">\u5185\u6D4B</span>' : '<span class="ok">\u6B63\u5F0F</span>') + '</td><td>' + x.vc + '</td><td>' + x.name + '</td><td class="dim">' + String(x.notes || '').slice(0, 60) + '</td><td class="dim">' + (x.size ? (x.size / 1048576).toFixed(1) + 'MB' : '\u2014') + '</td><td><button class="mini danger" onclick="delRel(\'' + x.platform + '\',' + x.vc + ')">\u5220\u9664</button></td></tr>').join('') : '<tr><td colspan="7" class="dim">\u6682\u65E0\u7248\u672C</td></tr>') + '</table></div>';
    onRelPlatform();
  }
  if (tab === 'users') {
    const d = await api('/api/admin/users');
    el.innerHTML = '<div class="card"><h2>\u7528\u6237\u79EF\u5206</h2><p class="dim">\u300C\u5185\u6D4B\u300D\u5217\u5C55\u793A\u7528\u6237\u662F\u5426\u5728 App \u91CC\u5F00\u4E86\u5185\u6D4B\u5F00\u5173\uFF0C\u53EF\u5728\u8FD9\u91CC\u76F4\u63A5\u5207\u6362\u3002\u5185\u6D4B\u7528\u6237\u4F1A\u6536\u5230 beta \u901A\u9053\u7684\u66F4\u65B0\u5305\u3002</p><table><tr><th>\u7528\u6237\u540D</th><th>UID</th><th>\u5185\u6D4B</th><th>档位</th><th>\u79EF\u5206\u4F59\u989D</th><th>\u8FDE\u7EED\u7B7E\u5230</th><th>\u6700\u8FD1\u7B7E\u5230</th><th></th></tr>' +
      (d.items.length ? d.items.map(x => '<tr><td>' + (x.name ? '<b>' + x.name + '</b>' : '<span class="dim">' + (x.mid || '\uFF08\u672A\u547D\u540D\uFF09') + '</span>') +
        (x.mid ? ' <span class="dim">B\u7AD9:' + x.mid + '</span>' : '') +
        ' <button class="mini ghost" onclick="nameUser(&quot;' + x.uid + '&quot;)">\u547D\u540D</button></td>' +
        '<td class="dim">' + x.uid.slice(0, 8) + '\u2026</td><td><label style="font-size:12px"><input type="checkbox" style="width:auto"' + (x.beta ? ' checked' : '') + ' onchange="setBetaValue(&quot;' + x.uid + '&quot;, this.checked)"> ' + (x.beta ? '\u5185\u6D4B\u4E2D' : '\u672A\u52A0\u5165') + '</label></td><td><select onchange="setTierValue(&quot;' + x.uid + '&quot;, this.value)"><option value="free"' + ((x.tier || 'free') === 'free' ? ' selected' : '') + '>free</option><option value="plus"' + ((x.tier || 'free') === 'plus' ? ' selected' : '') + '>plus</option><option value="pro"' + ((x.tier || 'free') === 'pro' ? ' selected' : '') + '>pro</option></select></td><td>' + x.credits + '</td><td>' + x.streak + '</td><td class="dim">' + (x.lastCheck || '\u2014') + '</td><td><button class="mini ghost" onclick="grantCred(&quot;' + x.uid + '&quot;)">\u53D1/\u6263\u79EF\u5206</button></td></tr>').join('') : '<tr><td colspan="8" class="dim">\u6682\u65E0\u7528\u6237</td></tr>') + '</table></div>';
  }
  if (tab === 'stor') {
    const [d, rulesRes, filesRes] = await Promise.all([api('/api/admin/storages'), api('/api/admin/dispatch-rules'), api('/api/admin/files').catch(() => ({ items: [] }))]);
    const r = rulesRes.rules || {};
    el.innerHTML = '<div class="card"><h2>\u5BF9\u8C61\u5B58\u50A8\uFF08S3 \u517C\u5BB9\u534F\u8BAE\uFF09</h2><p class="dim">\u5BC6\u94A5\u52A0\u5BC6\u5B58\u4E91\u7AEF\uFF0C\u7EDD\u4E0D\u8FDB APK\u3002\u9002\u7528\u7C7B\u578B\uFF1Aany=\u5168\u90E8 file=\u666E\u901A\u6587\u4EF6 backup=\u5907\u4EFD apk=\u5B89\u88C5\u5305\u3002App \u4E0A\u4F20\u7684\u6587\u4EF6\u5148\u5230 Worker\uFF0C\u518D\u7531 Worker \u8F6C\u5B58\u5230\u8FD9\u91CC\uFF08\u4E0B\u8F7D\u901F\u5EA6\u4E0D\u654F\u611F\u7684\u6587\u4EF6\u8D70\u8FD9\u6761\u51B7\u8DEF\u5F84\uFF09\u3002</p>' +
      '<div class="row"><div><label>\u5907\u6CE8\u540D</label><input id="st_name" placeholder="\u6211\u7684 OSS / R2"></div><div><label>\u9002\u7528\u7C7B\u578B</label><select id="st_use"><option value="any">\u5168\u90E8</option><option value="file">\u666E\u901A\u6587\u4EF6</option><option value="backup">\u5907\u4EFD</option><option value="apk">\u5B89\u88C5\u5305</option></select></div></div>' +
      '<div class="row"><div><label>Endpoint\uFF08S3 \u63A5\u53E3\u5730\u5740\uFF09</label><input id="st_ep" placeholder="https://xxx.r2.cloudflarestorage.com \u6216 https://oss-cn-hangzhou.aliyuncs.com"></div><div><label>Bucket \u540D\u79F0</label><input id="st_bk"></div></div>' +
      '<div class="row"><div><label>Region\uFF08R2 \u586B auto\uFF0COSS \u586B oss-cn-xxx\uFF0CCOS \u586B ap-xxx\uFF09</label><input id="st_rg" value="auto"></div><div><label>AccessKey ID</label><input id="st_ak"></div></div>' +
      '<div class="row"><div><label>SecretAccessKey\uFF08\u53EA\u5199\u4E0D\u8BFB\uFF09</label><input id="st_sk" type="password"></div><div><label>\u8DEF\u5F84\u98CE\u683C\uFF08MinIO \u7B49\u52FE\u9009\uFF09</label><input id="st_ps" type="checkbox" style="width:auto"></div></div>' +
      '<button class="act" onclick="saveStor()">\u4FDD\u5B58\u914D\u7F6E</button> <button class="mini ghost" onclick="testStorNew()">\u4FDD\u5B58\u524D\u6D4B\u8BD5\u8FDE\u901A</button></div>' +
      '<div class="card"><h2>\u81EA\u52A8\u5206\u53D1\u8303\u56F4</h2><p class="dim">\u5F00\u542F\u540E\u6BCF\u5929\u81EA\u52A8\u628A\u7B26\u5408\u6761\u4EF6\u7684\u6587\u4EF6\u642C\u53BB\u5BF9\u8C61\u5B58\u50A8\uFF0C\u539F\u6587\u4EF6\u6362\u6210 TXT \u6307\u9488\uFF1B\u7528\u6237\u8BFB\u53D6\u65F6\u81EA\u52A8\u62C9\u56DE\uFF0C\u65E0\u611F\u77E5\u3002\u4E5F\u53EF\u5728\u4E0B\u65B9\u6587\u4EF6\u5217\u8868\u91CC\u624B\u52A8\u5206\u53D1/\u56DE\u70ED\u3002</p>' +
      '<div class="row"><div><label>\u5206\u53D1\u54EA\u4E9B\uFF08\u9017\u53F7\u5206\u9694\uFF1Afile,bk,apk\uFF09</label><input id="dr_kinds" value="' + (r.kinds || 'file') + '"></div><div><label>\u5B58\u50A8\u4F4D\u7F6E</label><select id="dr_stor">' + d.items.map(x => '<option value="' + x.id + '"' + (x.id === r.storageId ? ' selected' : '') + '>' + x.name + '</option>').join('') + '</select></div></div>' +
      '<div class="row"><div><label>\u6700\u5C0F\u4F53\u79EF\uFF08KB\uFF0C\u5C0F\u4E8E\u4E0D\u5206\u53D1\uFF09</label><input id="dr_size" type="number" value="' + (r.minSizeKB || 256) + '"></div><div><label>\u6700\u77ED\u5B58\u7559\uFF08\u5929\uFF0C\u4E0A\u4F20\u540E\u6EE1 N \u5929\u624D\u5206\u53D1\uFF09</label><input id="dr_age" type="number" value="' + (r.minAgeDays || 3) + '"></div></div>' +
      '<label>\u542F\u7528\u81EA\u52A8\u5206\u53D1 <input id="dr_en" type="checkbox" style="width:auto"' + (r.enabled ? ' checked' : '') + '></label>' +
      '<button class="act" onclick="saveRules()">\u4FDD\u5B58\u8303\u56F4\u8BBE\u7F6E</button></div>' +
      '<div class="card"><h2>\u5DF2\u914D\u7F6E\u5B58\u50A8</h2><table><tr><th>\u540D\u79F0</th><th>Endpoint</th><th>Bucket</th><th>\u9002\u7528</th><th>\u72B6\u6001</th><th></th></tr>' +
      (d.items.length ? d.items.map(x => '<tr><td>' + x.name + (x.label ? ' <span style="background:#eaf1ff;color:#3b6fd4;border-radius:6px;padding:1px 6px;font-size:11px">' + x.label + '</span>' : '') + '</td><td class="dim">' + x.endpoint + '</td><td>' + x.bucket + '</td><td>' + x.useFor + '</td><td>' + (x.enabled ? '\u542F\u7528' : '\u505C\u7528') + '</td><td><button class="mini ghost" onclick="testStor(&quot;' + x.id + '&quot;)">\u6D4B\u8BD5</button> <button class="mini danger" onclick="delStor(&quot;' + x.id + '&quot;)">\u5220\u9664</button></td></tr>').join('') : '<tr><td colspan="6" class="dim">\u6682\u672A\u914D\u7F6E\u3002\u53EF\u5148\u7528 Cloudflare R2\uFF08\u514D\u8D39 10GB\uFF09\u6216\u963F\u91CC/\u817E\u8BAF\u5BF9\u8C61\u5B58\u50A8\uFF0C\u628A AK/SK \u586B\u5728\u4E0A\u9762\u5373\u53EF\uFF0C\u5BC6\u6587\u5165\u5E93\u3002</td></tr>') + '</table></div>' +
      '<div class="card"><h2>\u6587\u4EF6\u5206\u53D1\uFF08\u624B\u52A8\uFF09</h2><table><tr><th>\u6587\u4EF6</th><th>\u7C7B\u578B</th><th>\u5927\u5C0F</th><th>\u4F4D\u7F6E</th><th>\u4E0A\u4F20\u65F6\u95F4</th><th></th></tr>' +
      ((filesRes.items || []).length ? filesRes.items.map(x => '<tr><td>' + x.name + '</td><td>' + x.kind + '</td><td class="dim">' + (x.size > 1048576 ? (x.size / 1048576).toFixed(1) + 'MB' : Math.round(x.size / 1024) + 'KB') + '</td><td>' + (x.where === 'ptr' ? '\u2744\uFE0F \u51B7\u5B58\u50A8' : x.where === 's3' ? '\u5BF9\u8C61\u5B58\u50A8' : 'KV \u70ED\u5B58\u50A8') + '</td><td class="dim">' + new Date(x.ts * 1000).toLocaleDateString() + '</td><td>' +
        (x.where === 'kv' ? '<button class="mini" onclick="doDispatch(&quot;file:' + x.uid + ':' + x.id + '&quot;)">\u5206\u53D1</button>' : x.where === 'ptr' ? '<button class="mini ghost" onclick="doRestore(&quot;file:' + x.uid + ':' + x.id + '&quot;)">\u56DE\u70ED</button>' : '') + '</td></tr>').join('') : '<tr><td colspan="6" class="dim">\u6682\u65E0\u6587\u4EF6</td></tr>') + '</table></div>';
  }
  if (tab === 'sec') {
    el.innerHTML = '<div class="card"><h2>\u5BC6\u94A5\u8F6E\u6362</h2><p class="dim">\u7559\u7A7A\u7684\u9879\u4E0D\u4F1A\u4FEE\u6539\u3002ENC_KEY \u66F4\u6362\u540E\u5DF2\u5B58\u7684 API Key \u5C06\u65E0\u6CD5\u89E3\u5BC6\uFF08\u9700\u8981\u91CD\u65B0\u5F55\u5165\uFF09\uFF0C\u8BF7\u8C28\u614E\u3002</p>' +
      '<label>ADMIN_TOKEN</label><input id="s_adm" type="password" placeholder="\u7559\u7A7A\u4E0D\u6539">' +
      '<label>UID_SALT\uFF08uid \u6D3E\u751F\u76D0\uFF0C\u6539\u52A8\u540E\u7528\u6237 uid \u5168\u53D8\uFF09</label><input id="s_salt" type="password" placeholder="\u7559\u7A7A\u4E0D\u6539">' +
      '<label>ENC_KEY\uFF0832 \u5B57\u8282 base64\uFF0C\u52A0\u5BC6 API Key \u7528\uFF09</label><input id="s_enc" type="password" placeholder="\u7559\u7A7A\u4E0D\u6539">' +
      '<button class="act" onclick="saveSec()">\u4FDD\u5B58</button></div>';
  }
}
function editModel(id, json) {
  const x = JSON.parse(decodeURIComponent(json));
  $('#m_id').value = x.id; $('#m_name').value = x.name; $('#m_url').value = x.baseUrl; $('#m_model').value = x.modelName; $('#m_mult').value = x.multiplier; $('#m_en').checked = x.enabled; $('#m_label').value = x.label || '';
}
async function saveModel() {
  await api('/api/admin/models', 'POST', { id: $('#m_id').value || undefined, name: $('#m_name').value, baseUrl: $('#m_url').value, modelName: $('#m_model').value, multiplier: Number($('#m_mult').value), label: $('#m_label').value.trim(), enabled: $('#m_en').checked });
  toast('\u5DF2\u4FDD\u5B58'); render();
}
async function delModel(id) { if (confirm('\u786E\u8BA4\u5220\u9664\u6A21\u578B\uFF1F')) { await api('/api/admin/models?id=' + id, 'DELETE'); toast('\u5DF2\u5220\u9664'); render(); } }
async function saveKey() {
  // \u5E26 id = \u66F4\u65B0\u8FD9\u6761 Key\uFF08\u6240\u5C5E\u6A21\u578B / \u6982\u7387 / \u542F\u505C\u53EF\u968F\u65F6\u6539\uFF09\uFF1BAPI Key \u7559\u7A7A = \u4FDD\u7559\u539F Key \u4E0D\u52A8
  await api('/api/admin/keys', 'POST', {
    id: $('#k_id').value || undefined,
    modelId: $('#k_model').value,
    name: $('#k_name').value,
    apiKey: $('#k_key').value,
    weight: Number($('#k_weight').value),
    enabled: $('#k_en').checked,
  });
  toast($('#k_id').value ? 'Key \u5DF2\u66F4\u65B0' : 'Key \u5DF2\u52A0\u5BC6\u4FDD\u5B58');
  render();
}
function editKey(id, json) {
  const x = JSON.parse(decodeURIComponent(json));
  $('#k_id').value = x.id;
  $('#k_name').value = x.name || '';
  $('#k_model').value = x.modelId;
  $('#k_weight').value = x.weight != null ? x.weight : 100;
  $('#k_en').checked = x.enabled !== false;
  $('#k_key').value = '';
  $('#k_key').placeholder = '\u7559\u7A7A\u5219\u4E0D\u6539 Key \u4E32\uFF08\u53EA\u6539\u5F52\u5C5E/\u6982\u7387/\u542F\u505C\uFF09';
  $('#kform').scrollIntoView({ behavior: 'smooth', block: 'start' });
}
function resetKey() {
  $('#k_id').value = '';
  $('#k_name').value = '';
  $('#k_key').value = '';
  $('#k_key').placeholder = 'sk-...';
  $('#k_weight').value = 100;
  $('#k_en').checked = true;
}
async function delKey(id) { if (confirm('\u786E\u8BA4\u5220\u9664 Key\uFF1F')) { await api('/api/admin/keys?id=' + id, 'DELETE'); toast('\u5DF2\u5220\u9664'); render(); } }
async function saveFeats() {
  for (const f of ['summary', 'learn', 'ask', 'asr', 'translate', 'quiz']) await api('/api/admin/features', 'POST', { feature: f, defaultModelId: $('#f_' + f).value });
  toast('\u9ED8\u8BA4\u6A21\u578B\u5DF2\u4FDD\u5B58'); render();
}
let REL_NEXT = { android: 1, ios: 1 };
function onRelPlatform() {
  const pf = $('#r_platform') ? $('#r_platform').value : 'android';
  if ($('#r_vc')) $('#r_vc').value = REL_NEXT[pf] || '';
}
async function publish() {
  const platform = $('#r_platform').value;
  const channel = $('#r_channel').value;
  const vcRaw = String($('#r_vc').value || '').trim();
  const vc = vcRaw === '' ? 0 : Number(vcRaw);
  if (vcRaw !== '' && (!Number.isInteger(vc) || vc <= 0)) return toast('versionCode \u5FC5\u987B\u662F\u6B63\u6574\u6570\uFF0C\u6216\u7559\u7A7A\u81EA\u52A8\u5206\u914D');
  if (!vc) return toast('\u672A\u80FD\u5206\u914D versionCode\uFF0C\u8BF7\u5237\u65B0\u9875\u9762\u91CD\u8BD5');
  const file = $('#r_apk').files[0];
  let chunks = 0, size = 0, fileName = '';
  const CH = 10 * 1024 * 1024;
  if (file) {
    fileName = file.name; size = file.size;
    // 每块 10MB：旧版 20MB/块经 base64 后接近 28MB，Worker 内存与 KV 上限都贴边，失败后会产生残留分块
    chunks = Math.ceil(file.size / CH);
  }
  try {
    // 同平台同版本重发：先删旧版本（连同旧分块 / 冷存对象）再上传
    const rels = await api('/api/admin/releases');
    if ((rels.items || []).some(x => Number(x.vc) === vc && x.platform === platform)) {
      if (!confirm(platform + ' \u7248\u672C ' + vc + ' \u5DF2\u5B58\u5728\uFF0C\u91CD\u65B0\u53D1\u5E03\u4F1A\u5220\u9664\u65E7\u7248\u672C\u53CA\u5176\u5206\u5757\uFF0C\u7EE7\u7EED\uFF1F')) return;
      await api('/api/admin/releases?platform=' + platform + '&vc=' + vc, 'DELETE');
    }
    if (file) {
      for (let i = 0; i < chunks; i++) {
        const buf = await file.slice(i * CH, (i + 1) * CH).arrayBuffer();
        let bin = ''; const u8 = new Uint8Array(buf);
        for (let j = 0; j < u8.length; j += 32768) bin += String.fromCharCode.apply(null, u8.subarray(j, j + 32768));
        await api('/api/admin/pkg', 'POST', { platform, vc, index: i, dataB64: btoa(bin) });
        $('#r_prog').textContent = '\u4E0A\u4F20\u4E2D ' + (i + 1) + '/' + chunks;
      }
    }
    await api('/api/admin/releases', 'POST', { platform, channel, vc, name: $('#r_name').value, notes: $('#r_notes').value, minVc: Number($('#r_min').value), fileName, size, chunks });
    toast('\u53D1\u5E03\u6210\u529F\uFF1A' + platform + ' / ' + (channel === 'beta' ? '\u5185\u6D4B' : '\u6B63\u5F0F') + ' / vCode ' + vc);
    $('#r_prog').textContent = ''; render();
  } catch (e) {
    // 上传失败/中断：清掉本次已上传的分块
    try { await api('/api/admin/pkg?platform=' + platform + '&vc=' + vc + '&all=1', 'DELETE'); } catch (_) {}
    $('#r_prog').textContent = '\u53D1\u5E03\u5931\u8D25\uFF0C\u5DF2\u6E05\u7406\u672C\u6B21\u4E0A\u4F20\u7684\u6B8B\u7559\u5206\u5757';
    toast('\u53D1\u5E03\u5931\u8D25\uFF1A' + ((e && e.message) || '\u7F51\u7EDC\u9519\u8BEF'));
  }
}
async function delRel(platform, vc) { if (confirm('\u786E\u8BA4\u5220\u9664 ' + platform + ' \u7248\u672C ' + vc + '\uFF1F')) { await api('/api/admin/releases?platform=' + platform + '&vc=' + vc, 'DELETE'); toast('\u5DF2\u5220\u9664'); render(); } }
async function setBetaValue(uid, on) {
  try { await api('/api/admin/users', 'POST', { uid, beta: !!on }); toast(on ? '\u5DF2\u8BBE\u4E3A\u5185\u6D4B\u7528\u6237' : '\u5DF2\u53D6\u6D88\u5185\u6D4B'); }
  catch (e) { toast('\u5207\u6362\u5931\u8D25\uFF1A' + ((e && e.message) || '\u7F51\u7EDC\u9519\u8BEF')); }
  render();
}
async function grantCred(uid) {
  const n = prompt('\u53D1/\u6263\u79EF\u5206\uFF1A\u6B63\u6570\u53D1\u653E\uFF0C\u8D1F\u6570\u6263\u9664\uFF08\u5982 50 \u6216 -20\uFF09'); if (!n) return;
  const v = Number(n); if (!isFinite(v) || v === 0) return toast('\u8BF7\u8F93\u5165\u975E 0 \u6570\u5B57');
  await api('/api/admin/users', 'POST', { uid, credits: v, reason: v < 0 ? 'admin_deduct' : 'admin' });
  toast(v < 0 ? '\u5DF2\u6263\u9664' : '\u5DF2\u53D1\u653E'); render();
}
async function setTierValue(uid, t) {
  const v = String(t || '').trim().toLowerCase();
  if (!['free', 'plus', 'pro'].includes(v)) return toast('档位仅支持 free / plus / pro');
  try {
    await api('/api/admin/users', 'POST', { uid, tier: v });
    toast('档位已更新为 ' + v);
  } catch (e) { toast('改档失败：' + ((e && e.message) || '网络错误')); }
  render();
}
async function nameUser(uid) {
  const n = prompt('\u8BBE\u7F6E\u7528\u6237\u540D/\u5907\u6CE8\uFF08\u5982\uFF1A\u6211\u7684\u5E73\u677F\uFF09'); if (n === null) return;
  await api('/api/admin/users', 'POST', { uid, name: n.trim() });
  toast('\u5DF2\u4FDD\u5B58'); render();
}
async function saveStor() {
  await api('/api/admin/storages', 'POST', { name: $('#st_name').value, endpoint: $('#st_ep').value, bucket: $('#st_bk').value, region: $('#st_rg').value, accessKeyId: $('#st_ak').value, secretAccessKey: $('#st_sk').value, pathStyle: $('#st_ps').checked, useFor: $('#st_use').value, enabled: true });
  toast('\u5DF2\u4FDD\u5B58'); render();
}
async function delStor(id) { if (confirm('\u786E\u8BA4\u5220\u9664\u8BE5\u5B58\u50A8\u914D\u7F6E\uFF1F')) { await api('/api/admin/storages?id=' + id, 'DELETE'); toast('\u5DF2\u5220\u9664'); render(); } }
async function testStor(id) { const d = await api('/api/admin/storage-test', 'POST', { id }); toast(d.message || '\u8FDE\u901A\u6B63\u5E38'); }
async function testStorNew() {
  const d = await api('/api/admin/storage-test', 'POST', { endpoint: $('#st_ep').value, bucket: $('#st_bk').value, region: $('#st_rg').value, accessKeyId: $('#st_ak').value, secretAccessKey: $('#st_sk').value, pathStyle: $('#st_ps').checked });
  toast(d.message || '\u8FDE\u901A\u6B63\u5E38');
}
async function saveRules() {
  await api('/api/admin/dispatch-rules', 'POST', { enabled: $('#dr_en').checked, kinds: $('#dr_kinds').value, minSizeKB: Number($('#dr_size').value), minAgeDays: Number($('#dr_age').value), storageId: $('#dr_stor').value });
  toast('\u5206\u53D1\u8303\u56F4\u5DF2\u4FDD\u5B58'); render();
}
async function doDispatch(target) { if (confirm('\u628A ' + target + ' \u5206\u53D1\u5230\u5BF9\u8C61\u5B58\u50A8\uFF1F\u539F\u6587\u4EF6\u5C06\u66FF\u6362\u4E3A TXT \u6307\u9488')) { await api('/api/admin/dispatch', 'POST', { target, storageId: $('#dr_stor').value }); toast('\u5DF2\u5206\u53D1'); render(); } }
async function doRestore(target) { await api('/api/admin/restore', 'POST', { target }); toast('\u5DF2\u56DE\u70ED\u5230 KV'); render(); }
async function saveSec() {
  await api('/api/admin/secrets', 'POST', { adminToken: $('#s_adm').value || undefined, uidSalt: $('#s_salt').value || undefined, encKey: $('#s_enc').value || undefined });
  toast('\u5DF2\u4FDD\u5B58'); render();
}
boot();
<\/script></body></html>`;
  }
});

// worker.js
var KV;
var JSONH = { "content-type": "application/json; charset=utf-8", "access-control-allow-origin": "*" };
var ok = /* @__PURE__ */ __name((d, s = 200) => new Response(JSON.stringify(d), { status: s, headers: JSONH }), "ok");
var err = /* @__PURE__ */ __name((m, s = 400, extra = {}) => new Response(JSON.stringify({ ok: false, error: m, message: m, ...extra }), { status: s, headers: JSONH }), "err");
async function readJson(req) {
  try {
    return await req.json();
  } catch {
    return {};
  }
}
__name(readJson, "readJson");
var enc = new TextEncoder();
var dec = new TextDecoder();
var b64u = {
  e: /* @__PURE__ */ __name((buf) => {
    const u8 = buf instanceof Uint8Array ? buf : new Uint8Array(buf);
    let s = "";
    for (let i = 0; i < u8.length; i += 32768) s += String.fromCharCode.apply(null, u8.subarray(i, i + 32768));
    return btoa(s);
  }, "e"),
  d: /* @__PURE__ */ __name((s) => Uint8Array.from(atob(s), (c) => c.charCodeAt(0)), "d")
};
var hex = /* @__PURE__ */ __name((buf) => [...new Uint8Array(buf)].map((b) => b.toString(16).padStart(2, "0")).join(""), "hex");
var nowSec = /* @__PURE__ */ __name(() => Math.floor(Date.now() / 1e3), "nowSec");
var dayStr = /* @__PURE__ */ __name((ts = Date.now()) => new Date(ts + 8 * 36e5).toISOString().slice(0, 10), "dayStr");
var MONTHLY = 1e5;
var CHECKIN = 1e4;
var STREAK7 = 2e4;
// v3.5.1: 与客户端 core/UserTier.kt 同一张档位表（单位：毫积分，1000 = 1 积分）。
// 客户端只做展示，真实额度/限额必须由后端根据 user:<uid>.tier 判定，避免改客户端白嫖。
var TIER_TABLE = {
  free: { monthly: 50_000, checkin: 5_000, fiveHour: 5_000, week: 50_000 },
  plus: { monthly: 150_000, checkin: 10_000, fiveHour: 10_000, week: 150_000 },
  pro: { monthly: 250_000, checkin: 30_000, fiveHour: 25_000, week: 250_000 }
};
function tierName(raw) {
  const t = String(raw || "free").trim().toLowerCase();
  return TIER_TABLE[t] ? t : "free";
}
__name(tierName, "tierName");
function tierConfig(raw) {
  return TIER_TABLE[tierName(raw)];
}
__name(tierConfig, "tierConfig");
// APK 分块上限与单块大小（与前端上传分块保持一致；前端每块 10MB，20MB 兼容旧包）
var APK_CHUNK_BYTES = 20 * 1024 * 1024;
var APK_MAX_CHUNKS = 128;
var GRANT_TTL = 30 * 86400;
var BACKUP_TTL = 60 * 86400;
var SESSION_TTL = 90 * 86400;
async function secret(name, fallback = "") {
  return await KV.get("secret:" + name) || fallback;
}
__name(secret, "secret");
async function hmacHex(secretStr, msg) {
  const k = await crypto.subtle.importKey("raw", enc.encode(secretStr), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  return hex(await crypto.subtle.sign("HMAC", k, enc.encode(msg)));
}
__name(hmacHex, "hmacHex");
async function kdf(pins, salt, rounds = 1500) {
  let d = await crypto.subtle.digest("SHA-256", enc.encode(pins.join("|") + "#" + salt));
  for (let i = 0; i < rounds; i++) d = await crypto.subtle.digest("SHA-256", d);
  return d;
}
__name(kdf, "kdf");
async function aesKey(raw) {
  return crypto.subtle.importKey("raw", raw, "AES-GCM", false, ["encrypt", "decrypt"]);
}
__name(aesKey, "aesKey");
async function encrypt(keyRaw, plaintext) {
  const k = await aesKey(keyRaw);
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const ct = await crypto.subtle.encrypt({ name: "AES-GCM", iv }, k, enc.encode(plaintext));
  return { iv: b64u.e(iv), ct: b64u.e(ct) };
}
__name(encrypt, "encrypt");
async function decrypt(keyRaw, box) {
  const k = await aesKey(keyRaw);
  return dec.decode(await crypto.subtle.decrypt({ name: "AES-GCM", iv: b64u.d(box.iv) }, k, b64u.d(box.ct)));
}
__name(decrypt, "decrypt");
async function encKeyBytes() {
  const b64 = await secret("enc");
  if (!b64) return null;
  try {
    return b64u.d(b64);
  } catch {
    return null;
  }
}
__name(encKeyBytes, "encKeyBytes");
function s3Url(cfg, key) {
  const base = String(cfg.endpoint || "").replace(/^https?:\/\//, "").replace(/\/$/, "");
  const encPath = "/" + String(key || "").split("/").filter(Boolean).map(encodeURIComponent).join("/");
  if (cfg.pathStyle) return { host: base, path: "/" + cfg.bucket + encPath, url: "https://" + base + "/" + cfg.bucket + encPath };
  return { host: cfg.bucket + "." + base, path: encPath, url: "https://" + cfg.bucket + "." + base + encPath };
}
__name(s3Url, "s3Url");
async function sha256hex(buf) {
  return hex(await crypto.subtle.digest("SHA-256", buf));
}
__name(sha256hex, "sha256hex");
async function hmacRaw(key, data) {
  const k = await crypto.subtle.importKey("raw", key, { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  return new Uint8Array(await crypto.subtle.sign("HMAC", k, typeof data === "string" ? enc.encode(data) : data));
}
__name(hmacRaw, "hmacRaw");
async function s3Request(cfg, method, key, bodyBuf) {
  const { host, path, url } = s3Url(cfg, key);
  const amzDate = (/* @__PURE__ */ new Date()).toISOString().replace(/[-:]/g, "").replace(/\.\d{3}/, "");
  const dateStamp = amzDate.slice(0, 8);
  const payload = bodyBuf || new Uint8Array(0);
  const payloadHash = await sha256hex(payload);
  const region = cfg.region || "auto";
  const canonicalHeaders = `host:${host}
x-amz-content-sha256:${payloadHash}
x-amz-date:${amzDate}
`;
  const signedHeaders = "host;x-amz-content-sha256;x-amz-date";
  const canonicalRequest = [method, path, "", canonicalHeaders, signedHeaders, payloadHash].join("\n");
  const scope = `${dateStamp}/${region}/s3/aws4_request`;
  const stringToSign = ["AWS4-HMAC-SHA256", amzDate, scope, await sha256hex(enc.encode(canonicalRequest))].join("\n");
  let k = await hmacRaw(enc.encode("AWS4" + cfg.secretAccessKey), dateStamp);
  k = await hmacRaw(k, region);
  k = await hmacRaw(k, "s3");
  k = await hmacRaw(k, "aws4_request");
  const sig = hex(await hmacRaw(k, stringToSign));
  return fetch(url, {
    method,
    headers: {
      "x-amz-date": amzDate,
      "x-amz-content-sha256": payloadHash,
      authorization: `AWS4-HMAC-SHA256 Credential=${cfg.accessKeyId}/${scope}, SignedHeaders=${signedHeaders}, Signature=${sig}`
    },
    body: method === "GET" || method === "HEAD" ? void 0 : payload
  });
}
__name(s3Request, "s3Request");
async function storageCfg(rec) {
  const ek = await encKeyBytes();
  if (!ek) return null;
  try {
    return { ...rec, accessKeyId: await decrypt(ek, rec.encAk), secretAccessKey: await decrypt(ek, rec.encSk) };
  } catch {
    return null;
  }
}
__name(storageCfg, "storageCfg");
var POINTER_MAGIC = "#BILILITE-POINTER v1";
function makePointer(storageId, key, size, sha) {
  return POINTER_MAGIC + "\nstorage=" + storageId + "\nkey=" + key + "\nsize=" + size + "\nsha256=" + sha + "\n";
}
__name(makePointer, "makePointer");
function parsePointer(txt) {
  if (typeof txt !== "string" || !txt.startsWith(POINTER_MAGIC)) return null;
  const o = {};
  for (const line of txt.split("\n").slice(1)) {
    const i = line.indexOf("=");
    if (i > 0) o[line.slice(0, i)] = line.slice(i + 1);
  }
  return o.storage && o.key ? o : null;
}
__name(parsePointer, "parsePointer");
async function readBlob(key) {
  const raw = await KV.get(key, "arrayBuffer");
  if (!raw) return null;
  const bin = raw instanceof Uint8Array ? raw : new Uint8Array(raw);
  const head = new TextDecoder().decode(bin.subarray(0, Math.min(bin.length, 300)));
  const ptr = head.startsWith(POINTER_MAGIC) ? parsePointer(new TextDecoder().decode(bin)) : null;
  if (!ptr) return bin;
  const rec = await kvGet("stor:" + ptr.storage);
  const cfg = rec ? await storageCfg(rec) : null;
  if (!cfg) return null;
  const get = await s3Request(cfg, "GET", ptr.key, null).catch(() => null);
  if (!get || !get.ok) return null;
  return new Uint8Array(await get.arrayBuffer());
}
__name(readBlob, "readBlob");
async function dispatchBlob(kvKey, storageId, s3key) {
  const raw = await KV.get(kvKey, "arrayBuffer");
  if (!raw) return { ok: false, reason: "missing" };
  const u8 = raw instanceof Uint8Array ? raw : new Uint8Array(raw);
  const head = new TextDecoder().decode(u8.subarray(0, Math.min(u8.length, 300)));
  if (head.startsWith(POINTER_MAGIC)) return { ok: false, reason: "already-dispatched" };
  const rec = await kvGet("stor:" + storageId);
  const cfg = rec ? await storageCfg(rec) : null;
  if (!cfg) return { ok: false, reason: "no-storage" };
  const put = await s3Request(cfg, "PUT", s3key, u8).catch(() => null);
  if (!put || !put.ok) return { ok: false, reason: "put-failed HTTP " + (put ? put.status : "ERR") };
  const sha = await sha256hex(u8);
  await KV.put(kvKey, makePointer(storageId, s3key, u8.length, sha));
  return { ok: true, key: s3key, size: u8.length };
}
__name(dispatchBlob, "dispatchBlob");
async function restoreBlob(kvKey) {
  const raw = await KV.get(kvKey, "arrayBuffer");
  if (!raw) return { ok: false, reason: "missing" };
  const bin = raw instanceof Uint8Array ? raw : new Uint8Array(raw);
  const head = new TextDecoder().decode(bin.subarray(0, Math.min(bin.length, 300)));
  const ptr = head.startsWith(POINTER_MAGIC) ? parsePointer(new TextDecoder().decode(bin)) : null;
  if (!ptr) return { ok: false, reason: "not-pointer" };
  const rec = await kvGet("stor:" + ptr.storage);
  const cfg = rec ? await storageCfg(rec) : null;
  if (!cfg) return { ok: false, reason: "no-storage" };
  const get = await s3Request(cfg, "GET", ptr.key, null).catch(() => null);
  if (!get || !get.ok) return { ok: false, reason: "get-failed" };
  await KV.put(kvKey, new Uint8Array(await get.arrayBuffer()));
  return { ok: true };
}
__name(restoreBlob, "restoreBlob");
// ===== v3.6.3 更新包：分平台（android / ios）+ 分通道（stable / beta）=====
// 背景：
//  1. 过去只有一条「最新版本」链路，Android 和 iOS 共用同一个 rel:latest，
//     推送时无法区分平台，客户端也只能拿到一个 apkUrl。
//  2. 现在每个平台、每个通道各有一条 latest 指针；beta 通道只对「内测用户」可见。
//  3. 旧的 rel:<vc> / apk:<vc>:<i> / rel:latest 全部按 android + stable 兼容读取，
//     不需要迁移即可继续工作（老客户端仍然只请求 /api/update/check?vc=）。
var PLATFORMS = ["android", "ios"];
var CHANNELS = ["stable", "beta"];
function normPlatform(raw) {
  const p = String(raw || "android").trim().toLowerCase();
  return PLATFORMS.includes(p) ? p : "android";
}
__name(normPlatform, "normPlatform");
function normChannel(raw) {
  return String(raw || "stable").trim().toLowerCase() === "beta" ? "beta" : "stable";
}
__name(normChannel, "normChannel");
function relKey(platform, vc) {
  return "rel:" + platform + ":" + vc;
}
__name(relKey, "relKey");
function latestKey(platform, channel) {
  return "rel:latest:" + platform + ":" + channel;
}
__name(latestKey, "latestKey");
// 兼容旧格式：rel:<vc> 视为 android；rel:latest 视为 android + stable。
function parseRelKey(name) {
  const s = String(name || "");
  if (s.startsWith("rel:latest")) return null;
  let m = /^rel:(android|ios):(\d+)$/.exec(s);
  if (m) return { platform: m[1], vc: Number(m[2]), legacy: false };
  m = /^rel:(\d+)$/.exec(s);
  if (m) return { platform: "android", vc: Number(m[1]), legacy: true };
  return null;
}
__name(parseRelKey, "parseRelKey");
function pkgChunkPrefix(platform, vc) {
  return "pkg:" + platform + ":" + vc + ":";
}
__name(pkgChunkPrefix, "pkgChunkPrefix");
// 兼容旧格式：apk:<vc>:<i> 视为 android。
function parsePkgChunkName(name) {
  const s = String(name || "");
  let m = /^pkg:(android|ios):(\d+):(\d+)$/.exec(s);
  if (m) return { platform: m[1], vc: Number(m[2]), index: Number(m[3]), legacy: false };
  m = /^apk:(\d+):(\d+)$/.exec(s);
  if (m) return { platform: "android", vc: Number(m[1]), index: Number(m[2]), legacy: true };
  return null;
}
__name(parsePkgChunkName, "parsePkgChunkName");
// 读取一个分块：新 key 优先，android 再回退旧 apk: key。
async function readPkgChunk(platform, vc, index) {
  const b = await readBlob(pkgChunkPrefix(platform, vc) + index);
  if (b) return b;
  if (platform === "android") return await readBlob("apk:" + vc + ":" + index);
  return null;
}
__name(readPkgChunk, "readPkgChunk");
async function readRelease(platform, vc) {
  const r = await kvGet(relKey(platform, vc));
  if (r) return { ...r, platform, channel: normChannel(r.channel) };
  if (platform === "android") {
    const old = await kvGet("rel:" + vc);
    if (old) return { ...old, platform: "android", channel: "stable", legacy: true };
  }
  return null;
}
__name(readRelease, "readRelease");
async function deleteStoredBlob(kvKey) {
  // 如果这一块已被冷存储分发（KV 里是 POINTER 文本），连同 S3 对象一起删，避免两处都残留
  try {
    const raw = await KV.get(kvKey, "arrayBuffer");
    if (raw) {
      const bin = raw instanceof Uint8Array ? raw : new Uint8Array(raw);
      const head = new TextDecoder().decode(bin.subarray(0, Math.min(bin.length, 300)));
      if (head.startsWith(POINTER_MAGIC)) {
        const ptr = parsePointer(new TextDecoder().decode(bin));
        if (ptr) {
          const rec = await kvGet("stor:" + ptr.storage);
          const cfg = rec ? await storageCfg(rec) : null;
          if (cfg) await s3Request(cfg, "DELETE", ptr.key, null).catch(() => null);
        }
      }
    }
  } catch (e) {
  }
  try {
    await KV.delete(kvKey);
  } catch (e) {
  }
}
__name(deleteStoredBlob, "deleteStoredBlob");
// 删除某个平台某个版本的全部安装包分块（新 key + 兼容的旧 apk: key）。
async function deleteReleaseChunks(platform, vc) {
  let removed = 0;
  for (const k of (await kvList(pkgChunkPrefix(platform, vc))).keys) {
    if (!parsePkgChunkName(k.name)) continue;
    await deleteStoredBlob(k.name);
    removed++;
  }
  if (platform === "android") {
    for (const k of (await kvList("apk:" + vc + ":")).keys) {
      if (!parsePkgChunkName(k.name)) continue;
      await deleteStoredBlob(k.name);
      removed++;
    }
  }
  return removed;
}
__name(deleteReleaseChunks, "deleteReleaseChunks");
// 重算某个平台、某个通道的 latest 指针：必须是现存 rel 中版本号最大的，
// 而不是最后写入的那个（否则删除最新版或补发旧版后，用户会被提示到已删除/更旧的版本）。
async function refreshLatestRelease(platform, channel) {
  const plats = platform ? [normPlatform(platform)] : PLATFORMS;
  const chans = channel ? [normChannel(channel)] : CHANNELS;
  const out = {};
  for (const pf of plats) {
    const maxByChannel = { stable: 0, beta: 0 };
    for (const k of (await kvList("rel:")).keys) {
      const info = parseRelKey(k.name);
      if (!info || info.platform !== pf) continue;
      const rel = await kvGet(k.name);
      if (!rel) continue;
      const ch = normChannel(rel.channel);
      if (Number(info.vc) > maxByChannel[ch]) maxByChannel[ch] = Number(info.vc);
    }
    for (const ch of chans) {
      const max = maxByChannel[ch];
      const key = latestKey(pf, ch);
      if (max > 0) {
        await KV.put(key, String(max));
        out[pf + ":" + ch] = max;
      } else {
        await KV.delete(key);
        out[pf + ":" + ch] = null;
      }
    }
    // 老客户端只认 rel:latest（android + 正式通道），保持同步
    if (pf === "android") {
      if (maxByChannel.stable > 0) await KV.put("rel:latest", String(maxByChannel.stable));
      else await KV.delete("rel:latest");
    }
  }
  return out;
}
__name(refreshLatestRelease, "refreshLatestRelease");
// 下一个可用的 versionCode：取该平台所有通道里现存最大版本号 + 1。
// 管理台不再要求管理员手填 versionCode，避免撞号或填错导致推送错乱。
async function nextVersionCode(platform) {
  const pf = normPlatform(platform);
  let max = 0;
  for (const k of (await kvList("rel:")).keys) {
    const info = parseRelKey(k.name);
    if (!info || info.platform !== pf) continue;
    if (info.vc > max) max = info.vc;
  }
  return max + 1;
}
__name(nextVersionCode, "nextVersionCode");
async function kvPut(key, val, opt) {
  const body = typeof val === "string" ? val : JSON.stringify(val);
  for (let i = 0; i < 3; i++) {
    try {
      await KV.put(key, body, opt);
      return;
    } catch (e) {
      if (i === 2) throw e;
      await new Promise((r) => setTimeout(r, 200 * (i + 1)));
    }
  }
}
__name(kvPut, "kvPut");
var kvGet = /* @__PURE__ */ __name((k) => KV.get(k, "json"), "kvGet");
// v3.5.1 fix: KV.list 单页最多返回 1000 个 key，旧版只取第一页，
// 用户/缓存/文件/版本一多，管理台和定时任务就会「看不到后半截数据」。这里自动翻页取全量。
var kvList = /* @__PURE__ */ __name(async (prefix) => {
  const keys = [];
  let cursor = null;
  for (let page = 0; page < 100; page++) {
    const r = cursor ? await KV.list({ prefix, cursor }) : await KV.list({ prefix });
    if (r && Array.isArray(r.keys)) keys.push(...r.keys);
    if (!r || r.list_complete || !r.cursor) break;
    cursor = r.cursor;
  }
  return { keys };
}, "kvList");
async function creditState(uid) {
  const st = await kvGet("c:" + uid) || { grants: [], streak: 0, lastCheck: "", lastMonthly: "", ledger: [] };
  if (!Array.isArray(st.grants)) st.grants = [];
  if (!Array.isArray(st.ledger)) st.ledger = [];
  if (!Array.isArray(st.spend)) st.spend = [];
  if (typeof st.overdraft !== "number" || !isFinite(st.overdraft)) st.overdraft = 0;
  if (typeof st.streak !== "number") st.streak = 0;
  return st;
}
__name(creditState, "creditState");
function balanceMilli(st) {
  const t = nowSec();
  const grants = Array.isArray(st && st.grants) ? st.grants : [];
  const active = grants.reduce((a, g) => {
    if (!(g.exp > t)) return a;
    return a + Math.max(0, (Number(g.amt) || 0) - (Number(g.spent) || 0));
  }, 0);
  return active - Math.max(0, Number(st && st.overdraft) || 0);
}
__name(balanceMilli, "balanceMilli");
function spendSince(st, seconds) {
  if (!Array.isArray(st.spend)) return 0;
  const from = nowSec() - seconds;
  let sum = 0;
  for (const x of st.spend) {
    if (x && Number(x.ts) > from) sum += Number(x.amt) || 0;
  }
  return sum;
}
__name(spendSince, "spendSince");
function grant(st, amt, src) {
  if (!Array.isArray(st.grants)) st.grants = [];
  if (!Array.isArray(st.ledger)) st.ledger = [];
  st.grants.push({ amt, spent: 0, src, ts: nowSec(), exp: nowSec() + GRANT_TTL });
  st.ledger.unshift({ ts: nowSec(), op: "+" + (amt / 1e3).toFixed(2), src });
  st.ledger = st.ledger.slice(0, 200);
}
__name(grant, "grant");
function deduct(st, amtMilli, note) {
  if (!Array.isArray(st.grants)) st.grants = [];
  if (!Array.isArray(st.ledger)) st.ledger = [];
  if (!Array.isArray(st.spend)) st.spend = [];
  const total = Math.max(0, Number(amtMilli) || 0);
  let left = total;
  const t = nowSec();
  for (const g of st.grants) {
    if (g.exp <= t || left <= 0) continue;
    const room = Math.max(0, (Number(g.amt) || 0) - (Number(g.spent) || 0));
    const take = Math.min(room, left);
    g.spent = (Number(g.spent) || 0) + take;
    left -= take;
  }
  // v3.5.1: 积分允许扣成负数（上一轮明确要求「花多少扣多少」），不再把扣减截断在余额处。
  if (left > 0) st.overdraft = (Number(st.overdraft) || 0) + left;
  // 5 小时 / 周档位限额按 AI 实际消耗统计；管理员手工扣分不计入
  if (String(note || "").startsWith("ai:")) {
    st.spend.push({ ts: t, amt: total });
    if (st.spend.length > 2000) st.spend = st.spend.filter((x) => x && x.ts > t - 8 * 86400);
  }
  st.ledger.unshift({ ts: t, op: "-" + (total / 1e3).toFixed(2), src: note });
  st.ledger = st.ledger.slice(0, 200);
  return total;
}
__name(deduct, "deduct");

// ============================================================================
// v3.7.3: OpenAI 兼容网关（给内嵌的 CoursePilot 直接用 NeoBiliLite 的 AI 配额）
//   GET  /v1/models
//   POST /v1/chat/completions
// 鉴权：Authorization: Bearer <NeoBiliLite 登录 token>（与 /api/ai/chat 同一套 s:<token>）。
// 计费：与原生 App 共用积分与档位限额，记账 feature 记为 learn（管理台可单独配默认模型）。
// 只做协议适配：请求体转成上游标准请求，上游响应（非流式 JSON / 流式 SSE）原样透传。
// ============================================================================
function oaiErr(message, status = 400, type = "invalid_request_error") {
  return new Response(JSON.stringify({ error: { message, type, code: null } }), { status, headers: JSONH });
}
__name(oaiErr, "oaiErr");

async function oaiAuth(request) {
  const raw = (request.headers.get("authorization") || "").replace(/^Bearer\s+/i, "").trim();
  if (!raw) return null;
  const s = await kvGet("s:" + raw);
  return s && s.uid ? { uid: s.uid, token: raw } : null;
}
__name(oaiAuth, "oaiAuth");

async function oaiResolveModel(requested) {
  const want = String(requested || "").trim();
  const models = [];
  for (const k of (await kvList("model:")).keys) {
    const v = await kvGet(k.name);
    if (v && v.enabled) models.push(v);
  }
  if (want) {
    const hit = models.find((m) => m.id === want || m.name === want || m.modelName === want);
    if (hit) return hit;
  }
  // 未指定或未知模型名（例如 "auto"）：回退到「学习」场景的默认模型链（learn → ask → summary），
  // 后台随时改默认模型，客户端不需要跟着改配置。
  for (const f of ["learn", "ask", "summary"]) {
    const feat = await kvGet("feat:" + f);
    if (!feat) continue;
    const m = models.find((x) => x.id === feat.defaultModelId) || await kvGet("model:" + feat.defaultModelId);
    if (m && m.enabled) return m;
  }
  return models[0] || null;
}
__name(oaiResolveModel, "oaiResolveModel");

async function oaiPickKey(model) {
  const keys = [];
  for (const k of (await kvList("key:")).keys) {
    const v = await kvGet(k.name);
    if (v && v.enabled && v.modelId === model.id) keys.push(v);
  }
  if (!keys.length) return null;
  let r = Math.random() * keys.reduce((a, k) => a + (k.weight || 1), 0);
  let pick = keys[0];
  for (const k of keys) {
    r -= k.weight || 1;
    if (r <= 0) { pick = k; break; }
  }
  const ek = await encKeyBytes();
  if (!ek) throw new Error("\u670D\u52A1\u7AEF\u672A\u914D\u7F6E ENC_KEY");
  return { pick, apiKey: await decrypt(ek, pick.enc) };
}
__name(oaiPickKey, "oaiPickKey");

async function handleOpenAiModels(request) {
  const auth = await oaiAuth(request);
  if (!auth) return oaiErr("\u672A\u767B\u5F55\u6216\u767B\u5F55\u5DF2\u8FC7\u671F", 401, "authentication_error");
  const data = [];
  for (const k of (await kvList("model:")).keys) {
    const v = await kvGet(k.name);
    if (v && v.enabled) data.push({ id: v.id, object: "model", created: 0, owned_by: "bililite", name: v.name || v.id });
  }
  return new Response(JSON.stringify({ object: "list", data }), { headers: JSONH });
}
__name(handleOpenAiModels, "handleOpenAiModels");

async function oaiBill(uid, st, model, feature, data, estIn) {
  const u = data.usage || {};
  const msgFinal = data?.choices?.[0]?.message || {};
  const outTok = u.completion_tokens || Math.ceil((String(msgFinal.content || "").length + String(msgFinal.reasoning_content || "").length) / 2);
  const cachedTok = u.prompt_tokens_details?.cached_tokens ?? u.prompt_cache_hit_tokens ?? 0;
  const inTok = Math.max(0, (u.prompt_tokens || estIn) - cachedTok);
  const raw = inTok / 1e3 + outTok / 1e3 + cachedTok / 5e3;
  const costMilli = Math.max(10, Math.ceil(raw * (model.multiplier || 1) * 100) * 10);
  deduct(st, costMilli, "ai:" + feature + ":" + model.name);
  await kvPut("c:" + uid, st);
}
__name(oaiBill, "oaiBill");

async function oaiBillStream(uid, st, model, feature, usage, acc, reasoningAcc, estIn) {
  const u = usage || {};
  const outTok = u.completion_tokens || Math.ceil((acc.length + reasoningAcc.length) / 2);
  const cachedTok = u.prompt_tokens_details?.cached_tokens ?? u.prompt_cache_hit_tokens ?? 0;
  const inTok = Math.max(0, (u.prompt_tokens || estIn) - cachedTok);
  const cost = Math.max(10, Math.ceil((inTok / 1e3 + outTok / 1e3 + cachedTok / 5e3) * (model.multiplier || 1) * 100) * 10);
  deduct(st, cost, "ai:" + feature + ":" + model.name);
  await kvPut("c:" + uid, st);
}
__name(oaiBillStream, "oaiBillStream");

async function handleOpenAiChat(request) {
  const auth = await oaiAuth(request);
  if (!auth) return oaiErr("\u672A\u767B\u5F55\u6216\u767B\u5F55\u5DF2\u8FC7\u671F\uFF0C\u8BF7\u5728 NeoBiliLite \u4E2D\u91CD\u65B0\u767B\u5F55", 401, "authentication_error");
  const body = await readJson(request);
  if (!Array.isArray(body.messages) || !body.messages.length) return oaiErr("messages \u4E0D\u80FD\u4E3A\u7A7A");
  const model = await oaiResolveModel(body.model);
  if (!model) return oaiErr("\u8BE5\u529F\u80FD\u6682\u65E0\u53EF\u7528\u6A21\u578B", 503, "service_unavailable");
  let keyInfo;
  try { keyInfo = await oaiPickKey(model); } catch (e) { return oaiErr(String(e.message || e), 500, "server_error"); }
  if (!keyInfo) return oaiErr("\u8BE5\u6A21\u578B\u6682\u65E0\u53EF\u7528 Key", 503, "service_unavailable");
  const { pick, apiKey } = keyInfo;
  const feature = "learn";
  const stream = body.stream === true;

  // 与 /api/ai/chat 完全一致的档位限额检查（5 小时 / 周）
  const st = await creditState(auth.uid);
  const prof = await kvGet("user:" + auth.uid) || {};
  const tier = tierName(prof.tier);
  const tc = tierConfig(tier);
  const used5h = spendSince(st, 5 * 3600);
  const usedWeek = spendSince(st, 7 * 86400);
  if (used5h >= tc.fiveHour || usedWeek >= tc.week) {
    const msg = used5h >= tc.fiveHour
      ? "\u5F53\u524D\u6863\u4F4D\uFF08" + tier + "\uFF095 \u5C0F\u65F6\u989D\u5EA6\u5DF2\u7528\u5B8C\uFF08" + (tc.fiveHour / 1000) + " \u79EF\u5206/\u4E94\u5C0F\u65F6\uFF09\uFF0C\u8BF7\u7A0D\u540E\u518D\u8BD5"
      : "\u5F53\u524D\u6863\u4F4D\uFF08" + tier + "\uFF09\u5468\u989D\u5EA6\u5DF2\u7528\u5B8C\uFF08" + (tc.week / 1000) + " \u79EF\u5206/\u5468\uFF09\uFF0C\u8BF7\u7A0D\u540E\u518D\u8BD5";
    return oaiErr(msg, 429, "rate_limit_error");
  }

  // 只透传采样参数；上游 model / messages / stream 由服务端决定，输出上限不允许客户端改写
  const rawParams = body.params && typeof body.params === "object" && !Array.isArray(body.params) ? body.params : {};
  const safeParams = {};
  for (const k of ["temperature", "top_p", "presence_penalty", "frequency_penalty", "seed", "stop", "tools", "tool_choice", "response_format", "reasoning_effort"]) {
    if (body[k] !== undefined) safeParams[k] = body[k];
  }
  for (const k of Object.keys(rawParams)) {
    if (safeParams[k] === undefined && !["model", "messages", "stream", "stream_options", "max_tokens", "max_completion_tokens"].includes(k)) safeParams[k] = rawParams[k];
  }
  delete safeParams.stream; delete safeParams.model; delete safeParams.messages;
  delete safeParams.max_tokens; delete safeParams.max_completion_tokens;

  const estIn = Math.ceil(JSON.stringify(body.messages).length / 2);
  const upUrl = model.baseUrl.replace(/\/$/, "") + "/chat/completions";
  const upHeaders = { "content-type": "application/json", authorization: "Bearer " + apiKey };
  const mkBody = (extra) => JSON.stringify({ model: model.modelName, messages: body.messages, stream: false, ...safeParams, ...extra });

  if (stream) {
    let up = await fetch(upUrl, { method: "POST", headers: upHeaders, body: mkBody({ stream: true, stream_options: { include_usage: true } }) });
    if (!up.ok && (up.status === 400 || up.status === 422)) {
      up = await fetch(upUrl, { method: "POST", headers: upHeaders, body: mkBody({ stream: true }) });
    }
    if (!up.ok) {
      const t = await up.text().catch(() => "");
      let msg = String(up.status);
      try { const j = JSON.parse(t); if (j && j.error && j.error.message) msg = j.error.message; } catch (e) {}
      const code = (up.status === 401 || up.status === 402 || up.status === 403 || up.status === 429) ? up.status : 502;
      return oaiErr("\u4E0A\u6E38\u6A21\u578B\u9519\u8BEF: " + msg, code, code === 429 ? "rate_limit_error" : "server_error");
    }
    const ct = up.headers.get("content-type") || "";
    if (!/event-stream/i.test(ct) || !up.body) {
      const data0 = await up.json().catch(() => ({}));
      if (data0 && data0.error) return oaiErr("\u4E0A\u6E38\u6A21\u578B\u9519\u8BEF: " + (data0.error.message || JSON.stringify(data0.error)), 502, "server_error");
      await oaiBill(auth.uid, st, model, feature, data0, estIn);
      return new Response(JSON.stringify(data0), { headers: JSONH });
    }
    const sseDec = new TextDecoder();
    let acc = "", reasoningAcc = "", tail = "", usage = null;
    const ts = new TransformStream({
      transform(chunk, controller) {
        controller.enqueue(chunk);
        try {
          tail += sseDec.decode(chunk, { stream: true });
          let i;
          while ((i = tail.indexOf("\n")) >= 0) {
            const line = tail.slice(0, i).replace(/\r$/, "").trim();
            tail = tail.slice(i + 1);
            if (!line.startsWith("data:")) continue;
            const pl = line.slice(5).trim();
            if (!pl || pl === "[DONE]") continue;
            let j;
            try { j = JSON.parse(pl); } catch (e) { continue; }
            if (j.usage) usage = j.usage;
            const dObj = j?.choices?.[0]?.delta;
            const d = dObj?.content;
            if (typeof d === "string") acc += d;
            const rd = dObj?.reasoning_content ?? dObj?.reasoning;
            if (typeof rd === "string") reasoningAcc += rd;
          }
        } catch (e) {}
      },
      async flush() {
        try { await oaiBillStream(auth.uid, st, model, feature, usage, acc, reasoningAcc, estIn); } catch (e) {}
      }
    });
    return new Response(up.body.pipeThrough(ts), {
      headers: {
        "content-type": "text/event-stream; charset=utf-8",
        "cache-control": "no-cache, no-transform",
        "access-control-allow-origin": "*",
        "x-accel-buffering": "no"
      }
    });
  }

  const up = await fetch(upUrl, { method: "POST", headers: upHeaders, body: mkBody({}) });
  const data = await up.json().catch(() => ({}));
  if (!up.ok) {
    let msg = String(up.status);
    if (data && data.error && data.error.message) msg = data.error.message;
    const code = (up.status === 401 || up.status === 402 || up.status === 403 || up.status === 429) ? up.status : 502;
    return oaiErr("\u4E0A\u6E38\u6A21\u578B\u9519\u8BEF: " + msg, code, code === 429 ? "rate_limit_error" : "server_error");
  }
  await oaiBill(auth.uid, st, model, feature, data, estIn);
  return new Response(JSON.stringify(data), { headers: JSONH });
}
__name(handleOpenAiChat, "handleOpenAiChat");

var worker_default = {
  async fetch(request, env) {
    KV = env.KV;
    const url = new URL(request.url);
    const p = url.pathname, m = request.method;
    try {
      if (m === "OPTIONS") return new Response(null, { headers: { ...JSONH, "access-control-allow-headers": "*", "access-control-allow-methods": "*" } });
      if (p === "/" || p === "/api/health") return ok({ ok: true, name: "bililite-backend", v: 2, ts: nowSec() });
      // v3.7.3: OpenAI 兼容网关（内嵌 CoursePilot 直接走这里消耗我们的 AI 配额）
      if (p === "/v1/models" && m === "GET") return handleOpenAiModels(request);
      if (p === "/v1/chat/completions" && m === "POST") return handleOpenAiChat(request);
      if (p === "/admin") {
        const { ADMIN_PAGE: ADMIN_PAGE2 } = await Promise.resolve().then(() => (init_adminPage(), adminPage_exports));
        return new Response(ADMIN_PAGE2, { headers: { "content-type": "text/html; charset=utf-8" } });
      }
      if (p === "/api/user/register" && m === "POST") {
        const b = await readJson(request);
        const mid = b.mid;
        if (!/^\d{1,20}$/.test(String(mid || "")) || /^0+$/.test(String(mid || ""))) return err("mid \u4E0D\u5408\u6CD5");
        const salt = await secret("salt", "bililite-salt");
        const uid = (await hmacHex(salt, String(mid))).slice(0, 24);
        const tok = hex(crypto.getRandomValues(new Uint8Array(16)));
        await kvPut("s:" + tok, { uid, exp: nowSec() + SESSION_TTL });
        const prof = await kvGet("user:" + uid) || { uid, mid: String(mid) };
        if (typeof b.name === "string" && b.name.trim()) prof.name = b.name.trim().slice(0, 64);
        prof.mid = String(mid);
        if (!prof.tier) prof.tier = "free";
        // v3.6.3: 注册时如已开启内测开关，直接落库（老用户重新注册也不会丢 beta 状态）
        if (typeof b.beta === "boolean") {
          prof.beta = b.beta;
          prof.betaAt = b.beta ? nowSec() : 0;
        }
        prof.lastSeen = nowSec();
        await kvPut("user:" + uid, prof);
        const st = await creditState(uid);
        if (st.grants.length === 0) {
          grant(st, tierConfig(prof.tier).monthly, "monthly_base");
          st.lastMonthly = dayStr().slice(0, 7);
          await kvPut("c:" + uid, st);
        }
        return ok({ ok: true, uid, token: tok, credits: Math.round(balanceMilli(st) / 10) / 100, tier: tierName(prof.tier), beta: prof.beta === true });
      }
      if (p === "/api/user/profile" && m === "POST") {
        // v3.5.1 fix: 原来调用不存在的 requireAuth(request) 直接 ReferenceError -> 500。
        // 与其它接口一致，用 Bearer token 查 session 拿 uid。
        const s = await kvGet("s:" + (request.headers.get("authorization") || "").replace(/^Bearer\s+/i, ""));
        if (!s) return err("\u672A\u767B\u5F55", 401);
        const uid = s.uid;
        const b = await readJson(request);
        const prof = await kvGet("user:" + uid) || { uid };
        if (typeof b.name === "string" && b.name.trim()) prof.name = b.name.trim().slice(0, 64);
        if (b.mid && /^\d{1,20}$/.test(String(b.mid)) && !/^0+$/.test(String(b.mid))) prof.mid = String(b.mid);
        if (typeof b.beta === "boolean") {
          prof.beta = b.beta;
          prof.betaAt = b.beta ? nowSec() : 0;
        }
        prof.lastSeen = nowSec();
        await kvPut("user:" + uid, prof);
        return ok({ ok: true, beta: prof.beta === true });
      }
      // v3.6.3 内测通道：App 内「成为内测用户」开关。
      // GET 返回当前状态；POST { beta: true|false } 切换。管理台在「用户积分」里能看到内测名单。
      if (p === "/api/user/beta") {
        const s = await kvGet("s:" + (request.headers.get("authorization") || "").replace(/^Bearer\s+/i, ""));
        if (!s) return err("\u672A\u767B\u5F55", 401);
        const prof = await kvGet("user:" + s.uid) || { uid: s.uid };
        if (m === "GET") {
          return ok({ ok: true, beta: prof.beta === true, betaAt: Number(prof.betaAt) || 0 });
        }
        if (m === "POST") {
          const b = await readJson(request);
          const on = b.beta === true || b.beta === 1 || b.beta === "1" || b.beta === "true";
          prof.beta = on;
          prof.betaAt = on ? nowSec() : 0;
          prof.lastSeen = nowSec();
          await kvPut("user:" + s.uid, prof);
          return ok({ ok: true, beta: on, betaAt: prof.betaAt });
        }
        return err("method not allowed", 405);
      }
      if (p === "/api/pin/setup" && m === "POST") {
        const auth = await kvGet("s:" + (request.headers.get("authorization") || "").replace(/^Bearer\s+/i, ""));
        if (!auth) return err("\u672A\u767B\u5F55", 401);
        const { pin1, pin2, pin3, cookie } = await readJson(request);
        if (![pin1, pin2, pin3].every((x) => typeof x === "string" && x.length >= 4)) return err("\u4E09\u4E2A\u5BC6\u7801\u5747\u9700\u81F3\u5C11 4 \u4F4D");
        if (typeof cookie !== "string" || !cookie) return err("\u7F3A\u5C11 cookie");
        const salt = hex(crypto.getRandomValues(new Uint8Array(8)));
        const pinH = [];
        for (const pin of [pin1, pin2, pin3]) pinH.push(await hmacHex("pinv", pin + "#" + salt));
        const key = await kdf([pin1, pin2, pin3], salt);
        const cookieEnc = await encrypt(key, cookie);
        // v3.7.0: 免 UID 登录索引。三个密码齐全才能算出这个键，且算出后仍要过 pinH 校验，
        // 所以它不降低安全性（本来知道三个密码就能登录），只是省掉用户记 UID。
        const idxKey = "pinidx:" + (await hmacHex("pinidx", [pin1, pin2, pin3].join("\u0000")));
        const oldRec = await kvGet("u:" + auth.uid);
        if (oldRec && oldRec.pinIdxKey && oldRec.pinIdxKey !== idxKey) await KV.delete(oldRec.pinIdxKey);
        await kvPut("u:" + auth.uid, { uid: auth.uid, pinSalt: salt, pinH, cookieEnc, pinIdxKey: idxKey, pinFails: 0, pinLockedUntil: 0, ts: nowSec() });
        await KV.put(idxKey, auth.uid);
        return ok({ ok: true, message: "PIN \u4E0E\u52A0\u5BC6\u51ED\u8BC1\u5DF2\u4FDD\u5B58\u5230\u4E91\u7AEF" });
      }
      if (p === "/api/pin/login" && m === "POST") {
        const b = await readJson(request);
        const { pin1, pin2, pin3 } = b;
        let uid = String(b.uid || "");
        if (!uid && b.mid) {
          const salt = await secret("salt", "bililite-salt");
          uid = (await hmacHex(salt, String(b.mid))).slice(0, 24);
        }
        // v3.7.0: 不传 uid / mid 时，用三个密码的索引直接定位账号（免 UID 登录）。
        if (!uid && [pin1, pin2, pin3].every((x) => typeof x === "string" && x.length >= 4)) {
          const idxKey = "pinidx:" + (await hmacHex("pinidx", [pin1, pin2, pin3].join("\u0000")));
          uid = (await KV.get(idxKey)) || "";
        }
        if (!uid) return err("\u672A\u627E\u5230\u5339\u914D\u7684\u8D26\u53F7\uFF0C\u8BF7\u68C0\u67E5\u4E09\u4E2A\u5BC6\u7801\u662F\u5426\u6B63\u786E", 404);
        const u = await kvGet("u:" + uid);
        if (!u || !u.pinH) return err("\u8BE5\u8D26\u53F7\u672A\u8BBE\u7F6E PIN \u767B\u5F55", 404);
        if (u.pinLockedUntil > nowSec()) return err("\u5C1D\u8BD5\u8FC7\u591A\uFF0C\u8BF7 15 \u5206\u949F\u540E\u518D\u8BD5", 429);
        const got = [pin1, pin2, pin3];
        for (let i = 0; i < 3; i++) {
          if (await hmacHex("pinv", String(got[i]) + "#" + u.pinSalt) !== u.pinH[i]) {
            u.pinFails = (u.pinFails || 0) + 1;
            if (u.pinFails >= 10) u.pinLockedUntil = nowSec() + 900;
            await kvPut("u:" + uid, u);
            return err("\u5BC6\u7801\u9519\u8BEF", 403, { fails: u.pinFails });
          }
        }
        const key = await kdf([pin1, pin2, pin3], u.pinSalt);
        let cookie;
        try {
          cookie = await decrypt(key, u.cookieEnc);
        } catch {
          return err("\u4E91\u7AEF\u51ED\u8BC1\u89E3\u5BC6\u5931\u8D25", 500);
        }
        u.pinFails = 0;
        await kvPut("u:" + uid, u);
        const tok = hex(crypto.getRandomValues(new Uint8Array(16)));
        await kvPut("s:" + tok, { uid, exp: nowSec() + SESSION_TTL });
        // v3.5.1: 顺带把 uid / mid 返回给客户端，避免 PIN 登录后本地 uid 仍为空，
        // 下次 token 过期时无法自动重注册（只能重新输 PIN）。
        const prof = await kvGet("user:" + uid) || {};
        return ok({ ok: true, token: tok, cookie, uid, mid: prof.mid || "" });
      }
      if (p === "/api/credits" && m === "GET") {
        const s = await kvGet("s:" + (request.headers.get("authorization") || "").replace(/^Bearer\s+/i, ""));
        if (!s) return err("\u672A\u767B\u5F55", 401);
        const st = await creditState(s.uid);
        const prof = await kvGet("user:" + s.uid) || {};
        const tier = tierName(prof.tier);
        const tc = tierConfig(tier);
        return ok({
          ok: true,
          credits: Math.round(balanceMilli(st) / 10) / 100,
          streak: st.streak,
          lastCheck: st.lastCheck,
          ledger: st.ledger.slice(0, 30),
          // v3.5.1: 客户端 UserTier 展示与限额所需的档位信息（与 core/UserTier.kt 对齐）
          tier,
          tierLimits: {
            fiveHour: tc.fiveHour / 1000,
            week: tc.week / 1000,
            fiveHourUsed: Math.round(spendSince(st, 5 * 3600) / 10) / 100,
            weekUsed: Math.round(spendSince(st, 7 * 86400) / 10) / 100
          }
        });
      }
      if (p === "/api/credits/checkin" && m === "POST") {
        const s = await kvGet("s:" + (request.headers.get("authorization") || "").replace(/^Bearer\s+/i, ""));
        if (!s) return err("\u672A\u767B\u5F55", 401);
        const st = await creditState(s.uid);
        const prof = await kvGet("user:" + s.uid) || {};
        const tier = tierName(prof.tier);
        const tc = tierConfig(tier);
        const today = dayStr();
        if (st.lastCheck === today) return err("\u4ECA\u5929\u5DF2\u7B7E\u5230", 409);
        st.streak = st.lastCheck === dayStr(Date.now() - 864e5) ? st.streak + 1 : 1;
        st.lastCheck = today;
        grant(st, tc.checkin, "checkin");
        let bonus = 0;
        if (st.streak % 7 === 0) {
          grant(st, STREAK7, "streak7");
          bonus = 20;
        }
        await kvPut("c:" + s.uid, st);
        return ok({ ok: true, gained: Math.round(tc.checkin / 1000) + bonus, streak: st.streak, credits: Math.round(balanceMilli(st) / 10) / 100, tier });
      }
      if (p === "/api/config/scenes") {
        const models = [];
        for (const k of (await kvList("model:")).keys) {
          const v = await kvGet(k.name);
          if (v && v.enabled) models.push({ id: v.id, name: v.name, modelName: v.modelName, multiplier: v.multiplier, label: v.label || "" });
        }
        const feats = [];
        for (const k of (await kvList("feat:")).keys) {
          const v = await kvGet(k.name);
          feats.push({ feature: k.name.slice(5), defaultModelId: v.defaultModelId });
        }
        return ok({ ok: true, models, features: feats, rates: { uncachedPerCredit: 100, cachedPerCredit: 5e3 } });
      }
      if (p === "/api/ai/chat" && m === "POST") {
        const s = await kvGet("s:" + (request.headers.get("authorization") || "").replace(/^Bearer\s+/i, ""));
        if (!s) return err("\u672A\u767B\u5F55", 401);
        const body = await readJson(request);
        const feature = String(body.feature || "ask");
        // v3.6.3: 服务端不再存储任何视频总结（含 BiliLearn 的分块/归并总结）。
        // 总结只在客户端本地落盘，云端不保留、不共享、不回填，避免占用 KV 与内容留存。
        const cacheable = ["asr", "translate", "quiz"].includes(feature);
        const cacheKeyRaw = body.cacheKey ? String(body.cacheKey).slice(0, 120) : null;
        // 与 /api/cache/get|put 同一套 key 规则，防止 :: 之类的分隔符污染其它 feature 的缓存
        const cacheKey = cacheable && cacheKeyRaw && /^[A-Za-z0-9:_-]{3,120}$/.test(cacheKeyRaw) ? cacheKeyRaw : null;
        if (cacheable && cacheKey) {
          const hit = await KV.get("ac:" + feature + ":" + cacheKey);
          if (hit) {
            return ok({
              ok: true,
              cached: true,
              model: "cache",
              keyName: "cache",
              data: { choices: [{ message: { content: hit } }] },
              billing: { inTok: 0, outTok: 0, cachedTok: 0, costCredits: 0, balance: Math.round(balanceMilli(await creditState(s.uid)) / 10) / 100 }
            });
          }
        }
        let model = body.modelId ? await kvGet("model:" + body.modelId) : null;
        if (!model || !model.enabled) {
          // v3.6.3: BiliLearn 笔记生成是独立场景（learn），可在管理台单独配默认模型；
          // 没配就依次回退 ask → summary，保证新场景上线不影响老用户。
          const chain = feature === "learn" ? ["learn", "ask", "summary"] : [feature];
          for (const f of chain) {
            const feat = await kvGet("feat:" + f);
            model = feat ? await kvGet("model:" + feat.defaultModelId) : null;
            if (model && model.enabled) break;
          }
        }
        if (!model || !model.enabled) return err("\u8BE5\u529F\u80FD\u6682\u65E0\u53EF\u7528\u6A21\u578B", 503);
        const keys = [];
        for (const k of (await kvList("key:")).keys) {
          const v = await kvGet(k.name);
          if (v && v.enabled && v.modelId === model.id) keys.push(v);
        }
        if (!keys.length) return err("\u8BE5\u6A21\u578B\u65E0\u53EF\u7528 Key", 503);
        let r = Math.random() * keys.reduce((a, k) => a + (k.weight || 1), 0), pick = keys[0];
        for (const k of keys) {
          r -= k.weight || 1;
          if (r <= 0) {
            pick = k;
            break;
          }
        }
        const ek = await encKeyBytes();
        if (!ek) return err("\u670D\u52A1\u7AEF\u672A\u914D\u7F6E ENC_KEY", 500);
        let apiKey;
        try {
          apiKey = await decrypt(ek, pick.enc);
        } catch {
          return err("Key \u89E3\u5BC6\u5931\u8D25", 500);
        }
        const estIn = Math.ceil(JSON.stringify(body.messages || []).length / 2);
        const st = await creditState(s.uid);
        // v3.5.1: 去掉「余额 < 预估输入成本 -> 402」的预检：积分允许扣成负数，花多少扣多少。
        // 同时按用户档位（free/plus/pro）限制 5 小时 / 周窗口的 AI 消耗，超限返回 429。
        const prof = await kvGet("user:" + s.uid) || {};
        const tier = tierName(prof.tier);
        const tc = tierConfig(tier);
        const used5h = spendSince(st, 5 * 3600);
        const usedWeek = spendSince(st, 7 * 86400);
        if (used5h >= tc.fiveHour || usedWeek >= tc.week) {
          const over5h = used5h >= tc.fiveHour;
          return err(
            over5h
              ? "\u5F53\u524D\u6863\u4F4D\uFF08" + tier + "\uFF095 \u5C0F\u65F6\u989D\u5EA6\u5DF2\u7528\u5B8C\uFF08" + (tc.fiveHour / 1000) + " \u79EF\u5206/\u4E94\u5C0F\u65F6\uFF09\uFF0C\u8BF7\u7A0D\u540E\u518D\u8BD5"
              : "\u5F53\u524D\u6863\u4F4D\uFF08" + tier + "\uFF09\u5468\u989D\u5EA6\u5DF2\u7528\u5B8C\uFF08" + (tc.week / 1000) + " \u79EF\u5206/\u5468\uFF09\uFF0C\u8BF7\u7A0D\u540E\u518D\u8BD5",
            429,
            { tier, tierLimits: { fiveHour: tc.fiveHour / 1000, week: tc.week / 1000 }, fiveHourUsed: Math.round(used5h / 10) / 100, weekUsed: Math.round(usedWeek / 10) / 100 }
          );
        }
        // v3.5.1 安全/对齐：params 只透传推理采样参数，禁止覆盖服务端决定的 model/messages/stream，
        // 也不再接受任何输出/思考预算（max_tokens / max_completion_tokens）——旧版客户端会塞 8192，
        // 把推理模型截断在思考阶段，正是「只有思考没有正文」的根因。
        const rawParams = body.params && typeof body.params === "object" && !Array.isArray(body.params) ? body.params : {};
        const safeParams = { ...rawParams };
        delete safeParams.model;
        delete safeParams.messages;
        delete safeParams.stream;
        delete safeParams.stream_options;
        delete safeParams.max_tokens;
        delete safeParams.max_completion_tokens;
        if (body.stream === true) {
          const upUrl = model.baseUrl.replace(/\/$/, "") + "/chat/completions";
          const upHeaders = { "content-type": "application/json", authorization: "Bearer " + apiKey };
          const mkBody = (extra) => JSON.stringify({ model: model.modelName, messages: body.messages || [], stream: false, ...safeParams, ...extra });
          let up = await fetch(upUrl, { method: "POST", headers: upHeaders, body: mkBody({ stream: true, stream_options: { include_usage: true } }) });
          if (!up.ok && (up.status === 400 || up.status === 422)) {
            up = await fetch(upUrl, { method: "POST", headers: upHeaders, body: mkBody({ stream: true }) });
          }
          if (!up.ok) {
            const t = await up.text().catch(() => "");
            let msg = String(up.status);
            try {
              const j = JSON.parse(t);
              if (j && j.error && j.error.message) msg = j.error.message;
            } catch (e) {
            }
            return err("\u4E0A\u6E38\u6A21\u578B\u9519\u8BEF: " + msg, 502);
          }
          const isSse = /event-stream/i.test(up.headers.get("content-type") || "");
          if (!isSse || !up.body) {
            const data0 = await up.json().catch(() => ({}));
            const u0 = data0.usage || {};
            const msg0 = data0?.choices?.[0]?.message || {};
            const rawText0 = typeof msg0.content === "string" ? msg0.content : "";
            const rawThink0 = typeof msg0.reasoning_content === "string" ? msg0.reasoning_content : "";
            const outTok0 = u0.completion_tokens || Math.ceil((rawText0.length + rawThink0.length) / 2);
            const cachedTok0 = u0.prompt_tokens_details?.cached_tokens ?? u0.prompt_cache_hit_tokens ?? 0;
            const inTok0 = Math.max(0, (u0.prompt_tokens || estIn) - cachedTok0);
            const cost0 = Math.max(10, Math.ceil((inTok0 / 1e3 + outTok0 / 1e3 + cachedTok0 / 5e3) * (model.multiplier || 1) * 100) * 10);
            const charged0 = deduct(st, cost0, "ai:" + feature + ":" + model.name);
            await kvPut("c:" + s.uid, st);
            const content0 = data0?.choices?.[0]?.message?.content;
            const text0 = typeof content0 === "string" ? content0 : "";
            if (cacheable && cacheKey && text0.trim()) {
              await KV.put("ac:" + feature + ":" + cacheKey, text0, { expirationTtl: 180 * 86400 }).catch(() => null);
            }
            return ok({ ok: true, model: model.name, keyName: pick.name, data: data0, billing: { inTok: inTok0, outTok: outTok0, cachedTok: cachedTok0, costCredits: charged0 / 1e3, balance: Math.round(balanceMilli(st) / 10) / 100 } });
          }
          const sseDec = new TextDecoder();
          let acc = "", reasoningAcc = "", tail = "", usage = null;
          const ts = new TransformStream({
            transform(chunk, controller) {
              controller.enqueue(chunk);
              try {
                tail += sseDec.decode(chunk, { stream: true });
                let i;
                while ((i = tail.indexOf("\n")) >= 0) {
                  const line = tail.slice(0, i).replace(/\r$/, "").trim();
                  tail = tail.slice(i + 1);
                  if (!line.startsWith("data:")) continue;
                  const pl = line.slice(5).trim();
                  if (!pl || pl === "[DONE]") continue;
                  let j;
                  try {
                    j = JSON.parse(pl);
                  } catch (e) {
                    continue;
                  }
                  if (j.usage) usage = j.usage;
                  const dObj = j?.choices?.[0]?.delta;
                  const d = dObj?.content;
                  if (typeof d === "string") acc += d;
                  // 推理模型：思考 token 也要计费（上游不给 usage 时按字符估算），但缓存只存正文
                  const rd = dObj?.reasoning_content ?? dObj?.reasoning;
                  if (typeof rd === "string") reasoningAcc += rd;
                }
              } catch (e) {
              }
            },
            async flush() {
              try {
                const u = usage || {};
                const outTok = u.completion_tokens || Math.ceil((acc.length + reasoningAcc.length) / 2);
                const cachedTok = u.prompt_tokens_details?.cached_tokens ?? u.prompt_cache_hit_tokens ?? 0;
                const inTok = Math.max(0, (u.prompt_tokens || estIn) - cachedTok);
                const cost = Math.max(10, Math.ceil((inTok / 1e3 + outTok / 1e3 + cachedTok / 5e3) * (model.multiplier || 1) * 100) * 10);
                deduct(st, cost, "ai:" + feature + ":" + model.name);
                await kvPut("c:" + s.uid, st);
                if (cacheable && cacheKey && acc.trim()) {
                  await KV.put("ac:" + feature + ":" + cacheKey, acc, { expirationTtl: 180 * 86400 }).catch(() => null);
                }
              } catch (e) {
              }
            }
          });
          return new Response(up.body.pipeThrough(ts), {
            headers: {
              "content-type": "text/event-stream; charset=utf-8",
              "cache-control": "no-cache, no-transform",
              "access-control-allow-origin": "*",
              "x-accel-buffering": "no"
            }
          });
        }
        const up = await fetch(model.baseUrl.replace(/\/$/, "") + "/chat/completions", {
          method: "POST",
          headers: { "content-type": "application/json", authorization: "Bearer " + apiKey },
          body: JSON.stringify({ model: model.modelName, messages: body.messages || [], stream: false, ...safeParams })
        });
        const data = await up.json().catch(() => ({}));
        if (!up.ok) return err("\u4E0A\u6E38\u6A21\u578B\u9519\u8BEF: " + (data?.error?.message || up.status), 502);
        const u = data.usage || {};
        const msgFinal = data?.choices?.[0]?.message || {};
        const outTok = u.completion_tokens || Math.ceil((String(msgFinal.content || "").length + String(msgFinal.reasoning_content || "").length) / 2);
        const cachedTok = u.prompt_tokens_details?.cached_tokens ?? u.prompt_cache_hit_tokens ?? 0;
        const inTok = Math.max(0, (u.prompt_tokens || estIn) - cachedTok);
        const raw = inTok / 1e3 + outTok / 1e3 + cachedTok / 5e3;
        const costMilli = Math.max(10, Math.ceil(raw * (model.multiplier || 1) * 100) * 10);
        const charged = deduct(st, costMilli, "ai:" + feature + ":" + model.name);
        await kvPut("c:" + s.uid, st);
        if (cacheable && cacheKey) {
          const content = data?.choices?.[0]?.message?.content;
          const text = typeof content === "string" ? content : "";
          if (text.trim()) {
            await KV.put("ac:" + feature + ":" + cacheKey, text, { expirationTtl: 180 * 86400 }).catch(() => null);
          }
        }
        return ok({ ok: true, model: model.name, keyName: pick.name, data, billing: { inTok, outTok, cachedTok, costCredits: charged / 1e3, balance: Math.round(balanceMilli(st) / 10) / 100 } });
      }
      if (p === "/api/update/check") {
        const vcNum = Number(url.searchParams.get("vc") || 0);
        const vc = isFinite(vcNum) ? vcNum : 0;
        // v3.6.3: 分平台 + 分通道。老客户端不带 platform 按 android 走，不带 token 按正式通道走。
        const platform = normPlatform(url.searchParams.get("platform"));
        let isBeta = false;
        const tok = (request.headers.get("authorization") || "").replace(/^Bearer\s+/i, "");
        if (tok) {
          const sess = await kvGet("s:" + tok);
          if (sess && sess.uid) {
            const prof = await kvGet("user:" + sess.uid);
            isBeta = !!(prof && prof.beta === true);
          }
        }
        // beta 用户两条通道都看得到，取版本号更大的那个；正式用户只看 stable。
        const channels = isBeta ? ["beta", "stable"] : ["stable"];
        let best = null;
        for (const ch of channels) {
          const latestVc = await KV.get(latestKey(platform, ch));
          if (!latestVc) continue;
          const rel = await readRelease(platform, Number(latestVc));
          if (!rel) continue;
          if (!best || Number(rel.vc) > Number(best.vc)) best = { ...rel, channel: ch };
        }
        // 兼容：老数据只有 rel:latest（android + stable）
        if (!best && platform === "android") {
          const legacyVc = await KV.get("rel:latest");
          const legacy = legacyVc ? await readRelease("android", Number(legacyVc)) : null;
          if (legacy) best = { ...legacy, channel: "stable" };
        }
        if (!best) return ok({ ok: true, update: false, platform, channel: isBeta ? "beta" : "stable", isBeta });
        const newer = Number(best.vc) > vc;
        // 没有上传安装包分块的版本（chunks=0）不给下载地址，避免客户端点到 404
        const hasPkg = (Number(best.chunks) || 0) > 0;
        const dl = "/api/download/pkg/" + platform + "/" + best.vc;
        return ok({
          ok: true,
          update: newer,
          platform,
          channel: best.channel,
          isBeta,
          latest: { ...best },
          // apkUrl 保留给老客户端；新客户端读 downloadUrl
          apkUrl: newer && hasPkg ? dl : null,
          downloadUrl: newer && hasPkg ? dl : null
        });
      }
      if (p.startsWith("/api/download/pkg/") || p.startsWith("/api/download/apk/")) {
        // /api/download/pkg/<platform>/<vc>（新）；/api/download/apk/<vc>（旧，等价 android）
        let platform = "android", vc = "";
        if (p.startsWith("/api/download/pkg/")) {
          const seg = p.slice("/api/download/pkg/".length).split("/");
          platform = normPlatform(seg[0]);
          vc = seg[1] || "";
        } else {
          vc = p.slice("/api/download/apk/".length);
        }
        if (!/^\d+$/.test(vc)) return err("\u7248\u672C\u4E0D\u5B58\u5728", 404);
        const rel = await readRelease(platform, Number(vc));
        if (!rel) return err("\u7248\u672C\u4E0D\u5B58\u5728", 404);
        const chunks = Number(rel.chunks) || 0;
        if (chunks <= 0 || chunks > APK_MAX_CHUNKS) return err("\u8BE5\u7248\u672C\u672A\u4E0A\u4F20\u5B89\u88C5\u5308", 404);
        // 先确认第 0 块存在再返回 200；后面任意分块缺失时 abort 流让下载失败，
        // 绝不再像旧版那样静默跳过缺失块、返回一个 200 但被截断的坏包。
        const first = await readPkgChunk(platform, Number(vc), 0);
        if (!first) return err("\u5B89\u88C5\u5308\u5206\u5757\u7F3A\u5931 (0/" + chunks + ")", 502);
        const { readable, writable } = new TransformStream();
        (async () => {
          const w = writable.getWriter();
          try {
            await w.write(first instanceof Uint8Array ? first : new Uint8Array(first));
            for (let i = 1; i < chunks; i++) {
              const b = await readPkgChunk(platform, Number(vc), i);
              if (!b) throw new Error("missing pkg chunk " + i + "/" + chunks);
              await w.write(b instanceof Uint8Array ? b : new Uint8Array(b));
            }
            await w.close();
          } catch (e) {
            try { await w.abort(e); } catch (_) {}
          }
        })();
        const ext = platform === "ios" ? "ipa" : "apk";
        const headers = {
          "content-type": platform === "ios" ? "application/octet-stream" : "application/vnd.android.package-archive",
          "content-disposition": 'attachment; filename="' + String(rel.fileName || "app-" + vc + "." + ext).replace(/["\\\r\n]/g, "_") + '"',
          "cache-control": "no-store"
        };
        const totalSize = Number(rel.size) || 0;
        if (totalSize > 0) headers["content-length"] = String(totalSize);
        return new Response(readable, { headers });
      }
      if (p === "/api/data/upload" && m === "POST") {
        const s = await kvGet("s:" + (request.headers.get("authorization") || "").replace(/^Bearer\s+/i, ""));
        if (!s) return err("\u672A\u767B\u5F55", 401);
        const { name, data } = await readJson(request);
        if (typeof data !== "string" || !data) return err("\u7F3A\u5C11 data");
        if (data.length > 15e6) return err("\u5355\u4EFD\u6570\u636E\u6700\u5927 15MB");
        const id = Date.now().toString(36);
        await kvPut("bk:" + s.uid + ":" + id, { name: String(name || "backup"), ts: nowSec(), data }, { expirationTtl: BACKUP_TTL });
        return ok({ ok: true, id, expireInDays: 60 });
      }
      if (p === "/api/data/list" && m === "GET") {
        const s = await kvGet("s:" + (request.headers.get("authorization") || "").replace(/^Bearer\s+/i, ""));
        if (!s) return err("\u672A\u767B\u5F55", 401);
        const items = [];
        for (const k of (await kvList("bk:" + s.uid + ":")).keys) {
          const v = await kvGet(k.name);
          if (v) items.push({ id: k.name.split(":").pop(), name: v.name, ts: v.ts, size: (v.data || "").length });
        }
        items.sort((a, b) => b.ts - a.ts);
        return ok({ ok: true, items });
      }
      if (p === "/api/data/get" && m === "POST") {
        const s = await kvGet("s:" + (request.headers.get("authorization") || "").replace(/^Bearer\s+/i, ""));
        if (!s) return err("\u672A\u767B\u5F55", 401);
        const { id } = await readJson(request);
        const v = await kvGet("bk:" + s.uid + ":" + id);
        if (!v) return err("\u5907\u4EFD\u4E0D\u5B58\u5728", 404);
        const ptr = parsePointer(v.data);
        if (ptr) {
          const rec = await kvGet("stor:" + ptr.storage);
          const cfg = rec ? await storageCfg(rec) : null;
          if (!cfg) return err("\u51B7\u5B58\u50A8\u4E0D\u53EF\u7528", 502);
          const get = await s3Request(cfg, "GET", ptr.key, null).catch(() => null);
          if (!get || !get.ok) return err("\u51B7\u5B58\u50A8\u53D6\u56DE\u5931\u8D25", 502);
          return ok({ ok: true, name: v.name, ts: v.ts, data: await get.text() });
        }
        return ok({ ok: true, name: v.name, ts: v.ts, data: v.data });
      }
      if (p === "/api/data/delete" && m === "POST") {
        const s = await kvGet("s:" + (request.headers.get("authorization") || "").replace(/^Bearer\s+/i, ""));
        if (!s) return err("\u672A\u767B\u5F55", 401);
        const { id } = await readJson(request);
        await KV.delete("bk:" + s.uid + ":" + id);
        return ok({ ok: true });
      }
      if (p === "/api/cache/get" && m === "GET") {
        const s = await kvGet("s:" + (request.headers.get("authorization") || "").replace(/^Bearer\s+/i, ""));
        if (!s) return err("\u672A\u767B\u5F55", 401);
        const type = String(url.searchParams.get("type") || "summary");
        const k = String(url.searchParams.get("k") || "");
        if (!/^[A-Za-z0-9:_-]{3,120}$/.test(k)) return err("\u7F13\u5B58 key \u4E0D\u5408\u6CD5");
        // v3.6.3: summary 不再云端存储。旧客户端仍会来读，统一回「未命中」而不是报错，
        // 这样老版本不会因为 400 而中断总结流程，只是每次都重新生成。
        if (type === "summary") return ok({ ok: true, hit: false, content: "", type, k, disabled: true });
        if (!["asr", "translate", "quiz"].includes(type)) return err("\u4E0D\u652F\u6301\u7684\u7C7B\u578B");
        const v = await KV.get("ac:" + type + ":" + k);
        return ok({ ok: true, hit: !!v, content: v || "", type, k });
      }
      if (p === "/api/cache/put" && m === "POST") {
        const s = await kvGet("s:" + (request.headers.get("authorization") || "").replace(/^Bearer\s+/i, ""));
        if (!s) return err("\u672A\u767B\u5F55", 401);
        const b = await readJson(request);
        const type = String(b.type || "summary");
        const k = String(b.k || "");
        const content = String(b.content || "");
        if (!/^[A-Za-z0-9:_-]{3,120}$/.test(k)) return err("\u7F13\u5B58 key \u4E0D\u5408\u6CD5");
        // v3.6.3: summary 不再云端存储。旧客户端的写入直接丢弃并返回成功，避免老版本反复重试。
        if (type === "summary") return ok({ ok: true, type, k, size: 0, disabled: true });
        if (!["asr", "translate", "quiz"].includes(type)) return err("\u4E0D\u652F\u6301\u7684\u7C7B\u578B");
        if (!content.trim()) return err("\u5185\u5BB9\u4E3A\u7A7A");
        if (content.length > 512e3) return err("\u7F13\u5B58\u5185\u5BB9\u8FC7\u5927");
        await KV.put("ac:" + type + ":" + k, content, { expirationTtl: 180 * 86400 });
        return ok({ ok: true, type, k, size: content.length });
      }
      if (p === "/api/file/upload" && m === "POST") {
        const s = await kvGet("s:" + (request.headers.get("authorization") || "").replace(/^Bearer\s+/i, ""));
        if (!s) return err("\u672A\u767B\u5F55", 401);
        const b = await readJson(request);
        if (!b.dataB64) return err("\u7F3A\u5C11 dataB64");
        let bin;
        try {
          bin = b64u.d(b.dataB64);
        } catch {
          return err("dataB64 \u975E\u6CD5");
        }
        if (bin.length > 12 * 1024 * 1024) return err("\u5355\u6587\u4EF6\u6700\u5927 12MB");
        const id = Date.now().toString(36) + Math.random().toString(36).slice(2, 6);
        const kind = String(b.kind || "file");
        const name = String(b.name || "file-" + id);
        let target = null;
        for (const k of (await kvList("stor:")).keys) {
          const v = await kvGet(k.name);
          if (v && v.enabled && (v.useFor === "any" || v.useFor === kind)) {
            target = v;
            break;
          }
        }
        if (target) {
          const cfg = await storageCfg(target);
          if (cfg) {
            const key = "bililite/" + kind + "/" + s.uid + "/" + id + "/" + name;
            const put = await s3Request(cfg, "PUT", key, bin).catch(() => null);
            if (put && put.ok) {
              await kvPut("file:" + s.uid + ":" + id, { id, name, kind, size: bin.length, where: "s3", storageId: target.id, storageName: target.name, key, ts: nowSec() });
              return ok({ ok: true, id, where: "s3", size: bin.length });
            }
          }
        }
        await KV.put("fb:" + s.uid + ":" + id, bin);
        await kvPut("file:" + s.uid + ":" + id, { id, name, kind, size: bin.length, where: "kv", ts: nowSec() });
        return ok({ ok: true, id, where: "kv", size: bin.length });
      }
      if (p === "/api/file/list" && m === "GET") {
        const s = await kvGet("s:" + (request.headers.get("authorization") || "").replace(/^Bearer\s+/i, ""));
        if (!s) return err("\u672A\u767B\u5F55", 401);
        const items = [];
        for (const k of (await kvList("file:" + s.uid + ":")).keys) {
          const v = await kvGet(k.name);
          if (v) items.push({ id: v.id, name: v.name, kind: v.kind, size: v.size, where: v.where, ts: v.ts });
        }
        items.sort((a, b) => b.ts - a.ts);
        return ok({ ok: true, items });
      }
      if (p === "/api/file/get" && m === "POST") {
        const s = await kvGet("s:" + (request.headers.get("authorization") || "").replace(/^Bearer\s+/i, ""));
        if (!s) return err("\u672A\u767B\u5F55", 401);
        const { id } = await readJson(request);
        const v = await kvGet("file:" + s.uid + ":" + id);
        if (!v) return err("\u6587\u4EF6\u4E0D\u5B58\u5728", 404);
        let bin;
        if (v.where === "s3") {
          const rec = await kvGet("stor:" + v.storageId);
          const cfg = rec ? await storageCfg(rec) : null;
          if (!cfg) return err("\u5BF9\u8C61\u5B58\u50A8\u914D\u7F6E\u4E0D\u53EF\u7528", 500);
          const get = await s3Request(cfg, "GET", v.key, null).catch(() => null);
          if (!get || !get.ok) return err("\u5BF9\u8C61\u5B58\u50A8\u53D6\u56DE\u5931\u8D25", 502);
          bin = new Uint8Array(await get.arrayBuffer());
        } else {
          bin = await readBlob("fb:" + s.uid + ":" + id);
          if (!bin) return err("\u6587\u4EF6\u5185\u5BB9\u4E22\u5931\u6216\u51B7\u5B58\u50A8\u4E0D\u53EF\u7528", 404);
        }
        if (url.searchParams.get("raw") === "1") {
          return new Response(bin, { headers: { "content-type": "application/octet-stream", "x-file-name": encodeURIComponent(v.name) } });
        }
        return ok({ ok: true, id, name: v.name, size: bin.length, dataB64: b64u.e(bin) });
      }
      if (p === "/api/file/delete" && m === "POST") {
        const s = await kvGet("s:" + (request.headers.get("authorization") || "").replace(/^Bearer\s+/i, ""));
        if (!s) return err("\u672A\u767B\u5F55", 401);
        const { id } = await readJson(request);
        const v = await kvGet("file:" + s.uid + ":" + id);
        if (v) {
          if (v.where === "s3") {
            const rec = await kvGet("stor:" + v.storageId);
            const cfg = rec ? await storageCfg(rec) : null;
            if (cfg) await s3Request(cfg, "DELETE", v.key, null).catch(() => null);
          } else await KV.delete("fb:" + s.uid + ":" + id);
          await KV.delete("file:" + s.uid + ":" + id);
        }
        return ok({ ok: true });
      }
      if (p.startsWith("/api/admin/")) {
        const t = request.headers.get("x-admin-token") || "";
        if (!t || t !== await secret("admin")) return err("\u7BA1\u7406 Token \u9519\u8BEF", 401);
        const seg = p.split("/").filter(Boolean);
        const what = seg[2];
        if (what === "overview") {
          let users = 0, totalCredits = 0;
          for (const k of (await kvList("u:")).keys) users++;
          for (const k of (await kvList("c:")).keys) {
            const st = await kvGet(k.name);
            if (st) totalCredits += balanceMilli(st);
          }
          let betaUsers = 0;
          for (const k of (await kvList("user:")).keys) {
            const prof = await kvGet(k.name);
            if (prof && prof.beta === true) betaUsers++;
          }
          const latest = {};
          for (const pf of PLATFORMS) for (const ch of CHANNELS) latest[pf + ":" + ch] = await KV.get(latestKey(pf, ch));
          return ok({ ok: true, users, betaUsers, totalCredits: totalCredits / 1e3, latestRelease: await KV.get("rel:latest"), latest });
        }
        if (what === "models") {
          if (m === "GET") {
            const items = [];
            for (const k of (await kvList("model:")).keys) {
              const v = await kvGet(k.name);
              if (v) items.push(v);
            }
            return ok({ ok: true, items });
          }
          if (m === "POST") {
            const b = await readJson(request);
            const id = b.id || "m" + Date.now().toString(36);
            await kvPut("model:" + id, { id, name: b.name || id, baseUrl: b.baseUrl || "", modelName: b.modelName || "", multiplier: Number(b.multiplier || 1), label: b.label || "", enabled: b.enabled !== false });
            return ok({ ok: true, id });
          }
          if (m === "DELETE") {
            await KV.delete("model:" + url.searchParams.get("id"));
            return ok({ ok: true });
          }
        }
        if (what === "keys") {
          if (m === "GET") {
            const items = [];
            for (const k of (await kvList("key:")).keys) {
              const v = await kvGet(k.name);
              if (v) items.push({ id: v.id, modelId: v.modelId, name: v.name, weight: v.weight, enabled: v.enabled });
            }
            return ok({ ok: true, items });
          }
          if (m === "POST") {
            const b = await readJson(request);
            const id = b.id || "k" + Date.now().toString(36);
            const rec = { id, modelId: b.modelId, name: b.name || id, weight: Number(b.weight || 1), enabled: b.enabled !== false };
            if (b.apiKey) {
              const ek = await encKeyBytes();
              if (!ek) return err("\u672A\u914D\u7F6E ENC_KEY", 500);
              rec.enc = await encrypt(ek, b.apiKey);
            } else {
              const old = await kvGet("key:" + id);
              if (old) rec.enc = old.enc;
            }
            await kvPut("key:" + id, rec);
            return ok({ ok: true, id });
          }
          if (m === "DELETE") {
            await KV.delete("key:" + url.searchParams.get("id"));
            return ok({ ok: true });
          }
        }
        if (what === "features") {
          if (m === "GET") {
            const items = [];
            for (const k of (await kvList("feat:")).keys) items.push({ feature: k.name.slice(5), ...await kvGet(k.name) });
            return ok({ ok: true, items });
          }
          if (m === "POST") {
            const b = await readJson(request);
            await kvPut("feat:" + b.feature, { defaultModelId: b.defaultModelId || "" });
            return ok({ ok: true });
          }
        }
        if (what === "releases") {
          if (m === "GET") {
            const items = [];
            for (const k of (await kvList("rel:")).keys) {
              const info = parseRelKey(k.name);
              if (!info) continue;
              const v = await kvGet(k.name);
              if (v) items.push({ ...v, platform: info.platform, channel: normChannel(v.channel), legacy: !!info.legacy });
            }
            items.sort((a, b) => (a.platform === b.platform ? b.vc - a.vc : a.platform < b.platform ? -1 : 1));
            const latest = {};
            for (const pf of PLATFORMS) for (const ch of CHANNELS) latest[pf + ":" + ch] = await KV.get(latestKey(pf, ch));
            return ok({ ok: true, items, latest, next: { android: await nextVersionCode("android"), ios: await nextVersionCode("ios") } });
          }
          if (m === "POST") {
            const b = await readJson(request);
            const platform = normPlatform(b.platform);
            const channel = normChannel(b.channel);
            // v3.6.3: 不再强制管理员填 versionCode；缺省时自动取该平台下一个可用号。
            let vc = Number(b.vc);
            if (!Number.isInteger(vc) || vc <= 0) vc = await nextVersionCode(platform);
            let chunks = Number(b.chunks || 0);
            if (!Number.isInteger(chunks) || chunks < 0) return err("chunks \u975E\u6CD5");
            if (chunks > APK_MAX_CHUNKS) return err("\u5206\u5757\u6570\u91CF\u8FC7\u591A\uFF08\u4E0A\u9650 " + APK_MAX_CHUNKS + "\uFF09");
            let size = Number(b.size || 0);
            if (!isFinite(size) || size < 0) size = 0;
            let minVc = Number(b.minVc || 1);
            if (!isFinite(minVc)) minVc = 1;
            const prefix = pkgChunkPrefix(platform, vc);
            const existing = await kvList(prefix);
            if (chunks > 0) {
              // 发布前校验 0..chunks-1 全在，避免写入一条指向缺失分块的「空壳版本」
              const have = new Set(existing.keys.map((k) => k.name));
              const missing = [];
              for (let i = 0; i < chunks; i++) {
                if (!have.has(prefix + i)) missing.push(i);
              }
              if (missing.length) {
                return err("\u5B89\u88C5\u5308\u5206\u5757\u4E0D\u5B8C\u6574\uFF0C\u7F3A\u5C11\u5206\u5757 " + missing.slice(0, 5).join(", ") + (missing.length > 5 ? " \u7B49" : ""), 400);
              }
            }
            // 清理越界/旧包多出来的分块（重新发布同一 vc、新包更小时会留下残留）
            let cleaned = 0;
            for (const k of existing.keys) {
              const p = parsePkgChunkName(k.name);
              if (p && p.platform === platform && p.vc === vc && p.index >= chunks) {
                await deleteStoredBlob(k.name);
                cleaned++;
              }
            }
            await kvPut(relKey(platform, vc), {
              vc, platform, channel,
              name: b.name || String(vc),
              notes: b.notes || "",
              minVc,
              fileName: String(b.fileName || "").slice(0, 200),
              size, chunks,
              sha256: b.sha256 || "",
              ts: nowSec()
            });
            const latest = await refreshLatestRelease(platform, channel);
            return ok({ ok: true, vc, platform, channel, latest, cleaned });
          }
          if (m === "DELETE") {
            const vc = Number(url.searchParams.get("vc") || 0);
            if (!Number.isInteger(vc) || vc <= 0) return err("vc \u975E\u6CD5");
            const platform = normPlatform(url.searchParams.get("platform"));
            const existed = !!(await readRelease(platform, vc));
            await KV.delete(relKey(platform, vc));
            if (platform === "android") await KV.delete("rel:" + vc);
            // v3.5.1 fix: 原来只删 apk:<vc>:0；>20MB 的包有多块，1..n 永远残留。
            // 现在按平台前缀删光所有分块（含越界残留），冷存 stamp 也一并删。
            const removed = await deleteReleaseChunks(platform, vc);
            const latest = await refreshLatestRelease(platform);
            return ok({ ok: true, removedChunks: removed, existed, platform, latest });
          }
        }
        if (what === "apk" || what === "pkg") {
          if (m === "POST") {
            const b = await readJson(request);
            const platform = normPlatform(b.platform);
            const vc = Number(b.vc), idx = Number(b.index);
            if (!Number.isInteger(vc) || vc <= 0) return err("vc \u975E\u6CD5");
            if (!Number.isInteger(idx) || idx < 0 || idx >= APK_MAX_CHUNKS) return err("\u5206\u5757\u5E8F\u53F7\u975E\u6CD5");
            if (typeof b.dataB64 !== "string" || !b.dataB64) return err("\u7F3A\u5C11 dataB64");
            if (b.dataB64.length > Math.ceil(APK_CHUNK_BYTES / 3) * 4 + 16) return err("\u5355\u5757\u8FC7\u5927", 413);
            let bytes;
            try {
              bytes = b64u.d(b.dataB64);
            } catch {
              return err("dataB64 \u975E\u6CD5");
            }
            if (!bytes.length) return err("\u7A7A\u5206\u5757");
            if (bytes.length > APK_CHUNK_BYTES) return err("\u5355\u5757\u8FC7\u5927\uFF08\u4E0A\u9650 20MB\uFF09", 413);
            const key = pkgChunkPrefix(platform, vc) + idx;
            // 覆盖前先清掉旧值（如果已冷存分发，连旧 S3 对象一起删，避免产生孤儿对象）
            await deleteStoredBlob(key);
            await KV.put(key, bytes, { metadata: { ts: nowSec(), platform, vc, index: idx } });
            return ok({ ok: true, platform, vc, index: idx, size: bytes.length });
          }
          if (m === "DELETE") {
            const vc = Number(url.searchParams.get("vc") || 0);
            if (!Number.isInteger(vc) || vc <= 0) return err("vc \u975E\u6CD5");
            const platform = normPlatform(url.searchParams.get("platform"));
            const all = url.searchParams.get("all") === "1";
            const rel = await readRelease(platform, vc);
            let removed = 0;
            for (const k of (await kvList(pkgChunkPrefix(platform, vc))).keys) {
              const p = parsePkgChunkName(k.name);
              if (!p || p.platform !== platform || p.vc !== vc) continue;
              // all=1 清该版本全部分块；默认只清无归属/越界分块，避免误删正发布版本的正常分块
              if (!all && rel && p.index < (Number(rel.chunks) || 0)) continue;
              await deleteStoredBlob(k.name);
              removed++;
            }
            return ok({ ok: true, removed, platform });
          }
        }
        if (what === "users") {
          if (m === "GET") {
            const items = [];
            for (const k of (await kvList("c:")).keys) {
              const st = await kvGet(k.name);
              if (!st) continue;
              const uid = k.name.slice(2);
              const prof = await kvGet("user:" + uid) || {};
              items.push({ uid, name: prof.name || "", mid: prof.mid || "", credits: balanceMilli(st) / 1e3, streak: st.streak, lastCheck: st.lastCheck, tier: tierName(prof.tier), beta: prof.beta === true, betaAt: Number(prof.betaAt) || 0, lastSeen: Number(prof.lastSeen) || 0 });
            }
            return ok({ ok: true, items });
          }
          if (m === "POST") {
            const b = await readJson(request);
            if (typeof b.tier === "string") {
              const t = b.tier.trim().toLowerCase();
              if (!TIER_TABLE[t]) return err("\u672A\u77E5\u6863\u4F4D\uFF08\u53EA\u652F\u6301 free / plus / pro\uFF09");
              const prof = await kvGet("user:" + b.uid) || { uid: String(b.uid) };
              prof.tier = t;
              await kvPut("user:" + b.uid, prof);
              return ok({ ok: true, tier: t });
            }
            if (typeof b.name === "string") {
              const prof = await kvGet("user:" + b.uid) || { uid: String(b.uid) };
              prof.name = b.name.trim().slice(0, 64);
              await kvPut("user:" + b.uid, prof);
              return ok({ ok: true, message: "\u5907\u6CE8\u5DF2\u66F4\u65B0" });
            }
            if (typeof b.beta === "boolean") {
              const prof = await kvGet("user:" + b.uid) || { uid: String(b.uid) };
              prof.beta = b.beta;
              prof.betaAt = b.beta ? nowSec() : 0;
              await kvPut("user:" + b.uid, prof);
              return ok({ ok: true, beta: prof.beta });
            }
            const st = await creditState(b.uid);
            const amt = Math.round(Number(b.credits || 0) * 1e3);
            if (amt >= 0) grant(st, amt, b.reason || "admin");
            else deduct(st, -amt, b.reason || "admin_deduct");
            await kvPut("c:" + b.uid, st);
            return ok({ ok: true, credits: Math.round(balanceMilli(st) / 10) / 100 });
          }
        }
        if (what === "secrets" && m === "POST") {
          const b = await readJson(request);
          if (b.adminToken) await kvPut("secret:admin", String(b.adminToken));
          if (b.uidSalt) await kvPut("secret:salt", String(b.uidSalt));
          if (b.encKey) await kvPut("secret:enc", String(b.encKey));
          return ok({ ok: true });
        }
        if (what === "storages") {
          if (m === "GET") {
            const items = [];
            for (const k of (await kvList("stor:")).keys) {
              const v = await kvGet(k.name);
              if (v) items.push({ id: v.id, name: v.name, endpoint: v.endpoint, region: v.region, bucket: v.bucket, pathStyle: !!v.pathStyle, useFor: v.useFor, enabled: v.enabled, ts: v.ts });
            }
            return ok({ ok: true, items });
          }
          if (m === "POST") {
            const b = await readJson(request);
            const id = b.id || "s" + Date.now().toString(36);
            const old = await kvGet("stor:" + id);
            const rec = {
              id,
              name: b.name || id,
              endpoint: String(b.endpoint || "").replace(/\/$/, ""),
              region: String(b.region || "auto"),
              bucket: String(b.bucket || ""),
              pathStyle: !!b.pathStyle,
              useFor: String(b.useFor || "any"),
              enabled: b.enabled !== false,
              ts: nowSec()
            };
            const ek = await encKeyBytes();
            if (!ek) return err("\u672A\u914D\u7F6E ENC_KEY", 500);
            if (b.accessKeyId && b.secretAccessKey) {
              rec.encAk = await encrypt(ek, String(b.accessKeyId));
              rec.encSk = await encrypt(ek, String(b.secretAccessKey));
            } else if (old) {
              rec.encAk = old.encAk;
              rec.encSk = old.encSk;
            } else return err("\u7F3A\u5C11 accessKeyId / secretAccessKey");
            await kvPut("stor:" + id, rec);
            return ok({ ok: true, id });
          }
          if (m === "DELETE") {
            await KV.delete("stor:" + url.searchParams.get("id"));
            return ok({ ok: true });
          }
        }
        if (what === "storage-test" && m === "POST") {
          const b = await readJson(request);
          let cfg;
          if (b.id) {
            const rec = await kvGet("stor:" + b.id);
            cfg = rec ? await storageCfg(rec) : null;
          } else {
            const ek = await encKeyBytes();
            cfg = { endpoint: String(b.endpoint || "").replace(/\/$/, ""), region: b.region || "auto", bucket: b.bucket, pathStyle: !!b.pathStyle, accessKeyId: b.accessKeyId, secretAccessKey: b.secretAccessKey };
            if (!ek) return err("\u672A\u914D\u7F6E ENC_KEY", 500);
          }
          if (!cfg) return err("\u5B58\u50A8\u914D\u7F6E\u4E0D\u53EF\u7528");
          const probeKey = "bililite/selftest/" + Date.now().toString(36) + ".txt";
          const put = await s3Request(cfg, "PUT", probeKey, enc.encode("ok")).catch((e) => ({ ok: false, status: "ERR " + e.message }));
          if (!put.ok) return err("\u5199\u5165\u6D4B\u8BD5\u5931\u8D25\uFF08\u68C0\u67E5 Endpoint/Bucket/\u5BC6\u94A5/\u7F51\u7EDC\uFF09: HTTP " + put.status, 502);
          const get = await s3Request(cfg, "GET", probeKey, null).catch(() => null);
          const readOk = !!(get && get.ok && await get.text().catch(() => "") === "ok");
          await s3Request(cfg, "DELETE", probeKey, null).catch(() => null);
          return ok({ ok: true, write: true, read: readOk, message: readOk ? "\u5B58\u50A8\u8FDE\u901A\u6B63\u5E38" : "\u5199\u5165\u6210\u529F\u4F46\u8BFB\u56DE\u4E0D\u4E00\u81F4" });
        }
        if (what === "dispatch" && m === "POST") {
          const b = await readJson(request);
          const target = String(b.target || "");
          if (!/^(file|bk|apk):[A-Za-z0-9_:-]{3,80}$/.test(target)) return err("target \u4E0D\u5408\u6CD5");
          const storageId = String(b.storageId || (await KV.get("conf:dispatch", "json"))?.storageId || "");
          if (!storageId) return err("\u672A\u6307\u5B9A\u5BF9\u8C61\u5B58\u50A8");
          const s3key = "bililite/cold/" + target.replace(/:/g, "_") + "_" + Date.now().toString(36);
          if (target.startsWith("bk:")) {
            const rec = await kvGet(target);
            if (!rec) return err("\u5907\u4EFD\u4E0D\u5B58\u5728", 404);
            if (parsePointer(rec.data)) return err("\u5DF2\u5206\u53D1\u8FC7", 409);
            const rec2 = await kvGet("stor:" + storageId);
            const cfg = rec2 ? await storageCfg(rec2) : null;
            if (!cfg) return err("\u5B58\u50A8\u914D\u7F6E\u4E0D\u53EF\u7528");
            const put = await s3Request(cfg, "PUT", s3key, enc.encode(String(rec.data || ""))).catch(() => null);
            if (!put || !put.ok) return err("\u8F6C\u5B58\u5931\u8D25 HTTP " + (put ? put.status : "ERR"), 502);
            const sha = await sha256hex(enc.encode(String(rec.data || "")));
            rec.data = makePointer(storageId, s3key, String(rec.data || "").length, sha);
            await kvPut(target, rec);
            return ok({ ok: true, target, key: s3key });
          }
          const r = await dispatchBlob(target, storageId, s3key);
          if (!r.ok) return err("\u5206\u53D1\u5931\u8D25: " + r.reason, 502);
          if (target.startsWith("file:")) {
            const rec = await kvGet(target);
            if (rec) {
              rec.where = "ptr";
              rec.storageId = storageId;
              rec.key = s3key;
              await kvPut(target, rec);
            }
          }
          return ok({ ok: true, target, key: s3key, size: r.size });
        }
        if (what === "restore" && m === "POST") {
          const b = await readJson(request);
          const target = String(b.target || "");
          if (!/^(file|bk|apk):[A-Za-z0-9_:-]{3,80}$/.test(target)) return err("target \u4E0D\u5408\u6CD5");
          if (target.startsWith("bk:")) {
            const rec = await kvGet(target);
            if (!rec) return err("\u5907\u4EFD\u4E0D\u5B58\u5728", 404);
            const ptr = parsePointer(rec.data);
            if (!ptr) return err("\u4E0D\u5728\u51B7\u5B58\u50A8", 409);
            const rec2 = await kvGet("stor:" + ptr.storage);
            const cfg = rec2 ? await storageCfg(rec2) : null;
            if (!cfg) return err("\u5B58\u50A8\u914D\u7F6E\u4E0D\u53EF\u7528");
            const get = await s3Request(cfg, "GET", ptr.key, null).catch(() => null);
            if (!get || !get.ok) return err("\u53D6\u56DE\u5931\u8D25", 502);
            rec.data = await get.text();
            await kvPut(target, rec);
            return ok({ ok: true, target, restored: true });
          }
          const r = await restoreBlob(target);
          if (!r.ok) return err("\u56DE\u70ED\u5931\u8D25: " + r.reason, 502);
          if (target.startsWith("file:")) {
            const rec = await kvGet(target);
            if (rec) {
              rec.where = "kv";
              delete rec.storageId;
              delete rec.key;
              await kvPut(target, rec);
            }
          }
          return ok({ ok: true, target, restored: true });
        }
        if (what === "dispatch-rules") {
          if (m === "GET") return ok({ ok: true, rules: await kvGet("conf:dispatch") || { enabled: false, kinds: "file", minSizeKB: 256, minAgeDays: 3, storageId: "" } });
          if (m === "POST") {
            const b = await readJson(request);
            await kvPut("conf:dispatch", {
              enabled: !!b.enabled,
              kinds: String(b.kinds || "file"),
              // 逗号分隔：file,bk,apk
              minSizeKB: Number(b.minSizeKB || 256),
              // 小于该体积不分发
              minAgeDays: Number(b.minAgeDays || 3),
              // 上传后满 N 天才分发
              storageId: String(b.storageId || "")
            });
            return ok({ ok: true });
          }
        }
        if (what === "files" && m === "GET") {
          const items = [];
          for (const k of (await kvList("file:")).keys) {
            const v = await kvGet(k.name);
            if (v) items.push({ ...v, uid: k.name.split(":")[1] });
          }
          items.sort((a, b) => b.ts - a.ts);
          return ok({ ok: true, items: items.slice(0, 200) });
        }
        return err("\u672A\u77E5\u7BA1\u7406\u7AEF\u70B9", 404);
      }
      return err("not found", 404);
    } catch (e) {
      return err("server error: " + (e && e.message), 500);
    }
  },
  // ================= 定时任务 =================
  async scheduled(event, env) {
    KV = env.KV;
    const d = /* @__PURE__ */ new Date();
    if (d.getUTCDate() === 1 && d.getUTCHours() === 16) {
      const month = dayStr().slice(0, 7);
      for (const k of (await kvList("c:")).keys) {
        const st = await kvGet(k.name);
        if (!st || st.lastMonthly === month) continue;
        const prof = await kvGet("user:" + k.name.slice(2)) || {};
        // v3.5.1: 每月基础积分按档位发放（free 50 / plus 150 / pro 250）
        grant(st, tierConfig(prof.tier).monthly, "monthly_base");
        st.lastMonthly = month;
        await kvPut(k.name, st);
      }
    }
    const t = nowSec();
    for (const k of (await kvList("c:")).keys) {
      const st = await kvGet(k.name);
      if (!st) continue;
      let changed = false;
      const grants = Array.isArray(st.grants) ? st.grants : [];
      // 过期积分直接清掉（旧逻辑保留 g.amt > g.spent 的过期项，长期堆积无用数据，余额又不会算它）
      const kept = grants.filter((g) => g.exp > t);
      if (kept.length !== grants.length) { st.grants = kept; changed = true; }
      if (Array.isArray(st.spend)) {
        const sp = st.spend.filter((x) => x && x.ts > t - 8 * 86400);
        if (sp.length !== st.spend.length) { st.spend = sp; changed = true; }
      }
      if (changed) await kvPut(k.name, st);
    }
    try {
      const rules = await kvGet("conf:dispatch");
      if (rules && rules.enabled && rules.storageId) {
        const kinds = String(rules.kinds || "").split(",").map((x) => x.trim()).filter(Boolean);
        const minSize = Number(rules.minSizeKB || 256) * 1024;
        const minAge = Number(rules.minAgeDays || 3) * 86400;
        let budget = 30;
        if (kinds.includes("file")) {
          for (const k of (await kvList("file:")).keys) {
            if (budget <= 0) break;
            const v = await kvGet(k.name);
            if (!v || v.where !== "kv" || (v.size || 0) < minSize || t - (v.ts || 0) < minAge) continue;
            const s3key = "bililite/cold/" + k.name.replace(/:/g, "_") + "_" + Date.now().toString(36);
            const r = await dispatchBlob("fb:" + k.name.slice(5), rules.storageId, s3key);
            if (r.ok) {
              v.where = "ptr";
              v.storageId = rules.storageId;
              v.key = s3key;
              await kvPut(k.name, v);
              budget--;
            }
          }
        }
        if (kinds.includes("bk")) {
          for (const k of (await kvList("bk:")).keys) {
            if (budget <= 0) break;
            const rec = await kvGet(k.name);
            if (!rec || parsePointer(rec.data)) continue;
            const data = String(rec.data || "");
            if (data.length < minSize || t - (rec.ts || 0) < minAge) continue;
            const rec2 = await kvGet("stor:" + rules.storageId);
            const cfg = rec2 ? await storageCfg(rec2) : null;
            if (!cfg) break;
            const s3key = "bililite/cold/" + k.name.replace(/:/g, "_") + "_" + Date.now().toString(36);
            const put = await s3Request(cfg, "PUT", s3key, enc.encode(data)).catch(() => null);
            if (put && put.ok) {
              rec.data = makePointer(rules.storageId, s3key, data.length, await sha256hex(enc.encode(data)));
              await kvPut(k.name, rec);
              budget--;
            }
          }
        }
        if (kinds.includes("apk") || kinds.includes("pkg")) {
          for (const k of (await kvList("rel:")).keys) {
            if (budget <= 0) break;
            const info = parseRelKey(k.name);
            if (!info) continue;
            const rel = await kvGet(k.name);
            if (!rel || !rel.chunks) continue;
            if (t - (rel.ts || 0) < minAge) continue;
            for (let i = 0; i < rel.chunks; i++) {
              if (budget <= 0) break;
              // 老数据（rel:<vc>）的分块仍在 apk: 前缀下，新数据在 pkg:<platform>:<vc>:
              const slot = info.legacy ? "apk:" + rel.vc + ":" + i : pkgChunkPrefix(info.platform, rel.vc) + i;
              const s3key = "bililite/cold/" + slot.replace(/:/g, "_") + "_" + Date.now().toString(36);
              const r = await dispatchBlob(slot, rules.storageId, s3key);
              if (r.ok) budget--;
            }
          }
        }
      }
    } catch (e) {
    }
    // v3.5.1: 清理孤儿/越界 APK 分块。
    // 场景：上传中途失败、旧版删除只删了第 0 块、重新发布更小的包……这些块没有 rel 记录或 index >= rel.chunks，
    // 永远不会被读取，只会占 KV。有 metadata.ts 的给 1 小时宽限，避免打断正在进行的上传。
    try {
      let budget = 50;
      const relCache = /* @__PURE__ */ new Map();
      const seen = new Set();
      for (const prefix of ["pkg:", "apk:"]) {
        for (const k of (await kvList(prefix)).keys) {
          if (budget <= 0) break;
          if (seen.has(k.name)) continue;
          seen.add(k.name);
          const info = parsePkgChunkName(k.name);
          if (!info) continue;
          const cacheKey = info.platform + ":" + info.vc;
          let rel = relCache.get(cacheKey);
          if (rel === undefined) {
            rel = await readRelease(info.platform, info.vc);
            relCache.set(cacheKey, rel);
          }
          if (rel && info.index < (Number(rel.chunks) || 0)) continue;
          const metaTs = Number(k.metadata && k.metadata.ts) || 0;
          if (metaTs && t - metaTs < 3600) continue;
          await deleteStoredBlob(k.name);
          budget--;
        }
      }
    } catch (e) {
    }
    // v3.6.3: 服务端不再存储视频总结。历史遗留的 ac:summary:* 每天清一批，直至清空。
    try {
      let budget = 200;
      for (const k of (await kvList("ac:summary:")).keys) {
        if (budget <= 0) break;
        await KV.delete(k.name);
        budget--;
      }
    } catch (e) {
    }
  }
};
export {
  worker_default as default
};
//# sourceMappingURL=worker.js.map
