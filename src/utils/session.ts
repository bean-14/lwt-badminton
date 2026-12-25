import { removeToken } from "@/utils/auth";

let handling = false;

/**
 * 统一处理登录失效（业务码 401 / 1004 / 1005，或 HTTP 401）：
 * 清 token、清 Pinia 会话、断开 WebSocket、重置页签/路由并跳转登录页。
 * 并发多次失效只执行一次，避免重复跳转。
 */
export async function handleAuthExpired(): Promise<void> {
  if (handling) return;
  handling = true;
  // 立即清掉本地 token：后续路由守卫不会再放行需要登录的页面
  removeToken();
  try {
    const [{ useUserStoreHook }, { default: router }] = await Promise.all([
      import("@/store/modules/user"),
      import("@/router")
    ]);
    useUserStoreHook().clearSession();
    if (router.currentRoute.value.path !== "/login") {
      await router.replace("/login");
    }
  } catch {
    // store / router 尚未初始化时降级为 hash 跳转（当前路由为 hash 模式）
    if (!window.location.hash.startsWith("#/login")) {
      window.location.hash = "#/login";
    }
  } finally {
    handling = false;
  }
}
