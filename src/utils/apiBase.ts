/**
 * 后端 API 基地址解析（HTTP 与 WebSocket 共用，避免两处漂移）。
 *
 * 约定：
 * - `VITE_API_URL` 已配置：直接使用（可为同源前缀 `/api`，也可为完整地址 `https://api.example.com`）。
 * - 未配置/为空：开发环境回退 `http://localhost:8080`（本机直连后端）；
 *   生产环境回退空字符串，即同源相对路径（由部署时的反向代理转发到后端）。
 */
export function resolveApiBaseUrl(): string {
  const configured = import.meta.env.VITE_API_URL;
  if (typeof configured === "string" && configured.trim()) {
    return configured.trim();
  }
  return import.meta.env.DEV ? "http://localhost:8080" : "";
}

/**
 * 由 API 基地址推导原生 WebSocket 端点：
 * - http → ws，https → wss；
 * - 保留 API 基地址的路径前缀后追加 `/ws-native`。
 *   例：`/api` → `wss://<当前域名>/api/ws-native`；
 *       `http://localhost:8080` → `ws://localhost:8080/ws-native`。
 */
export function resolveWsUrl(): string {
  const raw = resolveApiBaseUrl();
  const url = new URL(raw || window.location.origin, window.location.origin);
  const protocol = url.protocol === "https:" ? "wss:" : "ws:";
  const prefix = url.pathname.replace(/\/+$/, "");
  return `${protocol}//${url.host}${prefix}/ws-native`;
}
