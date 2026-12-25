import type { Emitter } from "mitt";
import mitt from "mitt";

/** 全局公共事件需要在此处添加类型 */
type Events = {
  openPanel: string;
  tagViewsChange: string;
  tagViewsShowModel: string;
  logoChange: boolean;
  changLayoutRoute: string;
  /** 收到 WebSocket 通知后广播，页面可据此刷新列表数据 */
  notification: { type: string; bookingId?: number };
};

export const emitter: Emitter<Events> = mitt<Events>();
