import { getToken } from "@/utils/auth";

/**
 * 原生 WebSocket STOMP 1.2 客户端（零新依赖，手写帧解析）。
 *
 * 后端端点：`/ws-native`（Spring STOMP，无 SockJS）。
 * 连接流程：
 *   WebSocket open → CONNECT（头：accept-version/host/Authorization）→ CONNECTED
 *   → 按目的地发送 SUBSCRIBE（id/destination/ack）→ 接收 MESSAGE → 解析 JSON
 * 断线后指数退避重连（1s → 2s → 4s … 最长 30s），重连成功自动重新订阅。
 * 认证失败（ERROR 帧含 JWT/token 等）时停止重连，避免无效刷屏。
 */

export type StompMessage = {
  command: string;
  headers: Record<string, string>;
  body: string;
};

export type NotificationSocketOptions = {
  /** 订阅目的地，如 `/topic/admin/1`；仅允许订阅自己的频道 */
  destinations: string[];
  /** 收到 MESSAGE 帧时回调（body 会尝试 JSON.parse） */
  onMessage: (payload: any) => void;
  /** 连接状态变化回调 */
  onStatusChange?: (connected: boolean) => void;
};

const NULL_CHAR = "\u0000";
const RECONNECT_BASE_MS = 1000;
const RECONNECT_MAX_MS = 30000;

/** 由 VITE_API_URL 推导原生 WebSocket 地址：http→ws，https→wss，路径固定 /ws-native */
export function resolveWsUrl(): string {
  const raw = (import.meta.env.VITE_API_URL || "http://localhost:8080").trim();
  const base =
    /^https?:\/\//i.test(raw) || raw.startsWith("ws")
      ? raw
      : window.location.origin;
  const url = new URL(base);
  const protocol = url.protocol === "https:" ? "wss:" : "ws:";
  return `${protocol}//${url.host}/ws-native`;
}

/** STOMP 1.2 头部转义（CONNECT/CONNECTED 按规范不转义，其余帧需要） */
function escapeHeaderValue(value: string): string {
  return value
    .replace(/\\/g, "\\\\")
    .replace(/\r/g, "\\r")
    .replace(/\n/g, "\\n")
    .replace(/:/g, "\\c");
}

function unescapeHeaderValue(value: string): string {
  return value
    .replace(/\\r/g, "\r")
    .replace(/\\n/g, "\n")
    .replace(/\\c/g, ":")
    .replace(/\\\\/g, "\\");
}

export class StompClient {
  private ws: WebSocket | null = null;
  private buffer = "";
  private attempt = 0;
  private reconnectTimer: ReturnType<typeof setTimeout> | null = null;
  private stopped = false;
  private connected = false;
  private readonly options: NotificationSocketOptions;

  constructor(options: NotificationSocketOptions) {
    this.options = options;
  }

  get isConnected(): boolean {
    return this.connected;
  }

  /** 开始连接（幂等：已连接/重连中时重复调用不会新建连接） */
  connect(): void {
    this.stopped = false;
    if (
      this.ws &&
      (this.ws.readyState === WebSocket.OPEN ||
        this.ws.readyState === WebSocket.CONNECTING)
    ) {
      return;
    }
    if (this.reconnectTimer) return;
    this.open();
  }

  /** 主动断开（不再重连） */
  disconnect(): void {
    this.stopped = true;
    this.connected = false;
    if (this.reconnectTimer) {
      clearTimeout(this.reconnectTimer);
      this.reconnectTimer = null;
    }
    this.buffer = "";
    const ws = this.ws;
    this.ws = null;
    if (ws) {
      try {
        if (ws.readyState === WebSocket.OPEN) {
          this.sendRaw(ws, "DISCONNECT", { receipt: "bye" });
        }
      } catch {
        // 忽略关闭前的发送异常
      }
      try {
        ws.onopen = null;
        ws.onmessage = null;
        ws.onerror = null;
        ws.onclose = null;
        ws.close();
      } catch {
        // 忽略关闭异常
      }
    }
    this.options.onStatusChange?.(false);
  }

  private open(): void {
    if (this.stopped) return;
    let ws: WebSocket;
    try {
      ws = new WebSocket(resolveWsUrl());
    } catch {
      this.scheduleReconnect();
      return;
    }
    this.ws = ws;
    this.buffer = "";

    ws.onopen = () => {
      if (this.ws !== ws) return;
      const token = getToken()?.accessToken || "";
      if (!token) {
        // 本地已无 token，无需再连
        this.stopped = true;
        this.closeSocket(ws);
        return;
      }
      // STOMP CONNECT 帧；CONNECT 帧头按规范不转义
      const headers = [
        "CONNECT",
        "accept-version:1.2",
        "host:localhost",
        `Authorization:Bearer ${token}`,
        "",
        ""
      ].join("\n");
      try {
        ws.send(headers + NULL_CHAR);
      } catch {
        this.closeSocket(ws);
        this.scheduleReconnect();
      }
    };

    ws.onmessage = event => {
      if (this.ws !== ws) return;
      if (typeof event.data === "string") {
        this.handleData(event.data);
      }
    };

    ws.onerror = () => {
      // 浏览器随后会触发 onclose，由 onclose 统一处理状态与重连
    };

    ws.onclose = () => {
      if (this.ws !== ws) return;
      this.ws = null;
      this.buffer = "";
      if (this.connected) {
        this.connected = false;
        this.options.onStatusChange?.(false);
      }
      this.scheduleReconnect();
    };
  }

  private closeSocket(ws: WebSocket): void {
    if (this.ws === ws) this.ws = null;
    try {
      ws.onopen = null;
      ws.onmessage = null;
      ws.onerror = null;
      ws.onclose = null;
      ws.close();
    } catch {
      // 忽略
    }
  }

  private scheduleReconnect(): void {
    if (this.stopped || this.reconnectTimer) return;
    const delay = Math.min(
      RECONNECT_MAX_MS,
      RECONNECT_BASE_MS * Math.pow(2, Math.min(this.attempt, 5))
    );
    this.attempt += 1;
    this.reconnectTimer = setTimeout(() => {
      this.reconnectTimer = null;
      this.open();
    }, delay);
  }

  private handleData(data: string): void {
    this.buffer += data;
    let endIndex = this.buffer.indexOf(NULL_CHAR);
    while (endIndex !== -1) {
      const rawFrame = this.buffer.slice(0, endIndex);
      this.buffer = this.buffer.slice(endIndex + 1);
      this.handleFrame(rawFrame);
      endIndex = this.buffer.indexOf(NULL_CHAR);
    }
    // 防御异常数据导致缓冲区无限增长
    if (this.buffer.length > 1024 * 1024) this.buffer = "";
  }

  private handleFrame(rawFrame: string): void {
    // 去掉心跳换行与帧尾空白
    const frame = rawFrame.replace(/^[\r\n]+/, "").replace(/[\r\n]+$/, "");
    if (!frame) return;

    const lines = frame.split(/\r?\n/);
    const command = lines[0].trim();
    const headerEnd = lines.findIndex(
      (line, index) => index > 0 && line === ""
    );
    const headerLines =
      headerEnd === -1 ? lines.slice(1) : lines.slice(1, headerEnd);
    const body = headerEnd === -1 ? "" : lines.slice(headerEnd + 1).join("\n");

    const headers: Record<string, string> = {};
    for (const line of headerLines) {
      const colon = line.indexOf(":");
      if (colon > 0) {
        const key = line.slice(0, colon).trim();
        headers[key] = unescapeHeaderValue(line.slice(colon + 1));
      }
    }

    switch (command) {
      case "CONNECTED": {
        this.attempt = 0;
        this.connected = true;
        this.subscribeAll();
        this.options.onStatusChange?.(true);
        break;
      }
      case "MESSAGE": {
        let payload: any = body;
        try {
          payload = body ? JSON.parse(body) : {};
        } catch {
          // 非 JSON 消息保留原始字符串
        }
        try {
          this.options.onMessage(payload);
        } catch {
          // 业务回调异常不能影响 STOMP 帧处理
        }
        break;
      }
      case "ERROR": {
        const message = headers.message || body || "WebSocket 连接失败";
        // 认证/订阅权限失败属于不可恢复错误，停止重连；其余错误退避重连
        if (/jwt|auth|token|unauthorized|未认证|无权/i.test(message)) {
          this.stopped = true;
        }
        const ws = this.ws;
        this.ws = null;
        this.connected = false;
        this.buffer = "";
        if (ws) this.closeSocket(ws);
        this.options.onStatusChange?.(false);
        if (!this.stopped) this.scheduleReconnect();
        break;
      }
      default:
        break;
    }
  }

  private subscribeAll(): void {
    this.options.destinations.forEach((destination, index) => {
      this.sendFrame("SUBSCRIBE", {
        id: `sub-${index}`,
        destination,
        ack: "auto"
      });
    });
  }

  private sendFrame(
    command: string,
    headers: Record<string, string>,
    body = ""
  ): void {
    if (!this.ws) return;
    this.sendRaw(this.ws, command, headers, body);
  }

  private sendRaw(
    ws: WebSocket,
    command: string,
    headers: Record<string, string>,
    body = ""
  ): void {
    if (ws.readyState !== WebSocket.OPEN) return;
    const headerLines = Object.entries(headers)
      .filter(([, value]) => value !== undefined && value !== null)
      .map(([key, value]) => `${key}:${escapeHeaderValue(String(value))}`);
    const frame = `${command}\n${headerLines.join("\n")}\n\n${body}${NULL_CHAR}`;
    ws.send(frame);
  }
}

let currentClient: StompClient | null = null;
let currentKey = "";

export type ConnectSocketParams = NotificationSocketOptions & {
  /** 连接标识（角色:用户ID），相同标识重复调用不会重建连接 */
  key: string;
};

/** 建立通知 WebSocket 连接（幂等）；登录后/刷新恢复登录态时调用 */
export function connectNotificationSocket(params: ConnectSocketParams): void {
  if (currentClient && currentKey === params.key) {
    // 已存在同一用户的连接：若已被彻底断开（停止重连），则重新拉起
    currentClient.connect();
    return;
  }
  disconnectNotificationSocket();
  currentKey = params.key;
  currentClient = new StompClient(params);
  currentClient.connect();
}

/** 断开通知 WebSocket（退出登录/登录失效时调用） */
export function disconnectNotificationSocket(): void {
  if (currentClient) {
    currentClient.disconnect();
    currentClient = null;
  }
  currentKey = "";
}

/** 当前是否有活动的通知 WebSocket 实例 */
export function hasNotificationSocket(): boolean {
  return !!currentClient;
}
