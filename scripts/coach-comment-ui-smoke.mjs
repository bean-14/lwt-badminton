/**
 * 教练课后评语 · UI 端到端冒烟（2027-01-02）
 *  - 教练1“课堂评语”页：统计/标签页/待写优先/搜索；390 布局、评语弹窗；空内容校验；快捷句、标签、评分；
 *    写评语（booking 55 郑小天）→ 已写；修改 → 更新；撤回 → 回待写（测试后恢复种子状态）；
 *  - 教练1“预约列表”：已完成卡片内嵌评语块 + “写评语/修改评语”按钮 + 共用编辑器弹窗；
 *  - 教练4（黄教练）为 student1 的 2026-12-21 课次写评语（booking 75，保留为最终演示：student1 第 3 条评语）；
 *  - 学生1“课堂评语”：3 条、平均 4.7、按教练筛选、含黄教练新评语、深色主题、390 移动端；
 *    上课历史内嵌教练评语 + 查看全部；我的预约已完成卡片“查看评语”跳转；
 *  - 全程新建的测试评语（booking 55）在开始时清理、结束时撤回；booking 75 的评语保留（可重复执行，开始会重置）。
 *
 * 用法（需 backend + preview）：
 *   $env:LWT_UI_URL='http://127.0.0.1:8848'; $env:LWT_API_URL='http://127.0.0.1:8081'; $env:LWT_CDP_URL='http://127.0.0.1:9352';
 *   node scripts/coach-comment-ui-smoke.mjs
 */
import fs from "node:fs";
import path from "node:path";

const BASE = (process.env.LWT_UI_URL || "http://127.0.0.1:8849").replace(/\/+$/, "");
const API = (process.env.LWT_API_URL || "http://127.0.0.1:8080").replace(/\/+$/, "");
const CDP = process.env.LWT_CDP_URL || "http://127.0.0.1:9250";
const OUT = process.env.LWT_SHOT_DIR || "C:/Users/Lenovo/Desktop/lwt/review/coach-comment-2027-01-02";
fs.mkdirSync(OUT, { recursive: true });

const sleep = ms => new Promise(r => setTimeout(r, ms));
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

// ---------- API（登录 / 清理 / 最终核对） ----------
async function apiLogin(username, password) {
  const r = await fetch(`${API}/auth/login`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ username, password })
  });
  const j = await r.json();
  if (j.code !== 200 || !j.data?.token) throw new Error(`API login ${username} failed`);
  return j.data.token;
}
async function api(method, p, token, body) {
  const r = await fetch(`${API}${p}`, {
    method,
    headers: { "Content-Type": "application/json", ...(token ? { Authorization: `Bearer ${token}` } : {}) },
    body: body === undefined ? undefined : JSON.stringify(body)
  });
  return r.json();
}
const coach1Token = await apiLogin("coach1", "coach123");
const coach4Token = await apiLogin("coach4", "coach123");
const student1Token = await apiLogin("student1", "student123");
// 开始前重置两个测试目标：55（coach1，本轮测试后撤回）、75（coach4，本轮写入并保留）
await api("DELETE", "/coach/comments/55", coach1Token);
await api("DELETE", "/coach/comments/75", coach4Token);

// ---------- CDP ----------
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
  if (m.method === "Runtime.exceptionThrown") consoleErrors.push("EX:" + (m.params.exceptionDetails?.exception?.description || "").slice(0, 140));
  if (m.method === "Runtime.consoleAPICalled" && m.params.type === "error") consoleErrors.push("CE:" + m.params.args.map(a => a.value || a.description || "").join(" ").slice(0, 140));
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
  fs.writeFileSync(path.join(OUT, name + ".png"), Buffer.from(r.data, "base64"));
  console.log("  shot:", name);
}
async function waitFor(expr, timeout = 7000, interval = 250) {
  const start = Date.now();
  while (Date.now() - start < timeout) {
    if (await evaluate(`(()=>{try{return !!(${expr})}catch(e){return false}})()`)) return true;
    await sleep(interval);
  }
  return false;
}
async function viewport(w, h) {
  await send("Emulation.setDeviceMetricsOverride", { width: w, height: h, deviceScaleFactor: 1, mobile: w < 600 });
  await sleep(500);
}
async function clearStorage() {
  await evaluate(`(() => { try { localStorage.clear(); sessionStorage.clear(); } catch (e) {} return true; })()`).catch(() => {});
}
async function login(username, password) {
  await clearStorage();
  await send("Page.navigate", { url: "about:blank" });
  await sleep(350);
  await send("Page.navigate", { url: BASE + "/#/login" });
  await sleep(3300);
  const ok = await evaluate(`(() => {
    const setVal = (el, v) => { const s = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value').set; s.call(el, v); el.dispatchEvent(new Event('input', { bubbles: true })); el.dispatchEvent(new Event('change', { bubbles: true })); el.dispatchEvent(new Event('blur', { bubbles: true })); };
    const ins = [...document.querySelectorAll('input')];
    if (ins.length < 2) return false;
    setVal(ins[0], ${JSON.stringify(username)});
    setVal(ins[1], ${JSON.stringify(password)});
    [...document.querySelectorAll('button')].find(b => (b.innerText || '').trim() === '登录')?.click();
    return true;
  })()`);
  await sleep(5700);
  return ok;
}
async function go(hash, wait = 3600) {
  await send("Page.navigate", { url: BASE + "/#" + hash });
  await sleep(wait);
}
async function clickBtn(text, scope = "document") {
  return await evaluate(`(() => {
    const root = ${scope === "dialog" ? "document.querySelector('.comment-dialog') || document" : scope === "msgbox" ? "document.querySelector('.el-message-box') || document" : "document"};
    const b = [...root.querySelectorAll('button')].find(b => (b.innerText || '').replace(/\\s+/g, ' ').trim().includes(${JSON.stringify(text)}) && !b.disabled && b.offsetParent !== null);
    if (!b) return false; b.click(); return true;
  })()`);
}
async function clickSel(sel) {
  return await evaluate(`(() => { const el = document.querySelector(${JSON.stringify(sel)}); if (!el) return false; el.click(); return true; })()`);
}
async function setValue(sel, value) {
  return await evaluate(`(() => {
    const el = document.querySelector(${JSON.stringify(sel)});
    if (!el) return false;
    const proto = el.tagName === 'TEXTAREA' ? window.HTMLTextAreaElement.prototype : window.HTMLInputElement.prototype;
    const s = Object.getOwnPropertyDescriptor(proto, 'value').set;
    s.call(el, ${JSON.stringify(value)});
    el.dispatchEvent(new Event('input', { bubbles: true }));
    el.dispatchEvent(new Event('change', { bubbles: true }));
    return true;
  })()`);
}
const textOf = async sel => (await evaluate(`(document.querySelector(${JSON.stringify(sel)})?.innerText || '').replace(/\\s+/g, ' ').trim()`) || "");
const tabTexts = async () => await evaluate(`[...document.querySelectorAll('.comments-tab')].map(t => (t.innerText || '').replace(/\\s+/g, ' ').trim())`);
const summaryNums = async () => await evaluate(`[...document.querySelectorAll('.comments-stat__num')].map(e => (e.innerText || '').replace(/\\s+/g, ' ').trim().replace(/\\s*\\/5$/, ''))`);
const cardSel = bookingId => `.comment-card[data-booking-id="${bookingId}"]`;
async function clickTab(label) {
  return await evaluate(`(() => { const t = [...document.querySelectorAll('.comments-tab')].find(t => (t.innerText || '').replace(/\\s+/g, ' ').trim().startsWith(${JSON.stringify(label)})); if (!t) return false; t.click(); return true; })()`);
}
async function searchStudent(kw) {
  await setValue(".comments-search__input input", kw);
  await sleep(250);
  return await clickBtn("搜索");
}

await send("Page.enable");
await send("Runtime.enable");
await viewport(1440, 1000);

try {
  console.log("=== 1. 教练1“课堂评语”页：统计 / 标签页 / 待写优先 / 搜索 ===");
  await login("coach1", "coach123");
  await go("/coach/comments", 4200);
  const page1 = await evaluate(`(() => {
    const cards = [...document.querySelectorAll('.comment-card')];
    return {
      hash: location.hash, title: (document.querySelector('.comments-hero__title')?.innerText || '').trim(),
      stats: [...document.querySelectorAll('.comments-stat__num')].map(e => (e.innerText || '').replace(/\\s+/g, ' ').trim().replace(/\\s*\\/5$/, '')),
      tabs: [...document.querySelectorAll('.comments-tab')].map(t => (t.innerText || '').replace(/\\s+/g, ' ').trim()),
      cards: cards.length,
      pending: cards.filter(c => c.classList.contains('is-pending')).length,
      done: cards.filter(c => c.classList.contains('is-done')).length,
      order: cards.map(c => ({ id: c.dataset.bookingId, name: (c.querySelector('.cc-name')?.innerText || '').replace(/\\s+/g, ' ').trim(), pending: c.classList.contains('is-pending') })),
      allText: (document.querySelector('.comments-list')?.innerText || '').replace(/\\s+/g, ' '),
      docW: document.documentElement.scrollWidth, vw: innerWidth,
      err: /获取课堂评语列表失败|请求失败/.test(document.body.innerText || '')
    };
  })()`);
  check("登录 coach1 进入“课堂评语”：hero 统计 5 / 3 / 2 / 4.3，标签页 全部5·待写2·已写3，5 张任务卡，无报错",
    page1.hash === "#/coach/comments" && page1.title === "课堂评语" && page1.stats.join("|") === "5|3|2|4.3" && page1.tabs.join("|") === "全部 5|待写评语 2|已写评语 3" && page1.cards === 5 && !page1.err,
    `stats=${page1.stats.join("/")} tabs=${page1.tabs.join("|")}`);
  check("待写优先：前 2 张是郑小天待写（12-26、10-18），后 3 张已写含 王小明/刘小芳/孙三宝 种子评语与星级/标签",
    page1.pending === 2 && page1.done === 3 && page1.order[0].pending && page1.order[1].pending && page1.order[0].name.includes("郑小天") &&
      page1.allText.includes("小明今天反手高远球") && page1.allText.includes("小芳步法移动很积极") && page1.allText.includes("三宝的控球手感不错") && page1.allText.includes("已写评语") && page1.allText.includes("待写评语"),
    page1.order.map(o => o.id + ":" + (o.pending ? "待" : "已")).join(" "));
  await shot("coach-comments-light");

  // 标签页筛选
  await clickTab("待写评语");
  await sleep(900);
  const pendingView = await evaluate(`({cards:document.querySelectorAll('.comment-card').length,pending:document.querySelectorAll('.comment-card.is-pending').length,names:[...document.querySelectorAll('.comment-card .cc-name')].map(e=>(e.innerText||'').replace(/\\s+/g,' ').trim()),active:(document.querySelector('.comments-tab.is-active')?.innerText||'').replace(/\\s+/g,' ').trim()})`);
  check("切“待写评语”：2 张均为待写（郑小天 12-26 / 10-18），无已写卡片", pendingView.cards === 2 && pendingView.pending === 2 && pendingView.names.every(n => n.includes("郑小天")) && pendingView.active.startsWith("待写评语"), JSON.stringify(pendingView.names));
  await clickTab("已写评语");
  await sleep(900);
  const doneView = await evaluate(`({cards:document.querySelectorAll('.comment-card').length,done:document.querySelectorAll('.comment-card.is-done').length,hasWriteBtn:!!document.querySelector('.comment-card .cc-write'),first:(document.querySelector('.comment-card .cc-content')?.innerText||'').slice(0,24)})`);
  check("切“已写评语”：3 张均为已写，含正文预览与“修改评语/撤回”操作", doneView.cards === 3 && doneView.done === 3 && doneView.hasWriteBtn && doneView.first.length > 0, JSON.stringify(doneView));
  await searchStudent("王小明");
  await sleep(1000);
  const searchView = await evaluate(`({cards:document.querySelectorAll('.comment-card').length,name:(document.querySelector('.comment-card .cc-name')?.innerText||'').replace(/\\s+/g,' ').trim(),tabs:[...document.querySelectorAll('.comments-tab')].map(t=>(t.innerText||'').replace(/\\s+/g,' ').trim())})`);
  check("搜索“王小明”：结果 1 张（已写王小明），标签页计数仍为 全部5/待写2/已写3", searchView.cards === 1 && searchView.name.includes("王小明") && searchView.tabs.join("|") === "全部 5|待写评语 2|已写评语 3", searchView.name);
  await setValue(".comments-search__input input", "");
  await sleep(250);
  await clickBtn("搜索");
  await sleep(700);
  await clickTab("全部");
  await sleep(900);
  check("清空搜索并回“全部”：恢复 5 张任务卡", (await evaluate(`document.querySelectorAll('.comment-card').length`)) === 5);

  console.log("\n=== 2. 390 移动端：课堂评语页 + 评语弹窗 ===");
  await viewport(390, 844);
  await sleep(900);
  const mobileCoach = await evaluate(`(() => { const r = document.querySelector('.coach-comments')?.getBoundingClientRect(); return { docW: document.documentElement.scrollWidth, vw: innerWidth, w: r ? Math.round(r.width) : 0, cards: document.querySelectorAll('.comment-card').length, statsCols: getComputedStyle(document.querySelector('.comments-hero__stats')).gridTemplateColumns, writeBtn: !!document.querySelector('.comment-card.is-pending .cc-write') }; })()`);
  check("390×844 课堂评语页：无横向溢出（docW=390）、统计 2 列、卡片与“写评语”按钮可见", mobileCoach.docW <= mobileCoach.vw && mobileCoach.cards === 5 && mobileCoach.writeBtn && mobileCoach.statsCols.split(" ").length === 2, JSON.stringify(mobileCoach));
  await shot("coach-comments-mobile-390");
  await clickSel(".comment-card.is-pending .cc-write");
  await sleep(1200);
  const mobileDlg = await evaluate(`(() => { const d = document.querySelector('.comment-dialog'); if (!d || !d.offsetParent) return null; const r = d.getBoundingClientRect(); const f = d.querySelector('.comment-save')?.getBoundingClientRect(); const ta = d.querySelector('textarea')?.getBoundingClientRect(); return { left: Math.round(r.left), right: Math.round(r.right), w: Math.round(r.width), h: Math.round(r.height), vw: innerWidth, vh: innerHeight, saveVisible: !!f && f.bottom <= innerHeight, taVisible: !!ta && ta.height > 60, docW: document.documentElement.scrollWidth }; })()`);
  check("390 评语弹窗：宽度不超出屏幕（≈374px）、保存按钮可见、正文输入区可编辑", !!mobileDlg && mobileDlg.left >= 0 && mobileDlg.right <= mobileDlg.vw && mobileDlg.docW <= mobileDlg.vw && mobileDlg.saveVisible && mobileDlg.taVisible, JSON.stringify(mobileDlg));
  await shot("coach-comment-dialog-mobile-390");
  await clickBtn("取消", "dialog");
  await sleep(800);
  await viewport(1440, 1000);
  await sleep(900);

  console.log("\n=== 3. 撰写评语（booking 55 郑小天）：空内容校验 → 快捷句/标签/星级 → 保存 ===");
  await clickSel(`${cardSel(55)} .cc-write`);
  await sleep(1200);
  const dlgDefault = await evaluate(`(() => { const d = document.querySelector('.comment-dialog'); if (!d || !d.offsetParent) return null; return { title: (d.querySelector('.comment-head__title')?.innerText || '').trim(), text: (d.innerText || '').replace(/\\s+/g, ' '), stars: d.querySelectorAll('.comment-star').length, activeStars: d.querySelectorAll('.comment-star.is-active').length, tags: [...d.querySelectorAll('.comment-tag')].map(t => (t.innerText || '').trim()), save: (d.querySelector('.comment-save')?.innerText || '').replace(/\\s+/g, ' ').trim(), ta: d.querySelector('textarea')?.value || '' }; })()`);
  check("点“写评语”打开弹窗：标题“撰写课堂评语”，郑小天 / 2026-12-26 / 15:00–17:00 / 演示馆 / 待写评语；默认 5 星、6 个标签、空正文",
    !!dlgDefault && dlgDefault.title === "撰写课堂评语" && dlgDefault.text.includes("郑小天") && dlgDefault.text.includes("2026-12-26") && dlgDefault.text.includes("15:00–17:00") && dlgDefault.text.includes("演示馆") && dlgDefault.text.includes("待写评语") && dlgDefault.stars === 5 && dlgDefault.activeStars === 5 && dlgDefault.tags.length === 6 && dlgDefault.ta === "" && dlgDefault.save === "保存评语",
    dlgDefault ? `${dlgDefault.title} | ${dlgDefault.save}` : "no dialog");
  await shot("coach-comment-dialog-light");
  // 空内容保存 → 前端校验提示，不关闭
  await clickSel(".comment-dialog .comment-save");
  await sleep(600);
  const emptyErr = await evaluate(`(() => { const d = document.querySelector('.comment-dialog'); return { open: !!d && !!d.offsetParent, err: (d?.querySelector('.comment-error')?.innerText || '').trim(), cardsDone: document.querySelectorAll('.comment-card.is-done').length }; })()`);
  check("空内容点保存：弹窗不关闭、显示“请填写评语内容…”校验提示，不产生评语（已写仍 3）", emptyErr.open && emptyErr.err.includes("请填写评语内容") && emptyErr.cardsDone === 3, JSON.stringify(emptyErr));
  // 快捷句追加
  await clickBtn("鼓励进步", "dialog");
  await sleep(350);
  const phrase1 = await evaluate(`document.querySelector('.comment-dialog textarea')?.value || ''`);
  await clickBtn("技术要点", "dialog");
  await sleep(350);
  const phrase2 = await evaluate(`document.querySelector('.comment-dialog textarea')?.value || ''`);
check("快捷句：“鼓励进步”填入正文；“技术要点”追加到正文（换行，可继续编辑）", phrase1.includes("今天课堂专注度很高") && phrase2.includes("今天课堂专注度很高") && phrase2.includes("技术动作要点") && phrase2.includes("\n") && phrase2.length > phrase1.length, `len ${phrase1.length}→${phrase2.length}`);
  // 写入最终内容、选标签、4 星
  const finalContent = "【UI冒烟】郑小天今天启动步很积极，反手过渡球更稳了。建议课后每天做 10 分钟跳绳与挥拍练习，下次课重点练后退步法。";
  await setValue(".comment-dialog textarea", finalContent);
  await sleep(300);
  await evaluate(`(() => { [...document.querySelectorAll('.comment-dialog .comment-tag')].find(b => b.innerText.trim() === '进步明显')?.click(); [...document.querySelectorAll('.comment-dialog .comment-tag')].find(b => b.innerText.trim() === '课堂专注')?.click(); [...document.querySelectorAll('.comment-dialog .comment-star')][3]?.click(); return true; })()`);
  await sleep(500);
  const filled = await evaluate(`({ activeStars: document.querySelectorAll('.comment-dialog .comment-star.is-active').length, activeTags: [...document.querySelectorAll('.comment-dialog .comment-tag.is-active')].map(t => t.innerText.trim()), value: document.querySelector('.comment-dialog textarea')?.value || '', label: (document.querySelector('.comment-dialog .comment-field__value')?.innerText || '').trim() })`);
  check("弹窗状态：4 星（“不错”）、已选标签 进步明显/课堂专注、正文为最终内容", filled.activeStars === 4 && filled.activeTags.length === 2 && filled.activeTags.includes("进步明显") && filled.activeTags.includes("课堂专注") && filled.value === finalContent && filled.label === "不错", JSON.stringify({ ...filled, value: filled.value.slice(0, 12) }));
  await shot("coach-comment-dialog-filled-light");
  await clickSel(".comment-dialog .comment-save");
  const savedOk = await waitFor(`!document.querySelector('.comment-dialog')?.offsetParent && document.querySelector(${JSON.stringify(cardSel(55))})?.classList.contains('is-done')`, 9000);
  await sleep(800);
  const afterSave = await evaluate(`(() => { const c = document.querySelector(${JSON.stringify(cardSel(55))}); return { stats: [...document.querySelectorAll('.comments-stat__num')].map(e => (e.innerText || '').replace(/\\s+/g, ' ').trim().replace(/\\s*\\/5$/, '')), tabs: [...document.querySelectorAll('.comments-tab')].map(t => (t.innerText || '').replace(/\\s+/g, ' ').trim().replace(/\\s*\\/5$/, '')), done: document.querySelectorAll('.comment-card.is-done').length, pending: document.querySelectorAll('.comment-card.is-pending').length, cardText: (c?.innerText || '').replace(/\\s+/g, ' '), content: (c?.querySelector('.cc-content')?.innerText || ''), stars: c?.querySelectorAll('.cc-rating__star.is-on').length, tags: [...(c?.querySelectorAll('.cc-tag') || [])].map(t => t.innerText.trim().replace(/\\s*\\/5$/, '')), btn: (c?.querySelector('.cc-write')?.innerText || '').trim().replace(/\\s*\\/5$/, '') }; })()`);
  check("保存成功：弹窗关闭；booking 55 变已写（正文/4 星/标签 进步明显·课堂专注/按钮“修改评语”）；统计 5/4/1、平均 4.3、已写 4 / 待写 1",
    savedOk && afterSave.done === 4 && afterSave.pending === 1 && afterSave.stats.join("|") === "5|4|1|4.3" && afterSave.tabs.join("|") === "全部 5|待写评语 1|已写评语 4" && afterSave.content.includes("UI冒烟") && afterSave.stars === 4 && afterSave.tags.join(",") === "进步明显,课堂专注" && afterSave.btn === "修改评语",
    `saved=${savedOk} stats=${afterSave.stats.join("/")} content=${afterSave.content.slice(0, 10)} stars=${afterSave.stars} tags=${afterSave.tags}`);
  await shot("coach-comments-after-save-light");

  console.log("\n=== 4. 修改评语（回填 + 保存） ===");
  await clickSel(`${cardSel(55)} .cc-write`);
  await sleep(1100);
  const editDlg = await evaluate(`(() => { const d = document.querySelector('.comment-dialog'); if (!d || !d.offsetParent) return null; return { title: (d.querySelector('.comment-head__title')?.innerText || '').trim(), value: d.querySelector('textarea')?.value || '', activeStars: d.querySelectorAll('.comment-star.is-active').length, activeTags: [...d.querySelectorAll('.comment-tag.is-active')].map(t => t.innerText.trim()), save: (d.querySelector('.comment-save')?.innerText || '').replace(/\\s+/g, ' ').trim(), text: (d.innerText || '').replace(/\\s+/g, ' ') }; })()`);
  check("修改评语回填：标题“修改课堂评语”、正文/4 星/两个标签原样带出、按钮“保存修改”", !!editDlg && editDlg.title === "修改课堂评语" && editDlg.value === finalContent && editDlg.activeStars === 4 && editDlg.activeTags.length === 2 && editDlg.activeTags.includes("进步明显") && editDlg.activeTags.includes("课堂专注") && editDlg.save === "保存修改" && editDlg.text.includes("已写评语 · 可修改"), editDlg ? editDlg.title : "no dialog");
  const editedContent = finalContent + "（已修改：下周重点练后退步法）";
  await setValue(".comment-dialog textarea", editedContent);
  await sleep(300);
  await clickSel(".comment-dialog .comment-save");
  await waitFor(`!document.querySelector('.comment-dialog')?.offsetParent`, 9000);
  await sleep(900);
  const afterEdit = await evaluate(`(() => { const c = document.querySelector(${JSON.stringify(cardSel(55))}); return { content: (c?.querySelector('.cc-content')?.innerText || ''), stats: [...document.querySelectorAll('.comments-stat__num')].map(e => (e.innerText || '').replace(/\\s+/g, ' ').trim().replace(/\\s*\\/5$/, '')), done: document.querySelectorAll('.comment-card.is-done').length }; })()`);
  check("修改保存：卡片正文更新为“已修改…”，仍只有 1 条（已写仍 4、统计 5/4/1/4.3，不重复新增）", afterEdit.content.includes("已修改：下周重点练后退步法") && afterEdit.done === 4 && afterEdit.stats.join("|") === "5|4|1|4.3", `content=${afterEdit.content.slice(-14)} stats=${afterEdit.stats.join("/")}`);
  await clickTab("已写评语");
  await sleep(900);
  const editCardInDone = await evaluate(`!!document.querySelector(${JSON.stringify(cardSel(55))})?.classList.contains('is-done')`);
  check("“已写评语”标签下也能看到刚修改的 booking 55（4 张已写）", editCardInDone && (await evaluate(`document.querySelectorAll('.comment-card.is-done').length`)) === 4);
  await clickTab("全部");
  await sleep(900);

  console.log("\n=== 5. 撤回评语（确认框 → 再想想 → 确认撤回）→ 恢复待写 ===");
  await clickSel(`${cardSel(55)} .cc-withdraw`);
  await sleep(700);
  const confirmText = await evaluate(`(document.querySelector('.el-message-box')?.innerText || '').replace(/\\s+/g, ' ').trim()`);
  check("点“撤回”弹出确认框：包含学生/日期与“撤回后学生端将不再显示”的说明", /撤回评语/.test(confirmText) && confirmText.includes("郑小天") && confirmText.includes("2026-12-26") && confirmText.includes("学生端将不再显示"), confirmText.slice(0, 80));
  await clickBtn("再想想", "msgbox");
  await sleep(800);
  check("确认框点“再想想”：不撤回，booking 55 仍为已写", await evaluate(`document.querySelector(${JSON.stringify(cardSel(55))})?.classList.contains('is-done') === true`));
  await clickSel(`${cardSel(55)} .cc-withdraw`);
  await sleep(700);
  await clickBtn("确认撤回", "msgbox");
  const withdrawOk = await waitFor(`document.querySelector(${JSON.stringify(cardSel(55))})?.classList.contains('is-pending')`, 8000);
  await sleep(900);
  const afterWithdraw = await evaluate(`(() => { const c = document.querySelector(${JSON.stringify(cardSel(55))}); return { stats: [...document.querySelectorAll('.comments-stat__num')].map(e => (e.innerText || '').replace(/\\s+/g, ' ').trim().replace(/\\s*\\/5$/, '')), tabs: [...document.querySelectorAll('.comments-tab')].map(t => (t.innerText || '').replace(/\\s+/g, ' ').trim().replace(/\\s*\\/5$/, '')), pending: document.querySelectorAll('.comment-card.is-pending').length, contentCount: document.querySelectorAll('.comment-card .cc-content').length, cardComment: !!c?.querySelector('.cc-comment'), btn: (c?.querySelector('.cc-write')?.innerText || '').trim().replace(/\\s*\\/5$/, '') }; })()`);
  check("确认撤回：booking 55 回待写（无评语正文），“写评语”按钮回来；统计恢复 5/3/2、平均 4.3、待写 2 / 已写 3",
    withdrawOk && afterWithdraw.pending === 2 && afterWithdraw.contentCount === 3 && !afterWithdraw.cardComment && afterWithdraw.btn === "写评语" && afterWithdraw.stats.join("|") === "5|3|2|4.3" && afterWithdraw.tabs.join("|") === "全部 5|待写评语 2|已写评语 3",
    `withdraw=${withdrawOk} stats=${afterWithdraw.stats.join("/")} tabs=${afterWithdraw.tabs.join("|")}`);

  console.log("\n=== 6. 教练“预约列表”：已完成卡片内嵌评语 + 写/修改按钮 + 共用编辑器 ===");
  await go("/coach/bookings", 3800);
  const bookingsView = await evaluate(`(() => { const cards = [...document.querySelectorAll('.coach-booking-card')]; const done = cards.filter(c => c.classList.contains('status-completed')); return { total: (document.body.innerText.match(/共\\s*(\\d+)\\s*条/) || [])[1] || '', pageCards: cards.length, doneCards: done.length, commentBlocks: document.querySelectorAll('.cb-comment').length, doneCommentBlocks: done.filter(c => c.querySelector('.cb-comment')).length, links: done.filter(c => c.querySelector('.cb-comment__content')).length, btns: [...document.querySelectorAll('.cb-comment-btn')].map(b => b.innerText.trim()), writeBtns: done.filter(c => (c.querySelector('.cb-comment-btn')?.innerText || '').trim() === '写评语').length, editBtns: done.filter(c => (c.querySelector('.cb-comment-btn')?.innerText || '').trim() === '修改评语').length }; })()`);
  check("预约列表已完成卡片内嵌“教练评语”块 + “写评语/修改评语”按钮（当前页 4 张完成：已写可修改、待写可写；共 11 条）",
    bookingsView.total === "11" && bookingsView.doneCards === 4 && bookingsView.doneCommentBlocks === 4 && bookingsView.links >= 2 && bookingsView.writeBtns >= 1 && bookingsView.editBtns >= 2 && bookingsView.writeBtns + bookingsView.editBtns === 4,
    JSON.stringify(bookingsView));
  // 滚到底部展示已完成卡片 + 评语
  await evaluate(`(() => { const w = document.querySelector('.app-main .el-scrollbar__wrap'); if (w) w.scrollTop = w.scrollHeight; return true; })()`);
  await sleep(800);
  await shot("coach-bookings-comment-light");
  await evaluate(`(() => { const c = [...document.querySelectorAll('.coach-booking-card.status-completed')].find(c => c.querySelector('.cb-comment-btn')); c?.querySelector('.cb-comment-btn')?.click(); return true; })()`);
  await sleep(1200);
  const fromBookingsDlg = await evaluate(`(() => { const d = document.querySelector('.comment-dialog'); return d && d.offsetParent ? { title: (d.querySelector('.comment-head__title')?.innerText || '').trim(), text: (d.innerText || '').replace(/\\s+/g, ' ') } : null; })()`);
  check("预约列表点“写评语/修改评语”打开同一个评语编辑器（含学生与课程信息）", !!fromBookingsDlg && /课堂评语/.test(fromBookingsDlg.title || "") && /郑小天|刘小芳|孙三宝/.test(fromBookingsDlg.text || ""), fromBookingsDlg?.title);
  await clickBtn("取消", "dialog");
  await sleep(800);

  console.log("\n=== 7. 教练4（黄教练）为 student1 写评语：搜索 Student Zhang → booking 75 待写 → 已写（保留为最终演示） ===");
  await login("coach4", "coach123");
  await go("/coach/comments", 4200);
  const c4Before = await evaluate(`(() => { const cards = [...document.querySelectorAll('.comment-card')]; return { stats: [...document.querySelectorAll('.comments-stat__num')].map(e => (e.innerText || '').replace(/\\s+/g, ' ').trim().replace(/\\s*\\/5$/, '')), cards: cards.length, pending: cards.filter(c => c.classList.contains('is-pending')).length, tabs: [...document.querySelectorAll('.comments-tab')].map(t => (t.innerText || '').replace(/\\s+/g, ' ').trim()) }; })()`);
  check("黄教练初始：已完成 28 / 已写 0 / 待写 28（平均 —）；标签页 全部28·待写28·已写0；第一页 10 张待写", c4Before.stats.join("|") === "28|0|28|—" && c4Before.tabs.join("|") === "全部 28|待写评语 28|已写评语 0" && c4Before.cards === 10 && c4Before.pending === 10, `stats=${c4Before.stats.join("/")} tabs=${c4Before.tabs.join("|")}`);
  await searchStudent("Student Zhang");
  await sleep(1100);
  const c4Target = await evaluate(`(() => { const cards = [...document.querySelectorAll('.comment-card')]; return { cards: cards.length, id: cards[0]?.dataset.bookingId, pending: cards[0]?.classList.contains('is-pending'), text: (cards[0]?.innerText || '').replace(/\\s+/g, ' '), tabs: [...document.querySelectorAll('.comments-tab')].map(t => (t.innerText || '').replace(/\\s+/g, ' ').trim()) }; })()`);
  check("搜索 Student Zhang：命中唯一课次 booking 75（2026-12-21 · 18:00–19:30 · 演示馆，待写）；标签页计数仍为全量 28/28/0", c4Target.cards === 1 && c4Target.id === "75" && c4Target.pending && c4Target.text.includes("Student Zhang") && c4Target.text.includes("2026-12-21") && c4Target.text.includes("18:00–19:30") && c4Target.tabs.join("|") === "全部 28|待写评语 28|已写评语 0", JSON.stringify({ id: c4Target.id, tabs: c4Target.tabs }));
  await clickSel(`${cardSel(75)} .cc-write`);
  await sleep(1200);
  const c4Dlg = await evaluate(`(() => { const d = document.querySelector('.comment-dialog'); return d && d.offsetParent ? { title: (d.querySelector('.comment-head__title')?.innerText || '').trim(), text: (d.innerText || '').replace(/\\s+/g, ' ') } : null; })()`);
  check("黄教练打开 booking 75 评语弹窗：标题“撰写课堂评语”，含 Student Zhang/2026-12-21/演示馆/待写评语", !!c4Dlg && c4Dlg.title === "撰写课堂评语" && c4Dlg.text.includes("Student Zhang") && c4Dlg.text.includes("2026-12-21") && c4Dlg.text.includes("演示馆") && c4Dlg.text.includes("待写评语"), c4Dlg?.title);
  const c4Content = "【黄教练评语】课堂参与度很高，前后场串联意识有提升。网前扑球注意手腕放松、不要过早举拍；继续坚持每周两次训练，状态会更稳定。";
  await setValue(".comment-dialog textarea", c4Content);
  await sleep(250);
  await evaluate(`(() => { [...document.querySelectorAll('.comment-dialog .comment-tag')].find(b => b.innerText.trim() === '进步明显')?.click(); [...document.querySelectorAll('.comment-dialog .comment-tag')].find(b => b.innerText.trim() === '课堂专注')?.click(); return true; })()`);
  await sleep(400);
  await clickSel(".comment-dialog .comment-save");
  await waitFor(`!document.querySelector('.comment-dialog')?.offsetParent`, 9000);
  await sleep(1200);
  const c4After = await evaluate(`(() => { const cards = [...document.querySelectorAll('.comment-card')]; const c = cards[0]; return { stats: [...document.querySelectorAll('.comments-stat__num')].map(e => (e.innerText || '').replace(/\\s+/g, ' ').trim().replace(/\\s*\\/5$/, '')), tabs: [...document.querySelectorAll('.comments-tab')].map(t => (t.innerText || '').replace(/\\s+/g, ' ').trim()), cards: cards.length, done: c?.classList.contains('is-done'), pending: c?.classList.contains('is-pending'), content: (c?.querySelector('.cc-content')?.innerText || ''), tags: [...(c?.querySelectorAll('.cc-tag') || [])].map(t => t.innerText.trim()), stars: c?.querySelectorAll('.cc-rating__star.is-on').length || 0 }; })()`);
  check("黄教练写入 booking 75 成功：卡片变已写（正文/5★/进步明显·课堂专注）；统计 28/1/27、平均 5；标签页 全部28·待写27·已写1",
    c4After.done && !c4After.pending && c4After.stats.join("|") === "28|1|27|5.0" && c4After.tabs.join("|") === "全部 28|待写评语 27|已写评语 1" && c4After.content.includes("黄教练评语") && c4After.tags.length === 2 && c4After.tags.includes("进步明显") && c4After.tags.includes("课堂专注") && c4After.stars === 5,
    `stats=${c4After.stats.join("/")} tags=${c4After.tags}`);
  await shot("coach4-comment-done-light");

  console.log("\n=== 8. 学生1“课堂评语”：3 条（含黄教练新评语）、平均 4.7、教练筛选 ===");
  await login("student1", "student123");
  await go("/student/comments", 4200);
  const stuPage = await evaluate(`(() => { const cards = [...document.querySelectorAll('.stu-comment-card')]; return { hash: location.hash, title: (document.querySelector('.stu-comments-hero__title')?.innerText || '').trim(), stats: [...document.querySelectorAll('.stu-stat__num')].map(e => (e.innerText || '').replace(/\\s+/g, ' ').trim().replace(/\\s*\\/5$/, '')), pills: [...document.querySelectorAll('.stu-coach-pill')].map(p => (p.innerText || '').replace(/\\s+/g, ' ').trim()), cards: cards.length, order: cards.map(c => ({ id: c.dataset.bookingId, name: (c.querySelector('.sc-name')?.innerText || '').replace(/\\s+/g, ' ').trim(), date: (c.querySelector('.sc-meta')?.innerText || '').replace(/\\s+/g, ' ').trim(), content: (c.querySelector('.sc-content')?.innerText || '').slice(0, 22), stars: c.querySelectorAll('.sc-star.is-on').length, tags: [...c.querySelectorAll('.sc-tag')].map(t => t.innerText.replace(/^#\\s*/, '').trim()) })), docW: document.documentElement.scrollWidth, err: /获取课堂评语失败|请求失败/.test(document.body.innerText || '') }; })()`);
  const huangCard = stuPage.order.find(o => o.id === "75");
  check("student1 课堂评语：3 条评语 / 平均 4.7 / 3 位评语教练 / 最近 12-27；教练胶囊 全部教练3 + 林教练1 + 黄教练1 + 测试教练1",
    stuPage.hash === "#/student/comments" && stuPage.title === "课堂评语" && stuPage.stats.join("|") === "3|4.7|3|12-27" && stuPage.pills.join("|") === "全部教练 3|林教练 1|黄教练 1|测试教练 1" && stuPage.cards === 3 && !stuPage.err,
    `stats=${stuPage.stats.join("/")} pills=${stuPage.pills.join("|")}`);
  check("学生端 3 条按日期倒序：林教练 12-27（5★）→ 黄教练 12-21（5★ 新评语）→ 测试教练 12-15（4★）；黄教练评语正文/标签/星级正确",
    stuPage.order[0]?.id === "73" && stuPage.order[0]?.name.includes("林教练") && stuPage.order[0]?.stars === 5 && stuPage.order[1]?.id === "75" && stuPage.order[1]?.name.includes("黄教练") && stuPage.order[1]?.stars === 5 && huangCard?.content.includes("黄教练评语") && huangCard?.tags.join(",") === "进步明显,课堂专注" && huangCard?.date.includes("2026-12-21") && huangCard?.date.includes("18:00–19:30") && stuPage.order[2]?.id === "76" && stuPage.order[2]?.stars === 4,
    stuPage.order.map(o => `${o.id}:${o.name}:${o.stars}★`).join(" | "));
  await shot("student-comments-light");
  await evaluate(`(() => { [...document.querySelectorAll('.stu-coach-pill')].find(p => (p.innerText || '').includes('黄教练'))?.click(); return true; })()`);
  await sleep(800);
  const filterView = await evaluate(`({ cards: document.querySelectorAll('.stu-comment-card').length, ids: [...document.querySelectorAll('.stu-comment-card')].map(c => c.dataset.bookingId), active: (document.querySelector('.stu-coach-pill.is-active')?.innerText || '').replace(/\\s+/g, ' ').trim(), text: (document.querySelector('.stu-comment-card')?.innerText || '').replace(/\\s+/g, ' ') })`);
  check("点“黄教练”胶囊：只显示黄教练的 1 条评语（booking 75，含刚写入正文）", filterView.cards === 1 && filterView.ids[0] === "75" && filterView.active.startsWith("黄教练") && filterView.text.includes("黄教练评语"), JSON.stringify({ cards: filterView.cards, active: filterView.active }));
  await shot("student-comments-coach-filter-light");
  await evaluate(`(() => { [...document.querySelectorAll('.stu-coach-pill')].find(p => (p.innerText || '').includes('全部教练'))?.click(); return true; })()`);
  await sleep(700);

  console.log("\n=== 9. 学生端深色主题 ===");
  await clickSel("#theme-toggle");
  await sleep(1300);
  const dark = await evaluate(`(() => { const c = document.querySelector('.stu-comment-card'); return { dark: document.documentElement.classList.contains('dark'), bg: c ? getComputedStyle(c).backgroundColor : '', cards: document.querySelectorAll('.stu-comment-card').length }; })()`);
  check("深色主题：html.dark 生效、评语卡片仍正常显示（3 张）", dark.dark && dark.cards === 3, JSON.stringify(dark));
  await shot("student-comments-dark");
  await clickSel("#theme-toggle");
  await sleep(1100);

  console.log("\n=== 10. 学生“上课历史”内嵌评语 + 跳转；我的预约“查看评语” ===");
  await go("/student/history", 3800);
  const hist = await evaluate(`(() => { const cards = [...document.querySelectorAll('.record-card')]; const target = cards.find(c => (c.innerText || '').includes('2026-12-21')); return { cards: cards.length, comments: document.querySelectorAll('.record-comment').length, pendingHints: document.querySelectorAll('.record-comment.is-pending').length, targetText: (target?.innerText || '').replace(/\\s+/g, ' '), targetHasComment: !!target?.querySelector('.record-comment:not(.is-pending)'), link: !!target?.querySelector('.record-comment__more'), docW: document.documentElement.scrollWidth }; })()`);
  check("上课历史 3 条均内嵌“教练评语”（无待写提示）：12-21 黄教练评语含新正文/星级/标签 + “查看全部课堂评语”链接",
    hist.cards === 3 && hist.comments === 3 && hist.pendingHints === 0 && hist.targetHasComment && hist.targetText.includes("黄教练评语") && hist.targetText.includes("进步明显") && hist.link && hist.docW <= 1440,
    `cards=${hist.cards} comments=${hist.comments}`);
  await evaluate(`(() => { const w = document.querySelector('.app-main .el-scrollbar__wrap'); if (w) w.scrollTop = 180; return true; })()`);
  await sleep(500);
  await shot("student-history-comment-light");
  await clickSel(".record-comment__more");
  await sleep(1600);
  check("点“查看全部课堂评语”跳转到学生端课堂评语页", (await evaluate(`location.hash`)) === "#/student/comments");

  await go("/student/bookings", 3600);
  const stuBookings = await evaluate(`(() => ({ buttons: [...document.querySelectorAll('.booking-actions button')].map(b => (b.innerText || '').trim()), viewButtons: [...document.querySelectorAll('.booking-actions button')].filter(b => (b.innerText || '').trim() === '查看评语').length, cards: document.querySelectorAll('.booking-card').length }))()`);
  check("学生“我的预约”：3 张已完成且已写评语的卡片显示“查看评语”按钮（待确认/已确认卡片操作不变）", stuBookings.viewButtons === 3 && stuBookings.buttons.includes("取消预约") && stuBookings.buttons.includes("申请请假") && stuBookings.cards === 5, JSON.stringify(stuBookings));
  await evaluate(`(() => { [...document.querySelectorAll('.booking-actions button')].find(b => (b.innerText || '').trim() === '查看评语')?.click(); return true; })()`);
  await sleep(1600);
  check("点“查看评语”进入学生端课堂评语页", (await evaluate(`location.hash`)) === "#/student/comments");

  console.log("\n=== 11. 390 移动端：学生课堂评语 ===");
  await viewport(390, 844);
  await sleep(1200);
  const mobileStu = await evaluate(`(() => { const r = document.querySelector('.student-comments')?.getBoundingClientRect(); return { docW: document.documentElement.scrollWidth, vw: innerWidth, w: r ? Math.round(r.width) : 0, cards: document.querySelectorAll('.stu-comment-card').length, statsCols: getComputedStyle(document.querySelector('.stu-comments-hero__stats')).gridTemplateColumns, pills: document.querySelectorAll('.stu-coach-pill').length, more: !!document.querySelector('.stu-comment-card .sc-content') }; })()`);
  check("390×844 学生课堂评语：无横向溢出（docW=390）、统计 2 列、3 张评语卡与教练胶囊可见", mobileStu.docW <= mobileStu.vw && mobileStu.cards === 3 && mobileStu.pills >= 4 && mobileStu.statsCols.split(" ").length === 2 && mobileStu.more, JSON.stringify(mobileStu));
  await shot("student-comments-mobile-390");
  await viewport(1440, 1000);

  check("页面交互过程控制台无异常/报错", consoleErrors.length === 0, consoleErrors.slice(0, 3).join(" | "));
} finally {
  // 仅清理本轮用于测试的 booking 55 评语；booking 75（黄教练给 student1）保留为最终演示
  // 注意：UI 登录会刷新同一账号的会话，开始时拿到的 API token 可能已失效 → 这里重新登录再清理
  try {
    const t1 = await apiLogin("coach1", "coach123");
    await api("DELETE", "/coach/comments/55", t1);
  } catch {}
}

console.log("\n=== 12. 最终数据核对（API 重新登录，避免 UI 登录刷新会话） ===");
const fCoach1 = await apiLogin("coach1", "coach123");
const fCoach4 = await apiLogin("coach4", "coach123");
const fStudent1 = await apiLogin("student1", "student123");
const finalC1 = (await api("GET", "/coach/comments/summary", fCoach1)).data;
const finalC4 = (await api("GET", "/coach/comments/summary", fCoach4)).data;
const finalStu = (await api("GET", "/student/comments?pageNum=1&pageSize=20", fStudent1)).data;
const finalStuBookings = (await api("GET", "/student/bookings?pageNum=1&pageSize=20", fStudent1)).data;
check("最终：coach1 统计 5/3/2、平均 4.3（booking 55 测试评语已撤回）；coach4 28/1/27、平均 5；student1 3 条评语（booking 73/75/76）",
  finalC1?.total === 5 && finalC1?.commented === 3 && finalC1?.pending === 2 && finalC1?.averageRating === 4.3 &&
    finalC4?.total === 28 && finalC4?.commented === 1 && finalC4?.pending === 27 && finalC4?.averageRating === 5 &&
    finalStu?.total === 3 && finalStu.list.map(c => c.bookingId).sort((a, b) => a - b).join(",") === "73,75,76",
  JSON.stringify({ c1: finalC1, c4: finalC4, stuTotal: finalStu?.total, ids: finalStu?.list?.map(c => c.bookingId) }));
check("最终：student1 预约仍 5 条、其中已完成 3 条（评语不改课程/预约/统计）", finalStuBookings?.total === 5 && finalStuBookings.list.filter(b => b.status === "completed").length === 3, `bookings=${finalStuBookings?.total}`);
console.log("\n========================================================");
console.log(`教练课后评语 UI 端到端冒烟汇总：PASS=${pass}  FAIL=${fail}`);
if (fail > 0) {
  console.log("失败项：");
  failures.forEach(f => console.log(" - " + f));
  process.exit(1);
}
process.exit(0);
