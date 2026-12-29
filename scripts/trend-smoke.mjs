/**
 * 上课趋势汇总接口冒烟（Web 端按周/按月/按季选项的数据源）。
 * 需要后端已启动（默认 8080，可用 LWT_API_URL 覆盖）与 admin / student1 账号。
 *
 * 用法：
 *   $env:LWT_API_URL='http://127.0.0.1:8080'
 *   node scripts/trend-smoke.mjs
 *
 * 校验：week/month/quarter 返回结构、周期格式与自然起止日期、补 0（含 0 值周期）、累计、环比首期 “—”、
 *       各粒度总数一致、默认月粒度、非法粒度/日期/权限错误。
 */
const BASE = (process.env.LWT_API_URL || "http://127.0.0.1:8080").replace(/\/+$/, "");
const ADMIN_USER = process.env.LWT_ADMIN_USER || "admin";
const ADMIN_PASS = process.env.LWT_ADMIN_PASS || "admin123";
const STUDENT_USER = process.env.LWT_STUDENT_USER || "student1";
const STUDENT_PASS = process.env.LWT_STUDENT_PASS || "student123";
const RANGE = "startDate=2026-08-01&endDate=2026-10-31";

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
  const res = await fetch(BASE + "/auth/login", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ username, password })
  });
  const body = await res.json();
  if (body.code !== 200 || !body.data?.token) {
    throw new Error(`登录失败: ${username} -> ${body.code} ${body.msg}`);
  }
  return body.data;
}

async function trend(token, query) {
  const res = await fetch(BASE + "/admin/stats/trend" + (query ? "?" + query : ""), {
    headers: token ? { Authorization: "Bearer " + token } : {}
  });
  const body = await res.json();
  return { status: res.status, body };
}

const isDay = (dateStr, day) => new Date(dateStr + "T00:00:00Z").getUTCDay() === day;
const lastDayOfMonth = (ym) => {
  const [y, m] = ym.split("-").map(Number);
  return new Date(Date.UTC(y, m, 0)).getUTCDate();
};
const dayNum = (dateStr, day) => new Date(dateStr + "T00:00:00Z").getUTCDate() === day;

console.log("=== 1. 管理员登录 ===");
const admin = await login(ADMIN_USER, ADMIN_PASS);
check("admin 登录成功", !!admin.token, `userId=${admin.userId}`);
check("admin 拥有 admin:dashboard:view", admin.permissions?.includes("admin:dashboard:view"));

console.log("\n=== 2. 三种粒度（2026-08-01 ~ 2026-10-31） ===");
const results = {};
for (const g of ["week", "month", "quarter"]) {
  const { body } = await trend(admin.token, `granularity=${g}&${RANGE}`);
  const d = body.data || {};
  results[g] = d;
  const buckets = Array.isArray(d.buckets) ? d.buckets : [];
  const expectedLabel = { week: "按周", month: "按月", quarter: "按季" }[g];
  const pattern = { week: /^\d{4}-W\d{2}$/, month: /^\d{4}-\d{2}$/, quarter: /^\d{4}-Q[1-4]$/ }[g];
  check(`[${g}] code=200 且 granularity/label 正确`, body.code === 200 && d.granularity === g && d.granularityLabel === expectedLabel, `code=${body.code} label=${d.granularityLabel}`);
  check(`[${g}] 周期格式正确（${pattern}）`, buckets.length > 0 && buckets.every(b => pattern.test(b.period)), `n=${buckets.length} first=${buckets[0]?.period} last=${buckets[buckets.length - 1]?.period}`);
  check(`[${g}] 周期按时间升序且起止日期合法`, buckets.every((b, i) => i === 0 || b.startDate > buckets[i - 1].startDate) && buckets.every(b => b.startDate <= b.endDate), buckets.map(b => `${b.period}(${b.startDate}~${b.endDate})`).slice(0, 3).join(", "));
  // 补 0 验证用确定无数据的区间（2026-01~03），与演示数据多少无关；2026-08~10 月追加数据后可能没有空档
  const emptyRes = await trend(admin.token, `granularity=${g}&startDate=2026-01-01&endDate=2026-03-31`);
  const eb = emptyRes.body.data?.buckets || [];
  check(`[${g}] 空区间补 0（2026-01~03 全部周期为 0）`, emptyRes.body.code === 200 && eb.length > 0 && eb.every(b => b.classCount === 0 && b.studentCount === 0 && b.coachCount === 0 && b.venueCount === 0 && b.totalMinutes === 0 && b.cumulativeCount === 0) && emptyRes.body.data?.totalClasses === 0 && emptyRes.body.data?.activeBuckets === 0, `n=${eb.length} total=${emptyRes.body.data?.totalClasses} active=${emptyRes.body.data?.activeBuckets}`);
  check(`[${g}] 各周期 classCount 之和 = totalClasses`, buckets.reduce((s, b) => s + b.classCount, 0) === d.totalClasses, `sum=${buckets.reduce((s, b) => s + b.classCount, 0)} total=${d.totalClasses}`);
  check(`[${g}] 累计次数末值 = totalClasses`, buckets.length > 0 && buckets[buckets.length - 1].cumulativeCount === d.totalClasses, `lastCum=${buckets[buckets.length - 1]?.cumulativeCount}`);
  check(`[${g}] 首期环比为 “—”`, buckets[0]?.change === "—", String(buckets[0]?.change));
  check(`[${g}] activeBuckets = 有课周期数`, d.activeBuckets === buckets.filter(b => b.classCount > 0).length, `active=${d.activeBuckets}`);
  const maxCount = Math.max(...buckets.map(b => b.classCount));
  check(`[${g}] peakBucket 为次数最高周期（并列取最早）`, d.totalClasses === 0 ? d.peakBucket === null : (d.peakBucket && d.peakBucket.classCount === maxCount && buckets.find(b => b.classCount === maxCount)?.period === d.peakBucket.period), JSON.stringify(d.peakBucket?.period + "/" + d.peakBucket?.classCount));
  check(`[${g}] 总时长/去重人数与总数字段齐全`, typeof d.totalMinutes === "number" && typeof d.totalStudents === "number" && typeof d.totalCoaches === "number" && typeof d.totalVenues === "number", `min=${d.totalMinutes} s=${d.totalStudents} c=${d.totalCoaches} v=${d.totalVenues}`);
}

// 自然周：周一开始 / 周日结束；自然月：1 日~月末；自然季：1/4/7/10 月起，3/6/9/12 月止
const w = results.week.buckets;
check("按周：起止日期为周一~周日", w.every(b => isDay(b.startDate, 1) && isDay(b.endDate, 0)), `${w[0].startDate}~${w[0].endDate}`);
const m = results.month.buckets;
check("按月：起始日为 1 日、结束日为月末", m.every(b => dayNum(b.startDate, 1) && dayNum(b.endDate, lastDayOfMonth(b.startDate.slice(0, 7)))), `${m[0].startDate}~${m[0].endDate}`);
const q = results.quarter.buckets;
check("按季：自然季度起止（Q1 1-3 / Q2 4-6 / Q3 7-9 / Q4 10-12）", q.every(b => {
  const sm = Number(b.startDate.slice(5, 7)), em = Number(b.endDate.slice(5, 7));
  return [1, 4, 7, 10].includes(sm) && [3, 6, 9, 12].includes(em) && dayNum(b.startDate, 1) && dayNum(b.endDate, lastDayOfMonth(b.endDate.slice(0, 7)));
}), q.map(b => b.period).join(","));
check("区间 8–10 月：周 14 个、月 3 个、季 2 个", w.length === 14 && m.length === 3 && q.length === 2, `w=${w.length} m=${m.length} q=${q.length}`);

console.log("\n=== 3. 跨粒度总数一致 ===");
check("三种粒度 totalClasses 相同", results.week.totalClasses === results.month.totalClasses && results.month.totalClasses === results.quarter.totalClasses, `${results.month.totalClasses}`);
check("三种粒度 totalMinutes/学生/教练/场地 相同", results.week.totalMinutes === results.month.totalMinutes && results.month.totalMinutes === results.quarter.totalMinutes && results.week.totalStudents === results.month.totalStudents && results.week.totalCoaches === results.month.totalCoaches && results.week.totalVenues === results.month.totalVenues, `min=${results.week.totalMinutes} s=${results.week.totalStudents} c=${results.week.totalCoaches} v=${results.week.totalVenues}`);
// 按季次数 = 该季度内各月次数之和（8–10 月范围内 Q3=8+9 月、Q4=10 月；与追加演示数据无关）
check("按季次数 = 该季度内各月次数之和", q.every(qb => {
  const sum = m.filter(mb => {
    const [y, mo] = mb.period.split("-").map(Number);
    return `${y}-Q${Math.floor((mo - 1) / 3) + 1}` === qb.period;
  }).reduce((s, mb) => s + mb.classCount, 0);
  return qb.classCount === sum;
}), q.map(qb => `${qb.period}=${qb.classCount}`).join(" "));

console.log("\n=== 4. 默认粒度与错误/权限 ===");
const def = await trend(admin.token, RANGE);
check("不传 granularity 默认按月", def.body.code === 200 && def.body.data?.granularity === "month" && def.body.data?.granularityLabel === "按月", `granularity=${def.body.data?.granularity}`);
const bad = await trend(admin.token, "granularity=year");
check("非法 granularity → code=400", bad.body.code === 400 && /granularity 只能为/.test(bad.body.msg || ""), JSON.stringify(bad.body));
const badRange = await trend(admin.token, "granularity=month&startDate=2026-12-31&endDate=2026-12-01");
check("开始日期晚于结束日期 → code=400", badRange.body.code === 400 && /开始日期不能晚于结束日期/.test(badRange.body.msg || ""), JSON.stringify(badRange.body));
const emptyRange = await trend(admin.token, "granularity=quarter&startDate=2020-01-01&endDate=2020-12-31");
check("无数据区间：按季 4 个季度补 0、total=0、peak=null", emptyRange.body.code === 200 && emptyRange.body.data.buckets.length === 4 && emptyRange.body.data.totalClasses === 0 && emptyRange.body.data.peakBucket === null, `n=${emptyRange.body.data?.buckets?.length} total=${emptyRange.body.data?.totalClasses}`);

const student = await login(STUDENT_USER, STUDENT_PASS);
const stu = await trend(student.token, `granularity=month&${RANGE}`);
check("学生访问 → code=403", stu.body.code === 403, JSON.stringify(stu.body));
const anon = await trend(null, `granularity=month&${RANGE}`);
check("未登录访问 → code=401", anon.body.code === 401, JSON.stringify(anon.body));

console.log("\n========================================================");
console.log(`趋势汇总接口冒烟汇总：PASS=${pass}  FAIL=${fail}`);
if (fail > 0) {
  console.log("失败项：");
  failures.forEach(f => console.log(" - " + f));
  process.exit(1);
}
process.exit(0);
