/**
 * 登录页 / 角色工作台 宽屏自适应冒烟（2026-12-30）
 *  - 登录页在 1920×1080 / 1600×900 / 1440×900 / 1366×768 / 1280×720 / 1024×768 / 768×1024 / 390×844：
 *      无横向溢出、无“演示账号”栏、整屏放得下（不出现纵向滚动条）；
 *  - 1920×1080 下登录内容垂直居中、超大屏放大（标题 68px、面板 470px、内容 1520px）；
 *  - 注册页 1920 / 1366 / 768：无溢出；
 *  - 教练排课 1920：内容水平居中（左右留白一致）、宽 1320px、卡片不被拉伸到全宽；
 *  - 学生我的预约 1920：宽 1240px 居中；管理端数据看板 1920：保持全宽数据表、无横向溢出；
 *  - 390 移动端：登录表单可见、无横向溢出（纵向可滚动）。
 *
 * 前置：前端已构建（指向当前后端）并启动 preview；需要无头 Edge + CDP。
 *   $env:LWT_UI_URL='http://127.0.0.1:8849'; $env:LWT_CDP_URL='http://127.0.0.1:9250'; node scripts/ui-adaptive-smoke.mjs
 */
const BASE = (process.env.LWT_UI_URL || "http://127.0.0.1:8849").replace(/\/+$/, "");
const CDP = process.env.LWT_CDP_URL || "http://127.0.0.1:9250";
const sleep = ms => new Promise(r => setTimeout(r, ms));
const targets = await (await fetch(CDP + "/json")).json();
const target = targets.find(t => t.type === "page");
if (!target) throw new Error("未找到 CDP 页面，请先启动 Edge --remote-debugging-port");
const ws = new WebSocket(target.webSocketDebuggerUrl);
await new Promise((resolve, reject) => {
  ws.onopen = resolve;
  ws.onerror = reject;
});
let seq = 0;
const pending = new Map();
const consoleErrors = [];
ws.onmessage = ev => {
  const m = JSON.parse(ev.data);
  if (m.method === "Runtime.exceptionThrown") {
    consoleErrors.push("EX:" + (m.params.exceptionDetails?.exception?.description || "").slice(0, 140));
  }
  if (m.method === "Runtime.consoleAPICalled" && m.params.type === "error") {
    consoleErrors.push("CE:" + m.params.args.map(a => a.value || a.description || "").join(" ").slice(0, 140));
  }
  if (m.id && pending.has(m.id)) {
    const p = pending.get(m.id);
    pending.delete(m.id);
    m.error ? p.reject(new Error(JSON.stringify(m.error))) : p.resolve(m.result);
  }
};
function send(method, params = {}) {
  return new Promise((resolve, reject) => {
    const id = ++seq;
    pending.set(id, { resolve, reject });
    ws.send(JSON.stringify({ id, method, params }));
  });
}
async function evaluate(expression) {
  const r = await send("Runtime.evaluate", { expression, awaitPromise: true, returnByValue: true });
  if (r.exceptionDetails) throw new Error(r.exceptionDetails.exception?.description || r.exceptionDetails.text);
  return r.result?.value;
}
async function shot(name) {
  const r = await send("Page.captureScreenshot", { format: "png", captureBeyondViewport: false });
  return r.data;
}

let pass = 0;
let fail = 0;
const failures = [];
function check(name, ok, detail = "") {
  if (ok) {
    pass++;
    console.log(`  PASS  ${name}${detail ? "  [" + detail + "]" : ""}`);
  } else {
    fail++;
    failures.push(name);
    console.log(`  FAIL  ${name}  [${detail}]`);
  }
}

async function viewport(w, h) {
  await send("Emulation.setDeviceMetricsOverride", {
    width: w,
    height: h,
    deviceScaleFactor: 1,
    mobile: w < 600
  });
  await send("Page.navigate", { url: BASE + "/#/login" });
  await sleep(2300);
}
async function clearStorage() {
  await evaluate(`(() => { try { localStorage.clear(); sessionStorage.clear(); } catch (e) {} return true; })()`).catch(() => {});
}
async function login(username, password) {
  await clearStorage();
  await send("Page.navigate", { url: "about:blank" });
  await sleep(400);
  await send("Page.navigate", { url: BASE + "/#/login" });
  await sleep(3400);
  const ok = await evaluate(`(() => {
    const setVal = (el, v) => { const s = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value').set; s.call(el, v); el.dispatchEvent(new Event('input', { bubbles: true })); el.dispatchEvent(new Event('change', { bubbles: true })); el.dispatchEvent(new Event('blur', { bubbles: true })); };
    const ins = [...document.querySelectorAll('input')];
    if (ins.length < 2) return false;
    setVal(ins[0], ${JSON.stringify(username)});
    setVal(ins[1], ${JSON.stringify(password)});
    [...document.querySelectorAll('button')].find(b => (b.innerText || '').trim() === '登录')?.click();
    return true;
  })()`);
  await sleep(5800);
  return ok;
}

await send("Page.enable");
await send("Runtime.enable");

console.log("=== 1. 登录页多尺寸自适应（无演示账号栏、不溢出、整屏放得下） ===");
const loginSizes = [
  [1920, 1080],
  [1600, 900],
  [1440, 900],
  [1366, 768],
  [1280, 720],
  [1024, 768],
  [768, 1024],
  [390, 844]
];
for (const [w, h] of loginSizes) {
  await viewport(w, h);
  const m = await evaluate(`(() => {
    const q = s => document.querySelector(s);
    const r = e => { if (!e) return null; const b = e.getBoundingClientRect(); return { x: Math.round(b.x), y: Math.round(b.y), w: Math.round(b.width), h: Math.round(b.height), bottom: Math.round(b.bottom), right: Math.round(b.right) }; };
    const panel = r(q('.ai-auth__panel')), main = r(q('.ai-auth__main')), foot = r(q('.ai-auth__foot')), h1 = r(q('.ai-hero h1'));
    return {
      vw: innerWidth, vh: innerHeight,
      docW: document.documentElement.scrollWidth, docH: document.documentElement.scrollHeight,
      hasDemo: !!q('.ai-demo-hint') || /演示账号/.test(document.body.innerText || ''),
      panel, main, foot, h1,
      h1Font: parseFloat(getComputedStyle(q('.ai-hero h1')).fontSize),
      inputs: [...document.querySelectorAll('.ai-auth__panel input')].length,
      loginBtn: [...document.querySelectorAll('.ai-auth__panel button')].some(b => (b.innerText || '').trim() === '登录'),
      panelCenter: panel ? panel.y + panel.h / 2 : null
    };
  })()`);
  const noOverflow = m.docW <= m.vw;
  const fits = m.docH <= m.vh + 1;
  const formVisible = m.inputs === 2 && m.loginBtn && m.panel && m.panel.bottom <= m.vh + 1;
  // 两列布局（≥1024）下登录面板应垂直居中；单列以内容整体居中即可
  const centered = m.vw >= 1024 ? Math.abs(m.panelCenter - m.vh / 2) <= 22 : true;
  check(
    `登录页 ${w}x${h}：无横向溢出、无“演示账号”、整屏放得下、表单可见、内容垂直居中`,
    noOverflow && fits && !m.hasDemo && formVisible && centered,
    `docW=${m.docW}/${m.vw} docH=${m.docH}/${m.vh} panel=${m.panel ? `${m.panel.w}px@${m.panel.y}~${m.panel.bottom}` : "null"} centerΔ=${m.panelCenter != null ? Math.round(m.panelCenter - m.vh / 2) : "n/a"} demo=${m.hasDemo}`
  );
  if (w === 1920) {
    check("1920×1080 超大屏放大：标题 68px、登录面板 470px、内容宽 1520px（左右各 200px 留白）",
      Math.round(m.h1Font) === 68 && m.panel?.w === 470 && m.main?.w === 1520 && m.main?.x === 200,
      `h1=${m.h1Font}px panel=${m.panel?.w} main=${m.main?.x}/${m.main?.w}`);
  }
  if (w === 1440) {
    check("1440×900 常规屏：标题约 51px、面板 470px、内容宽 1360px，避免过大/过小",
      m.h1Font >= 50 && m.h1Font <= 52 && m.panel?.w === 470 && m.main?.w === 1360,
      `h1=${m.h1Font.toFixed(1)}px panel=${m.panel?.w} main=${m.main?.w}`);
  }
  if (w === 1366) {
    check("1366×768 矮屏：自动压缩字号/留白（标题约 41px），无纵向滚动条",
      m.h1Font >= 40 && m.h1Font <= 42 && m.docH <= 768,
      `h1=${m.h1Font.toFixed(1)}px docH=${m.docH}`);
  }
  if (w === 768) {
    check("768×1024 平板竖屏：单列布局（Hero 在上、登录面板居中 480px）、无溢出",
      m.main && m.main.w <= 768 && m.panel?.w === 480 && Math.abs(m.panel.x + m.panel.w / 2 - 384) <= 2 && noOverflow,
      `panel=${m.panel?.x}/${m.panel?.w}`);
  }
}

console.log("\n=== 2. 注册页多尺寸（同壳自适应） ===");
for (const [w, h] of [[1920, 1080], [1366, 768], [768, 1024]]) {
  await send("Emulation.setDeviceMetricsOverride", { width: w, height: h, deviceScaleFactor: 1, mobile: w < 600 });
  await send("Page.navigate", { url: BASE + "/#/register" });
  await sleep(2000);
  const m = await evaluate(`(() => { const p = document.querySelector('.ai-auth__panel')?.getBoundingClientRect(); return { vw: innerWidth, vh: innerHeight, docW: document.documentElement.scrollWidth, docH: document.documentElement.scrollHeight, panel: p ? { x: Math.round(p.x), y: Math.round(p.y), w: Math.round(p.width), h: Math.round(p.height), bottom: Math.round(p.bottom) } : null }; })()`);
  check(`注册页 ${w}x${h}：无横向溢出、不超出视口左右、表单可操作`, m.docW <= m.vw && !!m.panel && m.panel.x >= 0 && m.panel.x + m.panel.w <= m.vw, `docW=${m.docW}/${m.vw} panel=${m.panel?.w}@${m.panel?.y}~${m.panel?.bottom}`);
}

console.log("\n=== 3. 1920×1080 角色工作台：固定宽度页面居中、宽屏适当加宽 ===");
await send("Emulation.setDeviceMetricsOverride", { width: 1920, height: 1080, deviceScaleFactor: 1, mobile: false });
await login("coach1", "coach123");
await send("Page.navigate", { url: BASE + "/#/coach/schedules" });
await sleep(4200);
const coach1920 = await evaluate(`(() => { const r = document.querySelector('.coach-schedules'); if (!r) return { noRoot: true, hash: location.hash }; const b = r.getBoundingClientRect(); const main = document.querySelector('.app-main')?.getBoundingClientRect(); const card = document.querySelector('.coach-schedule-card')?.getBoundingClientRect(); return { hash: location.hash, x: Math.round(b.x), w: Math.round(b.width), right: Math.round(b.right), vw: innerWidth, docW: document.documentElement.scrollWidth, mainX: main ? Math.round(main.x) : null, mainRight: main ? Math.round(main.right) : null, cardW: card ? Math.round(card.width) : null, cards: document.querySelectorAll('.coach-schedule-card').length }; })()`);
check("教练排课 1920：内容宽 1320px（原 1150 左偏→居中加宽）、左右留白相等、卡片不被拉满全宽",
  coach1920.hash === "#/coach/schedules" && coach1920.w === 1320 && Math.abs((coach1920.x - coach1920.mainX) - (coach1920.mainRight - coach1920.right)) <= 2 && coach1920.cardW < coach1920.w && coach1920.cards === 3 && coach1920.docW <= coach1920.vw,
  JSON.stringify(coach1920));

await send("Page.navigate", { url: BASE + "/#/coach/comments" });
await sleep(3800);
const coachComments1920 = await evaluate(`(() => { const r = document.querySelector('.coach-comments'); if (!r) return { noRoot: true, hash: location.hash }; const b = r.getBoundingClientRect(); const main = document.querySelector('.app-main')?.getBoundingClientRect(); return { hash: location.hash, x: Math.round(b.x), w: Math.round(b.width), right: Math.round(b.right), vw: innerWidth, docW: document.documentElement.scrollWidth, mainX: main ? Math.round(main.x) : null, mainRight: main ? Math.round(main.right) : null, cards: document.querySelectorAll('.comment-card').length }; })()`);
check("教练“课堂评语”1920：内容宽 1320px 居中（左右留白相等）、评语任务卡正常、无横向溢出",
  coachComments1920.hash === "#/coach/comments" && coachComments1920.w === 1320 && Math.abs((coachComments1920.x - coachComments1920.mainX) - (coachComments1920.mainRight - coachComments1920.right)) <= 2 && coachComments1920.cards >= 1 && coachComments1920.docW <= coachComments1920.vw,
  JSON.stringify(coachComments1920));

await clearStorage();
await login("student1", "student123");
await send("Page.navigate", { url: BASE + "/#/student/bookings" });
await sleep(3600);
const student1920 = await evaluate(`(() => { const r = document.querySelector('.student-bookings'); if (!r) return { noRoot: true, hash: location.hash }; const b = r.getBoundingClientRect(); const main = document.querySelector('.app-main')?.getBoundingClientRect(); return { hash: location.hash, x: Math.round(b.x), w: Math.round(b.width), right: Math.round(b.right), vw: innerWidth, docW: document.documentElement.scrollWidth, mainX: main ? Math.round(main.x) : null, mainRight: main ? Math.round(main.right) : null, cards: document.querySelectorAll('.booking-card').length }; })()`);
check("学生“我的预约”1920：内容宽 1240px、水平居中（左右留白相等）、5 条卡片正常、无横向溢出",
  student1920.hash === "#/student/bookings" && student1920.w === 1240 && Math.abs((student1920.x - student1920.mainX) - (student1920.mainRight - student1920.right)) <= 2 && student1920.cards === 5 && student1920.docW <= student1920.vw,
  JSON.stringify(student1920));

await send("Page.navigate", { url: BASE + "/#/student/comments" });
await sleep(3800);
const studentComments1920 = await evaluate(`(() => { const r = document.querySelector('.student-comments'); if (!r) return { noRoot: true, hash: location.hash }; const b = r.getBoundingClientRect(); const main = document.querySelector('.app-main')?.getBoundingClientRect(); return { hash: location.hash, x: Math.round(b.x), w: Math.round(b.width), right: Math.round(b.right), vw: innerWidth, docW: document.documentElement.scrollWidth, mainX: main ? Math.round(main.x) : null, mainRight: main ? Math.round(main.right) : null, cards: document.querySelectorAll('.stu-comment-card').length }; })()`);
check("学生“课堂评语”1920：内容宽 1240px 居中（左右留白相等）、评语卡正常、无横向溢出",
  studentComments1920.hash === "#/student/comments" && studentComments1920.w === 1240 && Math.abs((studentComments1920.x - studentComments1920.mainX) - (studentComments1920.mainRight - studentComments1920.right)) <= 2 && studentComments1920.cards >= 2 && studentComments1920.docW <= studentComments1920.vw,
  JSON.stringify(studentComments1920));

await clearStorage();
await login("admin", "admin123");
await send("Page.navigate", { url: BASE + "/#/admin/dashboard" });
await sleep(4200);
const admin1920 = await evaluate(`(() => { const r = document.querySelector('.p-6'); if (!r) return { noRoot: true, hash: location.hash }; const b = r.getBoundingClientRect(); return { hash: location.hash, x: Math.round(b.x), w: Math.round(b.width), vw: innerWidth, docW: document.documentElement.scrollWidth, canvases: document.querySelectorAll('canvas').length, charts: [...document.querySelectorAll('.el-card')].length }; })()`);
check("管理端数据看板 1920：保持全宽数据表/图表（内容宽 ≥1500px）、无横向溢出（数据密集页不被误收窄）",
  admin1920.hash === "#/admin/dashboard" && admin1920.w >= 1500 && admin1920.docW <= admin1920.vw && admin1920.canvases >= 1,
  JSON.stringify(admin1920));

console.log("\n=== 4. 390×844 移动端回归 ===");
await send("Emulation.setDeviceMetricsOverride", { width: 390, height: 844, deviceScaleFactor: 1, mobile: true });
await clearStorage();
await send("Page.navigate", { url: "about:blank" });
await sleep(300);
await send("Page.navigate", { url: BASE + "/#/login" });
await sleep(2400);
const mobile = await evaluate(`(() => { const i = document.querySelector('.ai-auth__panel input'); const b = document.querySelector('.ai-auth__panel button'); const r = document.querySelector('.ai-auth__panel')?.getBoundingClientRect(); return { vw: innerWidth, docW: document.documentElement.scrollWidth, inputs: document.querySelectorAll('.ai-auth__panel input').length, btn: [...document.querySelectorAll('.ai-auth__panel button')].some(x => (x.innerText || '').trim() === '登录'), panelW: r ? Math.round(r.width) : null, demo: /演示账号/.test(document.body.innerText || '') }; })()`);
check("390×844 登录页：宽 362px 面板、表单可见、无横向溢出、无演示账号；改动未破坏移动端",
  mobile.docW <= mobile.vw && mobile.inputs === 2 && mobile.btn && mobile.panelW === 362 && !mobile.demo,
  JSON.stringify(mobile));

check("控制台无异常/报错", consoleErrors.length === 0, consoleErrors.slice(0, 3).join(" | "));

console.log("\n========================================================");
console.log(`登录/工作台宽屏自适应冒烟汇总：PASS=${pass}  FAIL=${fail}`);
if (fail > 0) {
  console.log("失败项：");
  failures.forEach(f => console.log(" - " + f));
  process.exit(1);
}
process.exit(0);
