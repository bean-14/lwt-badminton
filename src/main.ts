import App from "./App.vue";
import router from "./router";
import { setupStore } from "@/store";
import { getPlatformConfig } from "./config";
import { MotionPlugin } from "@vueuse/motion";
import { useEcharts } from "@/plugins/echarts";
import { createApp, type Directive } from "vue";
import { useElementPlus } from "@/plugins/elementPlus";
import { injectResponsiveStorage } from "@/utils/responsive";

import Table from "@pureadmin/table";
import PureDescriptions from "@pureadmin/descriptions";

// 引入重置样式
import "./style/reset.scss";
// 导入公共样式
import "./style/index.scss";
// 一定要在main.ts中导入tailwind.css，防止vite每次hmr都会请求src/style/index.scss整体css文件导致热更新慢的问题
import "./style/tailwind.css";
import "element-plus/dist/index.css";
// 移动端适配覆盖层：必须在 tailwind / element-plus 之后导入，避免被组件库默认样式覆盖
import "./style/mobile.scss";
// AI 平台主题（参考 token.aitoolbox.xin 的视觉语言）：深色规则只作用于 html.dark
import "./style/aitoolbox-dark.scss";
// 登录 / 注册页的 AI 平台风格布局
import "./style/ai-auth.scss";
// AI 平台浅色主题（默认）：html:not(.dark)，最后引入覆盖全站
import "./style/aitoolbox-light.scss";
// 教练端“查看课程报名学生”组件与浮层（浅/深双主题，使用 --ai-* 变量）
import "./style/coach-enroll.scss";
// 大屏自适应：宽屏下限制工作台内容最大宽度并居中
import "./style/adaptive.scss";
// 教练课后评语：评语编辑对话框全局宽度 / 移动端规则
import "./style/coach-comment.scss";
// 导入字体图标
import "./assets/iconfont/iconfont.js";
import "./assets/iconfont/iconfont.css";

const app = createApp(App);

// 自定义指令
import * as directives from "@/directives";
Object.keys(directives).forEach(key => {
  app.directive(key, (directives as { [key: string]: Directive })[key]);
});

// 全局注册@iconify/vue图标库
import {
  IconifyIconOffline,
  IconifyIconOnline,
  FontIcon
} from "./components/ReIcon";
app.component("IconifyIconOffline", IconifyIconOffline);
app.component("IconifyIconOnline", IconifyIconOnline);
app.component("FontIcon", FontIcon);

// 全局注册ElementPlus Icon组件
import * as ElementPlusIconsVue from "@element-plus/icons-vue";
for (const [key, component] of Object.entries(ElementPlusIconsVue)) {
  app.component(key, component);
}

// 全局注册按钮级别权限组件
import { Auth } from "@/components/ReAuth";
import { Perms } from "@/components/RePerms";
app.component("Auth", Auth);
app.component("Perms", Perms);

// 全局注册vue-tippy
import "tippy.js/dist/tippy.css";
import "tippy.js/themes/light.css";
import VueTippy from "vue-tippy";
app.use(VueTippy);

getPlatformConfig(app).then(async config => {
  setupStore(app);
  app.use(router);
  await router.isReady();
  injectResponsiveStorage(app, config);
  app
    .use(MotionPlugin)
    .use(useElementPlus)
    .use(Table)
    .use(PureDescriptions)
    .use(useEcharts);
  app.mount("#app");
});
