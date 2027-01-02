/**
 * 移动端 Web 冒烟（390×844，真机 CSS 像素）：
 *  - 三角色所有主要页面：整页不出现横向溢出、卡片/筛选不被裁切（可滚动容器除外）
 *  - 所有可见 el-table：如果列宽超过容器，必须可横向滚动（能滚到最后一列）
 *  - 欢迎页统计卡标签不折行/不截断
 *  - 新增场地对话框：不超出屏幕，表单项在窄屏纵向堆叠
 *  - 登录页：不横向溢出、表单可见
 *
 * 用法（需要 Edge 无头 + CDP，参考 ui-smoke.mjs）：
 *   $env:LWT_UI_URL='http://127.0.0.1:8849'; $env:LWT_CDP_URL='http://127.0.0.1:9250'
 *   node scripts/ui-mobile-smoke.mjs
 */
const BASE = process.env.LWT_UI_URL || "http://127.0.0.1:8849";
const CDP = process.env.LWT_CDP_URL || "http://127.0.0.1:9250";
const VIEWPORT = { width: 390, height: 844 };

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
ws.onmessage = ev => {
  const m = JSON.parse(ev.data);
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
  const r = await send("Runtime.evaluate", {
    expression,
    awaitPromise: true,
    returnByValue: true
  });
  if (r.exceptionDetails) {
    throw new Error(
      r.exceptionDetails.exception?.description || r.exceptionDetails.text
    );
  }
  return r.result?.value;
}
async function navigate(hash, wait = 2600) {
  await send("Page.navigate", { url: BASE + "/" + hash });
  await sleep(wait);
}
async function clickText(text) {
  return await evaluate(`(() => {
    const el = [...document.querySelectorAll('button, .el-button, a')].find(
      e => (e.innerText || '').trim() === ${JSON.stringify(text)} && !e.disabled && e.offsetParent !== null
    );
    if (!el) return false;
    el.click();
    return true;
  })()`);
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

async function login(username, password) {
  await evaluate(`(() => {
    localStorage.clear(); sessionStorage.clear();
    document.cookie.split(';').forEach(c => { document.cookie = c.split('=')[0].trim() + '=;expires=Thu, 01 Jan 1970 00:00:00 GMT;path=/'; });
    return true;
  })()`);
  await navigate("#/login", 2800);
  const r = await evaluate(`(() => {
    const setVal = (el, v) => {
      const setter = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value').set;
      setter.call(el, v);
      el.dispatchEvent(new Event('input', { bubbles: true }));
      el.dispatchEvent(new Event('change', { bubbles: true }));
      el.dispatchEvent(new Event('blur', { bubbles: true }));
    };
    const ins = [...document.querySelectorAll('input')];
    const u = ins.find(i => i.placeholder === '账号') || ins[0];
    const p = ins.find(i => i.placeholder === '密码') || ins[1];
    setVal(u, ${JSON.stringify(username)}); setVal(p, ${JSON.stringify(password)});
    [...document.querySelectorAll('button')].find(b => (b.innerText || '').trim() === '登录')?.click();
    return { u: !!u, p: !!p };
  })()`);
  await sleep(4200);
  const hash = await evaluate("location.hash");
  if (!r?.u || !r?.p || hash.includes("/login")) {
    throw new Error(`登录失败: ${username} hash=${hash} inputs=${JSON.stringify(r)}`);
  }
}

const auditExpr = `(() => {
  const vw = window.innerWidth;
  const inScroll = el => {
    let p = el.parentElement;
    while (p && p !== document.body) {
      const s = getComputedStyle(p);
      if (/(auto|scroll)/.test(s.overflowX) || /(auto|scroll)/.test(s.overflow)) return true;
      p = p.parentElement;
    }
    return false;
  };
  // 顶部标签栏本身是横向滚动的，不计入“被挤压”；其余元素不应超出视口
  const inTagBar = el => {
    let p = el;
    while (p && p !== document.body) {
      const c = typeof p.className === 'string' ? p.className : '';
      if (/tags-view|scroll-item|tag-title|\\btab\\b/.test(c)) return true;
      p = p.parentElement;
    }
    return false;
  };
  const bad = [];
  for (const el of document.querySelectorAll('body *')) {
    const r = el.getBoundingClientRect();
    if (r.width > 0 && r.right > vw + 1 && r.left < vw && !inScroll(el) && !inTagBar(el)) {
      bad.push((typeof el.className === 'string' && el.className ? el.className.split(' ').slice(0, 2).join('.') : el.tagName) + '|' + Math.round(r.left) + '-' + Math.round(r.right));
    }
  }
  const tables = [];
  for (const t of document.querySelectorAll('.el-table')) {
    if (t.offsetParent === null) continue;
    const w = t.querySelector('.el-scrollbar__wrap');
    if (!w) continue;
    const cw = w.clientWidth, sw = w.scrollWidth;
    const ox = getComputedStyle(w).overflowX;
    let reachable = true;
    if (sw > cw + 1) {
      w.scrollLeft = sw;
      reachable = w.scrollLeft > 0;
      w.scrollLeft = 0;
    }
    tables.push({ cw, sw, ox, reachable });
  }
  return {
    vw,
    hash: location.hash,
    textLen: (document.body.innerText || '').trim().length,
    docW: document.documentElement.scrollWidth,
    bad: [...new Set(bad)].slice(0, 8),
    tables
  };
})()`;

await send("Page.enable");
await send("Runtime.enable");
await send("Emulation.setDeviceMetricsOverride", {
  width: VIEWPORT.width,
  height: VIEWPORT.height,
  deviceScaleFactor: 2,
  mobile: true
});
await send("Emulation.setTouchEmulationEnabled", { enabled: true });

const ROUTES = {
  admin: [
    ["#/admin/dashboard", "数据看板"],
    ["#/admin/class-history", "上课历史"],
    ["#/admin/venues", "场地管理"],
    ["#/admin/users", "用户管理"],
    ["#/admin/recharge", "课时充值"],
    ["#/admin/student-groups", "学员分组"],
    ["#/admin/time-slots", "时段班课"],
    ["#/admin/slot-classes", "成班分配"],
    ["#/notifications", "通知中心"],
    ["#/welcome", "欢迎页"]
  ],
  coach1: [
    ["#/coach/schedules", "排课管理"],
    ["#/coach/bookings", "预约列表"],
    ["#/coach/comments", "课堂评语"],
    ["#/coach/info", "个人信息"],
    ["#/notifications", "通知中心"],
    ["#/welcome", "欢迎页"]
  ],
  student1: [
    ["#/student/schedules", "可预约时段"],
    ["#/student/bookings", "我的预约"],
    ["#/student/slots", "时段班课"],
    ["#/student/history", "上课历史"],
    ["#/student/comments", "课堂评语"],
    ["#/student/info", "个人信息"],
    ["#/notifications", "通知中心"],
    ["#/welcome", "欢迎页"]
  ]
};
const CREDS = {
  admin: ["admin", "admin123"],
  coach1: ["coach1", "coach123"],
  student1: ["student1", "student123"]
};

for (const [role, routes] of Object.entries(ROUTES)) {
  console.log(`\n=== ${role} 移动端（${VIEWPORT.width}px）===`);
  await login(CREDS[role][0], CREDS[role][1]);
  for (const [hash, label] of routes) {
    await navigate(hash, 2600);
    const a = await evaluate(auditExpr);
    check(`${role} ${label} 页面正常渲染`, a.hash === hash && a.textLen > 50, `hash=${a.hash} textLen=${a.textLen}`);
    check(`${role} ${label} 无整页横向溢出`, a.docW <= a.vw && a.bad.length === 0, `docW=${a.docW}/${a.vw} bad=${JSON.stringify(a.bad)}`);
    const tableOk = a.tables.every(t => t.ox !== "visible" && t.ox !== "hidden" && t.reachable);
    check(
      `${role} ${label} 表格可横向滚动（无挤压/无裁切）`,
      tableOk,
      a.tables.length ? JSON.stringify(a.tables) : "无表格"
    );
    if (role === "admin" && hash === "#/admin/dashboard") {
      const exportBtn = await evaluate(`(() => {
        const want = ['导出上课明细', '导出趋势汇总'];
        const btns = want.map(w => {
          const b = [...document.querySelectorAll('button')].find(b => (b.innerText || '').replace(/\\s+/g, ' ').trim().includes(w));
          if (!b) return { text: w, missing: true };
          const r = b.getBoundingClientRect();
          return { text: (b.innerText || '').replace(/\\s+/g, ' ').trim(), left: Math.round(r.left), right: Math.round(r.right), vw: window.innerWidth };
        });
        return { btns, vw: window.innerWidth };
      })()`);
      check(
        "admin 数据看板显示两个导出按钮且均不超屏",
        Array.isArray(exportBtn?.btns) && exportBtn.btns.length === 2 && exportBtn.btns.every(b => b && !b.missing && b.left >= 0 && b.right <= exportBtn.vw),
        JSON.stringify(exportBtn)
      );

      const trendOpts = await evaluate(`(() => {
        const card = [...document.querySelectorAll('.el-card')].find(c => (c.innerText || '').includes('上课趋势汇总'));
        if (!card) return null;
        const want = ['按周', '按月', '按季'];
        const btns = want.map(w => {
          const b = [...card.querySelectorAll('.el-radio-button')].find(e => (e.innerText || '').trim() === w);
          if (!b) return { w, missing: true };
          const r = b.getBoundingClientRect();
          return { w, left: Math.round(r.left), right: Math.round(r.right) };
        });
        const rows = card.querySelectorAll('.el-table__body-wrapper tbody tr').length;
        return { btns, vw: window.innerWidth, docW: document.documentElement.scrollWidth, rows };
      })()`);
      check(
        "admin 数据看板趋势汇总的按周/按月/按季按钮存在、不超屏且表格有数据",
        !!trendOpts && Array.isArray(trendOpts.btns) && trendOpts.btns.length === 3 && trendOpts.btns.every(b => b && !b.missing && b.left >= 0 && b.right <= trendOpts.vw) && trendOpts.docW <= trendOpts.vw && trendOpts.rows > 0,
        JSON.stringify(trendOpts)
      );
    }
    if (role === "admin" && hash === "#/admin/class-history") {
      const history = await evaluate(`(() => {
        const cards = [...document.querySelectorAll('.history-card')];
        const filterInputs = [...document.querySelectorAll('.history-keyword, .history-scope, .history-date')].map(el => {
          const r = el.getBoundingClientRect();
          return { w: Math.round(r.width), left: Math.round(r.left), right: Math.round(r.right) };
        });
        const overflowCards = cards.filter(c => {
          const r = c.getBoundingClientRect();
          return r.left < -1 || r.right > innerWidth + 1;
        }).length;
        const names = cards[0] ? [...cards[0].querySelectorAll('.history-student')].map(e => (e.innerText || '').replace(/\\s+/g, ' ').trim()) : [];
        return {
          cards: cards.length,
          overflowCards,
          filterInputs,
          vw: innerWidth,
          docW: document.documentElement.scrollWidth,
          coach: document.querySelector('.history-coach')?.innerText?.replace(/\\s+/g, ' ').trim() || null,
          studentChips: names.length
        };
      })()`);
      check(
        "admin 上课历史按班课展示、筛选控件与卡片均不超屏",
        !!history && history.cards >= 3 && history.cards <= 10 && history.overflowCards === 0 && history.docW <= history.vw && history.studentChips > 0 && history.filterInputs.every(f => f && f.left >= 0 && f.right <= history.vw),
        JSON.stringify(history)
      );
    }
    if (hash === "#/welcome") {
      const labels = await evaluate(`JSON.stringify([...document.querySelectorAll('.welcome-stat-card .whitespace-nowrap')].map(e => ({ t: e.innerText, w: Math.round(e.getBoundingClientRect().width), sw: e.scrollWidth })))`);
      const arr = JSON.parse(labels);
      check(
        `${role} 欢迎页统计标签不折行/不截断`,
        arr.length > 0 && arr.every(x => x.sw <= x.w + 1),
        labels
      );
    }
  }
}

// 对话框：管理员新增场地
console.log("\n=== 移动端对话框 ===");
await login("admin", "admin123");
await navigate("#/admin/venues", 2600);
const opened = await clickText("新增场地");
await sleep(800);
const dlg = await evaluate(`(() => {
  const d = document.querySelector('.el-dialog');
  if (!d) return null;
  const r = d.getBoundingClientRect();
  const label = d.querySelector('.el-form-item__label');
  const content = d.querySelector('.el-form-item__content');
  return {
    left: Math.round(r.left), right: Math.round(r.right), w: Math.round(r.width),
    vw: window.innerWidth,
    labelBottom: label ? Math.round(label.getBoundingClientRect().bottom) : null,
    contentTop: content ? Math.round(content.getBoundingClientRect().top) : null
  };
})()`);
check("新增场地对话框打开", opened && !!dlg, JSON.stringify(dlg));
check("对话框不超出屏幕", !!dlg && dlg.left >= 0 && dlg.right <= dlg.vw, JSON.stringify(dlg));
check("对话框表单项在窄屏纵向堆叠", !!dlg && dlg.labelBottom !== null && dlg.contentTop !== null && dlg.labelBottom <= dlg.contentTop + 2, JSON.stringify(dlg));
await evaluate(`document.querySelector('.el-dialog__headerbtn')?.click()`);
await sleep(500);

// 登录页（清除会话后）
await evaluate(`(() => { localStorage.clear(); sessionStorage.clear(); document.cookie.split(';').forEach(c => { document.cookie = c.split('=')[0].trim() + '=;expires=Thu, 01 Jan 1970 00:00:00 GMT;path=/'; }); return true; })()`);
await navigate("#/login", 2800);
const loginAudit = await evaluate(`(() => ({ docW: document.documentElement.scrollWidth, vw: window.innerWidth, inputs: [...document.querySelectorAll('input')].filter(i => i.offsetParent !== null).length, btn: !!([...document.querySelectorAll('button')].find(b => (b.innerText || '').trim() === '登录')) }))()`);
check("登录页无横向溢出且表单可见", loginAudit.docW <= loginAudit.vw && loginAudit.inputs >= 2 && loginAudit.btn, JSON.stringify(loginAudit));

console.log("\n========================================================");
console.log(`移动端冒烟汇总：PASS=${pass}  FAIL=${fail}`);
if (fail > 0) {
  console.log("失败项：");
  failures.forEach(f => console.log(" - " + f));
  process.exit(1);
}
process.exit(0);
