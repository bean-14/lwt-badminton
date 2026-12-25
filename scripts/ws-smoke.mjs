// LWT WebSocket / STOMP 冒烟测试（Node 22+，使用内置 WebSocket 与 fetch）
// 前置：后端已启动；数据库为 smoke-test 后的状态（存在 coach1 / coach2 / student1 / student2 等账号）。
// 用法：node scripts/ws-smoke.mjs
const BASE = process.env.LWT_BASE || 'http://127.0.0.1:8080';
const WS_BASE = BASE.replace(/^http/, 'ws') + '/ws-native';

let pass = 0;
let fail = 0;
const failures = [];
function check(name, cond, detail = '') {
  if (cond) { pass++; console.log('  PASS  ' + name); }
  else { fail++; failures.push(name); console.log('  FAIL  ' + name + '  ' + detail); }
}
const sleep = (ms) => new Promise(r => setTimeout(r, ms));

async function api(method, path, token, body) {
  const headers = {};
  if (token) headers['Authorization'] = 'Bearer ' + token;
  if (body !== undefined) headers['Content-Type'] = 'application/json';
  const res = await fetch(BASE + path, { method, headers, body: body === undefined ? undefined : JSON.stringify(body) });
  return res.json();
}

async function login(username, password) {
  const r = await api('POST', '/auth/login', null, { username, password });
  if (r.code !== 200) throw new Error('login failed: ' + JSON.stringify(r));
  return r.data;
}

function frame(command, headers = {}, body = '') {
  let s = command + '\n';
  for (const [k, v] of Object.entries(headers)) s += k + ':' + v + '\n';
  return s + '\n' + body + '\0';
}

class StompClient {
  constructor(token) {
    this.token = token;
    this.frames = [];
    this.raw = '';
    this.closed = false;
    this.ws = new WebSocket(WS_BASE);
    this.ws.addEventListener('message', (ev) => {
      this.raw += typeof ev.data === 'string' ? ev.data : Buffer.from(ev.data).toString('utf8');
      if (!this.raw.endsWith('\0') && !this.raw.includes('\0')) return;
      // 按 \0 分帧（iOS 可能缺末尾 \0；这里统一按 \0 切分）
      let idx;
      while ((idx = this.raw.indexOf('\0')) >= 0) {
        const chunk = this.raw.slice(0, idx);
        this.raw = this.raw.slice(idx + 1);
        this.frames.push(this.parse(chunk));
      }
    });
    this.ws.addEventListener('close', () => { this.closed = true; });
    this.ws.addEventListener('error', () => { this.closed = true; });
  }
  parse(chunk) {
    const clean = chunk.replace(/\r/g, '');
    const parts = clean.split('\n');
    const command = parts[0];
    const headers = {};
    let i = 1;
    for (; i < parts.length; i++) {
      if (parts[i] === '') break;
      const p = parts[i].indexOf(':');
      if (p > 0) headers[parts[i].slice(0, p)] = parts[i].slice(p + 1);
    }
    return { command, headers, body: parts.slice(i + 1).join('\n') };
  }
  async open(timeout = 5000) {
    await new Promise((resolve, reject) => {
      const t = setTimeout(() => reject(new Error('ws open timeout')), timeout);
      this.ws.addEventListener('open', () => { clearTimeout(t); resolve(); });
      this.ws.addEventListener('error', () => { clearTimeout(t); reject(new Error('ws open error')); });
    });
    this.send(frame('CONNECT', {
      'accept-version': '1.2',
      'host': 'localhost',
      'Authorization': 'Bearer ' + this.token
    }));
    return this.waitFor(f => f.command === 'CONNECTED' || f.command === 'ERROR', 5000);
  }
  send(text) { this.ws.send(text); }
  async waitFor(pred, timeout = 5000) {
    const start = Date.now();
    while (Date.now() - start < timeout) {
      const f = this.frames.find(pred);
      if (f) return f;
      if (this.closed) return null;
      await sleep(50);
    }
    return null;
  }
  async waitForClose(timeout = 4000) {
    const start = Date.now();
    while (Date.now() - start < timeout) {
      if (this.closed) return true;
      await sleep(50);
    }
    return false;
  }
  subscribe(dest, id) {
    this.send(frame('SUBSCRIBE', { id: id || ('sub-' + Math.random().toString(36).slice(2)), destination: dest }));
  }
  close() { try { this.send(frame('DISCONNECT')); this.ws.close(); } catch (_) {} }
}

console.log('\n=== WS 1. 管理员 / 教练 / 学生 CONNECT + 自身频道订阅 ===');
const admin = await login('admin', 'admin123');
const coach1 = await login('coach1', 'coach123');
const student1 = await login('student1', 'student123');
const student2 = await login('student2', 'student123');

const adminWs = new StompClient(admin.token);
const adminConnected = await adminWs.open();
check('管理员 WS CONNECT 成功（CONNECTED）', adminConnected && adminConnected.command === 'CONNECTED',
  adminConnected ? JSON.stringify(adminConnected).slice(0, 160) : 'no frame');

const coachWs = new StompClient(coach1.token);
const coachConnected = await coachWs.open();
check('教练 WS CONNECT 成功', coachConnected && coachConnected.command === 'CONNECTED');

const studentWs = new StompClient(student1.token);
const studentConnected = await studentWs.open();
check('学生 WS CONNECT 成功', studentConnected && studentConnected.command === 'CONNECTED');

adminWs.subscribe('/topic/admin/' + admin.userId, 'sub-admin');
coachWs.subscribe('/topic/coach/' + coach1.userId, 'sub-coach');
studentWs.subscribe('/topic/student/' + student1.userId, 'sub-student');
await sleep(400);

console.log('\n=== WS 2. 新预约 → 管理员 + 教练实时收到 BOOKING_NEW ===');
const dayAfter = new Date(Date.now() + 2 * 86400000);
const dateStr = dayAfter.toISOString().slice(0, 10);
const addR = await api('POST', '/coach/schedule', coach1.token, {
  venueId: 4, scheduleDate: dateStr, startTime: '14:00', endTime: '15:00'
});
// 若已存在（重复运行）则从可预约列表里找
let sched = null;
const list = await api('GET', `/student/schedules?date=${dateStr}&pageSize=100`, student1.token);
sched = (list.data?.list || []).find(s => s.coachId === coach1.userId && s.startTime.startsWith('14:00'));
check('准备排课（新增或复用）成功', addR.code === 200 || !!sched, 'add=' + addR.code + ' msg=' + addR.msg);

const bookR = await api('POST', `/student/book/${sched.id}`, student1.token);
check('学生预约成功', bookR.code === 200, JSON.stringify(bookR));
const bookingId = bookR.data;
const adminMsg = await adminWs.waitFor(f => f.command === 'MESSAGE' && f.body.includes('BOOKING_NEW'), 5000);
check('管理员 WS 收到 BOOKING_NEW', !!adminMsg, adminMsg ? adminMsg.body.slice(0, 120) : 'timeout');
const coachMsg = await coachWs.waitFor(f => f.command === 'MESSAGE' && f.body.includes('BOOKING_NEW'), 5000);
check('教练 WS 收到 BOOKING_NEW', !!coachMsg, coachMsg ? coachMsg.body.slice(0, 120) : 'timeout');

console.log('\n=== WS 3. 教练确认 → 学生实时收到 BOOKING_CONFIRMED ===');
const confirmR = await api('POST', `/coach/confirm/${bookingId}`, coach1.token);
check('教练确认成功', confirmR.code === 200, JSON.stringify(confirmR));
const studentMsg = await studentWs.waitFor(f => f.command === 'MESSAGE' && f.body.includes('BOOKING_CONFIRMED'), 5000);
check('学生 WS 收到 BOOKING_CONFIRMED', !!studentMsg, studentMsg ? studentMsg.body.slice(0, 120) : 'timeout');

console.log('\n=== WS 4. 越权订阅 / 伪造广播被拒绝 ===');
const evilWs = new StompClient(student2.token);
const evilConnected = await evilWs.open();
check('student2 WS CONNECT 成功', evilConnected && evilConnected.command === 'CONNECTED');
evilWs.subscribe('/topic/coach/' + coach1.userId, 'evil-sub');
const evilError = await evilWs.waitFor(f => f.command === 'ERROR', 4000);
const evilClosed = evilWs.closed || await evilWs.waitForClose(2000);
check('学生订阅教练频道被拒绝（ERROR 或断开）', !!evilError || evilClosed, 'error=' + !!evilError + ' closed=' + evilClosed);

// 重新连接 student2，尝试直接向广播频道 SEND 伪造通知
const forgerWs = new StompClient(student2.token);
const forgerConnected = await forgerWs.open();
check('student2 第二次 WS CONNECT 成功', forgerConnected && forgerConnected.command === 'CONNECTED');
forgerWs.send(frame('SEND', {
  destination: '/topic/student/' + student1.userId,
  'content-type': 'application/json'
}, JSON.stringify({ type: 'BOOKING_CONFIRMED', message: 'FORGED' })));
const forgeError = await forgerWs.waitFor(f => f.command === 'ERROR', 4000);
const forgerClosed = forgerWs.closed || await forgerWs.waitForClose(2000);
check('学生向 /topic/student 伪造 SEND 被拒绝（ERROR 或断开）', !!forgeError || forgerClosed,
  'error=' + !!forgeError + ' closed=' + forgerClosed);
await sleep(500);
const forged = studentWs.frames.find(f => f.command === 'MESSAGE' && f.body.includes('FORGED'));
check('学生未收到伪造的 FORGED 消息', !forged);

console.log('\n=== WS 5. 非法 token 连接被拒绝 ===');
const badWs = new StompClient('invalid-token');
const badResult = await badWs.open().catch(() => null);
check('非法 token CONNECT 返回 ERROR 或断开', !badResult || badResult.command === 'ERROR' || badWs.closed,
  badResult ? badResult.command : 'closed/error');

// 清理：删除刚建的排课（如果无其他有效预约；确认后 booking 为 confirmed，删除会被拦截，忽略）
api('POST', '/auth/logout', admin.token).catch(() => {});
adminWs.close(); coachWs.close(); studentWs.close(); evilWs.close(); forgerWs.close(); badWs.close();
await sleep(300);

console.log('\n============================================================');
console.log(`汇总：PASS=${pass}  FAIL=${fail}`);
if (fail > 0) {
  console.log('失败项：\n - ' + failures.join('\n - '));
  process.exit(1);
}
console.log('WebSocket 冒烟测试全部通过。');
process.exit(0);
