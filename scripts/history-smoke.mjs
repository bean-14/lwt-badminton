/**
 * 管理端“上课历史（按班课排列 + 按学生/教练搜索）”接口冒烟（数据无关：基于接口返回动态校验，兼容追加演示数据前后）。
 * 需要后端已启动（默认 8080，可用 LWT_API_URL 覆盖）；当前演示库：59 条 completed → 21 个班课。
 *
 * 用法：
 *   $env:LWT_API_URL='http://127.0.0.1:8080'
 *   node scripts/history-smoke.mjs
 */
const BASE = (process.env.LWT_API_URL || "http://127.0.0.1:8080").replace(/\/+$/, "");
const ADMIN_USER = process.env.LWT_ADMIN_USER || "admin";
const ADMIN_PASS = process.env.LWT_ADMIN_PASS || "admin123";
const STUDENT_USER = process.env.LWT_STUDENT_USER || "student1";
const STUDENT_PASS = process.env.LWT_STUDENT_PASS || "student123";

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

async function history(token, query = "") {
  const res = await fetch(BASE + "/admin/class-history" + (query ? "?" + query : ""), {
    headers: token ? { Authorization: "Bearer " + token } : {}
  });
  return { status: res.status, body: await res.json() };
}

const enc = encodeURIComponent;
const low = (s) => String(s ?? "").toLowerCase();
const has = (field, kw) => low(field).includes(low(kw));
const weekdayOf = (date) => ["周日", "周一", "周二", "周三", "周四", "周五", "周六"][new Date(date + "T00:00:00").getDay()];
const sortedDesc = (list) => {
  for (let i = 1; i < list.length; i++) {
    const a = list[i - 1], b = list[i];
    if (a.scheduleDate < b.scheduleDate) return false;
    if (a.scheduleDate === b.scheduleDate && a.startTime < b.startTime) return false;
  }
  return true;
};

console.log("=== 1. 管理员登录与默认列表（按班课排列，最新在前） ===");
const admin = await login(ADMIN_USER, ADMIN_PASS);
check("admin 登录成功", !!admin.token, `userId=${admin.userId}`);
check("admin 拥有 admin:dashboard:view（复用为上课历史只读权限）", admin.permissions?.includes("admin:dashboard:view"));

const allRes = await history(admin.token, "pageSize=100");
const allData = allRes.body.data || {};
const list = Array.isArray(allData.list) ? allData.list : [];
check("列表 code=200，PageHelper 分页结构", allRes.body.code === 200 && Array.isArray(allData.list) && typeof allData.total === "number" && typeof allData.pages === "number", `total=${allData.total} pages=${allData.pages}`);
check("演示库有多个班课（≥3；当前种子为 21 个班课）", allData.total >= 3 && list.length === allData.total, `total=${allData.total} list=${list.length}`);
check("班课按日期/开始时间倒序（最新在前）", sortedDesc(list), list.slice(0, 4).map(c => `${c.scheduleDate} ${c.timeRange}`).join(" → "));

const keyOf = (c) => `${c.scheduleDate}|${c.startTime}|${c.endTime}|${c.venueId}|${c.coachId}`;
check("classKey = 日期|开始|结束|场地|教练，且无重复", list.every(c => c.classKey === keyOf(c)) && new Set(list.map(c => c.classKey)).size === list.length, `n=${list.length}`);
check("每个班课字段完整：星期/时间/时长/场地/教练/名单", list.every(c => c.weekday === weekdayOf(c.scheduleDate) && /^\d{2}:\d{2}$/.test(c.startTime) && /^\d{2}:\d{2}$/.test(c.endTime) && c.timeRange === `${c.startTime}-${c.endTime}` && Number.isInteger(c.durationMinutes) && c.durationMinutes >= 0 && !!c.venueName && !!c.coachName && c.coachId != null && c.venueId != null), `${list[0].scheduleDate} ${list[0].weekday} ${list[0].timeRange} 时长${list[0].durationMinutes} ${list[0].venueName}/${list[0].coachName}`);
check("班课名单完整：studentCount = students.length，且名单内学生不重复", list.every(c => Array.isArray(c.students) && c.students.length === c.studentCount && c.studentCount >= 1 && new Set(c.students.map(s => s.studentId)).size === c.students.length), `人数分布=${[...new Set(list.map(c => c.studentCount))].sort((a, b) => a - b).join("/")}`);
const multi = list.find(c => c.students.length >= 2);
check("存在多人班课（同一节课多名学生合并为一张班课）", !!multi, multi ? `${multi.scheduleDate} ${multi.coachName} ${multi.studentCount} 人` : "none");

console.log("\n=== 2. 分页（以班课为单位） ===");
const total = allData.total;
const ps2p1 = await history(admin.token, "pageSize=2&pageNum=1");
const ps2p2 = await history(admin.token, "pageSize=2&pageNum=2");
check("pageSize=2&pageNum=1：total 不变、pages=ceil(total/2)、返回前 2 个班课", ps2p1.body.data?.total === total && ps2p1.body.data?.pages === Math.ceil(total / 2) && ps2p1.body.data?.list?.length === Math.min(2, total) && ps2p1.body.data?.list?.every((c, i) => c.classKey === list[i].classKey), `total=${ps2p1.body.data?.total} pages=${ps2p1.body.data?.pages}`);
check("pageSize=2&pageNum=2：接着返回下一批班课", ps2p2.body.data?.list?.length === Math.min(2, total - 2) && ps2p2.body.data?.list?.every((c, i) => c.classKey === list[i + 2]?.classKey), (ps2p2.body.data?.list || []).map(c => c.scheduleDate).join(","));
const outPage = await history(admin.token, `pageSize=2&pageNum=${Math.ceil(total / 2) + 1}`);
check("超出页码：list=[]、total 仍不变", outPage.body.code === 200 && outPage.body.data?.total === total && outPage.body.data?.list?.length === 0, JSON.stringify({ total: outPage.body.data?.total, list: outPage.body.data?.list?.length }));
const defPage = await history(admin.token);
check("默认分页 pageSize=10、pageNum=1", defPage.body.data?.pageNum === 1 && defPage.body.data?.pageSize === 10 && defPage.body.data?.list?.length === Math.min(10, total) && defPage.body.data?.total === total, `list=${defPage.body.data?.list?.length}/${total}`);

console.log("\n=== 3. 按学生搜索（保留整班名单 + 命中标记） ===");
const targetStu = multi.students.find(s => s.username) || multi.students[0];
const stuAll = await history(admin.token, `keyword=${enc(targetStu.studentName)}&pageSize=100`);
const stuList = stuAll.body.data?.list || [];
const stuTarget = stuList.find(c => c.classKey === multi.classKey);
check(`搜索学生“${targetStu.studentName}”：目标班课命中，且命中结果数量≥1`, stuAll.body.code === 200 && stuAll.body.data?.total >= 1 && !!stuTarget, `total=${stuAll.body.data?.total}`);
check("按学生搜索仍保留整班完整名单", stuTarget?.studentCount === multi.studentCount && stuTarget?.students?.length === multi.students.length && multi.students.every(ms => stuTarget.students.some(s => s.studentId === ms.studentId)), `原 ${multi.studentCount} 人 → 搜索后 ${stuTarget?.studentCount} 人`);
const expectMatched = (c, kw) => c.students.filter(s => has(s.studentName, kw) || has(s.username, kw)).length;
check("命中标记正确：matchedStudentCount / 每个学生 matched / coachMatched", stuTarget && stuTarget.matchedStudentCount === expectMatched(stuTarget, targetStu.studentName) && stuTarget.students.every(s => s.matched === (has(s.studentName, targetStu.studentName) || has(s.username, targetStu.studentName))) && stuTarget.coachMatched === (has(stuTarget.coachName, targetStu.studentName) || has(stuTarget.coachUsername, targetStu.studentName)), JSON.stringify({ matched: stuTarget?.matchedStudentCount, coachMatched: stuTarget?.coachMatched }));
check("搜索只返回有命中项的班课（学生或教练至少一项命中）", stuList.every(c => c.coachMatched || c.matchedStudentCount > 0), `n=${stuList.length}`);

const none = await history(admin.token, "keyword=" + enc("__没有这个学生或教练__"));
check("搜索不存在的关键词：total=0、list=[]", none.body.code === 200 && none.body.data?.total === 0 && none.body.data?.list?.length === 0, JSON.stringify(none.body.data));
const padded = await history(admin.token, "keyword=" + enc(`  ${targetStu.studentName}  `) + "&pageSize=100");
check("关键词首尾空格被忽略（结果数量一致）", padded.body.data?.total === stuAll.body.data?.total, `padded=${padded.body.data?.total} trimmed=${stuAll.body.data?.total}`);

const stuWithUser = multi.students.find(s => s.username);
if (stuWithUser) {
  const byUsername = await history(admin.token, `keyword=${enc(stuWithUser.username.toUpperCase())}&searchType=student&pageSize=100`);
  const hit = byUsername.body.data?.list?.find(c => c.classKey === multi.classKey);
  check(`按学生用户名（不区分大小写 ${stuWithUser.username.toUpperCase()}）命中目标班课`, byUsername.body.data?.total >= 1 && !!hit && hit.students.find(s => s.studentId === stuWithUser.studentId)?.matched === true, `total=${byUsername.body.data?.total}`);
}

console.log("\n=== 4. 按教练搜索（范围 all / coach / student） ===");
const targetCoachClass = list[0];
const targetCoach = targetCoachClass.coachName;
const coachAll = await history(admin.token, `keyword=${enc(targetCoach)}&searchType=coach&pageSize=100`);
check(`searchType=coach + “${targetCoach}”：命中≥1 且包含目标班课`, coachAll.body.data?.total >= 1 && coachAll.body.data?.list?.some(c => c.classKey === targetCoachClass.classKey), `total=${coachAll.body.data?.total}`);
check("按教练搜索：所有返回项 coachMatched=true、matchedStudentCount 与学生命中一致", (coachAll.body.data?.list || []).every(c => c.coachMatched === true && c.matchedStudentCount === expectMatched(c, targetCoach)), JSON.stringify((coachAll.body.data?.list || []).slice(0, 2).map(c => ({ c: c.coachName, m: c.matchedStudentCount }))));
if (targetCoachClass.coachUsername) {
  const byCoachUser = await history(admin.token, `keyword=${enc(targetCoachClass.coachUsername.toUpperCase())}&searchType=coach&pageSize=100`);
  const hit = byCoachUser.body.data?.list?.find(c => c.classKey === targetCoachClass.classKey);
  check(`按教练用户名（不区分大小写 ${targetCoachClass.coachUsername.toUpperCase()}）命中目标班课`, byCoachUser.body.data?.total >= 1 && !!hit && hit.coachMatched === true, `total=${byCoachUser.body.data?.total}`);
}

const coachAsStudent = await history(admin.token, `keyword=${enc(targetCoach)}&searchType=student&pageSize=100`);
const expectCoachAsStudent = list.filter(c => c.students.some(s => has(s.studentName, targetCoach) || has(s.username, targetCoach))).length;
check("searchType=student + 教练名：只按学生字段命中（不把教练命中算进来）", coachAsStudent.body.data?.total === expectCoachAsStudent && (coachAsStudent.body.data?.list || []).every(c => c.matchedStudentCount === expectMatched(c, targetCoach)), `actual=${coachAsStudent.body.data?.total} expected=${expectCoachAsStudent}`);

const studentAsCoach = await history(admin.token, `keyword=${enc(targetStu.studentName)}&searchType=coach&pageSize=100`);
const expectStudentAsCoach = list.filter(c => has(c.coachName, targetStu.studentName) || has(c.coachUsername, targetStu.studentName)).length;
check("searchType=coach + 学生名：只按教练字段命中（不把学生命中算进来）", studentAsCoach.body.data?.total === expectStudentAsCoach && (studentAsCoach.body.data?.list || []).every(c => c.coachMatched === true), `actual=${studentAsCoach.body.data?.total} expected=${expectStudentAsCoach}`);

const coachAllDefault = await history(admin.token, `keyword=${enc(targetCoach)}&pageSize=100`);
check("不传 searchType 默认 all：教练关键词命中≥1", coachAllDefault.body.data?.total >= 1 && coachAllDefault.body.data?.total === coachAll.body.data?.total, `total=${coachAllDefault.body.data?.total}`);

console.log("\n=== 5. 日期范围筛选 ===");
const dates = list.map(c => c.scheduleDate);
const minDate = dates[dates.length - 1];
const maxDate = dates[0];
const fullRange = await history(admin.token, `startDate=${minDate}&endDate=${maxDate}&pageSize=100`);
check(`日期范围 ${minDate}~${maxDate}（全量）：返回全部 ${total} 个班课`, fullRange.body.data?.total === total && fullRange.body.data?.list?.length === total, `total=${fullRange.body.data?.total}`);
const day = targetCoachClass.scheduleDate;
const dayExpected = list.filter(c => c.scheduleDate === day).length;
const dayRange = await history(admin.token, `startDate=${day}&endDate=${day}&pageSize=100`);
check(`单日范围 ${day}：只返回当天 ${dayExpected} 个班课且日期一致`, dayRange.body.data?.total === dayExpected && (dayRange.body.data?.list || []).every(c => c.scheduleDate === day), `actual=${dayRange.body.data?.total} expected=${dayExpected}`);
const rangeAndSearch = await history(admin.token, `startDate=${day}&endDate=${day}&keyword=${enc(targetCoach)}&searchType=coach&pageSize=100`);
check("日期 + 教练组合筛选：仅当天该教练的班课", rangeAndSearch.body.data?.total >= 1 && (rangeAndSearch.body.data?.list || []).every(c => c.scheduleDate === day && c.coachMatched === true), `total=${rangeAndSearch.body.data?.total}`);
const emptyRange = await history(admin.token, "startDate=2020-01-01&endDate=2020-12-31");
check("无数据日期范围：total=0、list=[]", emptyRange.body.code === 200 && emptyRange.body.data?.total === 0 && emptyRange.body.data?.list?.length === 0, JSON.stringify(emptyRange.body.data));

console.log("\n=== 6. 参数校验与权限 ===");
const badType = await history(admin.token, "searchType=year");
check("非法 searchType → code=400", badType.body.code === 400 && /searchType 只能为/.test(badType.body.msg || ""), JSON.stringify(badType.body));
const badRange = await history(admin.token, "startDate=2026-12-31&endDate=2026-12-01");
check("开始日期晚于结束日期 → code=400", badRange.body.code === 400 && /开始日期不能晚于结束日期/.test(badRange.body.msg || ""), JSON.stringify(badRange.body));
const badPage = await history(admin.token, "pageNum=0");
check("pageNum=0 → code=400", badPage.body.code === 400, JSON.stringify(badPage.body));
const badSize = await history(admin.token, "pageSize=101");
check("pageSize=101 → code=400", badSize.body.code === 400, JSON.stringify(badSize.body));
const longKw = await history(admin.token, "keyword=" + enc("测".repeat(51)));
check("keyword 超过 50 字 → code=400", longKw.body.code === 400 && /keyword 不能超过 50/.test(longKw.body.msg || ""), JSON.stringify(longKw.body));

const student = await login(STUDENT_USER, STUDENT_PASS);
const stuRes = await history(student.token);
check("学生访问 → code=403", stuRes.body.code === 403, JSON.stringify(stuRes.body));
const anon = await history(null);
check("未登录访问 → code=401", anon.body.code === 401, JSON.stringify(anon.body));

console.log("\n========================================================");
console.log(`上课历史接口冒烟汇总：PASS=${pass}  FAIL=${fail}   （当前班课 ${total} 个）`);
if (fail > 0) {
  console.log("失败项：");
  failures.forEach(f => console.log(" - " + f));
  process.exit(1);
}
process.exit(0);
