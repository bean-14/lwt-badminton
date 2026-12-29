/**
 * 生成深色主题：src/style/aitoolbox-dark.source.scss → src/style/aitoolbox-dark.scss
 *
 * 目的：让深色规则全部限定在 html.dark 下，从而与默认浅色主题（html:not(.dark)）互不干扰。
 * 做法：先编译 SCSS，再用 PostCSS 逐条给选择器加 `html.dark ` 前缀；已是 html.dark 的规则保留；
 *       将 `:root, html.dark` 的变量块收敛为 `html.dark`；移除仅服务于全局的 html/body/#app 高度规则（由浅色主题提供）。
 *
 * 用法（在 lwt-badminton-frontend 目录）：
 *   node scripts/build-aitoolbox-dark.cjs
 * 修改深色样式请编辑 aitoolbox-dark.source.scss，然后重新运行本脚本。
 */
const fs = require("fs");
const path = require("path");
const sass = require("sass");
const postcss = require("postcss");

const root = path.resolve(__dirname, "..");
const srcFile = path.join(root, "src/style/aitoolbox-dark.source.scss");
const outFile = path.join(root, "src/style/aitoolbox-dark.scss");

const src = fs.readFileSync(srcFile, "utf8");
const compiled = sass.compileString(src, {
  loadPaths: [path.join(root, "src")]
}).css;

const ast = postcss.parse(compiled);
let prefixed = 0;
let kept = 0;
let removed = 0;
let vars = 0;

ast.walkRules(rule => {
  if (rule.parent.type === "atrule" && /keyframes/.test(rule.parent.name)) {
    return;
  }
  const selectors = rule.selector
    .split(",")
    .map(s => s.trim())
    .filter(Boolean);
  const flat = rule.selector.replace(/\s+/g, " ");

  if (flat.includes(":root") && flat.includes("html.dark")) {
    rule.selector = "html.dark";
    vars++;
    return;
  }
  if (flat === "html, body, #app" || flat === "html,body,#app") {
    rule.remove();
    removed++;
    return;
  }
  if (selectors.every(s => s.includes("html.dark"))) {
    kept++;
    return;
  }
  rule.selector = selectors
    .map(s => (s.includes("html.dark") ? s : `html.dark ${s}`))
    .join(",\n");
  prefixed++;
});

const header =
  "/* AUTO-GENERATED from aitoolbox-dark.source.scss — 运行 scripts/build-aitoolbox-dark.cjs 重新生成；请勿直接编辑本文件。 */\n";

fs.writeFileSync(outFile, header + ast.toString(), "utf8");

// 基本校验：生成文件中所有规则都应包含 html.dark（keyframes 除外）
const check = postcss.parse(ast.toString());
const bad = [];
check.walkRules(rule => {
  if (rule.parent.type === "atrule" && /keyframes/.test(rule.parent.name)) {
    return;
  }
  if (!rule.selector.includes("html.dark")) bad.push(rule.selector);
});

console.log(
  JSON.stringify(
    {
      prefixed,
      kept,
      removed,
      vars,
      badCount: bad.length,
      out: path.relative(root, outFile)
    },
    null,
    2
  )
);

if (bad.length > 0) {
  console.error("以下规则未限定 html.dark：", bad.slice(0, 10));
  process.exit(1);
}
