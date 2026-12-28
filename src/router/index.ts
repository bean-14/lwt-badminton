// import "@/utils/sso";
import Cookies from "js-cookie";
import { getConfig } from "@/config";
import NProgress from "@/utils/progress";
import { buildHierarchyTree } from "@/utils/tree";
import remainingRouter from "./modules/remaining";
import { usePermissionStoreHook } from "@/store/modules/permission";
import { isUrl, openLink, storageLocal, isAllEmpty } from "@pureadmin/utils";
import {
  ascending,
  initRouter,
  isOneOfArray,
  getHistoryMode,
  handleAliveRoute,
  formatTwoStageRoutes,
  formatFlatteningRoutes
} from "./utils";
import {
  type Router,
  createRouter,
  type RouteRecordRaw,
  type RouteComponent
} from "vue-router";
import {
  type DataInfo,
  userKey,
  removeToken,
  multipleTabsKey
} from "@/utils/auth";

/** 自动导入全部静态路由，无需再手动引入！匹配 src/router/modules 目录（任何嵌套级别）中具有 .ts 扩展名的所有文件，除了 remaining.ts 文件
 * 如何匹配所有文件请看：https://github.com/mrmlnc/fast-glob#basic-syntax
 * 如何排除文件请看：https://cn.vitejs.dev/guide/features.html#negative-patterns
 */
const modules: Record<string, any> = import.meta.glob(
  ["./modules/**/*.ts", "!./modules/**/remaining.ts"],
  {
    eager: true
  }
);

/** 原始静态路由（未做任何处理） */
const routes = [];

Object.keys(modules).forEach(key => {
  routes.push(modules[key].default);
});

/** 导出处理后的静态路由（三级及以上的路由全部拍成二级） */
export const constantRoutes: Array<RouteRecordRaw> = formatTwoStageRoutes(
  formatFlatteningRoutes(buildHierarchyTree(ascending(routes.flat(Infinity))))
);

/** 用于渲染菜单，保持原始层级 */
export const constantMenus: Array<RouteComponent> = ascending(
  routes.flat(Infinity)
).concat(...remainingRouter);

/** 不参与菜单的路由 */
export const remainingPaths = Object.keys(remainingRouter).map(v => {
  return remainingRouter[v].path;
});

/** 创建路由实例 */
export const router: Router = createRouter({
  history: getHistoryMode(import.meta.env.VITE_ROUTER_HISTORY),
  routes: constantRoutes.concat(...(remainingRouter as any)),
  strict: true,
  scrollBehavior(to, from, savedPosition) {
    return new Promise(resolve => {
      if (savedPosition) {
        return savedPosition;
      } else {
        if (from.meta.saveSrollTop) {
          const top: number =
            document.documentElement.scrollTop || document.body.scrollTop;
          resolve({ left: 0, top });
        }
      }
    });
  }
});

/** 重置路由 */
export function resetRouter() {
  router.getRoutes().forEach(route => {
    const { name, meta } = route;
    if (name && router.hasRoute(name) && meta?.backstage) {
      router.removeRoute(name);
      router.options.routes = formatTwoStageRoutes(
        formatFlatteningRoutes(
          buildHierarchyTree(ascending(routes.flat(Infinity)))
        )
      );
    }
  });
  usePermissionStoreHook().clearAllCachePage();
}

/** 路由白名单 */
const whiteList = ["/login", "/register"];

const { VITE_HIDE_HOME } = import.meta.env;

/** 本次页面加载是否已用服务端 /auth/info 同步过角色（降低 localStorage 中 roles 被篡改的影响） */
let roleSynced = false;

router.beforeEach(async (to: ToRouteType, _from, next) => {
  if (to.meta?.keepAlive) {
    handleAliveRoute(to, "add");
    // 页面整体刷新和点击标签页刷新
    if (_from.name === undefined || _from.name === "Redirect") {
      handleAliveRoute(to);
    }
  }
  const userInfo = storageLocal().getItem<DataInfo<number>>(userKey);
  NProgress.start();
  const externalLink = isUrl(to?.name as string);
  if (!externalLink) {
    to.matched.some(item => {
      if (!item.meta.title) return "";
      const Title = getConfig().Title;
      if (Title) document.title = `${item.meta.title} | ${Title}`;
      else document.title = item.meta.title as string;
    });
  }
  /** 如果已经登录并存在登录信息后不能跳转到路由白名单，而是继续保持在当前页面 */
  function toCorrectRoute() {
    whiteList.includes(to.fullPath) ? next(_from.fullPath) : next();
  }
  if (Cookies.get(multipleTabsKey) && userInfo) {
    // 角色以会话为准：登录 / 刷新时由服务端 /auth/info 写入 Pinia 与 localStorage；
    // 运行期优先读取 Pinia 内存角色，避免仅靠可篡改的 localStorage 判定路由权限。
    let currentRoles: string[] = userInfo.roles || [];
    try {
      const { useUserStoreHook } = await import("@/store/modules/user");
      const userStore = useUserStoreHook();
      if (userStore.roles?.length) currentRoles = userStore.roles;
      // 刷新/直接输入 URL 时先同步 userType/roles，再判定路由权限。
      // （登录后的首次跳转在登录页已调用 getUserInfo；此处仅覆盖页面刷新/收藏链接直达的场景。）
      if (!_from?.name && !roleSynced) {
        roleSynced = true;
        try {
          const info = await userStore.getUserInfo();
          if (info?.userType) {
            userInfo.userType = info.userType;
            userInfo.roles = [info.userType];
            currentRoles = [info.userType];
          }
        } catch {
          // 登录失效时 HTTP 拦截器已同步清除 token 与用户信息：若会话已失效则回登录页
          const latest = storageLocal().getItem<DataInfo<number>>(userKey);
          if (!latest || !Cookies.get(multipleTabsKey)) {
            next({ path: "/login", replace: true });
            return;
          }
          // 网络/后端暂不可用：沿用本地/内存角色，避免刷新即被误踢出登录态
        }
      }
    } catch {
      // Pinia store 尚未就绪时回退 localStorage 角色（不阻断导航）
    }
    // 无权限跳转403页面
    if (to.meta?.roles && !isOneOfArray(to.meta?.roles, currentRoles)) {
      next({ path: "/error/403" });
      return;
    }
    // 已登录用户访问登录页或首页根路径，重定向到角色专属页面
    if (to.path === "/login" || to.path === "/register" || to.path === "/") {
      const userRole = currentRoles[0] || "";
      const homeMap: Record<string, string> = {
        student: "/student/schedules",
        coach: "/coach/schedules",
        admin: "/admin/dashboard"
      };
      next({ path: homeMap[userRole] || "/welcome" });
      return;
    }
    // 开启隐藏首页后在浏览器地址栏手动输入首页welcome路由则跳转到404页面
    if (VITE_HIDE_HOME === "true" && to.fullPath === "/welcome") {
      next({ path: "/error/404" });
      return;
    }
    if (_from?.name) {
      // name为超链接
      if (externalLink) {
        openLink(to?.name as string);
        NProgress.done();
      } else {
        toCorrectRoute();
      }
    } else {
      // 页面刷新或直接输入URL：恢复菜单/路由缓存后停留在当前页面（不再强制跳 /welcome）
      const needsInit =
        usePermissionStoreHook().wholeMenus.length === 0 &&
        to.path !== "/login";
      if (needsInit) {
        initRouter().then(() => {
          if (isAllEmpty(to.name)) router.push(to.fullPath);
        });
      }
      toCorrectRoute();
    }
  } else {
    if (to.path !== "/login") {
      if (whiteList.indexOf(to.path) !== -1) {
        next();
      } else {
        removeToken();
        next({ path: "/login" });
      }
    } else {
      next();
    }
  }
});

router.afterEach(() => {
  NProgress.done();
});

export default router;
