/**
 * 上课统计 Excel 报表导出冒烟（HTTP 级）。
 * 需要后端已启动（默认 8080，可用 LWT_API_URL 覆盖），并使用当前数据库中的 admin / student1 账号。
 *
 * 用法：
 *   $env:LWT_API_URL='http://127.0.0.1:8080'
 *   node scripts/export-smoke.mjs
 *
 * 说明：xlsx 内部工作表/单元格内容由 JUnit（ClassReportExcelWriterTest）与 Python openpyxl 人工校验；
 * 本脚本验证权限、响应头、xlsx 文件签名/大小、日期筛选参数与错误响应（后端业务错误遵循 HTTP 200 + code 约定）。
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

async function exportRaw(token, query = "") {
  const res = await fetch(BASE + "/admin/report/export" + query, {
    headers: token ? { Authorization: "Bearer " + token } : {}
  });
  const buf = Buffer.from(await res.arrayBuffer());
  return { res, buf };
}

function isJson(buf) {
  try {
    const text = buf.toString("utf8");
    return JSON.parse(text);
  } catch {
    return null;
  }
}

console.log("=== 1. 管理员登录与权限 ===");
const admin = await login(ADMIN_USER, ADMIN_PASS);
check("admin 登录成功", !!admin.token, `userId=${admin.userId}`);
check(
  "admin 权限包含 admin:report:export",
  Array.isArray(admin.permissions) && admin.permissions.includes("admin:report:export"),
  `permissionsCount=${admin.permissions?.length}`
);

console.log("\n=== 2. 全量导出 ===");
const all = await exportRaw(admin.token);
check("全量导出 HTTP 200", all.res.status === 200, `status=${all.res.status}`);
check(
  "Content-Type 为 xlsx",
  (all.res.headers.get("content-type") || "").includes(
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
  ),
  all.res.headers.get("content-type") || ""
);
check("下载文件为 ZIP/XLSX 签名（PK）", all.buf.length > 2 && all.buf[0] === 0x50 && all.buf[1] === 0x4b, `size=${all.buf.length}`);
check("xlsx 大小合理（> 5000 字节）", all.buf.length > 5000, `size=${all.buf.length}`);
const cd = all.res.headers.get("content-disposition") || "";
check("Content-Disposition 为 attachment 且带 xlsx 文件名", /attachment/i.test(cd) && /\.xlsx/i.test(decodeURIComponent(cd)), cd.slice(0, 140));
check("Cache-Control: no-store", /no-store/i.test(all.res.headers.get("cache-control") || ""), all.res.headers.get("cache-control") || "");
check("Content-Length 与下载大小一致", Number(all.res.headers.get("content-length")) === all.buf.length, `header=${all.res.headers.get("content-length")} actual=${all.buf.length}`);

console.log("\n=== 3. 日期筛选导出 ===");
const ranged = await exportRaw(admin.token, "?startDate=2026-09-01&endDate=2026-09-30");
check("指定日期范围导出 HTTP 200", ranged.res.status === 200, `status=${ranged.res.status}`);
check("指定日期范围导出仍为 xlsx（PK）", ranged.buf.length > 5000 && ranged.buf[0] === 0x50 && ranged.buf[1] === 0x4b, `size=${ranged.buf.length}`);
const rangedCd = ranged.res.headers.get("content-disposition") || "";
check("日期范围写入文件名", /2026-09-01/.test(decodeURIComponent(rangedCd)) && /2026-09-30/.test(decodeURIComponent(rangedCd)), rangedCd.slice(0, 160));
const single = await exportRaw(admin.token, "?startDate=2026-09-01");
check("仅传 startDate 也可导出", single.res.status === 200 && single.buf[0] === 0x50 && single.buf[1] === 0x4b, `size=${single.buf.length}`);

console.log("\n=== 4. 错误与权限 ===");
const detail = await exportRaw(admin.token, "?type=detail&startDate=2026-09-01&endDate=2026-09-30");
check("type=detail 导出 HTTP 200 且为 xlsx", detail.res.status === 200 && (detail.res.headers.get("content-type") || "").includes("spreadsheetml.sheet"), `status=${detail.res.status} size=${detail.buf.length}`);
check("detail 文件为 PK 签名且大小合理", detail.buf.length > 3000 && detail.buf[0] === 0x50 && detail.buf[1] === 0x4b, `size=${detail.buf.length}`);
const detailCd = decodeURIComponent(detail.res.headers.get("content-disposition") || "");
check("detail 文件名含“上课明细”与日期范围", /上课明细/.test(detailCd) && /2026-09-01/.test(detailCd) && /2026-09-30/.test(detailCd), detailCd.slice(0, 150));

const summary = await exportRaw(admin.token, "?type=summary&startDate=2026-09-01&endDate=2026-09-30");
check("type=summary 导出 HTTP 200 且为 xlsx", summary.res.status === 200 && (summary.res.headers.get("content-type") || "").includes("spreadsheetml.sheet"), `status=${summary.res.status} size=${summary.buf.length}`);
check("summary 文件为 PK 签名且大小合理", summary.buf.length > 5000 && summary.buf[0] === 0x50 && summary.buf[1] === 0x4b, `size=${summary.buf.length}`);
const summaryCd = decodeURIComponent(summary.res.headers.get("content-disposition") || "");
check("summary 文件名含“趋势汇总”与日期范围", /趋势汇总/.test(summaryCd) && /2026-09-01/.test(summaryCd) && /2026-09-30/.test(summaryCd), summaryCd.slice(0, 150));

const badType = await exportRaw(admin.token, "?type=unknown");
const badTypeJson = isJson(badType.buf);
check("非法 type → JSON code=400（type 只能为 all、detail、summary）", badTypeJson?.code === 400 && /type 只能为/.test(badTypeJson?.msg || ""), JSON.stringify(badTypeJson));

const badRange = await exportRaw(admin.token, "?startDate=2026-12-31&endDate=2026-12-01");
const badJson = isJson(badRange.buf);
check("开始日期晚于结束日期 → JSON code=400", badJson?.code === 400 && /开始日期不能晚于结束日期/.test(badJson?.msg || ""), JSON.stringify(badJson));
check("错误响应不是 xlsx（JSON，无 PK 头）", !(badRange.buf[0] === 0x50 && badRange.buf[1] === 0x4b), `size=${badRange.buf.length}`);

const badDate = await exportRaw(admin.token, "?startDate=2026-13-99");
const badDateJson = isJson(badDate.buf);
check("非法日期格式 → JSON code=400", badDateJson?.code === 400, JSON.stringify(badDateJson)?.slice(0, 120));

const student = await login(STUDENT_USER, STUDENT_PASS);
check("student 权限不包含 admin:report:export", !student.permissions?.includes("admin:report:export"));
const stuExport = await exportRaw(student.token);
const stuJson = isJson(stuExport.buf);
check("学生账号调用导出 → 无权限（code=403）", stuJson?.code === 403, JSON.stringify(stuJson));

const anon = await exportRaw(null);
const anonJson = isJson(anon.buf);
check("未登录调用导出 → code=401", anonJson?.code === 401, JSON.stringify(anonJson));

console.log("\n=== 5. CORS（开发源读取 Content-Disposition / 下载） ===");
const corsRes = await fetch(BASE + "/admin/report/export", {
  method: "OPTIONS",
  headers: {
    Origin: "http://127.0.0.1:8849",
    "Access-Control-Request-Method": "GET",
    "Access-Control-Request-Headers": "authorization"
  }
});
const expose = corsRes.headers.get("access-control-expose-headers") || "";
check("CORS 暴露 Content-Disposition 响应头", /content-disposition/i.test(expose), `expose=${expose}`);
check("CORS 允许 127.0.0.1:8849 来源", corsRes.headers.get("access-control-allow-origin") === "http://127.0.0.1:8849", corsRes.headers.get("access-control-allow-origin") || "");

console.log("\n========================================================");
console.log(`导出冒烟汇总：PASS=${pass}  FAIL=${fail}`);
if (fail > 0) {
  console.log("失败项：");
  failures.forEach(f => console.log(" - " + f));
  process.exit(1);
}
process.exit(0);
