/**
 * 教练端“重复添加时段”接口冒烟（2026-12-30）
 * 覆盖 POST /coach/schedule/batch：
 *  - day(1 天) / week(7 天) / month(30 天) 连续创建；
 *  - 同一天重复添加 → 跳过并给出“已有排课冲突”原因；
 *  - 部分日期冲突（本教练已有排课 / 场地被其他教练占用）→ 其余日期创建成功；
 *  - 参数校验（非法 range / 过去日期 / 时间倒置 / 无效场地 / 缺失字段）；
 *  - 权限（学生 403 / 管理员 403 / 未登录 401）；
 *  - 全程使用远期测试日期并在结束时清理，不污染演示排课。
 *
 * 用法：$env:LWT_API_URL='http://127.0.0.1:8080'; node scripts/coach-repeat-smoke.mjs
 */
const API = (process.env.LWT_API_URL || "http://127.0.0.1:8080").replace(/\/+$/, "");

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

function pad2(n) {
  return String(n).padStart(2, "0");
}
function ymd(d) {
  return `${d.getFullYear()}-${pad2(d.getMonth() + 1)}-${pad2(d.getDate())}`;
}
function addDays(dateStr, n) {
  const [y, m, d] = dateStr.split("-").map(Number);
  return ymd(new Date(y, m - 1, d + n));
}
function dateRange(start, days) {
  return Array.from({ length: days }, (_, i) => addDays(start, i));
}

const today = ymd(new Date());
const DAY_START = addDays(today, 90);
const WEEK_START = addDays(today, 100);
const MONTH_START = addDays(today, 120);
const PARTIAL_START = addDays(today, 160);
const VENUE_CONFLICT_START = addDays(today, 180);
const TEST_DATES = new Set([
  ...dateRange(DAY_START, 1),
  ...dateRange(WEEK_START, 7),
  ...dateRange(MONTH_START, 30),
  ...dateRange(PARTIAL_START, 7),
  ...dateRange(VENUE_CONFLICT_START, 7)
]);

async function login(username, password) {
  const res = await fetch(`${API}/auth/login`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ username, password })
  });
  const json = await res.json();
  if (json.code !== 200 || !json.data?.token) {
    throw new Error(`login ${username} failed: ${JSON.stringify(json).slice(0, 200)}`);
  }
  return json.data.token;
}
async function api(method, path, token, body) {
  const headers = { "Content-Type": "application/json" };
  if (token) headers.Authorization = `Bearer ${token}`;
  const res = await fetch(`${API}${path}`, {
    method,
    headers,
    body: body === undefined ? undefined : JSON.stringify(body)
  });
  let json = null;
  try {
    json = await res.json();
  } catch {
    json = { code: res.status, msg: `non-json ${res.status}` };
  }
  return { http: res.status, ...json };
}

const batchBody = (startDate, range, extra = {}) => ({
  venueId: 6,
  startDate,
  startTime: "20:00",
  endTime: "22:00",
  range,
  ...extra
});
const isTwentyToTwentyTwo = s =>
  String(s.startTime || "").startsWith("20:00") && String(s.endTime || "").startsWith("22:00");

let coach1 = "";
let coach4 = "";
let studentToken = "";
let adminToken = "";

async function listSchedules(token) {
  const r = await api("GET", "/coach/schedules?pageNum=1&pageSize=100", token);
  return Array.isArray(r.data?.list) ? r.data.list : [];
}
async function listOnDates(token, dates) {
  const all = await listSchedules(token);
  return all.filter(s => dates.includes(s.scheduleDate) && s.venueId === 6 && isTwentyToTwentyTwo(s));
}
async function cleanup() {
  for (const [token, dates] of [
    [coach1, [...TEST_DATES]],
    [coach4, dateRange(VENUE_CONFLICT_START, 7)]
  ]) {
    if (!token) continue;
    try {
      const rows = await listOnDates(token, dates);
      for (const row of rows) {
        await api("DELETE", `/coach/schedule/${row.id}`, token);
      }
    } catch {
      /* ignore cleanup errors */
    }
  }
}

try {
  console.log("=== 1. 登录 & 测试日期（远期，结束时清理） ===");
  coach1 = await login("coach1", "coach123");
  coach4 = await login("coach4", "coach123");
  studentToken = await login("student1", "student123");
  adminToken = await login("admin", "admin123");
  const beforeAll = await listSchedules(coach1);
  check("coach1 登录成功；演示排课 3 个；测试日期均在远期", beforeAll.length === 3, `count=${beforeAll.length} range=${DAY_START}~${addDays(VENUE_CONFLICT_START, 6)}`);

  console.log("\n=== 2. 添加一天（day = 1 天） ===");
  const dayRes = await api("POST", "/coach/schedule/batch", coach1, batchBody(DAY_START, "day"));
  const d = dayRes.data;
  check("POST /coach/schedule/batch（day）返回 200；requested=1 / created=1 / skipped=0",
    dayRes.code === 200 && d?.range === "day" && d?.days === 1 && d?.requested === 1 && d?.created === 1 && d?.skipped === 0,
    `code=${dayRes.code} requested=${d?.requested} created=${d?.created} skipped=${d?.skipped}`);
  check("day 结果：startDate=endDate=起始日、createdDates=[起始日]、场地/时间正确",
    d?.startDate === DAY_START && d?.endDate === DAY_START && JSON.stringify(d?.createdDates) === JSON.stringify([DAY_START]) &&
      d?.venueName === "演示馆" && String(d?.startTime).startsWith("20:00") && String(d?.endTime).startsWith("22:00"),
    `start=${d?.startDate} end=${d?.endDate} venue=${d?.venueName}`);
  const dayList = await listOnDates(coach1, [DAY_START]);
  check("day 排课已落库：1 条 20:00–22:00 演示馆排课、状态启用、已约 0 人",
    dayList.length === 1 && dayList[0].status === 1 && dayList[0].bookedCount === 0,
    JSON.stringify(dayList.map(s => ({ id: s.id, date: s.scheduleDate, start: s.startTime, end: s.endTime, booked: s.bookedCount }))));

  console.log("\n=== 3. 同一天重复添加 → 跳过（已有排课冲突） ===");
  const dayAgain = await api("POST", "/coach/schedule/batch", coach1, batchBody(DAY_START, "day"));
  const da = dayAgain.data;
  check("重复添加同一天：created=0 / skipped=1；skippedDetails[0] 为起始日且原因含“排课冲突”",
    dayAgain.code === 200 && da?.created === 0 && da?.skipped === 1 &&
      da?.skippedDetails?.[0]?.date === DAY_START && /排课冲突/.test(da?.skippedDetails?.[0]?.reason || ""),
    `created=${da?.created} skipped=${da?.skipped} reason=${da?.skippedDetails?.[0]?.reason}`);

  console.log("\n=== 4. 添加一周（week = 连续 7 天） ===");
  const weekRes = await api("POST", "/coach/schedule/batch", coach1, batchBody(WEEK_START, "week"));
  const w = weekRes.data;
  const weekExpected = dateRange(WEEK_START, 7);
  check("week：requested=7 / created=7 / skipped=0；endDate=起始日+6；createdDates 连续 7 天",
    weekRes.code === 200 && w?.range === "week" && w?.days === 7 && w?.requested === 7 && w?.created === 7 && w?.skipped === 0 &&
      w?.endDate === addDays(WEEK_START, 6) && JSON.stringify(w?.createdDates) === JSON.stringify(weekExpected),
    `created=${w?.created} end=${w?.endDate}`);
  const weekRows = await listOnDates(coach1, weekExpected);
  check("week 排课落库：7 条 20:00–22:00 演示馆排课", weekRows.length === 7 && weekRows.every(s => s.status === 1 && isTwentyToTwentyTwo(s)), `count=${weekRows.length}`);

  console.log("\n=== 5. 添加一个月（month = 连续 30 天） ===");
  const monthRes = await api("POST", "/coach/schedule/batch", coach1, batchBody(MONTH_START, "month"));
  const m = monthRes.data;
  const monthExpected = dateRange(MONTH_START, 30);
  check("month：requested=30 / created=30 / skipped=0；endDate=起始日+29；createdDates 连续 30 天",
    monthRes.code === 200 && m?.range === "month" && m?.days === 30 && m?.requested === 30 && m?.created === 30 && m?.skipped === 0 &&
      m?.endDate === addDays(MONTH_START, 29) && JSON.stringify(m?.createdDates) === JSON.stringify(monthExpected),
    `created=${m?.created} end=${m?.endDate}`);
  const monthRows = await listOnDates(coach1, monthExpected);
  check("month 排课落库：30 条排课（首日、末日、中间抽查存在）", monthRows.length === 30 && monthRows.some(s => s.scheduleDate === MONTH_START) && monthRows.some(s => s.scheduleDate === addDays(MONTH_START, 29)) && monthRows.every(s => isTwentyToTwentyTwo(s)), `count=${monthRows.length}`);

  console.log("\n=== 6. 部分日期与本人已有排课冲突 → 其余日期继续创建 ===");
  const preOwn = await api("POST", "/coach/schedule", coach1, {
    venueId: 6,
    scheduleDate: PARTIAL_START,
    startTime: "20:00",
    endTime: "22:00"
  });
  check("预置冲突：coach1 在起始日已有 20:00–22:00 排课", preOwn.code === 200, `code=${preOwn.code}`);
  const partialRes = await api("POST", "/coach/schedule/batch", coach1, batchBody(PARTIAL_START, "week"));
  const p = partialRes.data;
  const partialExpected = dateRange(addDays(PARTIAL_START, 1), 6);
  check("week 部分冲突：requested=7 / created=6 / skipped=1；仅起始日被跳过，其余 6 天创建",
    partialRes.code === 200 && p?.requested === 7 && p?.created === 6 && p?.skipped === 1 &&
      p?.skippedDetails?.[0]?.date === PARTIAL_START && /排课冲突/.test(p?.skippedDetails?.[0]?.reason || "") &&
      JSON.stringify(p?.createdDates) === JSON.stringify(partialExpected),
    `created=${p?.created} skipped=${p?.skipped} skippedDate=${p?.skippedDetails?.[0]?.date}`);
  const partialRows = await listOnDates(coach1, dateRange(PARTIAL_START, 7));
  check("部分冲突落库：原 1 条 + 新 6 条 = 7 条（无重复）", partialRows.length === 7, `count=${partialRows.length}`);

  console.log("\n=== 7. 部分日期场地被其他教练占用 → 跳过并给出场地原因 ===");
  const preVenue = await api("POST", "/coach/schedule", coach4, {
    venueId: 6,
    scheduleDate: VENUE_CONFLICT_START,
    startTime: "20:00",
    endTime: "22:00"
  });
  check("预置冲突：coach4 在起始日占用演示馆 20:00–22:00", preVenue.code === 200, `code=${preVenue.code}`);
  const venueRes = await api("POST", "/coach/schedule/batch", coach1, batchBody(VENUE_CONFLICT_START, "week"));
  const v = venueRes.data;
  check("场地冲突：coach1 week requested=7 / created=6 / skipped=1；原因含“场地”与“占用”",
    venueRes.code === 200 && v?.requested === 7 && v?.created === 6 && v?.skipped === 1 &&
      v?.skippedDetails?.[0]?.date === VENUE_CONFLICT_START && /场地/.test(v?.skippedDetails?.[0]?.reason || "") && /占用/.test(v?.skippedDetails?.[0]?.reason || ""),
    `created=${v?.created} skipped=${v?.skipped} reason=${v?.skippedDetails?.[0]?.reason}`);
  const venueRows = await listOnDates(coach1, dateRange(VENUE_CONFLICT_START, 7));
  check("场地冲突落库：coach1 仅创建其余 6 天（起始日留给 coach4）", venueRows.length === 6 && !venueRows.some(s => s.scheduleDate === VENUE_CONFLICT_START), `count=${venueRows.length}`);

  console.log("\n=== 8. 参数校验 ===");
  const badRange = await api("POST", "/coach/schedule/batch", coach1, batchBody(addDays(today, 200), "year"));
  check("非法 range=year → 400（仅支持 day/week/month）", badRange.code === 400 && /day \/ week \/ month/.test(badRange.msg || ""), `code=${badRange.code} msg=${badRange.msg}`);
  const pastRes = await api("POST", "/coach/schedule/batch", coach1, batchBody(addDays(today, -1), "day"));
  check("起始日期早于今天 → 400", pastRes.code === 400 && /起始日期不能早于今天/.test(pastRes.msg || ""), `code=${pastRes.code} msg=${pastRes.msg}`);
  const badTime = await api("POST", "/coach/schedule/batch", coach1, batchBody(addDays(today, 200), "day", { startTime: "22:00", endTime: "20:00" }));
  check("结束时间早于开始时间 → 400", badTime.code === 400 && /结束时间必须晚于开始时间/.test(badTime.msg || ""), `code=${badTime.code} msg=${badTime.msg}`);
  const badVenue = await api("POST", "/coach/schedule/batch", coach1, batchBody(addDays(today, 200), "day", { venueId: 999999 }));
  check("场地不存在 → 400", badVenue.code === 400 && /场地不存在或已被禁用/.test(badVenue.msg || ""), `code=${badVenue.code} msg=${badVenue.msg}`);
  const missing = await api("POST", "/coach/schedule/batch", coach1, { venueId: 6, startTime: "20:00", endTime: "22:00", range: "day" });
  check("缺少起始日期 → 400 校验失败", missing.code === 400, `code=${missing.code} msg=${missing.msg}`);

  console.log("\n=== 9. 权限 ===");
  const asStudent = await api("POST", "/coach/schedule/batch", studentToken, batchBody(addDays(today, 200), "day"));
  check("学生调用 → 403", asStudent.code === 403, `code=${asStudent.code}`);
  const asAdmin = await api("POST", "/coach/schedule/batch", adminToken, batchBody(addDays(today, 200), "day"));
  check("管理员调用 → 403（教练专属）", asAdmin.code === 403, `code=${asAdmin.code}`);
  const noToken = await api("POST", "/coach/schedule/batch", null, batchBody(addDays(today, 200), "day"));
  check("未登录调用 → 401", noToken.code === 401, `code=${noToken.code}`);

  console.log("\n=== 10. 演示数据未被影响 ===");
  const bookings = await api("GET", "/coach/bookings?pageNum=1&pageSize=100", coach1);
  check("教练预约仍 11 条（5 完成 + 6 待确认），未被测试影响", bookings.data?.total === 11 && bookings.data?.list?.filter(b => b.status === "pending").length === 6, `total=${bookings.data?.total}`);
} finally {
  await cleanup();
}

console.log("\n=== 11. 清理校验 ===");
const leftovers1 = await listOnDates(coach1, [...TEST_DATES]);
const leftovers4 = await listOnDates(coach4, dateRange(VENUE_CONFLICT_START, 7));
check("测试排课已全部清理（coach1 / coach4 残留均为 0）", leftovers1.length === 0 && leftovers4.length === 0, `coach1=${leftovers1.length} coach4=${leftovers4.length}`);
const afterAll = await listSchedules(coach1);
check("清理后 coach1 排课恢复为演示的 3 个", afterAll.length === 3, `count=${afterAll.length}`);

console.log("\n========================================================");
console.log(`教练端重复添加时段接口冒烟汇总：PASS=${pass}  FAIL=${fail}`);
if (fail > 0) {
  console.log("失败项：");
  failures.forEach(f => console.log(" - " + f));
  process.exit(1);
}
