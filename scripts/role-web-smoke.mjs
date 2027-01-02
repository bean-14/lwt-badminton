/**
 * 教练端 / 学生端 Web 页面冒烟（仿小程序内容：卡片式预约、我的预约、时段班课、历史统计、我的菜单、教练排课/预约）。
 * 依赖演示数据 `sql/seed-history-demo.sql` + `sql/seed-role-web-demo.sql`（student1 有 5 条预约/3 条历史/1 条时段班课报名；coach1 有 6 条预约）。
 *
 * 用法（先启动前端 8849 或 8848，并启动带远程调试端口的 Edge）：
 *   msedge --headless=new --remote-debugging-port=9294 --remote-allow-origins=* --user-data-dir=<临时目录> about:blank
 *   $env:LWT_UI_URL='http://127.0.0.1:8849'; $env:LWT_CDP_URL='http://127.0.0.1:9294'
 *   node scripts/role-web-smoke.mjs
 */
const BASE = (process.env.LWT_UI_URL || "http://127.0.0.1:8848").replace(/\/+$/, "");
const CDP = process.env.LWT_CDP_URL || "http://127.0.0.1:9294";
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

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

const list = await (await fetch(CDP + "/json")).json();
const target = list.find((t) => t.type === "page");
const ws = new WebSocket(target.webSocketDebuggerUrl);
await new Promise((res, rej) => { ws.onopen = res; ws.onerror = rej; });
let seq = 0;
const pending = new Map();
const errors = [];
ws.onmessage = (ev) => {
  const m = JSON.parse(ev.data);
  if (m.method === "Runtime.exceptionThrown") {
    errors.push("EX:" + (m.params.exceptionDetails?.exception?.description || m.params.exceptionDetails?.text || "").slice(0, 160));
  }
  if (m.method === "Runtime.consoleAPICalled" && m.params.type === "error") {
    errors.push("CE:" + m.params.args.map((a) => a.value || a.description || "").join(" ").slice(0, 160));
  }
  if (m.id && pending.has(m.id)) {
    const p = pending.get(m.id);
    pending.delete(m.id);
    m.error ? p.reject(new Error(JSON.stringify(m.error))) : p.resolve(m.result);
  }
};
const send = (method, params = {}) => new Promise((resolve, reject) => {
  const id = ++seq;
  pending.set(id, { resolve, reject });
  ws.send(JSON.stringify({ id, method, params }));
});
async function evaluate(expression) {
  const r = await send("Runtime.evaluate", { expression, awaitPromise: true, returnByValue: true });
  if (r.exceptionDetails) throw new Error(r.exceptionDetails.exception?.description || r.exceptionDetails.text);
  return r.result?.value;
}
async function navigate(url, wait = 2800) {
  await send("Page.navigate", { url });
  await sleep(wait);
}
async function login(username, password) {
  await evaluate(`(() => { try { localStorage.clear(); sessionStorage.clear(); document.cookie.split(';').forEach(c => { document.cookie = c.split('=')[0].trim() + '=;expires=Thu, 01 Jan 1970 00:00:00 GMT;path=/'; }); } catch (e) {} return true; })()`);
  await navigate(BASE + "/#/login", 2600);
  await evaluate(`(() => {
    const setVal = (el, v) => { const s = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value').set; s.call(el, v); el.dispatchEvent(new Event('input', { bubbles: true })); el.dispatchEvent(new Event('change', { bubbles: true })); el.dispatchEvent(new Event('blur', { bubbles: true })); };
    const ins = [...document.querySelectorAll('input')];
    setVal(ins.find(i => i.placeholder === '账号') || ins[0], ${JSON.stringify(username)});
    setVal(ins.find(i => i.placeholder === '密码') || ins[1], ${JSON.stringify(password)});
    [...document.querySelectorAll('button')].find(b => (b.innerText || '').trim() === '登录')?.click();
    return true;
  })()`);
  await sleep(4200);
}
async function bodyText() {
  return await evaluate(`(document.body.innerText || '').replace(/\\s+/g, ' ')`);
}
async function clickButtonByText(text, scope = "document") {
  return await evaluate(`(() => {
    const root = ${scope === "dialog" ? "document.querySelector('.el-dialog') || document" : scope === "messagebox" ? "document.querySelector('.el-message-box') || document" : "document"};
    const b = [...root.querySelectorAll('button')].find(b => (b.innerText || '').replace(/\\s+/g, ' ').trim() === ${JSON.stringify(text)} || (b.innerText || '').replace(/\\s+/g, ' ').trim().includes(${JSON.stringify(text)}));
    if (!b) return false;
    b.click();
    return true;
  })()`);
}

await send("Page.enable");
await send("Runtime.enable");
await send("Emulation.setDeviceMetricsOverride", { width: 1440, height: 1100, deviceScaleFactor: 1, mobile: false });

console.log("=== 1. 学生端：可预约时段（教练胶囊 + 卡片 + 预约弹窗） ===");
await login("student1", "student123");
await navigate(BASE + "/#/student/schedules", 3200);
const sched = await evaluate(`(() => {
  const cards = [...document.querySelectorAll('.schedule-card')];
  return {
    hash: location.hash,
    pills: [...document.querySelectorAll('.coach-pill')].map(e => (e.innerText || '').replace(/\\s+/g, ' ').trim()),
    cards: cards.length,
    cardTexts: cards.map(c => (c.innerText || '').replace(/\\s+/g, ' ').trim()),
    buttons: cards.map(c => (c.querySelector(':scope > .el-button')?.innerText || '').trim()),
    hasErr: /请求失败|获取.*失败|资源不存在/.test(document.body.innerText || '')
  };
})()`);
check("学生登录后进入学生端；可预约时段无错误提示", sched.hash === "#/student/schedules" && !sched.hasErr, `cards=${sched.cards}`);
check("可预约时段含“全部教练”+ 教练胶囊（含黄教练/林教练等）", sched.pills.length >= 4 && sched.pills[0] === "全部教练" && sched.pills.some(p => p.includes("黄教练")) && sched.pills.some(p => p.includes("林教练")), sched.pills.join(" | "));
check("可预约时段以卡片展示（≥8 个近期时段）", sched.cards >= 8, `cards=${sched.cards}`);
check("已预约时段显示状态按钮：待教练确认 / 已确认", sched.buttons.includes("待教练确认") && sched.buttons.includes("已确认"), sched.buttons.join(","));
const bookable = sched.buttons.findIndex(b => b === "预约");
check("存在可预约时段卡片（按钮为“预约”）", bookable >= 0, `idx=${bookable} btn=${sched.buttons[bookable]}`);
// 按教练筛选
console.log("  click 黄教练教练胶囊:", await evaluate(`(() => { const b = [...document.querySelectorAll('.coach-pill')].find(b => (b.innerText || '').includes('黄教练')); if (!b) return false; b.click(); return true; })()`));
await sleep(1600);
const filtered = await evaluate(`(() => ({ cards: document.querySelectorAll('.schedule-card').length, active: document.querySelector('.coach-pill.is-active')?.innerText || '', all: [...document.querySelectorAll('.schedule-card')].every(c => (c.innerText || '').includes('黄教练')) }))()`);
check("点击教练胶囊“黄教练”只显示该教练时段（少于全部且全部属于黄教练）", filtered.cards >= 2 && filtered.cards < sched.cards && filtered.active.includes("黄教练") && filtered.all, JSON.stringify(filtered));
console.log("  click 全部教练:", await evaluate(`(() => { const b = [...document.querySelectorAll('.coach-pill')].find(b => (b.innerText || '').trim() === '全部教练'); if (!b) return false; b.click(); return true; })()`));
await sleep(1500);
// 打开预约确认弹窗（不提交）
console.log("  open booking dialog:", await evaluate(`(() => { const c = [...document.querySelectorAll('.schedule-card')].find(c => (c.querySelector(':scope > .el-button')?.innerText || '').trim() === '预约'); const b = c?.querySelector(':scope > .el-button'); if (!b) return false; b.click(); return true; })()`));
await sleep(700);
const dlg = await evaluate(`(() => { const d = document.querySelector('.el-dialog'); return d ? { text: (d.innerText || '').replace(/\\s+/g, ' ').trim().slice(0, 220), confirm: [...d.querySelectorAll('button')].some(b => (b.innerText || '').includes('确认预约')) } : null; })()`);
check("点击“预约”弹出确认对话框（含教练/场地/日期时间/扣课时提示/确认按钮）", !!dlg && /确认预约/.test(dlg.text) && /教练 ·/.test(dlg.text) && /预约后需等待教练确认/.test(dlg.text) && /扣 1 课时/.test(dlg.text) && dlg.confirm, JSON.stringify(dlg));
console.log("  close dialog:", await clickButtonByText("再想想", "dialog"));
await sleep(900);
const dialogStillVisible = await evaluate(`(() => { const d = document.querySelector('.el-dialog'); if (!d) return false; const r = d.getBoundingClientRect(); return r.width > 0 && r.height > 0 && getComputedStyle(d).display !== 'none'; })()`);
check("关闭预约弹窗（不产生预约）", !dialogStillVisible);

console.log("\n=== 2. 学生端：我的预约（入口 + 卡片 + 取消/请假操作） ===");
await navigate(BASE + "/#/student/bookings", 2800);
const bookings = await evaluate(`(() => {
  const cards = [...document.querySelectorAll('.booking-card')];
  return {
    hash: location.hash,
    entry: !!document.querySelector('.slot-entry'),
    entryText: (document.querySelector('.slot-entry')?.innerText || '').replace(/\\s+/g, ' ').trim(),
    cards: cards.length,
    statuses: cards.map(c => (c.querySelector('.el-tag')?.innerText || '').trim()),
    actions: [...document.querySelectorAll('.booking-actions')].map(e => (e.innerText || '').replace(/\\s+/g, ' ').trim()),
    allDatesActive: [...document.querySelectorAll('button')].some(b => (b.innerText || '').trim() === '全部日期' && b.classList.contains('el-button--primary'))
  };
})()`);
check("我的预约：默认全部日期，显示“时段班课报名”入口", bookings.hash === "#/student/bookings" && bookings.allDatesActive && bookings.entry && bookings.entryText.includes("时段班课报名"), JSON.stringify({ entry: bookings.entry, allDates: bookings.allDatesActive }));
check("我的预约：5 条预约卡片（待确认/已确认/已完成×3）", bookings.cards === 5 && bookings.statuses[0] === "待确认" && bookings.statuses[1] === "已确认" && bookings.statuses.filter(s => s === "已完成").length === 3, bookings.statuses.join(","));
check("待确认卡片有“取消预约”、已确认卡片有“申请请假”", bookings.actions[0] === "取消预约" && bookings.actions[1] === "申请请假", bookings.actions.join(" | "));
check("预约卡片含开始/结束时间块与教练头像", await evaluate(`(() => { const c = document.querySelector('.booking-card'); return !!c && c.querySelectorAll('.time-block').length === 2 && (c.innerText || '').includes('开始') && (c.innerText || '').includes('结束') && !!c.querySelector('.who-avatar'); })()`));
// 入口跳转时段班课
console.log("  click slot entry:", await evaluate(`(() => { const e = document.querySelector('.slot-entry'); if (!e) return false; e.click(); return true; })()`));
await sleep(1800);
const afterEntry = await evaluate(`(() => ({ hash: location.hash, hero: (document.querySelector('.slots-hero')?.innerText || '').replace(/\\s+/g, ' ').trim().slice(0, 80) }))()`);
check("点击“时段班课报名”入口进入 /student/slots", afterEntry.hash === "#/student/slots" && /时段班课/.test(afterEntry.hero), afterEntry.hash);

console.log("\n=== 3. 学生端：时段班课（分组/可报名/我的报名/报名弹窗） ===");
const slots = await evaluate(`(() => {
  const cards = [...document.querySelectorAll('.slot-card')];
  return {
    hash: location.hash,
    group: (document.querySelector('.slots-group-banner')?.innerText || '').replace(/\\s+/g, ' ').trim(),
    tabs: [...document.querySelectorAll('.slots-tab')].map(e => (e.innerText || '').replace(/\\s+/g, ' ').trim()),
    activeTab: (document.querySelector('.slots-tab.is-active')?.innerText || '').replace(/\\s+/g, ' ').trim(),
    cards: cards.length,
    titles: cards.map(c => (c.querySelector('.slot-card__title')?.innerText || '').trim()),
    signed: cards.filter(c => c.classList.contains('is-signed')).length,
    hasFoot: !!document.querySelector('.slots-footnote')
  };
})()`);
check("时段班课页：显示分组（初级组）与“可报名时段 / 我的报名”两个页签", slots.hash === "#/student/slots" && slots.group.includes("初级组") && slots.tabs.some(t => t.includes("可报名时段")) && slots.tabs.some(t => t.includes("我的报名")), slots.group);
check("可报名时段：3 个时段卡片，其中 1 个已报名（跨年进阶班）", slots.activeTab.includes("可报名时段") && slots.cards === 3 && slots.signed === 1 && slots.titles.includes("跨年进阶班") && slots.titles.includes("周末进阶班"), slots.titles.join(","));
// 点“报名”打开确认弹窗，再取消（不实际报名）
const signupClick = await evaluate(`(() => { const c = [...document.querySelectorAll('.slot-card')].find(c => (c.innerText || '').includes('周末进阶班')); const b = c ? [...c.querySelectorAll('button')].find(b => (b.innerText || '').trim() === '报名') : null; if (!b) return false; b.click(); return true; })()`);
await sleep(700);
const slotDlg = await evaluate(`(() => { const m = document.querySelector('.el-message-box'); return m ? { title: (m.querySelector('.el-message-box__title')?.innerText || '').trim(), text: (m.innerText || '').replace(/\\s+/g, ' ').slice(0, 160) } : null; })()`);
check("点击时段“报名”弹出确认说明（不扣课时/成班后才扣）", signupClick && !!slotDlg && slotDlg.title.includes("确认报名") && slotDlg.text.includes("不扣课时"), JSON.stringify(slotDlg));
await clickButtonByText("再想想", "messagebox");
await sleep(600);
check("取消报名弹窗后仍为 3 个开放时段（不产生报名）", (await evaluate(`document.querySelectorAll('.slot-card').length`)) === 3);
// 切到我的报名
console.log("  click 我的报名:", await evaluate(`(() => { const b = [...document.querySelectorAll('.slots-tab')].find(b => (b.innerText || '').includes('我的报名')); if (!b) return false; b.click(); return true; })()`));
await sleep(900);
const mine = await evaluate(`(() => { const cards = [...document.querySelectorAll('.slot-card')]; return { cards: cards.length, text: cards.map(c => (c.innerText || '').replace(/\\s+/g, ' ').trim()), active: (document.querySelector('.slots-tab.is-active')?.innerText || '').replace(/\\s+/g, ' ').trim() }; })()`);
check("我的报名：1 条记录（跨年进阶班 · 已报名，待结算），可取消报名", mine.active.includes("我的报名") && mine.cards === 1 && mine.text[0].includes("跨年进阶班") && mine.text[0].includes("已报名") && mine.text[0].includes("取消报名"), mine.text[0]?.slice(0, 120));

console.log("\n=== 4. 学生端：上课历史统计 + 记录卡片 ===");
await navigate(BASE + "/#/student/history", 3000);
const hist = await evaluate(`(() => {
  const cards = [...document.querySelectorAll('.record-card')];
  return {
    stats: [...document.querySelectorAll('.history-stat')].map(e => (e.innerText || '').replace(/\\s+/g, ' ').trim()),
    cards: cards.length,
    dates: cards.map(c => (c.innerText || '').match(/2026-\\d{2}-\\d{2}/)?.[0] || ''),
    tags: [...document.querySelectorAll('.record-card .el-tag')].map(e => e.innerText.trim()),
    badges: [...document.querySelectorAll('.date-badge')].map(e => (e.innerText || '').replace(/\\s+/g, ' ').trim())
  };
})()`);
check("上课历史：顶部 3 个统计（3 已上课时 / 3 教练数 / 3.5 总时长(时)）", JSON.stringify(hist.stats) === JSON.stringify(["3 已上课时", "3 教练数", "3.5 总时长(时)"]), hist.stats.join(" | "));
check("上课历史：3 条记录卡片，按日期倒序（12-27、12-21、12-15），均已完成", hist.cards === 3 && JSON.stringify(hist.dates) === JSON.stringify(["2026-12-27", "2026-12-21", "2026-12-15"]) && hist.tags.every(t => t === "已完成"), hist.dates.join(","));
check("上课记录含日期徽标（日/月）与教练/场地/时间", hist.badges.length === 3 && hist.badges[0].includes("27") && hist.badges[0].includes("12月"), hist.badges.join(" | "));

console.log("\n=== 4.1 学生端：课堂评语页（只读；2~3 条，取决于黄教练是否已写） ===");
await navigate(BASE + "/#/student/comments", 3200);
const scomments = await evaluate(`(() => {
  const cards = [...document.querySelectorAll('.stu-comment-card')];
  return {
    hash: location.hash,
    title: (document.querySelector('.stu-comments-hero__title')?.innerText || '').trim(),
    stats: [...document.querySelectorAll('.stu-stat__num')].map(e => (e.innerText || '').replace(/\\s+/g, ' ').trim().replace(/\\s*\\/5$/, '')),
    pills: [...document.querySelectorAll('.stu-coach-pill')].map(e => (e.innerText || '').replace(/\\s+/g, ' ').trim()),
    cards: cards.length,
    names: cards.map(c => (c.querySelector('.sc-name')?.innerText || '').replace(/\\s+/g, ' ').trim()),
    hasRating: cards.every(c => c.querySelectorAll('.sc-star').length === 5 && (c.querySelector('.sc-score__value') || c.querySelector('.sc-score__none'))),
    hasContent: cards.every(c => (c.querySelector('.sc-content')?.innerText || '').trim().length >= 10 && c.querySelectorAll('.sc-tag').length >= 1 && c.querySelector('.sc-meta')?.innerText),
    err: /获取课堂评语失败|请求失败|资源不存在/.test(document.body.innerText || '')
  };
})()`);
check("学生端“课堂评语”：2~3 条（含林教练/测试教练；黄教练已写时含黄教练）、统计随数据一致、教练胶囊含“全部教练”",
  scomments.hash === "#/student/comments" && scomments.title === "课堂评语" && scomments.cards >= 2 && scomments.cards <= 3 &&
    scomments.stats[0] === String(scomments.cards) && scomments.names.some(n => n.includes("林教练")) && scomments.names.some(n => n.includes("测试教练")) &&
    (scomments.cards < 3 || scomments.names.some(n => n.includes("黄教练"))) && scomments.pills[0] === `全部教练 ${scomments.cards}` && !scomments.err,
  `cards=${scomments.cards} pills=${scomments.pills.join(" | ")}`);
check("学生端课堂评语卡含 5 星刻度/评分、标签、正文、教练/日期/场地信息", scomments.hasRating && scomments.hasContent, `cards=${scomments.cards}`);

console.log("\n=== 5. 学生端：我的（快捷入口 / 剩余课时 / 退出登录） ===");
await navigate(BASE + "/#/student/info", 2800);
const sinfo = await evaluate(`(() => ({
  menus: [...document.querySelectorAll('.profile-menu__item')].map(e => (e.innerText || '').replace(/\\s+/g, ' ').trim()),
  logout: [...document.querySelectorAll('button')].some(b => (b.innerText || '').includes('退出登录')),
  hours: (document.body.innerText.match(/剩余课时\\s*(\\d+)/) || [])[1],
  avatarBtn: /更换头像/.test(document.body.innerText || '')
}))()`);
check("我的：剩余课时 11、头像上传入口保留", sinfo.hours === "11" && sinfo.avatarBtn, `hours=${sinfo.hours} avatar=${sinfo.avatarBtn}`);
check("我的：快捷入口 5 项（通知中心/我的预约/时段班课/上课历史/修改昵称）+ 退出登录", JSON.stringify(sinfo.menus) === JSON.stringify(["通知中心", "我的预约", "时段班课", "上课历史", "修改昵称"]) && sinfo.logout, sinfo.menus.join(" | "));

console.log("\n=== 6. 教练端：排课管理（卡片 + 内联新增排课表单） ===");
await login("coach1", "coach123");
await navigate(BASE + "/#/coach/schedules", 3000);
const csched = await evaluate(`(() => {
  const cards = [...document.querySelectorAll('.coach-schedule-card')];
  return {
    hash: location.hash,
    cards: cards.length,
    texts: cards.map(c => (c.innerText || '').replace(/\\s+/g, ' ').trim()),
    switches: document.querySelectorAll('.coach-schedule-card .el-switch').length,
    addBtn: [...document.querySelectorAll('button')].some(b => (b.innerText || '').includes('新增排课')),
    hasErr: /请求失败|获取.*失败|资源不存在/.test(document.body.innerText || '')
  };
})()`);
check("教练登录进入教练端；排课管理无错误提示", csched.hash === "#/coach/schedules" && !csched.hasErr, `cards=${csched.cards}`);
check("排课以卡片展示（3 个：10-18、12-26、01-04 启用），含启用开关与新增排课按钮", csched.cards === 3 && csched.switches === 3 && csched.addBtn, `cards=${csched.cards} switches=${csched.switches}`);
check("排课卡片含时间/场地/已约人数/状态（01-04 已约 6 人、启用中）", csched.texts.some(t => t.includes("09:00") && t.includes("11:00") && t.includes("演示馆") && t.includes("已约 6 人") && t.includes("启用中")), csched.texts[2]?.slice(0, 140));
console.log("  click 新增排课:", await clickButtonByText("新增排课"));
await sleep(800);
const addForm = await evaluate(`(() => { const f = document.querySelector('.add-form'); return f ? { labels: [...f.querySelectorAll('.el-form-item__label')].map(e => e.innerText.trim()), submit: [...f.querySelectorAll('button')].some(b => (b.innerText || '').includes('添加排课')) } : null; })()`);
check("点击“新增排课”展开内联表单（日期/场地/开始时间/结束时间 + 添加排课）", !!addForm && JSON.stringify(addForm.labels) === JSON.stringify(["日期", "场地", "开始时间", "结束时间"]) && addForm.submit, JSON.stringify(addForm));
console.log("  click 收起:", await clickButtonByText("收起"));
await sleep(600);
check("点击“收起”关闭新增排课表单", !(await evaluate(`!!document.querySelector('.add-form')`)));

console.log("\n=== 6.0 教练端“重复添加时段”对话框（设置模板 + 一天/一周/一个月预览；只读不提交） ===");
const d0 = new Date();
const pad2d = n => String(n).padStart(2, "0");
const fmtD = d => `${d.getFullYear()}-${pad2d(d.getMonth() + 1)}-${pad2d(d.getDate())}`;
const tomorrowD = new Date(d0.getFullYear(), d0.getMonth(), d0.getDate() + 1);
const plusDaysD = n => fmtD(new Date(tomorrowD.getFullYear(), tomorrowD.getMonth(), tomorrowD.getDate() + n));
console.log("  click 重复添加:", await clickButtonByText("重复添加"));
await sleep(1300);
const batchDlg = await evaluate(`(() => {
  const d = document.querySelector('.batch-dialog');
  if (!d || !d.offsetParent) return null;
  const text = (d.innerText || '').replace(/\\s+/g, ' ');
  const vals = [...d.querySelectorAll('input')].map(i => i.value).filter(Boolean);
  return {
    title: (d.querySelector('.batch-head__title')?.innerText || '').trim(),
    rangeCards: [...d.querySelectorAll('.batch-range-card')].map(e => (e.innerText || '').replace(/\\s+/g, ' ').trim()),
    activeRange: (d.querySelector('.batch-range-card.is-active')?.innerText || '').replace(/\\s+/g, ' ').trim(),
    quickActive: (d.querySelector('.batch-quick__btn.is-active')?.innerText || '').replace(/\\s+/g, ' ').trim(),
    submit: (d.querySelector('.batch-submit')?.innerText || '').replace(/\\s+/g, ' ').trim(),
    preview: (d.querySelector('.batch-preview')?.innerText || '').replace(/\\s+/g, ' ').trim(),
    values: vals,
    hasHint: text.includes('快捷模板') && text.includes('晚间训练') && text.includes('上午训练') && text.includes('下午训练')
  };
})()`);
check("点击“重复添加”打开对话框：默认模板 20:00–22:00（晚间训练高亮）+ 一天/一周/一个月三个范围 + 一键添加 7 个时段", !!batchDlg && batchDlg.title === "重复添加时段" && batchDlg.rangeCards.length === 3 && batchDlg.quickActive.includes("晚间训练") && batchDlg.quickActive.includes("20:00") && batchDlg.quickActive.includes("22:00") && batchDlg.preview.includes("20:00–22:00") && batchDlg.submit.includes("一键添加 7 个时段"), batchDlg ? `${batchDlg.title} | ${batchDlg.submit}` : "no dialog");
check("默认范围“一周（连续 7 天）”：起始日期为明天，预览日期范围连续 7 天", !!batchDlg && batchDlg.activeRange.includes("一周") && batchDlg.activeRange.includes("7 天") && batchDlg.preview.includes(`从 ${fmtD(tomorrowD)} 起，连续 7 天（至 ${plusDaysD(6)}）`) && batchDlg.submit.includes("7 个时段"), batchDlg ? `${fmtD(tomorrowD)} ~ ${plusDaysD(6)}` : "no dialog");
console.log("  click range 一个月:", await evaluate(`(() => { const b = [...document.querySelectorAll('.batch-range-card')].find(b => (b.innerText || '').includes('一个月')); b?.click(); return true; })()`));
await sleep(500);
const batchMonth = await evaluate(`(() => { const d = document.querySelector('.batch-dialog'); return { preview: (d.querySelector('.batch-preview')?.innerText || '').replace(/\\s+/g, ' ').trim(), submit: (d.querySelector('.batch-submit')?.innerText || '').replace(/\\s+/g, ' ').trim(), active: (d.querySelector('.batch-range-card.is-active')?.innerText || '').replace(/\\s+/g, ' ').trim() }; })()`);
check("切换“一个月”：预览为连续 30 天（起始日 ~ +29 天）、按钮变为“一键添加 30 个时段”", batchMonth.active.includes("一个月") && batchMonth.active.includes("30 天") && batchMonth.preview.includes(`从 ${fmtD(tomorrowD)} 起，连续 30 天（至 ${plusDaysD(29)}）`) && batchMonth.submit.includes("30 个时段"), batchMonth.submit);
console.log("  click range 一天:", await evaluate(`(() => { const b = [...document.querySelectorAll('.batch-range-card')].find(b => (b.innerText || '').includes('一天')); b?.click(); return true; })()`));
await sleep(400);
const batchDay = await evaluate(`(() => { const d = document.querySelector('.batch-dialog'); return { preview: (d.querySelector('.batch-preview')?.innerText || '').replace(/\\s+/g, ' ').trim(), submit: (d.querySelector('.batch-submit')?.innerText || '').replace(/\\s+/g, ' ').trim() }; })()`);
check("切换“一天”：预览为连续 1 天（仅起始日）、按钮变为“一键添加 1 个时段”", batchDay.preview.includes(`从 ${fmtD(tomorrowD)} 起，连续 1 天（至 ${fmtD(tomorrowD)}）`) && batchDay.submit.includes("1 个时段"), batchDay.submit);
// 快捷模板 + 恢复晚间训练；随后取消（不提交）
console.log("  click 上午训练:", await clickButtonByText("上午训练"));
await sleep(500);
const quickAm = await evaluate(`(() => { const d = document.querySelector('.batch-dialog'); return { vals: [...d.querySelectorAll('input')].map(i => i.value).filter(Boolean), active: (d.querySelector('.batch-quick__btn.is-active')?.innerText || '').replace(/\\s+/g, ' ').trim(), preview: (d.querySelector('.batch-preview')?.innerText || '').replace(/\\s+/g, ' ').trim() }; })()`);
console.log("  click 晚间训练:", await clickButtonByText("晚间训练"));
await sleep(500);
const quickPm = await evaluate(`(() => { const d = document.querySelector('.batch-dialog'); return { vals: [...d.querySelectorAll('input')].map(i => i.value).filter(Boolean), active: (d.querySelector('.batch-quick__btn.is-active')?.innerText || '').replace(/\\s+/g, ' ').trim(), preview: (d.querySelector('.batch-preview')?.innerText || '').replace(/\\s+/g, ' ').trim() }; })()`);
check("快捷模板可一键套用：上午训练→09:00–11:00；切回晚间训练→20:00–22:00，预览同步更新", quickAm.vals.includes("09:00") && quickAm.vals.includes("11:00") && quickAm.active.includes("上午训练") && quickAm.preview.includes("09:00–11:00") && quickPm.vals.includes("20:00") && quickPm.vals.includes("22:00") && quickPm.active.includes("晚间训练") && quickPm.preview.includes("20:00–22:00"), JSON.stringify({ am: quickAm.active, pm: quickPm.active }));
console.log("  click 取消:", await clickButtonByText("取消"));
await sleep(700);
const afterBatchCancel = await evaluate(`(() => ({ dialogVisible: !!document.querySelector('.batch-dialog')?.offsetParent, cards: document.querySelectorAll('.coach-schedule-card').length, total: (document.body.innerText.match(/共\\s*(\\d+)\\s*个排课/) || [])[1] || '' }))()`);
check("取消对话框不产生排课：弹窗关闭、排课仍为 3 个", afterBatchCancel.dialogVisible === false && afterBatchCancel.cards === 3 && afterBatchCancel.total === "3", JSON.stringify(afterBatchCancel));

console.log("\n=== 6.1 教练端“查看课程报名学生”：hover 前五 + 省略号 + 点击详情页 ===");
const preview = await evaluate(`(() => {
  const card = [...document.querySelectorAll('.coach-schedule-card')].find(c => (c.innerText || '').includes('已约 6 人'));
  const p = card?.querySelector('.enroll-preview');
  if (!p) return null;
  const r = p.getBoundingClientRect();
  return {
    x: Math.round(r.x + r.width / 2),
    y: Math.round(r.y + r.height / 2),
    text: (p.innerText || '').replace(/\\s+/g, ' ').trim(),
    avatars: p.querySelectorAll('.enroll-avatar').length,
    hasEllipsis: !!p.querySelector('.enroll-avatar--more'),
    title: p.getAttribute('title') || ''
  };
})()`);
check("排课卡片内显示“报名学生”组件：前五头像 + “…” + 共 6 人", !!preview && preview.avatars === 6 && preview.hasEllipsis && preview.text.includes("报名学生") && preview.text.includes("6 人"), JSON.stringify(preview));
// 真实鼠标悬浮触发 el-popover（hover）
if (preview) {
  await send("Input.dispatchMouseEvent", { type: "mouseMoved", x: preview.x, y: preview.y });
  await sleep(1100);
}
const enrollPop = await evaluate(`(() => {
  const p = document.querySelector('.enroll-popover');
  if (!p || !p.offsetParent) return null;
  const rows = [...p.querySelectorAll('.enroll-pop__row')];
  return {
    rows: rows.length,
    names: rows.map(r => (r.querySelector('.enroll-pop__name')?.innerText || '').replace(/\\s+/g, ' ').trim()),
    metas: rows.map(r => (r.querySelector('.enroll-pop__meta')?.innerText || '').replace(/\\s+/g, ' ').trim()),
    statuses: rows.map(r => (r.querySelector('.el-tag')?.innerText || '').trim()),
    more: (p.querySelector('.enroll-pop__more')?.innerText || '').replace(/\\s+/g, ' ').trim(),
    dots: !!p.querySelector('.enroll-pop__dots'),
    title: (p.querySelector('.enroll-pop__title')?.innerText || '').replace(/\\s+/g, ' ').trim(),
    footer: (p.querySelector('.enroll-pop__foot')?.innerText || '').replace(/\\s+/g, ' ').trim()
  };
})()`);
check("鼠标悬浮展示前 5 位报名学生（按报名先后：王小明→李小红→张小强→刘小芳→赵大宝）", !!enrollPop && enrollPop.rows === 5 && enrollPop.names[0]?.includes("王小明") && enrollPop.names[1]?.includes("李小红") && enrollPop.names[2]?.includes("张小强") && enrollPop.names[3]?.includes("刘小芳") && enrollPop.names[4]?.includes("赵大宝"), enrollPop ? enrollPop.names.join(" | ") : "no popover");
check("悬浮每位学生含手机号/分组/课时/状态/报名时间（第 1 位王小明 · 高级组 · 7 课时 · 待确认）", !!enrollPop && enrollPop.metas[0]?.includes("13800000001") && enrollPop.metas[0]?.includes("高级组") && enrollPop.metas[0]?.includes("剩余 7 课时") && enrollPop.statuses[0] === "待确认" && enrollPop.rows === 5, enrollPop ? JSON.stringify({ meta: enrollPop.metas[0], status: enrollPop.statuses[0] }) : "no popover");
check("超过 5 人用省略号表示后面：… 还有 1 位学生，点击查看全部（前五不含第 6 位 Student Chen）", !!enrollPop && enrollPop.dots && enrollPop.more.includes("…") && enrollPop.more.includes("还有 1 位学生") && enrollPop.more.includes("点击查看全部") && !enrollPop.names.join(" ").includes("Student Chen") && enrollPop.footer.includes("查看全部 6 位学生"), enrollPop ? `${enrollPop.more} / ${enrollPop.footer}` : "no popover");
// 点击浮层中的学生行 → 详情页
console.log("  click popover row:", await evaluate(`(() => { const r = document.querySelector('.enroll-pop__row'); if (!r) return false; r.click(); return true; })()`));
await sleep(3400);
const detail = await evaluate(`(() => {
  const cards = [...document.querySelectorAll('.enroll-student-card')];
  const text = (document.body.innerText || '').replace(/\\s+/g, ' ');
  return {
    hash: location.hash,
    cards: cards.length,
    seqs: cards.map(c => (c.querySelector('.enroll-student__order')?.innerText || '').trim()),
    names: cards.map(c => (c.querySelector('.enroll-student__name')?.innerText || '').replace(/\\s+/g, ' ').trim()),
    firstText: (cards[0]?.innerText || '').replace(/\\s+/g, ' ').trim(),
    lastText: (cards[cards.length - 1]?.innerText || '').replace(/\\s+/g, ' ').trim(),
    hasChip: text.includes("当前显示 6 / 6"),
    hasSearch: !!document.querySelector('.enroll-search input'),
    stats: [...document.querySelectorAll('.enroll-stat')].map(e => e.innerText.replace(/\\s+/g, ' ').trim())
  };
})()`);
check("点击报名学生进入详情页 /coach/schedules/{id}/students", detail.hash.startsWith("#/coach/schedules/") && detail.hash.endsWith("/students") && detail.cards === 6, `hash=${detail.hash} cards=${detail.cards}`);
check("详情页展示全部 6 位学生（报名序号 #1~#6，含第 6 位 Student Chen）", JSON.stringify(detail.seqs) === JSON.stringify(["#1", "#2", "#3", "#4", "#5", "#6"]) && detail.names[0]?.includes("王小明") && detail.names[4]?.includes("赵大宝") && detail.names[5]?.includes("Student Chen") && detail.lastText.includes("Student Chen") && detail.hasChip, detail.names.join(" | "));
check("详情页含完整学生信息：账号/手机号/分组/剩余课时/状态/报名时间/确认时间/预约单号", detail.firstText.includes("王小明") && detail.firstText.includes("student3") && detail.firstText.includes("13800000001") && detail.firstText.includes("高级组") && detail.firstText.includes("7") && detail.firstText.includes("待确认") && detail.firstText.includes("报名时间") && detail.firstText.includes("确认时间") && detail.firstText.includes("2026-12-28 09:00:00") && detail.firstText.includes("预约单号 #"), detail.firstText.slice(0, 180));
// 筛选 + 搜索
await evaluate(`(() => { const b = [...document.querySelectorAll('.enroll-filter')].find(b => (b.innerText || '').includes('待确认')); b?.click(); return true; })()`);
await sleep(500);
check("详情页状态筛选“待确认”：6 位（全部为待确认）", (await evaluate(`document.querySelectorAll('.enroll-student-card').length`)) === 6);
await evaluate(`(() => { const i = document.querySelector('.enroll-search input'); const s = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value').set; s.call(i, '王小明'); i.dispatchEvent(new Event('input', { bubbles: true })); i.dispatchEvent(new Event('change', { bubbles: true })); return true; })()`);
await sleep(600);
check("详情页按姓名搜索“王小明”仅显示 1 位", (await evaluate(`(() => ({ cards: document.querySelectorAll('.enroll-student-card').length, name: (document.querySelector('.enroll-student__name')?.innerText || '').replace(/\\s+/g, ' ') }))()`)).cards === 1 && (await evaluate(`(document.querySelector('.enroll-student__name')?.innerText || '').includes('王小明')`)));
// 返回排课管理，继续后续用例
console.log("  click 清空筛选:", await clickButtonByText("清空筛选"));
await sleep(400);
console.log("  click 返回排课管理:", await clickButtonByText("返回排课管理"));
await sleep(3000);

console.log("\n=== 7. 教练端：预约列表（学生预约卡片 + 待确认操作） ===");
await navigate(BASE + "/#/coach/bookings", 2800);
const cbook = await evaluate(`(() => {
  const cards = [...document.querySelectorAll('.coach-booking-card')];
  const pending = cards.find(c => c.classList.contains('status-pending'));
  return {
    cards: cards.length,
    pending: cards.filter(c => c.classList.contains('status-pending')).length,
    totalText: (document.body.innerText.match(/共\\s*(\\d+)\\s*条/) || [])[1] || '',
    pendingText: pending ? (pending.innerText || '').replace(/\\s+/g, ' ').trim() : '',
    pendingActions: pending ? [...pending.querySelectorAll('.cb-actions button')].map(b => (b.innerText || '').trim()) : [],
    allDates: [...document.querySelectorAll('button')].some(b => (b.innerText || '').trim() === '重置'),
    hasErr: /请求失败|获取.*失败|资源不存在/.test(document.body.innerText || '')
  };
})()`);
check("预约列表：第一页 10 张学生预约卡片（共 11 条），无错误提示", cbook.cards === 10 && cbook.totalText === "11" && !cbook.hasErr, `cards=${cbook.cards} total=${cbook.totalText}`);
check("待确认预约 6 位（含 Student Chen）显示“拒绝 / 接收预约”操作", cbook.pending === 6 && cbook.pendingText.includes("Student Chen") && cbook.pendingText.includes("待确认") && JSON.stringify(cbook.pendingActions) === JSON.stringify(["拒绝", "接收预约"]), `pending=${cbook.pending} ${cbook.pendingActions.join(",")}`);
check("已完成预约卡片展示教练评语块与“写评语/修改评语”按钮（不再是无操作；拒绝/接收按钮仅待确认卡片有）", await evaluate(`(() => { const c = [...document.querySelectorAll('.coach-booking-card')].find(c => c.classList.contains('status-completed')); if (!c) return false; const btns = [...c.querySelectorAll('.cb-actions button')].map(b => (b.innerText || '').trim()); return btns.length === 1 && ['写评语', '修改评语'].includes(btns[0]) && !!c.querySelector('.cb-comment') && (c.innerText || '').includes('已完成'); })()`));

console.log("\n=== 7.1 教练端：课堂评语页（只读；统计 / 待写优先 / 评语编辑器） ===");
await navigate(BASE + "/#/coach/comments", 3200);
const ccomments = await evaluate(`(() => {
  const cards = [...document.querySelectorAll('.comment-card')];
  return {
    hash: location.hash,
    stats: [...document.querySelectorAll('.comments-stat__num')].map(e => (e.innerText || '').replace(/\\s+/g, ' ').trim().replace(/\\s*\\/5$/, '')),
    tabs: [...document.querySelectorAll('.comments-tab')].map(t => (t.innerText || '').replace(/\\s+/g, ' ').trim()),
    cards: cards.length,
    pending: cards.filter(c => c.classList.contains('is-pending')).length,
    done: cards.filter(c => c.classList.contains('is-done')).length,
    order: cards.map(c => ({ pending: c.classList.contains('is-pending'), name: (c.querySelector('.cc-name')?.innerText || '').replace(/\\s+/g, ' ').trim() })),
    hasErr: /请求失败|获取.*失败|资源不存在/.test(document.body.innerText || '')
  };
})()`);
check("教练端“课堂评语”：统计 5/3/2/4.3、标签页 全部5·待写2·已写3、5 张任务卡（待写优先：郑小天）",
  ccomments.hash === "#/coach/comments" && ccomments.stats.join("|") === "5|3|2|4.3" && ccomments.tabs.join("|") === "全部 5|待写评语 2|已写评语 3" &&
    ccomments.cards === 5 && ccomments.pending === 2 && ccomments.done === 3 && ccomments.order[0].pending && ccomments.order[0].name.includes("郑小天") && !ccomments.hasErr,
  `stats=${ccomments.stats.join("/")} tabs=${ccomments.tabs.join("|")}`);
await evaluate(`document.querySelector('.comment-card.is-pending .cc-write')?.click()`);
await sleep(1200);
const cdlg = await evaluate(`(() => {
  const d = document.querySelector('.comment-dialog');
  if (!d || !d.offsetParent) return null;
  return {
    title: (d.querySelector('.comment-head__title')?.innerText || '').trim(),
    text: (d.innerText || '').replace(/\\s+/g, ' '),
    stars: d.querySelectorAll('.comment-star').length,
    tags: d.querySelectorAll('.comment-tag').length,
    phrases: d.querySelectorAll('.comment-phrase').length,
    save: (d.querySelector('.comment-save')?.innerText || '').replace(/\\s+/g, ' ').trim()
  };
})()`);
check("教练端课堂评语：待写卡片可打开“撰写课堂评语”弹窗（5 星 / 6 标签 / 3 快捷句 / 1~500 字 / 保存评语）",
  !!cdlg && cdlg.title === "撰写课堂评语" && cdlg.text.includes("郑小天") && cdlg.text.includes("待写评语") && cdlg.stars === 5 && cdlg.tags === 6 && cdlg.phrases === 3 && cdlg.save === "保存评语",
  cdlg ? `${cdlg.title} stars=${cdlg.stars} tags=${cdlg.tags} phrases=${cdlg.phrases}` : "no dialog");
console.log("  click 取消:", await clickButtonByText("取消", "dialog"));
await sleep(800);
const cAfterDlg = await evaluate(`(() => ({ dialogVisible: !!document.querySelector('.comment-dialog')?.offsetParent, cards: document.querySelectorAll('.comment-card').length, pending: document.querySelectorAll('.comment-card.is-pending').length, done: document.querySelectorAll('.comment-card.is-done').length }))()`);
check("取消评语弹窗不写库：弹窗关闭，任务仍为 5 张（待写 2 / 已写 3）", cAfterDlg.dialogVisible === false && cAfterDlg.cards === 5 && cAfterDlg.pending === 2 && cAfterDlg.done === 3, JSON.stringify(cAfterDlg));

console.log("\n=== 8. 教练端：我的（通知中心 / 修改昵称 / 退出登录） ===");
await navigate(BASE + "/#/coach/info", 2600);
const cinfo = await evaluate(`(() => ({
  menus: [...document.querySelectorAll('.profile-menu__item')].map(e => (e.innerText || '').replace(/\\s+/g, ' ').trim()),
  logout: [...document.querySelectorAll('button')].some(b => (b.innerText || '').includes('退出登录')),
  avatarBtn: /更换头像/.test(document.body.innerText || ''),
  phone: (document.body.innerText.match(/手机号\\s*(\\d+)/) || [])[1] || null
}))()`);
check("教练“我的”：通知中心 / 修改昵称快捷入口 + 退出登录 + 头像入口保留", JSON.stringify(cinfo.menus) === JSON.stringify(["通知中心", "修改昵称"]) && cinfo.logout && cinfo.avatarBtn, JSON.stringify({ menus: cinfo.menus, logout: cinfo.logout, avatar: cinfo.avatarBtn }));

console.log("\n=== 9. 控制台/网络异常 ===");
check("角色页面流程无控制台异常", errors.length === 0, JSON.stringify(errors.slice(0, 4)));

console.log("\n========================================================");
console.log(`教练/学生端 Web 页面冒烟汇总：PASS=${pass}  FAIL=${fail}`);
if (fail > 0) {
  console.log("失败项：");
  failures.forEach(f => console.log(" - " + f));
  process.exit(1);
}
ws.close();
process.exit(0);
