/**
 * 教练课后评语接口冒烟（2027-01-02）
 * 覆盖：
 *  - 教练端 GET /coach/comments/summary：已完成课次 / 已写 / 待写 / 评分人数 / 平均分；
 *  - GET /coach/comments/tasks：全部/待写/已写、关键词（学生昵称/用户名）、分页、非法 status；
 *  - PUT /coach/comments：新建（待写 → 已写）、修改（同一 id，不改 createTime）、可选评分/标签、归属/状态/参数校验；
 *  - DELETE /coach/comments/{bookingId}：撤回、幂等、归属校验；
 *  - 教练预约列表（/coach/bookings）附带评语字段；
 *  - 学生端 GET /student/comments：只返回自己的、已完成课程的评语；无评语返回空；
 *  - 权限：学生/教练/管理员/未登录互斥；
 *  - 演示数据不受影响（coach1 预约 11、student1 预约 5、completed 64）。
 * 测试目标：booking 28（coach1 · 郑小天 · 2026-10-18 14:00-15:30 练习场B，初始“待写”）。
 * 开始与结束时都会撤回该预约的评语，恢复待写演示状态；不修改种子评语。
 *
 * 用法：$env:LWT_API_URL='http://127.0.0.1:8080'; node scripts/course-comment-smoke.mjs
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
  return json;
}

const TARGET_BOOKING = 28; // coach1 · 郑小天 · 2026-10-18 14:00–15:30 · 练习场B（待写）
const BASE_SUMMARY = { total: 5, commented: 3, pending: 2, ratedCount: 3, averageRating: 4.3 };

let coach1 = "";
let coach4 = "";
let student1 = "";
let student2 = "";
let admin = "";
let createdId = null;

const validBody = (extra = {}) => ({
  bookingId: TARGET_BOOKING,
  content: "【冒烟测试】郑小天今天启动步很积极，反手过渡更稳了；建议课后坚持 10 分钟跳绳与挥拍练习。",
  rating: 5,
  tags: ["进步明显", "课堂专注", "技术动作"],
  ...extra
});
const summaryOf = async () => (await api("GET", "/coach/comments/summary", coach1)).data;
const taskOf = async () => {
  const r = await api("GET", "/coach/comments/tasks?status=all&pageNum=1&pageSize=20", coach1);
  return (r.data?.list || []).find(t => t.bookingId === TARGET_BOOKING);
};
const bookingOf = async () => {
  const r = await api("GET", "/coach/bookings?pageNum=1&pageSize=100", coach1);
  return (r.data?.list || []).find(b => b.id === TARGET_BOOKING);
};

async function cleanupTarget() {
  if (!coach1) return;
  try {
    await api("DELETE", `/coach/comments/${TARGET_BOOKING}`, coach1);
  } catch {
    /* ignore */
  }
}

try {
  console.log("=== 1. 登录 & 初始演示数据（coach1：5 个已完成课次，3 已写 / 2 待写） ===");
  coach1 = await login("coach1", "coach123");
  coach4 = await login("coach4", "coach123");
  student1 = await login("student1", "student123");
  student2 = await login("student2", "student123");
  admin = await login("admin", "admin123");
  // 清理上次可能残留的测试评语（仅目标预约）
  await cleanupTarget();
  const s0 = await summaryOf();
  check("初始 summary：total=5 / commented=3 / pending=2 / ratedCount=3 / averageRating=4.3",
    s0?.total === 5 && s0?.commented === 3 && s0?.pending === 2 && s0?.ratedCount === 3 && s0?.averageRating === 4.3,
    JSON.stringify(s0));

  console.log("\n=== 2. 教练任务列表：全部 / 待写 / 已写 / 关键词 / 分页 ===");
  const all = (await api("GET", "/coach/comments/tasks?status=all&pageNum=1&pageSize=20", coach1)).data;
  check("全部任务：total=5；待写优先（前 2 条无评语），且目标预约初始待写",
    all?.total === 5 && all.list.length === 5 && all.list[0].comment === null && all.list[1].comment === null &&
      all.list.some(t => t.bookingId === TARGET_BOOKING && t.comment === null),
    `total=${all?.total} first=${all?.list?.[0]?.studentName}/${all?.list?.[0]?.comment}`);
  const wang = all.list.find(t => t.bookingId === 57);
  check("已写任务内嵌评语：王小明 5★「技术动作/进步明显/课堂专注」+ 教练/场地/学生信息完整",
    wang?.studentName === "王小明" && wang?.studentUsername === "student3" && wang?.comment?.rating === 5 &&
      JSON.stringify(wang?.comment?.tags) === JSON.stringify(["技术动作", "进步明显", "课堂专注"]) &&
      wang?.comment?.coachName === "Coach Wang" && wang?.comment?.studentName === "王小明" && wang?.comment?.venueName === "演示馆" &&
      String(wang?.comment?.content).startsWith("小明今天反手高远球的发力"),
    JSON.stringify({ name: wang?.comment?.studentName, coach: wang?.comment?.coachName, tags: wang?.comment?.tags }));

  const pending = (await api("GET", "/coach/comments/tasks?status=pending&pageNum=1&pageSize=20", coach1)).data;
  check("待写筛选：2 条（booking 55 郑小天 12-26、booking 28 郑小天 10-18），全部 comment=null",
    pending?.total === 2 && pending.list.every(t => t.comment === null) &&
      pending.list.map(t => t.bookingId).sort((a, b) => a - b).join(",") === "28,55",
    `total=${pending?.total} ids=${pending?.list?.map(t => t.bookingId)}`);
  const done = (await api("GET", "/coach/comments/tasks?status=done&pageNum=1&pageSize=20", coach1)).data;
  check("已写筛选：3 条，全部 comment 非空", done?.total === 3 && done.list.every(t => t.comment !== null), `total=${done?.total}`);
  const kwName = (await api("GET", "/coach/comments/tasks?status=all&keyword=" + encodeURIComponent("王小明"), coach1)).data;
  check("关键词（学生昵称）王小明 → 1 条 booking 57", kwName?.total === 1 && kwName.list[0].bookingId === 57, `total=${kwName?.total}`);
  const kwUser = (await api("GET", "/coach/comments/tasks?status=all&keyword=student12", coach1)).data;
  check("关键词（学生用户名）student12 → 2 条（郑小天的两个待写课次）", kwUser?.total === 2 && kwUser.list.every(t => t.studentName === "郑小天"), `total=${kwUser?.total}`);
  const kwNone = (await api("GET", "/coach/comments/tasks?status=all&keyword=" + encodeURIComponent("不存在的人"), coach1)).data;
  check("关键词无匹配 → 空分页 total=0", kwNone?.total === 0 && kwNone.list.length === 0, `total=${kwNone?.total}`);
  const paged = (await api("GET", "/coach/comments/tasks?status=all&pageNum=2&pageSize=2", coach1)).data;
  check("分页：pageNum=2 / pageSize=2 → total=5、本页 2 条", paged?.total === 5 && paged.list.length === 2, `total=${paged?.total} len=${paged?.list?.length}`);
  const badStatus = await api("GET", "/coach/comments/tasks?status=unknown", coach1);
  check("非法 status → 400（仅支持 all / pending / done）", badStatus.code === 400 && /all \/ pending \/ done/.test(badStatus.msg || ""), `code=${badStatus.code} msg=${badStatus.msg}`);

  console.log("\n=== 3. 教练预约列表附带评语字段（/coach/bookings） ===");
  const b57 = (await api("GET", "/coach/bookings?pageNum=1&pageSize=100", coach1)).data?.list?.find(b => b.id === 57);
  const b28before = await bookingOf();
  check("booking 57 带 commentId/commentRating=5/commentTags/commentContent；booking 28 未写为 null",
    !!b57?.commentId && b57?.commentRating === 5 && Array.isArray(b57?.commentTags) && b57.commentTags.includes("技术动作") &&
      String(b57?.commentContent).startsWith("小明今天") && b28before?.commentId == null,
    JSON.stringify({ b57: b57?.commentId, b28: b28before?.commentId }));

  console.log("\n=== 4. 学生端“我的课堂评语” ===");
  const stu1Before = (await api("GET", "/student/comments?pageNum=1&pageSize=20", student1)).data;
  check("student1 初始评语 ≥2 条且只属于自己的已完成课程（含林教练 5★、测试教练 4★；均为 booking 73/76）",
    stu1Before?.total >= 2 && stu1Before.total <= 3 && stu1Before.list.every(c => c.studentId === 4) &&
      stu1Before.list.every(c => [73, 76, 75].includes(c.bookingId)) &&
      stu1Before.list.some(c => c.bookingId === 73 && c.coachName === "林教练" && c.rating === 5 && c.venueName === "练习场B") &&
      stu1Before.list.some(c => c.bookingId === 76 && c.coachName === "测试教练" && c.rating === 4 && c.venueName === "流星雨"),
    `total=${stu1Before?.total} coaches=${stu1Before?.list?.map(c => c.coachName)}`);
  const stu2 = (await api("GET", "/student/comments?pageNum=1&pageSize=20", student2)).data;
  check("student2 只能看到自己的评语（初始为空，不泄露 student1 的评语）", !stu2?.list?.some(c => c.studentId === 4) && !stu2?.list?.some(c => [73, 75, 76].includes(c.bookingId)), `total=${stu2?.total}`);
  check("student1 评语含评分/标签/正文/课程信息，标签为数组",
    stu1Before.list.every(c => typeof c.content === "string" && c.content.length > 0 && Array.isArray(c.tags) && c.tags.length > 0 && c.scheduleDate && c.startTime && c.endTime),
    JSON.stringify(stu1Before.list.map(c => ({ b: c.bookingId, tags: c.tags }))));

  console.log("\n=== 5. 撰写评语（PUT /coach/comments，待写 → 已写） ===");
  const created = await api("PUT", "/coach/comments", coach1, validBody());
  createdId = created.data?.id;
  check("PUT 新建成功：返回评语 id / bookingId=28 / 内容去首尾空白 / 5★ / 3 标签 / Coach Wang · 郑小天 · 练习场B",
    created.code === 200 && !!createdId && created.data.bookingId === TARGET_BOOKING &&
      created.data.content === validBody().content.trim() && created.data.rating === 5 &&
      JSON.stringify(created.data.tags) === JSON.stringify(["进步明显", "课堂专注", "技术动作"]) &&
      created.data.coachName === "Coach Wang" && created.data.studentName === "郑小天" && created.data.venueName === "练习场B" &&
      created.data.scheduleDate === "2026-10-18",
    `code=${created.code} id=${createdId} student=${created.data?.studentName} coach=${created.data?.coachName}`);
  const s1 = await summaryOf();
  check("summary 更新：total=5 / commented=4 / pending=1 / ratedCount=4 / averageRating=4.5", s1?.total === 5 && s1?.commented === 4 && s1?.pending === 1 && s1?.ratedCount === 4 && s1?.averageRating === 4.5, JSON.stringify(s1));
  const t1 = await taskOf();
  check("任务列表：booking 28 变为已写，评语内容/评分/标签/coachName 正确；待写筛选剩 1 条", t1?.comment?.id === createdId && t1?.comment?.content === validBody().content.trim() && t1?.comment?.coachName === "Coach Wang" && (await api("GET", "/coach/comments/tasks?status=pending", coach1)).data?.total === 1, `commentId=${t1?.comment?.id}`);
  const b28after = await bookingOf();
  check("教练预约列表 booking 28 同步带出评语字段", b28after?.commentId === createdId && b28after?.commentRating === 5 && String(b28after?.commentContent).includes("冒烟测试") && Array.isArray(b28after?.commentTags), JSON.stringify({ id: b28after?.commentId, rating: b28after?.commentRating }));

  console.log("\n=== 6. 修改评语（同一 id，更新内容/评分/标签；createTime 不变、updateTime 更新） ===");
  const updated = await api("PUT", "/coach/comments", coach1, validBody({
    content: "【冒烟测试·修改】郑小天今天启动步很积极，反手过渡更稳了；建议课后坚持 10 分钟跳绳与挥拍练习，下周重点练后退步法。",
    rating: 4,
    tags: ["技术动作", "需加强"]
  }));
  check("PUT 修改成功：id 不变、内容/评分 4★/标签更新、coachName 保留；createTime 不变、updateTime 不早于原值",
    updated.code === 200 && updated.data.id === createdId && updated.data.rating === 4 &&
      JSON.stringify(updated.data.tags) === JSON.stringify(["技术动作", "需加强"]) &&
      updated.data.content.includes("修改") && updated.data.coachName === "Coach Wang" &&
      updated.data.createTime === created.data.createTime && Date.parse(updated.data.updateTime) >= Date.parse(created.data.updateTime),
    `id=${updated.data?.id} rating=${updated.data?.rating} tags=${updated.data?.tags}`);
  const s2 = await summaryOf();
  check("修改后 summary：commented=4 / pending=1 / ratedCount=4 / averageRating=4.3（(5+4+4+4)/4）", s2?.commented === 4 && s2?.pending === 1 && s2?.ratedCount === 4 && s2?.averageRating === 4.3, JSON.stringify(s2));
  check("修改后任务列表仍只有 1 条该预约评语（未新增重复行）", (await taskOf())?.comment?.content.includes("修改") && (await api("GET", "/coach/comments/tasks?status=done", coach1)).data?.total === 4, "done=4");

  console.log("\n=== 7. 评分/标签可选：只写文字（rating 不传，tags 空） ===");
  const textOnly = await api("PUT", "/coach/comments", coach1, { bookingId: TARGET_BOOKING, content: "【冒烟测试·纯文字】保持练习节奏，注意击球点提前。", tags: [] });
  check("仅文字评语保存成功：id 不变、rating=null、tags=[]，内容更新", textOnly.code === 200 && textOnly.data.id === createdId && textOnly.data.rating == null && Array.isArray(textOnly.data.tags) && textOnly.data.tags.length === 0 && textOnly.data.content.includes("纯文字"), JSON.stringify({ rating: textOnly.data?.rating, tags: textOnly.data?.tags }));
  const s3 = await summaryOf();
  check("无评分时统计正确：ratedCount=3 / averageRating=4.3（沿用已有 3 条评分），commented 仍 4", s3?.ratedCount === 3 && s3?.averageRating === 4.3 && s3?.commented === 4 && s3?.pending === 1, JSON.stringify(s3));

  console.log("\n=== 8. 参数校验（不产生/不破坏数据） ===");
  const badCases = [
    ["空内容 → 400", { bookingId: TARGET_BOOKING, content: "   " }, 400, /不能为空/],
    ["内容超 500 字 → 400", { bookingId: TARGET_BOOKING, content: "好".repeat(501) }, 400, /500/],
    ["rating=0 → 400", { bookingId: TARGET_BOOKING, content: "评分越界", rating: 0 }, 400, /1~5/],
    ["rating=6 → 400", { bookingId: TARGET_BOOKING, content: "评分越界", rating: 6 }, 400, /1~5/],
    ["标签 6 个 → 400", { bookingId: TARGET_BOOKING, content: "标签太多", tags: ["a", "b", "c", "d", "e", "f"] }, 400, /5/],
    ["单个标签 13 字 → 400", { bookingId: TARGET_BOOKING, content: "标签太长", tags: ["这是一个超过十二个字的标签内容"] }, 400, /12/],
    ["缺 bookingId → 400", { content: "缺预约ID", rating: 5 }, 400, /预约ID/]
  ];
  for (const [label, body, code, pattern] of badCases) {
    const r = await api("PUT", "/coach/comments", coach1, body);
    check(label, r.code === code && pattern.test(r.msg || ""), `code=${r.code} msg=${r.msg}`);
  }
  const pendingBooking = await api("PUT", "/coach/comments", coach1, { bookingId: 83, content: "还没上课不能写", rating: 5 });
  check("未完成预约（booking 83 pending）→ 400「仅已完成课程可撰写评语」", pendingBooking.code === 400 && /仅已完成课程/.test(pendingBooking.msg || ""), `code=${pendingBooking.code} msg=${pendingBooking.msg}`);
  const otherCoachBooking = await api("PUT", "/coach/comments", coach1, { bookingId: 73, content: "越权写别人的学生", rating: 5 });
  check("非本人名下预约（booking 73 属林教练）→ 403「无权评价该课程」", otherCoachBooking.code === 403 && /无权评价/.test(otherCoachBooking.msg || ""), `code=${otherCoachBooking.code} msg=${otherCoachBooking.msg}`);
  const missingBooking = await api("PUT", "/coach/comments", coach1, { bookingId: 999999, content: "不存在的预约", rating: 5 });
  check("预约不存在 → 404", missingBooking.code === 404 && /预约不存在/.test(missingBooking.msg || ""), `code=${missingBooking.code} msg=${missingBooking.msg}`);
  check("校验失败后评语数据未变（仍为纯文字版，id 不变）", (await taskOf())?.comment?.id === createdId && (await taskOf()).comment.content.includes("纯文字"), "unchanged");

  console.log("\n=== 9. 权限 ===");
  const asStudent = await api("PUT", "/coach/comments", student1, validBody());
  check("学生调用撰写评语 → 403", asStudent.code === 403, `code=${asStudent.code}`);
  const coachReadStudent = await api("GET", "/student/comments", coach1);
  check("教练调用学生评语列表 → 403", coachReadStudent.code === 403, `code=${coachReadStudent.code}`);
  const adminComments = await api("GET", "/coach/comments/tasks", admin);
  check("管理员调用教练评语列表 → 403（教练专属）", adminComments.code === 403, `code=${adminComments.code}`);
  const noAuth = await api("GET", "/coach/comments/summary", null);
  check("未登录访问评语统计 → 401", noAuth.code === 401, `code=${noAuth.code}`);

  console.log("\n=== 10. 撤回评语（DELETE /coach/comments/{bookingId}） ===");
  const delOther = await api("DELETE", "/coach/comments/73", coach1);
  check("撤回他人预约评语 → 403", delOther.code === 403 && /无权撤回/.test(delOther.msg || ""), `code=${delOther.code} msg=${delOther.msg}`);
  const delMissing = await api("DELETE", "/coach/comments/999999", coach1);
  check("撤回不存在预约的评语 → 404", delMissing.code === 404, `code=${delMissing.code}`);
  const del = await api("DELETE", `/coach/comments/${TARGET_BOOKING}`, coach1);
  check("撤回自己的评语 → 200", del.code === 200, `code=${del.code}`);
  const s4 = await summaryOf();
  check("撤回后 summary 恢复：total=5 / commented=3 / pending=2 / ratedCount=3 / averageRating=4.3", s4?.total === 5 && s4?.commented === 3 && s4?.pending === 2 && s4?.ratedCount === 3 && s4?.averageRating === 4.3, JSON.stringify(s4));
  const tAfter = await taskOf();
  check("撤回后任务回到待写：booking 28 comment=null；booking 评语字段清空", tAfter?.comment === null && (await bookingOf())?.commentId == null, JSON.stringify({ taskComment: tAfter?.comment, bookingComment: (await bookingOf())?.commentId }));
  const delAgain = await api("DELETE", `/coach/comments/${TARGET_BOOKING}`, coach1);
  check("重复撤回幂等 → 200，统计不变", delAgain.code === 200 && (await summaryOf())?.commented === 3, `code=${delAgain.code}`);

  console.log("\n=== 11. 演示数据未受影响 ===");
  const coachBookings = (await api("GET", "/coach/bookings?pageNum=1&pageSize=100", coach1)).data;
  const stuBookings = (await api("GET", "/student/bookings?pageNum=1&pageSize=100", student1)).data;
  const dash = (await api("GET", "/admin/dashboard", admin)).data;
  check("coach1 预约仍 11 条；student1 预约仍 5 条；管理看板 completed 仍 64", coachBookings?.total === 11 && stuBookings?.total === 5 && dash?.totalBookings === 64, JSON.stringify({ coach1: coachBookings?.total, student1: stuBookings?.total, completed: dash?.totalBookings }));
  check("学生端评语数量在测试前后一致（测试评语未泄露给学生）", (await api("GET", "/student/comments?pageNum=1&pageSize=20", student1)).data?.total === stu1Before?.total, `before=${stu1Before?.total}`);
} finally {
  await cleanupTarget();
}

console.log("\n========================================================");
console.log(`教练课后评语接口冒烟汇总：PASS=${pass}  FAIL=${fail}`);
if (fail > 0) {
  console.log("失败项：");
  failures.forEach(f => console.log(" - " + f));
  process.exit(1);
}
process.exit(0);
