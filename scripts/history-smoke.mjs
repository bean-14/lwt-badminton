/**
 * 管理端“上课历史（按班课排列 + 按学生/教练搜索）”接口冒烟。
 * 需要后端已启动（默认 8080，可用 LWT_API_URL 覆盖）与演示数据（当前 7 条 completed → 3 个班课）。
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
  const body = await res.json();
  return { status: res.status, body };
}

const enc = encodeURIComponent;
const namesOf = (item) => (item?.students || []).map(s => s.studentName);

console.log("=== 1. 管理员登录与默认列表（按班课排列，最新在前） ===");
const admin = await login(ADMIN_USER, ADMIN_PASS);
check("admin 登录成功", !!admin.token, `userId=${admin.userId}`);
check("admin 拥有 admin:dashboard:view（复用为上课历史只读权限）", admin.permissions?.includes("admin:dashboard:view"));

const all = await history(admin.token);
const allData = all.body.data || {};
check("默认列表 code=200，分页结构 PageHelper", all.body.code === 200 && Array.isArray(allData.list) && typeof allData.total === "number", `total=${allData.total}`);
check("当前演示数据：3 个班课（7 条 completed 按班课合并）", allData.total === 3 && allData.list?.length === 3, `total=${allData.total} list=${allData.list?.length}`);
check("班课按日期倒序（12-28 → 09-07 → 09-06）", JSON.stringify((allData.list || []).map(i => i.scheduleDate)) === JSON.stringify(["2026-12-28", "2026-09-07", "2026-09-06"]), (allData.list || []).map(i => i.scheduleDate).join(","));

const latest = allData.list?.[0];
check("12-28：周一 / 00:00-23:59 / 1439 分钟 / 流星雨 / testcoach / 1 人", latest?.weekday === "周一" && latest?.timeRange === "00:00-23:59" && latest?.durationMinutes === 1439 && latest?.venueName === "流星雨" && latest?.coachName === "testcoach" && latest?.studentCount === 1, JSON.stringify({ wd: latest?.weekday, range: latest?.timeRange, min: latest?.durationMinutes, venue: latest?.venueName, coach: latest?.coachName, n: latest?.studentCount }));
check("12-28 名单：teststudent（完整名单，matched=false）", namesOf(latest).join(",") === "teststudent" && latest?.students?.[0]?.matched === false, namesOf(latest).join(","));

const sep7 = allData.list?.[1];
check("09-07：周一 / 01:00-03:00 / 120 分钟 / 演示馆 / 林教练 / 2 人", sep7?.weekday === "周一" && sep7?.timeRange === "01:00-03:00" && sep7?.durationMinutes === 120 && sep7?.venueName === "演示馆" && sep7?.coachName === "林教练" && sep7?.studentCount === 2, JSON.stringify({ wd: sep7?.weekday, range: sep7?.timeRange, min: sep7?.durationMinutes, coach: sep7?.coachName, n: sep7?.studentCount }));
check("09-07 名单：赵大宝、钱二宝", JSON.stringify(namesOf(sep7).sort()) === JSON.stringify(["赵大宝", "钱二宝"].sort()), namesOf(sep7).join(","));

const sep6 = allData.list?.[2];
check("09-06：周日 / 01:00-03:00 / 演示馆 / 黄教练 / 4 人", sep6?.weekday === "周日" && sep6?.timeRange === "01:00-03:00" && sep6?.venueName === "演示馆" && sep6?.coachName === "黄教练" && sep6?.studentCount === 4, JSON.stringify({ wd: sep6?.weekday, coach: sep6?.coachName, n: sep6?.studentCount }));
check("09-06 完整名单：王小明、李小红、张小强、刘小芳", JSON.stringify(namesOf(sep6).sort()) === JSON.stringify(["王小明", "李小红", "张小强", "刘小芳"].sort()), namesOf(sep6).join(","));

console.log("\n=== 2. 分页（以班课为单位） ===");
const p2 = await history(admin.token, "pageSize=1&pageNum=2");
check("pageSize=1&pageNum=2：total=3、pages=3、返回 1 个班课（09-07）", p2.body.data?.total === 3 && p2.body.data?.pages === 3 && p2.body.data?.list?.length === 1 && p2.body.data?.list?.[0]?.scheduleDate === "2026-09-07", JSON.stringify({ total: p2.body.data?.total, pages: p2.body.data?.pages, list: p2.body.data?.list?.map(i => i.scheduleDate) }));
const p3 = await history(admin.token, "pageSize=1&pageNum=3");
check("pageSize=1&pageNum=3：返回 09-06（4 人班）", p3.body.data?.total === 3 && p3.body.data?.list?.[0]?.scheduleDate === "2026-09-06" && p3.body.data?.list?.[0]?.studentCount === 4, JSON.stringify(p3.body.data?.list?.map(i => i.scheduleDate)));
const p4 = await history(admin.token, "pageSize=1&pageNum=4");
check("超出页码：list=[]、total 仍为 3", p4.body.code === 200 && p4.body.data?.total === 3 && p4.body.data?.list?.length === 0, JSON.stringify({ total: p4.body.data?.total, list: p4.body.data?.list?.length }));
const ps2 = await history(admin.token, "pageSize=2&pageNum=2");
check("pageSize=2&pageNum=2：pages=2、返回 09-06", ps2.body.data?.pages === 2 && ps2.body.data?.list?.length === 1 && ps2.body.data?.list?.[0]?.scheduleDate === "2026-09-06", JSON.stringify({ pages: ps2.body.data?.pages, list: ps2.body.data?.list?.map(i => i.scheduleDate) }));

console.log("\n=== 3. 按学生搜索（保留整班名单 + 命中标记） ===");
const stu = await history(admin.token, "keyword=" + enc("王小明"));
const stuData = stu.body.data || {};
const stuClass = stuData.list?.[0];
check("搜索“王小明”：命中 1 个班课（09-06）", stu.body.code === 200 && stuData.total === 1 && stuClass?.scheduleDate === "2026-09-06", `total=${stuData.total} date=${stuClass?.scheduleDate}`);
check("按学生搜索仍保留整班 4 人名单", stuClass?.studentCount === 4 && namesOf(stuClass).length === 4, namesOf(stuClass).join(","));
check("命中标记：matchedStudentCount=1，仅王小明 matched=true，教练未命中", stuClass?.matchedStudentCount === 1 && stuClass?.coachMatched === false && stuClass?.students?.find(s => s.studentName === "王小明")?.matched === true && stuClass?.students?.filter(s => s.matched).length === 1, JSON.stringify(stuClass?.students?.map(s => ({ n: s.studentName, m: s.matched }))));
check("搜索关键词首尾空格被忽略（“ 王小明 ” 同样命中 1）", (await history(admin.token, "keyword=" + enc(" 王小明 "))).body.data?.total === 1);
const stuScope = await history(admin.token, "keyword=" + enc("王小明") + "&searchType=student");
check("searchType=student + 王小明 → 1 个班课", stuScope.body.data?.total === 1, `total=${stuScope.body.data?.total}`);
const stuNone = await history(admin.token, "keyword=" + enc("不存在的人"));
check("搜索不存在的关键词：total=0、list=[]", stuNone.body.code === 200 && stuNone.body.data?.total === 0 && stuNone.body.data?.list?.length === 0, JSON.stringify(stuNone.body.data));
const stuUsername = await history(admin.token, "keyword=STUDENT3&searchType=student");
check("按学生用户名（不区分大小写 STUDENT3）→ 王小明所在 09-06 班课", stuUsername.body.data?.total === 1 && stuUsername.body.data?.list?.[0]?.scheduleDate === "2026-09-06", `total=${stuUsername.body.data?.total}`);

console.log("\n=== 4. 按教练搜索（范围 all / coach / student） ===");
const coach = await history(admin.token, "keyword=" + enc("林教练"));
const coachData = coach.body.data || {};
const coachClass = coachData.list?.[0];
check("搜索“林教练”：命中 1 个班课（09-07，2 人）", coach.body.code === 200 && coachData.total === 1 && coachClass?.scheduleDate === "2026-09-07" && coachClass?.coachName === "林教练" && coachClass?.studentCount === 2, `total=${coachData.total} date=${coachClass?.scheduleDate}`);
check("命中标记：coachMatched=true，matchedStudentCount=0", coachClass?.coachMatched === true && coachClass?.matchedStudentCount === 0, JSON.stringify({ coachMatched: coachClass?.coachMatched, matchedStudents: coachClass?.matchedStudentCount }));
const coachScope = await history(admin.token, "keyword=" + enc("林教练") + "&searchType=coach");
check("searchType=coach + 林教练 → 1 个班课", coachScope.body.data?.total === 1, `total=${coachScope.body.data?.total}`);
const coachAsStudent = await history(admin.token, "keyword=" + enc("黄教练") + "&searchType=student");
check("searchType=student + 教练名（黄教练）→ 0（不误命中）", coachAsStudent.body.data?.total === 0, `total=${coachAsStudent.body.data?.total}`);
const studentAsCoach = await history(admin.token, "keyword=" + enc("王小明") + "&searchType=coach");
check("searchType=coach + 学生名（王小明）→ 0（不误命中）", studentAsCoach.body.data?.total === 0, `total=${studentAsCoach.body.data?.total}`);
const coachUsername = await history(admin.token, "keyword=COACH4&searchType=coach");
check("按教练用户名（不区分大小写 COACH4）→ 黄教练所在 09-06 班课", coachUsername.body.data?.total === 1 && coachUsername.body.data?.list?.[0]?.scheduleDate === "2026-09-06", `total=${coachUsername.body.data?.total}`);
const allByCoach = await history(admin.token, "keyword=" + enc("黄教练") + "&searchType=all");
check("searchType=all + 黄教练 → 1 个班课（默认 all）", allByCoach.body.data?.total === 1, `total=${allByCoach.body.data?.total}`);

console.log("\n=== 5. 日期范围筛选 ===");
const sep = await history(admin.token, "startDate=2026-09-01&endDate=2026-09-30");
check("2026-09-01~09-30：2 个班课（09-07、09-06）", sep.body.data?.total === 2 && JSON.stringify((sep.body.data?.list || []).map(i => i.scheduleDate)) === JSON.stringify(["2026-09-07", "2026-09-06"]), `total=${sep.body.data?.total} dates=${(sep.body.data?.list || []).map(i => i.scheduleDate).join(",")}`);
const dec = await history(admin.token, "startDate=2026-12-01&endDate=2026-12-31");
check("2026-12-01~12-31：1 个班课（12-28）", dec.body.data?.total === 1 && dec.body.data?.list?.[0]?.scheduleDate === "2026-12-28", `total=${dec.body.data?.total}`);
const sepCoach = await history(admin.token, "startDate=2026-09-01&endDate=2026-09-30&keyword=" + enc("黄教练") + "&searchType=coach");
check("日期 + 教练组合筛选：09-06 班课", sepCoach.body.data?.total === 1 && sepCoach.body.data?.list?.[0]?.scheduleDate === "2026-09-06", `total=${sepCoach.body.data?.total}`);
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
console.log(`上课历史接口冒烟汇总：PASS=${pass}  FAIL=${fail}`);
if (fail > 0) {
  console.log("失败项：");
  failures.forEach(f => console.log(" - " + f));
  process.exit(1);
}
process.exit(0);
