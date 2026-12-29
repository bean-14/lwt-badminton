/**
 * 教练端“查看课程报名学生”接口冒烟（2026-12-29）
 * 覆盖：GET /coach/schedules/{id}/students 的名单排序（前五预览/全部详情）、字段完整性、
 *       报名状态口径（含已完成、排除已取消/已拒绝/未确认）、课程摘要、历史课程名单、权限与错误码。
 *
 * 依赖演示数据：sql/seed-role-web-demo.sql + sql/seed-coach-enroll-demo.sql
 * （coach1 的 2027-01-04 09:00-11:00 演示馆排课：6 位 pending 报名；12-26 15:00-17:00：3 位 completed）。
 *
 * 用法：
 *   $env:LWT_API_URL='http://127.0.0.1:8080'
 *   node scripts/coach-enroll-smoke.mjs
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

async function api(path, token) {
  const headers = token ? { Authorization: `Bearer ${token}` } : {};
  const res = await fetch(`${API}${path}`, { headers });
  let json = null;
  try {
    json = await res.json();
  } catch {
    json = { code: res.status, msg: `non-json ${res.status}` };
  }
  return { http: res.status, ...json };
}

console.log("=== 1. 登录与演示课程定位（coach1） ===");
const coach1 = await login("coach1", "coach123");
const schedules = await api("/coach/schedules?pageNum=1&pageSize=20", coach1);
const scheduleList = Array.isArray(schedules.data?.list) ? schedules.data.list : [];
const demo = scheduleList.find(
  s => s.scheduleDate === "2027-01-04" && String(s.startTime).startsWith("09:00")
);
check("coach1 登录成功；排课列表包含 2027-01-04 09:00-11:00 演示课程", !!demo, demo ? `id=${demo.id} bookedCount=${demo.bookedCount}` : "not found");
check("演示课程当前有效报名 6 人（bookedCount=6）", Number(demo?.bookedCount) === 6, `bookedCount=${demo?.bookedCount}`);
const demoId = demo?.id;
const past = scheduleList.find(
  s => s.scheduleDate === "2026-12-26" && String(s.startTime).startsWith("15:00")
);
check("排课列表包含 2026-12-26 15:00-17:00 历史课程", !!past, past ? `id=${past.id}` : "not found");

console.log("\n=== 2. 报名学生详情接口（未来课程，6 人；前五预览 + 第 6 人） ===");
const roster = await api(`/coach/schedules/${demoId}/students`, coach1);
const d = roster.data;
check("接口返回 200 且含课程摘要 + 完整名单", roster.code === 200 && !!d?.schedule && Array.isArray(d?.students), `code=${roster.code}`);
check("total=6、activeCount=6、pendingCount=6（待确认 6 / 已确认 0 / 请假 0 / 已完成 0）",
  d?.total === 6 && d?.activeCount === 6 && d?.pendingCount === 6 && d?.confirmedCount === 0 && d?.leavePendingCount === 0 && d?.completedCount === 0,
  `total=${d?.total} active=${d?.activeCount} pending=${d?.pendingCount} confirmed=${d?.confirmedCount} leave=${d?.leavePendingCount} completed=${d?.completedCount}`);
check("students 共 6 条且 studentId 不重复", d?.students?.length === 6 && new Set(d.students.map(s => s.studentId)).size === 6, `len=${d?.students?.length}`);
const names = (d?.students || []).map(s => s.nickname);
check("按报名时间升序：前五为 王小明、李小红、张小强、刘小芳、赵大宝",
  JSON.stringify(names.slice(0, 5)) === JSON.stringify(["王小明", "李小红", "张小强", "刘小芳", "赵大宝"]),
  names.join(" / "));
check("第 6 位为 Student Chen（hover 前五中不出现，详情页展示）",
  names[5] === "Student Chen" && !names.slice(0, 5).includes("Student Chen"),
  `第 6 位=${names[5]}`);
const createTimes = (d?.students || []).map(s => s.createTime || "");
check("报名时间单调不降（前五 09:00~09:04，第 6 位 12-29 10:40）",
  createTimes.every((t, i) => i === 0 || t >= createTimes[i - 1]) &&
    createTimes[0] === "2026-12-28T09:00:00" &&
    createTimes[4] === "2026-12-28T09:04:00" &&
    createTimes[5] === "2026-12-29T10:40:00",
  createTimes.join(" | "));
const first = d?.students?.[0] || {};
check("第 1 位王小明信息完整（账号/手机号/高级组/剩余 7 课时/待确认/预约单号）",
  first.studentId === 9 &&
    first.username === "student3" &&
    first.phone === "13800000001" &&
    first.groupName === "高级组" &&
    first.remainingHours === 7 &&
    first.status === "pending" &&
    typeof first.bookingId === "number" &&
    first.bookingId > 0 &&
    first.username !== undefined,
  JSON.stringify({ studentId: first.studentId, username: first.username, phone: first.phone, groupName: first.groupName, remainingHours: first.remainingHours, status: first.status, bookingId: first.bookingId }));
const sixth = d?.students?.[5] || {};
check("第 6 位 Student Chen 信息完整（student2/中级组/手机号/剩余 5 课时/待确认）",
  sixth.studentId === 5 &&
    sixth.username === "student2" &&
    sixth.nickname === "Student Chen" &&
    sixth.phone === "13800000004" &&
    sixth.groupName === "中级组" &&
    sixth.remainingHours === 5 &&
    sixth.status === "pending" &&
    typeof sixth.bookingId === "number" &&
    sixth.bookingId > 0,
  JSON.stringify({ studentId: sixth.studentId, username: sixth.username, phone: sixth.phone, groupName: sixth.groupName, remainingHours: sixth.remainingHours, status: sixth.status }));
check("6 位学生均返回账号/昵称/手机号/课时/状态，且状态均为名单口径",
  (d?.students || []).every(s =>
    s.nickname && s.username && s.phone && typeof s.remainingHours === "number" &&
    ["pending", "confirmed", "leave_pending", "completed"].includes(s.status)
  ));
check("无分组学生 groupName 为空（李小红等 4 位未分组）",
  d?.students?.filter(s => !s.groupName).length === 4 &&
    d?.students?.find(s => s.nickname === "李小红")?.groupName === null,
  `未分组人数=${d?.students?.filter(s => !s.groupName).length}`);
check("课程摘要字段：Coach Wang / 演示馆 / 2027-01-04 / 09:00-11:00 / bookedCount=6",
  d?.schedule?.coachName === "Coach Wang" &&
    d?.schedule?.venueName === "演示馆" &&
    d?.schedule?.scheduleDate === "2027-01-04" &&
    String(d?.schedule?.startTime).startsWith("09:00") &&
    String(d?.schedule?.endTime).startsWith("11:00") &&
    d?.schedule?.bookedCount === 6,
  JSON.stringify({ coachName: d?.schedule?.coachName, venueName: d?.schedule?.venueName, date: d?.schedule?.scheduleDate, start: d?.schedule?.startTime, end: d?.schedule?.endTime, bookedCount: d?.schedule?.bookedCount }));
check("前五预览（slice(0,5)）全部为 pending；第 6 位仅用于详情", d?.students?.slice(0, 5).every(s => s.status === "pending") && sixth.status === "pending");

console.log("\n=== 3. 历史课程名单（已完成 3 人；已约人数 0 与名单口径区分） ===");
const pastRoster = await api(`/coach/schedules/${past?.id}/students`, coach1);
const p = pastRoster.data;
check("历史课程返回 3 位已完成学生（completedCount=3，activeCount=0，bookedCount=0）",
  pastRoster.code === 200 && p?.total === 3 && p?.completedCount === 3 && p?.activeCount === 0 && p?.schedule?.bookedCount === 0,
  `total=${p?.total} completed=${p?.completedCount} active=${p?.activeCount} booked=${p?.schedule?.bookedCount}`);
const pastNames = (p?.students || []).map(s => s.nickname);
check("历史课程名单含 郑小天、刘小芳、王小明，且全部为 completed",
  ["郑小天", "刘小芳", "王小明"].every(n => pastNames.includes(n)) &&
    (p?.students || []).every(s => s.status === "completed"),
  pastNames.join(" / "));

console.log("\n=== 4. 权限与错误处理 ===");
const coach4 = await login("coach4", "coach123");
const other = await api(`/coach/schedules/${demoId}/students`, coach4);
check("其他教练查看该课程 → 403 无权查看", other.code === 403 && /无权/.test(other.msg || ""), `code=${other.code} msg=${other.msg}`);
const missing = await api("/coach/schedules/999999/students", coach1);
check("不存在的排课 → 404 排课不存在", missing.code === 404 && /排课不存在/.test(missing.msg || ""), `code=${missing.code} msg=${missing.msg}`);
const studentToken = await login("student1", "student123");
const asStudent = await api(`/coach/schedules/${demoId}/students`, studentToken);
check("学生访问教练端接口 → 403 无权限访问", asStudent.code === 403, `code=${asStudent.code} msg=${asStudent.msg}`);
const adminToken = await login("admin", "admin123");
const asAdmin = await api(`/coach/schedules/${demoId}/students`, adminToken);
check("管理员访问教练端接口 → 403 无权限访问（教练专属）", asAdmin.code === 403, `code=${asAdmin.code} msg=${asAdmin.msg}`);
const noToken = await api(`/coach/schedules/${demoId}/students`, null);
check("未登录访问 → 401 未登录或登录已过期", noToken.code === 401, `code=${noToken.code} msg=${noToken.msg}`);
const badId = await api("/coach/schedules/abc/students", coach1);
check("非法课程 ID 被拒绝（400/500 均可，不能返回 200 数据）", badId.code !== 200 && !badId.data, `code=${badId.code}`);

console.log("\n=== 5. 不影响既有接口 ===");
const bookings = await api("/coach/bookings?pageNum=1&pageSize=20", coach1);
const allBookings = Array.isArray(bookings.data?.list) ? bookings.data.list : [];
check("教练预约列表仍可正常读取（共 11 条：5 完成 + 6 待确认）",
  bookings.code === 200 && bookings.data?.total === 11 &&
    allBookings.filter(b => b.status === "pending").length === 6 &&
    allBookings.filter(b => b.status === "completed").length === 5,
  `total=${bookings.data?.total} pending=${allBookings.filter(b => b.status === "pending").length} completed=${allBookings.filter(b => b.status === "completed").length}`);

console.log("\n========================================================");
console.log(`教练端报名学生接口冒烟汇总：PASS=${pass}  FAIL=${fail}`);
if (fail > 0) {
  console.log("失败项：");
  failures.forEach(f => console.log(" - " + f));
  process.exit(1);
}
