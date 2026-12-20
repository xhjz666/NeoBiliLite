// NeoBiliLite v3.5.2 特色功能宣传图 —— 纯 HTML Canvas 绘制，无外部依赖
const FONT = '"Noto Sans CJK SC","Noto Sans SC","PingFang SC","Microsoft YaHei",system-ui,sans-serif';

function rr(ctx, x, y, w, h, r) {
  const rad = Math.min(r, w / 2, h / 2);
  ctx.beginPath();
  ctx.moveTo(x + rad, y);
  ctx.arcTo(x + w, y, x + w, y + h, rad);
  ctx.arcTo(x + w, y + h, x, y + h, rad);
  ctx.arcTo(x, y + h, x, y, rad);
  ctx.arcTo(x, y, x + w, y, rad);
  ctx.closePath();
}

function text(ctx, str, x, y, opts = {}) {
  const { size = 28, weight = 500, color = '#fff', align = 'left', baseline = 'alphabetic', maxWidth } = opts;
  ctx.save();
  ctx.font = `${weight} ${size}px ${FONT}`;
  ctx.fillStyle = color;
  ctx.textAlign = align;
  ctx.textBaseline = baseline;
  if (maxWidth) ctx.fillText(str, x, y, maxWidth); else ctx.fillText(str, x, y);
  ctx.restore();
}

function fitText(ctx, str, x, y, maxWidth, size, weight, color, align = 'left') {
  let s = size;
  ctx.save();
  while (s > 10) {
    ctx.font = `${weight} ${s}px ${FONT}`;
    if (ctx.measureText(str).width <= maxWidth) break;
    s -= 1;
  }
  ctx.fillStyle = color;
  ctx.textAlign = align;
  ctx.textBaseline = 'alphabetic';
  ctx.fillText(str, x, y);
  ctx.restore();
}

function dot(x, y, r, color) {
  const c = document.createElement('canvas'); return { x, y, r, color };
}

function glow(ctx, x, y, r, color, alpha) {
  const g = ctx.createRadialGradient(x, y, 0, x, y, r);
  g.addColorStop(0, color);
  g.addColorStop(1, 'rgba(0,0,0,0)');
  ctx.save();
  ctx.globalAlpha = alpha;
  ctx.fillStyle = g;
  ctx.fillRect(x - r, y - r, r * 2, r * 2);
  ctx.restore();
}

function pill(ctx, x, y, w, h, fill, stroke, lw = 1.5) {
  rr(ctx, x, y, w, h, h / 2);
  if (fill) { ctx.fillStyle = fill; ctx.fill(); }
  if (stroke) { ctx.strokeStyle = stroke; ctx.lineWidth = lw; ctx.stroke(); }
}

/* ------------------------- minimalist tab icons ------------------------- */
function icon(ctx, kind, cx, cy, s, color, lw = 2.6) {
  ctx.save();
  ctx.translate(cx, cy);
  ctx.scale(s / 24, s / 24);
  ctx.strokeStyle = color;
  ctx.fillStyle = color;
  ctx.lineWidth = lw * 24 / s;
  ctx.lineCap = 'round';
  ctx.lineJoin = 'round';
  const p = new Path2D();
  if (kind === 'home') {
    p.moveTo(-10, -1); p.lineTo(0, -10); p.lineTo(10, -1);
    p.moveTo(-7.5, -1.5); p.lineTo(-7.5, 9); p.lineTo(-2.5, 9); p.lineTo(-2.5, 2.5);
    p.lineTo(2.5, 2.5); p.lineTo(2.5, 9); p.lineTo(7.5, 9); p.lineTo(7.5, -1.5);
  } else if (kind === 'photo') {
    p.moveTo(-9, -7); p.lineTo(9, -7); p.quadraticCurveTo(11, -7, 11, -5);
    p.lineTo(11, 5); p.quadraticCurveTo(11, 7, 9, 7); p.lineTo(-9, 7);
    p.quadraticCurveTo(-11, 7, -11, 5); p.lineTo(-11, -5); p.quadraticCurveTo(-11, -7, -9, -7);
    p.moveTo(-4.5, -3); p.arc(-4.5, -3, 1.8, 0, Math.PI * 2);
    p.moveTo(-10, 6); p.lineTo(-3, 0); p.lineTo(2, 4.5); p.lineTo(6, 1); p.lineTo(10, 5.5);
  } else if (kind === 'timer') {
    p.moveTo(0, -2); p.arc(0, 1, 9, 0, Math.PI * 2);
    p.moveTo(-3.5, -11); p.lineTo(3.5, -11);
    p.moveTo(0, -11); p.lineTo(0, -8);
    p.moveTo(0, 1); p.lineTo(4, -2.5);
  } else if (kind === 'fun') {
    p.moveTo(-6, -6); p.lineTo(6, -6); p.quadraticCurveTo(11, -6, 11, -1);
    p.lineTo(10, 5); p.quadraticCurveTo(9.5, 8, 6.5, 8); p.quadraticCurveTo(4, 8, 3, 4.5);
    p.lineTo(-3, 4.5); p.quadraticCurveTo(-4, 8, -6.5, 8); p.quadraticCurveTo(-9.5, 8, -10, 5);
    p.lineTo(-11, -1); p.quadraticCurveTo(-11, -6, -6, -6);
    p.moveTo(-5.5, -2.5); p.lineTo(-5.5, 1.5); p.moveTo(-7.5, -0.5); p.lineTo(-3.5, -0.5);
  } else if (kind === 'learn') {
    p.moveTo(0, -8); p.quadraticCurveTo(-4.5, -10.5, -11, -9); p.lineTo(-11, 7);
    p.quadraticCurveTo(-4.5, 5.8, 0, 8.5);
    p.quadraticCurveTo(4.5, 5.8, 11, 7); p.lineTo(11, -9);
    p.quadraticCurveTo(4.5, -10.5, 0, -8); p.lineTo(0, 8.5);
  } else if (kind === 'me') {
    p.moveTo(0, -3); p.arc(0, -3, 4.2, 0, Math.PI * 2);
    p.moveTo(-8.5, 9.5); p.quadraticCurveTo(-8, 3.5, 0, 3.5); p.quadraticCurveTo(8, 3.5, 8.5, 9.5);
  }
  if (kind === 'fun') {
    ctx.fillStyle = color;
    ctx.beginPath(); ctx.arc(5.5, 0, 1.5, 0, Math.PI * 2); ctx.fill();
    ctx.beginPath(); ctx.arc(8, 2.5, 1.5, 0, Math.PI * 2); ctx.fill();
  }
  ctx.stroke(p);
  ctx.restore();
}

/* ------------------------------ shared bg ------------------------------ */
function darkBackdrop(ctx, W, H) {
  ctx.fillStyle = '#07090E';
  ctx.fillRect(0, 0, W, H);
  glow(ctx, W * 0.12, H * 0.08, 760, '#FB7299', 0.30);
  glow(ctx, W * 0.88, H * 0.12, 820, '#3482FF', 0.30);
  glow(ctx, W * 0.62, H * 1.02, 760, '#22D3EE', 0.16);
  glow(ctx, W * 0.02, H * 0.95, 620, '#7C5CFF', 0.16);
  ctx.save();
  ctx.globalAlpha = 0.05;
  ctx.fillStyle = '#fff';
  for (let y = 24; y < H; y += 36) for (let x = 24; x < W; x += 36) {
    ctx.beginPath(); ctx.arc(x, y, 1.1, 0, Math.PI * 2); ctx.fill();
  }
  ctx.restore();
}

/* ------------------------------- banner -------------------------------- */
function drawBanner() {
  const W = 1920, H = 1080;
  const cv = document.getElementById('c');
  cv.width = W; cv.height = H;
  const ctx = cv.getContext('2d');
  darkBackdrop(ctx, W, H);

  // left copy
  const X = 132;
  pill(ctx, X, 152, 430, 58, 'rgba(255,255,255,0.06)', 'rgba(255,255,255,0.18)');
  ctx.fillStyle = '#FB7299'; ctx.beginPath(); ctx.arc(X + 32, 181, 6, 0, Math.PI * 2); ctx.fill();
  text(ctx, 'v3.5.2  ·  Android + iOS  ·  开源', X + 52, 190, { size: 25, weight: 600, color: '#B9C6D8' });

  const grad = ctx.createLinearGradient(X, 270, X + 900, 460);
  grad.addColorStop(0, '#FFFFFF'); grad.addColorStop(0.55, '#DCE7F7'); grad.addColorStop(1, '#8FA6C8');
  ctx.save();
  ctx.font = `800 150px ${FONT}`;
  ctx.fillStyle = grad;
  ctx.fillText('NeoBiliLite', X - 6, 360);
  ctx.restore();

  text(ctx, '把 B 站，变成你的学习台', X, 462, { size: 64, weight: 800, color: '#FFFFFF' });

  text(ctx, 'AI 视频总结 · BiliLearn 笔记自测 · 番茄钟专注 · 多线路 DASH 播放', X, 542, { size: 30, weight: 500, color: '#A9B7CB' });
  text(ctx, '弹幕样式与屏蔽设置  ·  Free / Plus / Pro 档位与额度进度', X, 592, { size: 30, weight: 500, color: '#A9B7CB' });

  const chips = [
    ['AI 视频总结 · 流式对话', '#FB7299'],
    ['BiliLearn 笔记自测', '#7C5CFF'],
    ['多线路 DASH 播放', '#3482FF'],
    ['弹幕设置与屏蔽', '#22D3EE'],
    ['番茄钟 · 自律模式', '#34C77B'],
    ['档位额度 · 积分签到', '#F5A623'],
  ];
  let cx = X, cy = 660;
  for (const [label, color] of chips) {
    ctx.save();
    ctx.font = `600 25px ${FONT}`;
    const w = ctx.measureText(label).width + 68;
    ctx.restore();
    if (cx + w > 990) { cx = X; cy += 72; }
    pill(ctx, cx, cy, w, 56, 'rgba(255,255,255,0.055)', 'rgba(255,255,255,0.13)', 1.3);
    ctx.fillStyle = color; ctx.beginPath(); ctx.arc(cx + 28, cy + 28, 6.5, 0, Math.PI * 2); ctx.fill();
    text(ctx, label, cx + 46, cy + 28, { size: 25, weight: 600, color: '#E8EEF7', baseline: 'middle' });
    cx += w + 14;
  }

  text(ctx, 'Android APK  ·  iOS 未签名 IPA  ·  GitHub Actions 自动构建', X, 950, { size: 27, weight: 600, color: '#8FA2BA' });
  text(ctx, '第三方非官方客户端，与哔哩哔哩官方无关  ·  GPL-3.0 开源', X, 996, { size: 22, weight: 400, color: '#5D6B80' });

  // phone
  const px = 1330, py = 104, pw = 430, ph = 886;
  ctx.save();
  ctx.shadowColor = 'rgba(0,0,0,0.6)'; ctx.shadowBlur = 60; ctx.shadowOffsetY = 30;
  rr(ctx, px, py, pw, ph, 64); ctx.fillStyle = '#0E1219'; ctx.fill();
  ctx.restore();
  rr(ctx, px + 6, py + 6, pw - 12, ph - 12, 58); ctx.fillStyle = '#F2F3F6'; ctx.fill();

  ctx.save();
  rr(ctx, px + 6, py + 6, pw - 12, ph - 12, 58); ctx.clip();
  // header
  text(ctx, '9:41', px + 48, py + 52, { size: 22, weight: 700, color: '#191919' });
  rr(ctx, px + pw - 108, py + 34, 52, 22, 8); ctx.strokeStyle = '#191919'; ctx.lineWidth = 3; ctx.stroke();
  rr(ctx, px + pw - 52, py + 42, 6, 8, 2); ctx.fillStyle = '#191919'; ctx.fill();

  text(ctx, 'NeoBiliLite', px + 32, py + 128, { size: 33, weight: 800, color: '#191919' });
  pill(ctx, px + pw - 150, py + 96, 118, 44, '#FB7299', null);
  text(ctx, 'AI 助手', px + pw - 91, py + 118, { size: 22, weight: 700, color: '#fff', align: 'center', baseline: 'middle' });

  // search bar
  rr(ctx, px + 30, py + 164, pw - 60, 62, 31); ctx.fillStyle = '#E7E9EE'; ctx.fill();
  ctx.strokeStyle = '#8A8F99'; ctx.lineWidth = 3; ctx.beginPath(); ctx.arc(px + 62, py + 194, 9, 0, Math.PI * 2); ctx.stroke();
  ctx.beginPath(); ctx.moveTo(px + 69, py + 201); ctx.lineTo(px + 77, py + 209); ctx.stroke();
  text(ctx, '搜索视频 / BV 号', px + 92, py + 195, { size: 23, weight: 500, color: '#8A8F99', baseline: 'middle' });

  // video cards 2x3
  const titles = ['高等数学 · 极限与连续', '线代 · 特征值与对角化', '英语长难句 · 拆解训练', '概率论 · 贝叶斯公式', '数据结构 · 图与最短路', '信号系统 · 傅里叶变换'];
  const metas = ['3.2 万播放 · 12:34', '1.8 万播放 · 08:20', '4.1 万播放 · 15:02', '2.6 万播放 · 10:48', '5.5 万播放 · 18:12', '2.2 万播放 · 09:36'];
  const cg = [['#FB7299', '#FFB199'], ['#3482FF', '#22D3EE'], ['#7C5CFF', '#B78CFF'], ['#34C77B', '#B7E36B'], ['#F5A623', '#FFD37A'], ['#22D3EE', '#3482FF']];
  let cardW = (pw - 60 - 16) / 2, cardH = 196;
  for (let i = 0; i < 4; i++) {
    const col = i % 2, row = Math.floor(i / 2);
    const x = px + 30 + col * (cardW + 16), y = py + 246 + row * (cardH + 14);
    rr(ctx, x, y, cardW, cardH, 20); ctx.fillStyle = '#fff'; ctx.fill();
    ctx.save(); rr(ctx, x, y, cardW, cardH, 20); ctx.clip();
    rr(ctx, x, y, cardW, 112, 20);
    const g = ctx.createLinearGradient(x, y, x + cardW, y + 112);
    g.addColorStop(0, cg[i][0]); g.addColorStop(1, cg[i][1]);
    ctx.fillStyle = g; ctx.fillRect(x, y, cardW, 112);
    // decorative rings
    ctx.globalAlpha = 0.22; ctx.strokeStyle = '#fff'; ctx.lineWidth = 10;
    ctx.beginPath(); ctx.arc(x + cardW * 0.78, y + 28, 46, 0, Math.PI * 2); ctx.stroke();
    ctx.beginPath(); ctx.arc(x + cardW * 0.2, y + 96, 26, 0, Math.PI * 2); ctx.stroke();
    ctx.globalAlpha = 1;
    // play triangle
    ctx.fillStyle = 'rgba(0,0,0,0.35)'; ctx.beginPath(); ctx.arc(x + cardW / 2, y + 56, 22, 0, Math.PI * 2); ctx.fill();
    ctx.fillStyle = '#fff'; ctx.beginPath(); ctx.moveTo(x + cardW / 2 - 7, y + 45); ctx.lineTo(x + cardW / 2 + 11, y + 56); ctx.lineTo(x + cardW / 2 - 7, y + 67); ctx.closePath(); ctx.fill();
    // duration
    pill(ctx, x + cardW - 70, y + 78, 58, 24, 'rgba(0,0,0,0.45)', null);
    text(ctx, ['12:34', '08:20', '15:02', '10:48', '18:12', '09:36'][i], x + cardW - 41, y + 90, { size: 15, weight: 600, color: '#fff', align: 'center', baseline: 'middle' });
    ctx.restore();
    fitText(ctx, titles[i], x + 12, y + 132, cardW - 24, 19, 700, '#191919');
    text(ctx, metas[i], x + 12, y + 156, { size: 14, weight: 500, color: '#8A8F99' });
    // learned badge
    rr(ctx, x + 12, y + 164, 74, 22, 11); ctx.fillStyle = 'rgba(251,114,153,0.12)'; ctx.fill();
    text(ctx, '学习中', x + 49, y + 176, { size: 13, weight: 700, color: '#E45C82', align: 'center', baseline: 'middle' });
  }
  // daily focus strip
  rr(ctx, px + 30, py + 668, pw - 60, 58, 18); ctx.fillStyle = '#FFFFFF'; ctx.fill();
  ctx.fillStyle = '#34C77B'; ctx.beginPath(); ctx.arc(px + 54, py + 697, 7, 0, Math.PI * 2); ctx.fill();
  fitText(ctx, '今日专注 45 分钟 · 连续学习 7 天', px + 72, py + 703, pw - 128, 18, 700, '#191919');
  ctx.restore();

  // floating glass dock inside phone
  drawPhoneDock(ctx, px + 30, py + ph - 132, pw - 60, 66);

  // floating AI card
  const ax = 966, ay = 566, aw = 372, ah = 238;
  ctx.save();
  ctx.shadowColor = 'rgba(0,0,0,0.45)'; ctx.shadowBlur = 50; ctx.shadowOffsetY = 18;
  rr(ctx, ax, ay, aw, ah, 34);
  const ag = ctx.createLinearGradient(ax, ay, ax + aw, ay + ah);
  ag.addColorStop(0, 'rgba(30,36,50,0.94)'); ag.addColorStop(1, 'rgba(16,20,30,0.94)');
  ctx.fillStyle = ag; ctx.fill();
  ctx.restore();
  rr(ctx, ax, ay, aw, ah, 34); ctx.strokeStyle = 'rgba(255,255,255,0.20)'; ctx.lineWidth = 1.5; ctx.stroke();

  ctx.fillStyle = '#FB7299'; ctx.beginPath(); ctx.arc(ax + 34, ay + 42, 6, 0, Math.PI * 2); ctx.fill();
  text(ctx, 'AI 助手', ax + 50, ay + 50, { size: 24, weight: 700, color: '#FFFFFF' });
  pill(ctx, ax + aw - 118, ay + 24, 92, 36, 'rgba(255,255,255,0.08)', 'rgba(255,255,255,0.16)');
  text(ctx, '用量限额', ax + aw - 72, ay + 42, { size: 17, weight: 600, color: '#C6D2E4', align: 'center', baseline: 'middle' });

  const lines = ['先看字幕，再读画面：这节讲极限的 ε-δ 定义…', '关键在“任意 ε > 0，存在 δ > 0”的对应关系…', '求导法则可以统一成链式法则的特例。'];
  lines.forEach((l, i) => {
    ctx.fillStyle = 'rgba(155,170,192,0.55)'; ctx.beginPath(); ctx.arc(ax + 32, ay + 88 + i * 30, 3.5, 0, Math.PI * 2); ctx.fill();
    fitText(ctx, l, ax + 46, ay + 96 + i * 30, aw - 78, 19, 500, '#93A2B8');
  });
  ctx.strokeStyle = 'rgba(255,255,255,0.10)'; ctx.lineWidth = 1;
  ctx.beginPath(); ctx.moveTo(ax + 28, ay + 172); ctx.lineTo(ax + aw - 28, ay + 172); ctx.stroke();
  text(ctx, '正文生成中…', ax + 30, ay + 208, { size: 20, weight: 700, color: '#FFFFFF' });
  for (let i = 0; i < 3; i++) { ctx.fillStyle = 'rgba(251,114,153,' + (0.9 - i * 0.25) + ')'; ctx.beginPath(); ctx.arc(ax + aw - 76 + i * 16, ay + 201, 4, 0, Math.PI * 2); ctx.fill(); }

  // checkin toast
  const tx = 1006, ty = 112;
  pill(ctx, tx, ty, 306, 62, 'rgba(24,30,42,0.86)', 'rgba(255,255,255,0.16)');
  ctx.fillStyle = '#34C77B'; ctx.beginPath(); ctx.arc(tx + 32, ty + 31, 8, 0, Math.PI * 2); ctx.fill();
  text(ctx, '签到成功  ·  积分 +5', tx + 52, ty + 32, { size: 22, weight: 600, color: '#DDE6F2', baseline: 'middle' });
}

function drawPhoneDock(ctx, x, y, w, h) {
  ctx.save();
  ctx.shadowColor = 'rgba(0,0,0,0.18)'; ctx.shadowBlur = 22; ctx.shadowOffsetY = 8;
  rr(ctx, x, y, w, h, h / 2);
  ctx.fillStyle = 'rgba(255,255,255,0.55)'; ctx.fill();
  ctx.restore();
  // rim
  rr(ctx, x, y, w, h, h / 2);
  const rim = ctx.createLinearGradient(x, y, x + w, y + h);
  rim.addColorStop(0, 'rgba(255,255,255,0.95)'); rim.addColorStop(0.4, 'rgba(255,255,255,0.15)');
  rim.addColorStop(0.65, 'rgba(255,255,255,0.15)'); rim.addColorStop(1, 'rgba(255,255,255,0.6)');
  ctx.strokeStyle = rim; ctx.lineWidth = 1.6; ctx.stroke();
  const kinds = ['home', 'photo', 'timer', 'fun', 'learn', 'me'];
  const labels = ['首页', '截图', '番茄钟', '娱乐', '学习', '我的'];
  const tabW = (w - 8) / 6;
  // selected pill
  rr(ctx, x + 4 + tabW * 0 + 2, y + 5, tabW - 4, h - 10, (h - 10) / 2);
  ctx.fillStyle = 'rgba(0,0,0,0.10)'; ctx.fill();
  for (let i = 0; i < 6; i++) {
    const cx = x + 4 + tabW * (i + 0.5);
    const active = i === 0;
    icon(ctx, kinds[i], cx, y + 24, 21, active ? '#E45C82' : '#7B8494');
    text(ctx, labels[i], cx, y + 49, { size: 12, weight: active ? 700 : 500, color: active ? '#E45C82' : '#7B8494', align: 'center' });
  }
}

/* ------------------------------ features ------------------------------- */
function drawFeatures() {
  const W = 1920, H = 1080;
  const cv = document.getElementById('c'); cv.width = W; cv.height = H;
  const ctx = cv.getContext('2d');
  darkBackdrop(ctx, W, H);

  pill(ctx, 112, 74, 286, 52, 'rgba(255,255,255,0.06)', 'rgba(255,255,255,0.16)');
  text(ctx, 'NEOBILILITE  v3.5.2', 255, 110, { size: 22, weight: 700, color: '#B9C6D8', align: 'center', baseline: 'middle' });
  text(ctx, '一屏看懂 NeoBiliLite', 112, 234, { size: 84, weight: 800, color: '#FFFFFF' });
  text(ctx, '学习专注 · AI 驱动 · 双端同源 · 可自托管后端', 114, 292, { size: 32, weight: 500, color: '#93A3B9' });

  const cards = [
    ['01', 'AI 总结与对话', '#FB7299', ['AI 岛一键总结当前视频，生成学习笔记', 'ChatGPT 风格对话，思考过程可折叠', '5 小时 / 每周额度进度一眼可见']],
    ['02', 'BiliLearn 学习闭环', '#7C5CFF', ['视频一键转结构化 Markdown 笔记', 'KaTeX 公式 · 表格 · 时间戳定位', '5 题自测（单选/判断/填空）与笔记库']],
    ['03', '播放器与弹幕', '#22D3EE', ['WBI + DASH 多清晰度取流，兼容更全', '弹幕设置：区域 / 字号 / 描边 / 类型屏蔽', 'gRPC 分段弹幕 · 多模式渲染与逆向滚动']],
    ['04', '专注与自律', '#3482FF', ['番茄钟 + 每日专注目标', '娱乐模式限时，到点自动上锁', '观看历史 · 学习统计 · 每日签到']],
    ['05', '双端 + 自托管后端', '#34C77B', ['Android Compose 与 iOS SwiftUI 同源体验', 'Cloudflare Worker + KV 单文件后端', '用户档位后端可调 · 更新分发一站管理']],
    ['06', '积分档位与额度', '#F5A623', ['Free / Plus / Pro 三档，默认 Free', '5 小时限额 5/10/25 · 周限额 50/150/250', '签到 5/10/30 积分 · 积分明细透明']],
  ];
  const cw = 536, ch = 292, gapX = 34, gapY = 28;
  const startX = (W - (cw * 3 + gapX * 2)) / 2, startY = 342;
  cards.forEach(([num, title, color, lines], i) => {
    const col = i % 3, row = Math.floor(i / 3);
    const x = startX + col * (cw + gapX), y = startY + row * (ch + gapY);
    rr(ctx, x, y, cw, ch, 34);
    const g = ctx.createLinearGradient(x, y, x + cw, y + ch);
    g.addColorStop(0, 'rgba(255,255,255,0.075)'); g.addColorStop(1, 'rgba(255,255,255,0.028)');
    ctx.fillStyle = g; ctx.fill();
    ctx.strokeStyle = 'rgba(255,255,255,0.12)'; ctx.lineWidth = 1.4; ctx.stroke();
    // accent bar
    rr(ctx, x + 36, y + 36, 56, 56, 18); ctx.fillStyle = color + '2E'; ctx.fill();
    text(ctx, num, x + 64, y + 65, { size: 24, weight: 800, color: color, align: 'center', baseline: 'middle' });
    text(ctx, title, x + 112, y + 76, { size: 36, weight: 800, color: '#FFFFFF' });
    ctx.strokeStyle = 'rgba(255,255,255,0.10)'; ctx.lineWidth = 1;
    ctx.beginPath(); ctx.moveTo(x + 36, y + 122); ctx.lineTo(x + cw - 36, y + 122); ctx.stroke();
    lines.forEach((l, j) => {
      ctx.fillStyle = color; ctx.globalAlpha = 0.9;
      ctx.beginPath(); ctx.arc(x + 44, y + 164 + j * 46, 4.5, 0, Math.PI * 2); ctx.fill();
      ctx.globalAlpha = 1;
      fitText(ctx, l, x + 62, y + 173 + j * 46, cw - 96, 24, 500, '#C3CFE0');
    });
  });

  text(ctx, '开源地址  github.com/xhjz666/NeoBiliLite', 112, 1032, { size: 23, weight: 600, color: '#7E8FA7' });
  text(ctx, '第三方非官方客户端 · 与哔哩哔哩官方无关 · GPL-3.0', W - 112, 1032, { size: 21, weight: 400, color: '#5D6B80', align: 'right' });
}

/* -------------------------- dock close-up ------------------------------ */
function blurredBackdrop(ctx, x, y, w, h, seed) {
  const off = document.createElement('canvas');
  off.width = w; off.height = h;
  const o = off.getContext('2d');
  const grads = [['#FB7299', '#FF9F7A'], ['#3482FF', '#22D3EE'], ['#7C5CFF', '#C084FC'], ['#34C77B', '#A3E635'], ['#F5A623', '#FDE68A']];
  for (let i = 0; i < 7; i++) {
    const g = grads[(i + seed) % grads.length];
    const gr = o.createLinearGradient(i * 90, 0, i * 90 + 300, h);
    gr.addColorStop(0, g[0]); gr.addColorStop(1, g[1]);
    o.fillStyle = gr;
    o.globalAlpha = 0.85;
    o.beginPath();
    o.roundRect((i * 127 + seed * 53) % (w + 160) - 80, ((i * 179 + seed * 71) % (h + 120)) - 60, 260, 220, 48);
    o.fill();
  }
  // white cards simulating feed text
  o.globalAlpha = 0.9;
  for (let r = 0; r < 5; r++) {
    for (let c = 0; c < 2; c++) {
      o.fillStyle = 'rgba(255,255,255,0.72)';
      o.beginPath(); o.roundRect(28 + c * (w / 2 - 8), 40 + r * 188, w / 2 - 44, 166, 22); o.fill();
    }
  }
  ctx.save();
  ctx.beginPath(); ctx.roundRect(x, y, w, h, 44); ctx.clip();
  ctx.filter = 'blur(16px)';
  ctx.drawImage(off, x, y);
  ctx.filter = 'none';
  ctx.restore();
}

function glassDock(ctx, cx, cy, opts) {
  const { press = 0, pos = 0, pull = 0, jelly = 0, label = '' } = opts;
  const tabW = 82, pad = 4, count = 6, barH = 64, pillH = 56;
  const barW = tabW * count + pad * 2;
  const barScale = 1 + 16 / barW * press;
  const stretch = 1 + Math.abs(pull) / barW * 0.5;
  const sx = 1 + jelly, sy = 1 - Math.min(Math.max(jelly * 1.4, -0.5), 0.5);
  const pillW = tabW * (1 + (78 / 56 - 1) * press) * sx;
  const curPillH = pillH * (1 + (78 / 56 - 1) * press) * sy;
  const bw = barW * barScale * stretch, bh = barH * barScale;
  const left = cx - bw / 2 + pull;

  // shadow
  ctx.save();
  ctx.shadowColor = 'rgba(0,0,0,0.35)'; ctx.shadowBlur = 40; ctx.shadowOffsetY = 18;
  rr(ctx, left, cy - bh / 2, bw, bh, bh / 2);
  ctx.fillStyle = 'rgba(255,255,255,0.02)'; ctx.fill();
  ctx.restore();

  // translucent glass body
  ctx.save();
  rr(ctx, left, cy - bh / 2, bw, bh, bh / 2); ctx.clip();
  ctx.fillStyle = 'rgba(16,20,30,0.52)'; ctx.fillRect(left, cy - bh / 2, bw, bh);
  ctx.fillStyle = 'rgba(255,255,255,0.16)'; ctx.fillRect(left, cy - bh / 2, bw, bh);
  ctx.restore();
  // rim highlight
  rr(ctx, left + 0.5, cy - bh / 2 + 0.5, bw - 1, bh - 1, (bh - 1) / 2);
  const rim = ctx.createLinearGradient(left, cy - bh / 2, left + bw, cy + bh / 2);
  rim.addColorStop(0, 'rgba(255,255,255,0.95)'); rim.addColorStop(0.35, 'rgba(255,255,255,0.10)');
  rim.addColorStop(0.65, 'rgba(255,255,255,0.10)'); rim.addColorStop(1, 'rgba(255,255,255,0.5)');
  ctx.strokeStyle = rim; ctx.lineWidth = 2.2; ctx.stroke();
  rr(ctx, left + 0.5, cy - bh / 2 + 0.5, bw - 1, bh - 1, (bh - 1) / 2);
  ctx.strokeStyle = 'rgba(120,130,150,0.30)'; ctx.lineWidth = 1; ctx.stroke();

  const pillCx = left + pad + barScale * 0 + (pos + 0.5) * tabW + (bw - barW) / 2;
  // glow under finger
  if (press > 0.01) {
    ctx.save();
    rr(ctx, left, cy - bh / 2, bw, bh, bh / 2); ctx.clip();
    const g = ctx.createRadialGradient(pillCx, cy, 0, pillCx, cy, barH);
    g.addColorStop(0, 'rgba(255,255,255,' + (0.22 * press) + ')'); g.addColorStop(1, 'rgba(255,255,255,0)');
    ctx.fillStyle = g; ctx.fillRect(left, cy - bh / 2 - 20, bw, bh + 40);
    ctx.restore();
  }

  // pill
  const pillTop = cy - curPillH / 2;
  rr(ctx, pillCx - pillW / 2, pillTop, pillW, curPillH, curPillH / 2);
  ctx.save();
  if (press > 0.01) {
    // clear lens
    ctx.fillStyle = 'rgba(255,255,255,' + (0.10 + 0.08 * press) + ')';
    ctx.fill();
    const lr = ctx.createLinearGradient(pillCx - pillW / 2, pillTop, pillCx + pillW / 2, pillTop + curPillH);
    lr.addColorStop(0, 'rgba(255,255,255,' + 0.95 * press + ')'); lr.addColorStop(0.35, 'rgba(255,255,255,0.05)');
    lr.addColorStop(0.65, 'rgba(255,255,255,0.05)'); lr.addColorStop(1, 'rgba(255,255,255,' + 0.5 * press + ')');
    ctx.strokeStyle = lr; ctx.lineWidth = 2; ctx.stroke();
    // inner shadow
    ctx.save(); ctx.clip();
    rr(ctx, pillCx - pillW / 2, pillTop, pillW, curPillH, curPillH / 2);
    ctx.strokeStyle = 'rgba(0,0,0,' + 0.18 * press + ')'; ctx.lineWidth = 12; ctx.filter = 'blur(7px)'; ctx.stroke();
    ctx.filter = 'none';
    ctx.restore();
  } else {
    ctx.fillStyle = 'rgba(255,255,255,0.20)'; ctx.fill();
  }
  ctx.restore();

  // tabs + labels
  const kinds = ['home', 'photo', 'timer', 'fun', 'learn', 'me'];
  const labels = ['首页', '截图', '番茄钟', '娱乐', '学习', '我的'];
  for (let i = 0; i < 6; i++) {
    const tx = left + (bw - barW) / 2 + pad + tabW * (i + 0.5);
    const inside = Math.abs(pillCx - tx) < pillW / 2 - 8;
    const scale = inside ? 1 + 0.2 * press : 1;
    const color = inside ? '#FF8DB0' : '#C3CEDD';
    icon(ctx, kinds[i], tx, cy - 10, 24 * scale, color, 2.6);
    ctx.save();
    ctx.translate(tx, cy + 18); ctx.scale(scale, scale);
    text(ctx, labels[i], 0, 0, { size: 11, weight: 600, color, align: 'center', baseline: 'middle' });
    ctx.restore();
  }
}

function drawDock() {
  const W = 1920, H = 1080;
  const cv = document.getElementById('c'); cv.width = W; cv.height = H;
  const ctx = cv.getContext('2d');
  darkBackdrop(ctx, W, H);
  pill(ctx, 112, 64, 300, 52, 'rgba(255,255,255,0.06)', 'rgba(255,255,255,0.16)');
  text(ctx, 'PILIGLASS  ·  GPL-3.0', 262, 90, { size: 21, weight: 700, color: '#B9C6D8', align: 'center', baseline: 'middle' });
  text(ctx, '液态玻璃底栏 · 完全对齐 PiliGlass', 112, 212, { size: 76, weight: 800, color: '#FFFFFF' });
  text(ctx, '按压整条玻璃放大 1+16/w；选中胶囊由 56 鼓起到 78 并溢出上下沿，胶囊内为清玻璃透镜，图标切强调色并放大 1.2×', 114, 268, { size: 26, weight: 500, color: '#93A3B9' });

  const states = [
    { title: '静止', tag: 'rest', tagColor: '#67E8F9', tagBg: 'rgba(34,211,238,0.14)', tagLine: 'rgba(34,211,238,0.35)', desc: 'dockSelected 胶囊 + 24/24 折射 shell', press: 0, pos: 0, pull: 0, jelly: 0 },
    { title: '按压 · 自动放大', tag: 'pressed', tagColor: '#FDA4B8', tagBg: 'rgba(251,114,153,0.14)', tagLine: 'rgba(251,114,153,0.35)', desc: 'barScale 1.033 · 胶囊 78 高清玻璃透镜 · 手指光晕', press: 1, pos: 0, pull: 0, jelly: 0 },
    { title: '拖动 · 水波 + 橡胶', tag: 'dragging', tagColor: '#C4B5FD', tagBg: 'rgba(124,92,255,0.16)', tagLine: 'rgba(124,92,255,0.4)', desc: 'drag 1024/0.9 · 水波拉伸 1.14 / 压扁 0.92 · 越界橡胶位移', press: 1, pos: 2.62, pull: 14, jelly: 0.14 }
  ];
  const panelW = 566, panelH = 700, gap = 34;
  const startX = (W - (panelW * states.length + gap * (states.length - 1))) / 2;
  states.forEach((s, i) => {
    const x = startX + i * (panelW + gap), y = 332;
    rr(ctx, x, y, panelW, panelH, 42);
    ctx.fillStyle = 'rgba(255,255,255,0.045)'; ctx.fill();
    ctx.strokeStyle = 'rgba(255,255,255,0.13)'; ctx.lineWidth = 1.5; ctx.stroke();
    // feed backdrop inside
    ctx.save();
    rr(ctx, x + 16, y + 16, panelW - 32, 474, 32);
    ctx.clip();
    blurredBackdrop(ctx, x + 16, y + 16, panelW - 32, 474, i + 2);
    ctx.fillStyle = 'rgba(8,10,16,0.30)'; ctx.fillRect(x + 16, y + 16, panelW - 32, 474);
    ctx.restore();
    // dock tuned to panel width
    ctx.save();
    const scale = (panelW - 32 - 44) / (6 * 82 + 8);
    ctx.translate(x + panelW / 2, y + 300);
    ctx.scale(scale, scale);
    glassDock(ctx, 0, 0, s);
    ctx.restore();

    text(ctx, s.title, x + 36, y + 560, { size: 34, weight: 800, color: '#FFFFFF' });
    fitText(ctx, s.desc, x + 36, y + 606, panelW - 72, 21, 500, '#93A3B9');
    pill(ctx, x + 36, y + 632, 132, 38, s.tagBg, s.tagLine);
    text(ctx, s.tag, x + 102, y + 651, { size: 18, weight: 700, color: s.tagColor, align: 'center', baseline: 'middle' });
  });
  text(ctx, '弹簧参数：follow 1000/1 · drag 1024/0.9 · jelly 100/0.4 · travel 886/0.85 · scale 150/0.6·0.7 · pull 2400/1', 112, 1062, { size: 20, weight: 500, color: '#6B7A90' });
}

