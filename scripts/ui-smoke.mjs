// LWT Web 端 UI 冒烟（通过 Edge CDP 驱动，验证登录 + 各分页页面无控制台错误/请求失败）
// 用法：
//   node scripts/ui-smoke.mjs --url http://127.0.0.1:8849 --cdp http://127.0.0.1:9223 --user admin --pass admin123
// 前置：已用 --remote-debugging-port=9223 启动无头 Edge；Vite 开发服务运行在 --url。
const args = Object.fromEntries(
  process.argv.slice(2).map(a => {
    const i = a.indexOf('=');
    return i > 0 ? [a.slice(0, i), a.slice(i + 1)] : [a.replace(/^--/, ''), '1'];
  })
);
const BASE = (process.env.LWT_UI_URL || args.url || 'http://127.0.0.1:8849').replace(/\/$/, '');
const CDP = (process.env.LWT_CDP_URL || args.cdp || 'http://127.0.0.1:9223').replace(/\/$/, '');
const USER = args.user || 'admin';
const PASS = args.pass || 'admin123';

let pass = 0, fail = 0;
const failures = [];
function check(name, cond, detail = '') {
  if (cond) { pass++; console.log('  PASS  ' + name); }
  else { fail++; failures.push(name); console.log('  FAIL  ' + name + (detail ? '  ' + detail : '')); }
}
const sleep = ms => new Promise(r => setTimeout(r, ms));

const ver = await (await fetch(CDP + '/json/version')).json();
const ws = new WebSocket(ver.webSocketDebuggerUrl);
await new Promise((res, rej) => { ws.onopen = res; ws.onerror = rej; });

let seq = 0;
const pending = new Map();
const events = { exceptions: [], consoleErrors: [], logErrors: [], badResponses: [], failedRequests: [], webSockets: [] };
const requestUrls = new Map();
ws.onmessage = ev => {
  const msg = JSON.parse(ev.data);
  if (msg.id) {
    const p = pending.get(msg.id);
    if (p) { pending.delete(msg.id); msg.error ? p.reject(new Error(JSON.stringify(msg.error))) : p.resolve(msg.result); }
    return;
  }
  const m = msg.method, p = msg.params || {};
  if (m === 'Runtime.exceptionThrown') {
    events.exceptions.push((p.exceptionDetails?.exception?.description || p.exceptionDetails?.text || '').slice(0, 500));
  } else if (m === 'Runtime.consoleAPICalled' && ['error', 'warning'].includes(p.type)) {
    events.consoleErrors.push(`[${p.type}] ` + (p.args || []).map(a => a.value ?? a.description ?? a.type).join(' ').slice(0, 500));
  } else if (m === 'Log.entryAdded' && ['error'].includes(p.entry?.level)) {
    events.logErrors.push((p.entry?.text || '').slice(0, 500) + (p.entry?.url ? ' @' + p.entry.url : ''));
  } else if (m === 'Network.responseReceived') {
    const resp = p.response || {};
    if (resp.status >= 400) events.badResponses.push(`${resp.status} ${resp.url}`);
  } else if (m === 'Network.loadingFailed') {
    if (!p.canceled) events.failedRequests.push((p.errorText || 'failed') + ' ' + (requestUrls.get(p.requestId) || p.requestId || ''));
  } else if (m === 'Network.requestWillBeSent') {
    requestUrls.set(p.requestId, p.request?.url || '');
  } else if (m === 'Network.webSocketCreated') {
    events.webSockets.push(p.url || '');
  }
};
let pageSession = '';
function send(method, params = {}, sessionId = '') {
  return new Promise((resolve, reject) => {
    const id = ++seq;
    pending.set(id, { resolve, reject });
    const msg = { id, method, params };
    if (sessionId) msg.sessionId = sessionId;
    ws.send(JSON.stringify(msg));
  });
}
function pageSend(method, params = {}) {
  return send(method, params, pageSession);
}
async function evaluate(expression) {
  const r = await pageSend('Runtime.evaluate', { expression, awaitPromise: true, returnByValue: true });
  if (r.exceptionDetails) return { __error: r.exceptionDetails.exception?.description || r.exceptionDetails.text };
  return r.result?.value;
}
async function navigate(url, wait = 2600) {
  await pageSend('Page.navigate', { url });
  await sleep(wait);
}
async function snapshot() {
  return await evaluate(`(() => ({ href: location.href, hash: location.hash, text: (document.body.innerText || '').replace(/\\s+/g,' ').slice(0, 600), rows: document.querySelectorAll('.el-table__body-wrapper tbody tr').length, inputs: document.querySelectorAll('input').length }))()`);
}
function drainErrors(label) {
  const externalLogo = s => /api\.unisvg\.com/.test(s || '');
  const snap = {
    exceptions: events.exceptions.splice(0),
    consoleErrors: events.consoleErrors.splice(0).filter(e => !externalLogo(e)),
    logErrors: events.logErrors.splice(0).filter(e => !externalLogo(e)),
    badResponses: events.badResponses.splice(0),
    failedRequests: events.failedRequests.splice(0).filter(e => !externalLogo(e))
  };
  const total = snap.exceptions.length + snap.consoleErrors.length + snap.logErrors.length + snap.badResponses.length + snap.failedRequests.length;
  if (total) {
    console.log(`  [${label}] captured ${total} issue(s):`);
    for (const e of snap.exceptions) console.log('    exception: ' + e);
    for (const e of snap.consoleErrors) console.log('    console: ' + e);
    for (const e of snap.logErrors) console.log('    log: ' + e);
    for (const e of snap.badResponses) console.log('    badResponse: ' + e);
    for (const e of snap.failedRequests) console.log('    failedRequest: ' + e);
  }
  return total;
}

const targets = await send('Target.getTargets');
const pageTarget = targets.targetInfos.find(t => t.type === 'page');
if (!pageTarget) throw new Error('no page target');
pageSession = (await send('Target.attachToTarget', { targetId: pageTarget.targetId, flatten: true })).sessionId;
await pageSend('Runtime.enable');
await pageSend('Page.enable');
await pageSend('Network.enable');
await pageSend('Log.enable');

console.log('\n=== 1. 登录页 ===');
await navigate(BASE + '/#/login', 3000);
let s = await snapshot();
check('登录页已加载（存在账号/密码输入框）', s.inputs >= 2, JSON.stringify(s).slice(0, 200));
drainErrors('login-load');

const fill = await evaluate(`(() => {
  const setVal = (el, v) => { const setter = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value').set; setter.call(el, v); el.dispatchEvent(new Event('input', {bubbles:true})); el.dispatchEvent(new Event('change', {bubbles:true})); el.dispatchEvent(new Event('blur', {bubbles:true})); };
  const ins = [...document.querySelectorAll('input')];
  const u = ins.find(i => i.placeholder === '账号') || ins[0];
  const p = ins.find(i => i.placeholder === '密码') || ins[1];
  if (!u || !p) return { error: 'inputs not found', placeholders: ins.map(i => i.placeholder) };
  setVal(u, ${JSON.stringify(USER)});
  setVal(p, ${JSON.stringify(PASS)});
  const btn = [...document.querySelectorAll('button')].find(b => (b.innerText || '').trim() === '登录');
  if (!btn) return { error: 'login button not found' };
  btn.click();
  return { ok: true };
})()`);
check('填写账号密码并点击登录', fill && fill.ok, JSON.stringify(fill));
await sleep(4200);
s = await snapshot();
check('登录成功并进入管理端首页', s.hash.includes('/admin/'), `hash=${s.hash} text=${(s.text || '').slice(0, 120)}`);
drainErrors('login-submit');

// 令牌 6h 有效期 + WebSocket 连接检查
const authInfo = await evaluate(`(() => {
  const m = document.cookie.match(/(?:^|; )authorized-token=([^;]*)/);
  if (!m) return null;
  try {
    const d = JSON.parse(decodeURIComponent(m[1]));
    return { expires: d.expires, now: Date.now(), token: d.accessToken };
  } catch (e) { return { error: String(e) }; }
})()`);
const cookieTtlH = authInfo && authInfo.expires ? (authInfo.expires - authInfo.now) / 3600000 : -1;
check('Web 登录 Cookie 有效期约 24 小时', cookieTtlH > 23.8 && cookieTtlH <= 24.1, `ttl=${cookieTtlH.toFixed(2)}h`);
let jwtTtl = -1;
try {
  const payload = JSON.parse(Buffer.from(authInfo.token.split('.')[1], 'base64url').toString('utf8'));
  jwtTtl = payload.exp - payload.iat;
} catch {}
check('JWT 有效期 24 小时（exp-iat=86400s）', jwtTtl === 86400, `ttl=${jwtTtl}s`);
check('登录后 WebSocket 已连接 /ws-native', events.webSockets.some(u => u.includes('/ws-native')), JSON.stringify(events.webSockets));
const adminUserInfo = await evaluate(`(() => { try { const u = JSON.parse(localStorage.getItem('user-info') || 'null'); return { perms: u?.permissions || [], avatarUrl: u?.avatarUrl ?? null }; } catch { return null; } })()`);
check(
  '登录后 user-info 含 admin 权限码（hasPerms 数据源）',
  Array.isArray(adminUserInfo?.perms) && ['admin:user:manage', 'admin:recharge', 'avatar:upload', 'admin:report:export'].every(p => adminUserInfo.perms.includes(p)),
  JSON.stringify(adminUserInfo)
);

console.log('\n=== 2. 管理端各页面 + 分页 ===');
const routes = [
  ['#/admin/dashboard', '看板'],
  ['#/admin/venues', '场地管理'],
  ['#/admin/users', '用户管理'],
  ['#/admin/recharge', '课时充值'],
  ['#/notifications', '通知中心'],
  ['#/welcome', '欢迎页']
];
for (const [hash, name] of routes) {
  await navigate(BASE + '/' + hash, 2800);
  s = await snapshot();
  const ok = s.hash.includes(hash.replace('#', '')) && !/请求失败|获取.*失败|加载失败/.test(s.text || '');
  check(`${name} 页面加载正常（${hash}）`, ok, `hash=${s.hash} text=${(s.text || '').slice(0, 140)}`);
  const issues = drainErrors(name);
  check(`${name} 无控制台异常/失败请求`, issues === 0, `issues=${issues}`);
}

console.log('\n=== 2.1 管理端数据看板：三块统计图表 + 明细 ===');
await navigate(BASE + '/#/admin/dashboard', 3200);
const dashInfo = await evaluate(`(() => {
  const text = (document.body.innerText || '').replace(/\\s+/g, ' ');
  return { text: text.slice(0, 3000), canvas: document.querySelectorAll('canvas').length };
})()`);
check(
  '看板包含 场地使用统计 / 教练上课统计 / 学生上课统计',
  /场地使用统计/.test(dashInfo.text) && /教练上课统计/.test(dashInfo.text) && /学生上课统计/.test(dashInfo.text),
  (dashInfo.text || '').slice(0, 200)
);
check('看板四个 ECharts 图表已渲染（含趋势图，canvas >= 4）', dashInfo.canvas >= 4, `canvas=${dashInfo.canvas}`);
check(
  '看板显示迁移后的统计明细（演示馆 / 黄教练 / 王小明）',
  /演示馆/.test(dashInfo.text) && /黄教练/.test(dashInfo.text) && /王小明/.test(dashInfo.text),
  (dashInfo.text || '').slice(0, 300)
);
const exportBtnsInfo = await evaluate(`(() => {
  const texts = [...document.querySelectorAll('button')].map(b => (b.innerText || '').replace(/\\s+/g, ' ').trim());
  const detail = texts.find(t => t.includes('导出上课明细')) || null;
  const summary = texts.find(t => t.includes('导出趋势汇总')) || null;
  const old = texts.find(t => t.includes('导出 Excel 报表')) || null;
  return { detail, summary, old, exportBtnCount: texts.filter(t => t.includes('导出')).length };
})()`);
check('看板显示“导出上课明细”和“导出趋势汇总”两个按钮（admin:report:export）', !!exportBtnsInfo?.detail && !!exportBtnsInfo?.summary && !exportBtnsInfo?.old, JSON.stringify(exportBtnsInfo));

// 上课趋势汇总：按周 / 按月 / 按季 选项按钮（Web 直接查看）
const trendSnapshotExpr = `(() => {
  const card = [...document.querySelectorAll('.el-card')].find(c => (c.innerText || '').includes('上课趋势汇总'));
  if (!card) return null;
  const radios = [...card.querySelectorAll('.el-radio-button')].map(e => (e.innerText || '').trim());
  const active = [...card.querySelectorAll('.el-radio-button.is-active')].map(e => (e.innerText || '').trim());
  const rows = [...card.querySelectorAll('.el-table__body-wrapper tbody tr')].map(tr => [...tr.querySelectorAll('td')].map(td => (td.innerText || '').trim()));
  return { radios, active, rows: rows.length, first: rows[0] || null, canvas: card.querySelectorAll('canvas').length };
})()`;
const clickTrendOption = async (label) => await evaluate(`(() => {
  const card = [...document.querySelectorAll('.el-card')].find(c => (c.innerText || '').includes('上课趋势汇总'));
  if (!card) return false;
  const el = [...card.querySelectorAll('.el-radio-button')].find(e => (e.innerText || '').trim() === ${JSON.stringify(label)});
  if (!el) return false;
  el.click();
  return true;
})()`);

const trendDefault = await evaluate(trendSnapshotExpr);
check('看板趋势汇总显示“按周/按月/按季”选项按钮且默认按月', !!trendDefault && JSON.stringify(trendDefault.radios) === JSON.stringify(['按周', '按月', '按季']) && trendDefault.active?.[0] === '按月', JSON.stringify(trendDefault));
check('趋势汇总（按月）渲染图表 + 明细行（周期 yyyy-MM）', !!trendDefault && trendDefault.canvas >= 1 && trendDefault.rows > 0 && /^\d{4}-\d{2}$/.test(trendDefault.first?.[0] || ''), JSON.stringify({ rows: trendDefault?.rows, first: trendDefault?.first, canvas: trendDefault?.canvas }));

console.log('  click 按季:', await clickTrendOption('按季'));
await sleep(1800);
const trendQuarter = await evaluate(trendSnapshotExpr);
check('切换“按季”：周期为自然季度（yyyy-Q1..Q4）且表格有数据', !!trendQuarter && trendQuarter.active?.[0] === '按季' && trendQuarter.rows > 0 && trendQuarter.rows === (await evaluate(`(() => { const card = [...document.querySelectorAll('.el-card')].find(c => (c.innerText || '').includes('上课趋势汇总')); return [...card.querySelectorAll('.el-table__body-wrapper tbody tr')].filter(tr => /^\\d{4}-Q[1-4]$/.test((tr.querySelector('td')?.innerText || '').trim())).length; })()`)), JSON.stringify({ active: trendQuarter?.active, rows: trendQuarter?.rows, first: trendQuarter?.first }));

console.log('  click 按周:', await clickTrendOption('按周'));
await sleep(1800);
const trendWeek = await evaluate(trendSnapshotExpr);
check('切换“按周”：周期为自然周（yyyy-Www，周一~周日）且表格有数据', !!trendWeek && trendWeek.active?.[0] === '按周' && trendWeek.rows > 0 && /^\d{4}-W\d{2}$/.test(trendWeek.first?.[0] || '') && /^\d{4}-\d{2}-\d{2} ~ \d{4}-\d{2}-\d{2}$/.test(trendWeek.first?.[1] || ''), JSON.stringify({ active: trendWeek?.active, rows: trendWeek?.rows, first: trendWeek?.first }));

console.log('  click 按月:', await clickTrendOption('按月'));
await sleep(1600);
const trendBack = await evaluate(trendSnapshotExpr);
check('切回“按月”：周期恢复为 yyyy-MM 且数据正常', !!trendBack && trendBack.active?.[0] === '按月' && trendBack.rows > 0 && /^\d{4}-\d{2}$/.test(trendBack.first?.[0] || ''), JSON.stringify({ active: trendBack?.active, rows: trendBack?.rows, first: trendBack?.first }));

const dashIssues = drainErrors('dashboard-charts');
check('看板图表渲染无控制台异常/失败请求', dashIssues === 0, `issues=${dashIssues}`);

console.log('\n=== 2.1.2 上课历史：按班课排列 + 按学生/教练搜索 ===');
await navigate(BASE + '/#/admin/class-history', 3000);
const historySnapshotExpr = `(() => {
  const cards = [...document.querySelectorAll('.history-card')];
  const txt = (document.body.innerText || '').replace(/\\s+/g, ' ');
  const input = document.querySelector('.history-keyword input');
  const first = cards[0];
  return {
    cards: cards.length,
    total: Number((txt.match(/共 (\\d+) 个班课/) || [])[1] || 0),
    dates: cards.map(c => (c.querySelector('.history-date .font-semibold')?.innerText || '').trim()),
    studentCounts: cards.map(c => c.querySelectorAll('.history-student').length),
    matchedStudents: document.querySelectorAll('.history-student.is-matched').length,
    matchedCoaches: document.querySelectorAll('.history-coach.is-matched').length,
    matchedStudentsFirstCard: first ? first.querySelectorAll('.history-student.is-matched').length : 0,
    firstCoachMatched: !!first?.querySelector('.history-coach.is-matched'),
    keyword: input ? input.value : null,
    firstCard: first ? first.innerText.replace(/\\s+/g, ' ').trim() : '',
    firstStudent: first?.querySelector('.history-student > span:not(.history-username)')?.innerText?.trim() || null,
    firstCoach: first?.querySelector('.history-coach > span')?.innerText?.trim() || null,
    cardTexts: cards.map(c => (c.innerText || '').replace(/\\s+/g, ' ').trim())
  };
})()`;
const setHistoryKeyword = async (kw) => await evaluate(`(() => {
  const el = document.querySelector('.history-keyword input');
  if (!el) return false;
  const setter = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value').set;
  setter.call(el, ${JSON.stringify(kw)});
  el.dispatchEvent(new Event('input', { bubbles: true }));
  el.dispatchEvent(new Event('change', { bubbles: true }));
  return true;
})()`);
const clickHistoryButton = async (text) => await evaluate(`(() => {
  const b = [...document.querySelectorAll('button')].find(b => (b.innerText || '').replace(/\\s+/g, ' ').trim() === ${JSON.stringify(text)});
  if (!b) return false;
  b.click();
  return true;
})()`);

const histDefault = await evaluate(historySnapshotExpr);
const histTotal = histDefault?.total || 0;
check(
  '管理端上课历史页面：按班课展示（≥3 个班课，当前页 10 条/页，日期倒序），每班含完整名单',
  !!histDefault && histTotal >= 3 && histDefault.cards === Math.min(10, histTotal) && histDefault.dates.every((d, i) => /^\d{4}-\d{2}-\d{2}$/.test(d) && (i === 0 || histDefault.dates[i - 1] >= d)) && histDefault.studentCounts.every(n => n >= 1) && histDefault.dates[0] === histDefault.dates.slice().sort().reverse()[0],
  JSON.stringify({ total: histDefault?.total, cards: histDefault?.cards, firstDates: histDefault?.dates?.slice(0, 4), counts: histDefault?.studentCounts?.slice(0, 5) })
);
check(
  '默认班课卡片含日期/星期/时间/时长/场地/教练/学生（首张卡含首名学生与教练）',
  !!histDefault && histDefault.cardTexts.every(t => /\d{4}-\d{2}-\d{2}/.test(t) && /周[一二三四五六日]/.test(t) && /\d{2}:\d{2}-\d{2}:\d{2}/.test(t) && /（\d+ 分钟）/.test(t) && /人班/.test(t) && /教练/.test(t) && /学生/.test(t)) && !!histDefault.firstStudent && !!histDefault.firstCoach && histDefault.firstCard.includes(histDefault.firstStudent) && histDefault.firstCard.includes(histDefault.firstCoach),
  JSON.stringify({ firstCard: histDefault?.firstCard?.slice(0, 160), firstStudent: histDefault?.firstStudent, firstCoach: histDefault?.firstCoach })
);

console.log('  set keyword (first student):', histDefault?.firstStudent, await setHistoryKeyword(histDefault?.firstStudent || ''));
console.log('  click 查询:', await clickHistoryButton('查询'));
await sleep(1600);
const histStudent = await evaluate(historySnapshotExpr);
check(
  `按学生搜索“${histDefault?.firstStudent}”：命中≥1 个班课，首班仍保留整班名单、命中学生高亮`,
  !!histStudent && histStudent.cards >= 1 && histStudent.total >= 1 && histStudent.dates[0] === histDefault?.dates[0] && histStudent.studentCounts[0] === histDefault?.studentCounts[0] && histStudent.matchedStudentsFirstCard >= 1 && histStudent.firstCard.includes(histDefault?.firstStudent || '__none__'),
  JSON.stringify({ cards: histStudent?.cards, total: histStudent?.total, firstDate: histStudent?.dates?.[0], firstRoster: histStudent?.studentCounts?.[0], matchedFirst: histStudent?.matchedStudentsFirstCard, originalRoster: histDefault?.studentCounts?.[0] })
);

console.log('  set keyword (first coach):', histDefault?.firstCoach, await setHistoryKeyword(histDefault?.firstCoach || ''));
console.log('  click 查询:', await clickHistoryButton('查询'));
await sleep(1600);
const histCoach = await evaluate(historySnapshotExpr);
check(
  `按教练搜索“${histDefault?.firstCoach}”：命中≥1 个班课、首班教练高亮且卡片保留完整名单`,
  !!histCoach && histCoach.cards >= 1 && histCoach.total >= 1 && histCoach.dates[0] === histDefault?.dates[0] && histCoach.matchedCoaches >= 1 && histCoach.firstCoachMatched && histCoach.studentCounts[0] === histDefault?.studentCounts[0] && histCoach.firstCard.includes(histDefault?.firstCoach || '__none__'),
  JSON.stringify({ cards: histCoach?.cards, total: histCoach?.total, firstDate: histCoach?.dates?.[0], matchedCoaches: histCoach?.matchedCoaches, firstCoachMatched: histCoach?.firstCoachMatched })
);

console.log('  click 重置:', await clickHistoryButton('重置'));
await sleep(1500);
const histReset = await evaluate(historySnapshotExpr);
check(
  '点击重置：清空关键词、清除高亮并恢复原班课列表',
  !!histReset && histReset.cards === histDefault?.cards && histReset.total === histDefault?.total && histReset.dates[0] === histDefault?.dates[0] && histReset.keyword === '' && histReset.matchedStudents === 0 && histReset.matchedCoaches === 0,
  JSON.stringify({ cards: histReset?.cards, total: histReset?.total, keyword: histReset?.keyword, matchedStudents: histReset?.matchedStudents, matchedCoaches: histReset?.matchedCoaches })
);
const historyIssues = drainErrors('class-history');
check('上课历史页面/搜索/重置无控制台异常/失败请求', historyIssues === 0, `issues=${historyIssues}`);

console.log('\n=== 2.2 课时充值页：全量学生列表（分页循环，不传 pageSize=1000） ===');
await navigate(BASE + '/#/admin/recharge', 3000);
const rechargeInfo = await evaluate(`(() => { const text = (document.body.innerText || '').replace(/\\s+/g, ' '); return { rows: document.querySelectorAll('.el-table__body-wrapper tbody tr').length, text: text.slice(0, 500) }; })()`);
check(
  '课时充值页学生列表正常加载（>0 行，无 pageSize/获取学生列表失败提示）',
  rechargeInfo.rows > 0 && !/pageSize|获取学生列表失败|请求失败/.test(rechargeInfo.text),
  `rows=${rechargeInfo.rows} text=${(rechargeInfo.text || '').slice(0, 160)}`
);
const rechargeIssues = drainErrors('recharge-page');
check('课时充值页无控制台异常/失败请求', rechargeIssues === 0, `issues=${rechargeIssues}`);

console.log('\n=== 2.3 通知中心：Phase A 分页控件/未读接口 ===');
await navigate(BASE + '/#/notifications', 3000);
const noticeInfo = await evaluate(`(() => { const t = (document.body.innerText || '').replace(/\\s+/g, ' '); return { text: t.slice(0, 600), pager: !!document.querySelector('.el-pagination'), rows: document.querySelectorAll('.el-table__body-wrapper tbody tr').length }; })()`);
check(
  '通知中心显示分页控件（Phase A 真正分页）且无错误提示',
  noticeInfo.pager && !/读取.*失败|获取.*失败|请求失败|pageSize/.test(noticeInfo.text || ''),
  JSON.stringify({ pager: noticeInfo.pager, rows: noticeInfo.rows, text: (noticeInfo.text || '').slice(0, 140) })
);
const noticeIssues = drainErrors('notifications-page');
check('通知中心无控制台异常/失败请求', noticeIssues === 0, `issues=${noticeIssues}`);

// 分页交互：场地管理（5 条时应有分页但仅 1 页）；用户管理
console.log('\n=== 3. 分页控件交互 ===');
await navigate(BASE + '/#/admin/venues', 2600);
s = await snapshot();
check('场地管理表格有数据', s.rows > 0, `rows=${s.rows}`);
const pager = await evaluate(`(() => { const el = document.querySelector('.el-pagination'); return el ? { text: el.innerText.replace(/\\s+/g,' ').trim().slice(0,120), nextDisabled: document.querySelector('.el-pagination .btn-next')?.disabled } : null; })()`);
check('场地管理存在分页控件', !!pager, JSON.stringify(pager));
console.log('  pager=' + JSON.stringify(pager));
drainErrors('venues-pagination');
const nextV = await evaluate(`(() => { const b = document.querySelector('.el-pagination .btn-next'); if (!b) return { no: true }; if (b.disabled) return { disabled: true }; b.click(); return { clicked: true }; })()`);
if (nextV && nextV.clicked) {
  await sleep(2200);
  s = await snapshot();
  const curV = await evaluate(`(() => (document.querySelector('.el-pager li.is-active')?.innerText || '').trim())()`);
  check('场地管理可翻到第 2 页（页码=2 且有数据）', curV === '2' && s.rows > 0, `page=${curV} rows=${s.rows}`);
  const issuesV2 = drainErrors('venues-page2');
  check('场地管理第 2 页无控制台异常/失败请求', issuesV2 === 0, `issues=${issuesV2}`);
} else {
  console.log('  [venues] 仅 1 页（next disabled/no next button），跳过翻页验证');
}

await navigate(BASE + '/#/admin/users', 2600);
s = await snapshot();
check('用户管理表格有数据', s.rows > 0, `rows=${s.rows}`);
const pager2 = await evaluate(`(() => { const el = document.querySelector('.el-pagination'); return el ? { text: el.innerText.replace(/\\s+/g,' ').trim().slice(0,120), total: el.querySelector('.el-pagination__total')?.innerText } : null; })()`);
check('用户管理存在分页控件', !!pager2, JSON.stringify(pager2));
console.log('  pager=' + JSON.stringify(pager2));
const userActions = await evaluate(`(() => { const t = document.body.innerText || ''; return { reset: /重置密码/.test(t), disable: /禁用/.test(t), role: /转为学生|转为教练/.test(t) }; })()`);
check('用户管理提供 禁用/启用、重置密码、修改角色 操作', userActions.reset && userActions.disable && userActions.role, JSON.stringify(userActions));
drainErrors('users-pagination');
const nextU = await evaluate(`(() => { const b = document.querySelector('.el-pagination .btn-next'); if (!b) return { no: true }; if (b.disabled) return { disabled: true }; b.click(); return { clicked: true }; })()`);
if (nextU && nextU.clicked) {
  await sleep(2200);
  s = await snapshot();
  const curU = await evaluate(`(() => (document.querySelector('.el-pager li.is-active')?.innerText || '').trim())()`);
  check('用户管理可翻到第 2 页（页码=2 且有数据）', curU === '2' && s.rows > 0, `page=${curU} rows=${s.rows}`);
  const issuesU2 = drainErrors('users-page2');
  check('用户管理第 2 页无控制台异常/失败请求', issuesU2 === 0, `issues=${issuesU2}`);
} else {
  console.log('  [users] 仅 1 页（next disabled/no next button），跳过翻页验证');
}

console.log('\n=== 3.1 刷新当前业务页不跳 /welcome ===');
await navigate(BASE + '/#/admin/venues', 2600);
await pageSend('Page.reload');
await sleep(3500);
s = await snapshot();
check('刷新业务页仍停留在当前页（不跳 /welcome）', s.hash.includes('/admin/venues') && s.rows > 0, `hash=${s.hash} rows=${s.rows}`);
const reloadIssues = drainErrors('reload-venues');
check('刷新业务页无控制台异常/失败请求', reloadIssues === 0, `issues=${reloadIssues}`);

// 学生/教练页面（重新登录为 student）
console.log('\n=== 4. 学生端页面（重新登录 student1） ===');
await evaluate(`(() => { localStorage.clear(); sessionStorage.clear(); document.cookie.split(';').forEach(c => { document.cookie = c.split('=')[0].trim() + '=;expires=Thu, 01 Jan 1970 00:00:00 GMT;path=/'; }); return true; })()`);
await navigate(BASE + '/#/login', 2600);
const fill2 = await evaluate(`(() => {
  const setVal = (el, v) => { const setter = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value').set; setter.call(el, v); el.dispatchEvent(new Event('input', {bubbles:true})); el.dispatchEvent(new Event('change', {bubbles:true})); el.dispatchEvent(new Event('blur', {bubbles:true})); };
  const ins = [...document.querySelectorAll('input')];
  const u = ins.find(i => i.placeholder === '账号') || ins[0];
  const p = ins.find(i => i.placeholder === '密码') || ins[1];
  setVal(u, 'student1'); setVal(p, 'student123');
  [...document.querySelectorAll('button')].find(b => (b.innerText || '').trim() === '登录')?.click();
  return { u: !!u, p: !!p };
})()`);
check('学生登录表单填写', !!(fill2 && fill2.u && fill2.p), JSON.stringify(fill2));
await sleep(4200);
s = await snapshot();
check('学生登录进入学生端', s.hash.includes('/student/'), `hash=${s.hash} text=${(s.text || '').slice(0, 100)}`);
drainErrors('student-login');
for (const [hash, name] of [['#/student/schedules', '可预约时段'], ['#/student/bookings', '我的预约'], ['#/student/slots', '时段班课'], ['#/student/history', '上课历史'], ['#/student/info', '个人信息']]) {
  await navigate(BASE + '/' + hash, 2800);
  s = await snapshot();
  const ok = s.hash.includes(hash.replace('#', '')) && !/请求失败|获取.*失败|加载失败/.test(s.text || '');
  check(`学生端 ${name} 页面正常`, ok, `hash=${s.hash} text=${(s.text || '').slice(0, 140)}`);
  const issues = drainErrors(name);
  check(`学生端 ${name} 无控制台异常/失败请求`, issues === 0, `issues=${issues}`);
}

const studentInfoText = await evaluate(`(document.body.innerText || '')`);
check('学生个人信息页显示服务端头像上传入口（Phase A）', /更换头像/.test(studentInfoText || '') && !/获取信息失败|请求失败/.test(studentInfoText || ''), `text=${(studentInfoText || '').replace(/\\s+/g, ' ').slice(0, 160)}`);

console.log('\n=== 4.1 学生欢迎页：全量分页统计（原 pageSize=1000 修复） ===');
await navigate(BASE + '/#/welcome', 3000);
const welcomeInfo = await evaluate(`(() => { const cards = [...document.querySelectorAll('.text-2xl.font-bold')].map(el => ({ label: (el.nextElementSibling?.innerText || '').trim(), value: (el.innerText || '').trim() })).filter(c => c.label); return { cards, text: (document.body.innerText || '').replace(/\\s+/g, ' ').slice(0, 300) }; })()`);
const hoursCard = (welcomeInfo.cards || []).find(c => c.label === '剩余课时');
check('学生欢迎页统计正常加载（剩余课时 > 0）', !!hoursCard && Number(hoursCard.value) > 0, JSON.stringify(welcomeInfo.cards));
const welcomeIssues = drainErrors('student-welcome');
check('学生欢迎页无控制台异常/失败请求', welcomeIssues === 0, `issues=${welcomeIssues}`);

// P2-4：运行期篡改 localStorage 的 roles 不应越权进入管理端（路由以 Pinia/服务端角色为准）
const tamper = await evaluate(`(() => { const k = 'user-info'; const raw = localStorage.getItem(k); if (!raw) return { ok: false, keys: Object.keys(localStorage) }; const d = JSON.parse(raw); d.roles = ['admin']; d.userType = 'admin'; localStorage.setItem(k, JSON.stringify(d)); return { ok: true }; })()`);
if (tamper && tamper.ok) {
  await navigate(BASE + '/#/admin/dashboard', 2600);
  s = await snapshot();
  check('篡改 localStorage 角色无法进入管理端（以服务端/内存角色为准）', s.hash.includes('/error/403'), `hash=${s.hash} text=${(s.text || '').slice(0, 100)}`);
  drainErrors('role-tamper');
} else {
  check('篡改 localStorage 角色无法进入管理端（以服务端/内存角色为准）', false, `user-info not found: ${JSON.stringify(tamper)}`);
}

console.log('\n============================================================');
console.log(`UI 冒烟汇总：PASS=${pass}  FAIL=${fail}`);
if (fail) { console.log('失败项：\n - ' + failures.join('\n - ')); process.exitCode = 1; }
ws.close();
process.exit(fail ? 1 : 0);
