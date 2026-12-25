/** 通知中心：学生 / 教练 / 管理员均可访问（管理员可收到 BOOKING_NEW、LEAVE_NEW 等通知） */
export default {
  path: "/notification",
  redirect: "/notifications",
  meta: {
    icon: "ep:bell",
    title: "通知中心",
    rank: 4,
    roles: ["student", "coach", "admin"]
  },
  children: [
    {
      path: "/notifications",
      name: "NotificationCenter",
      component: () => import("@/views/notifications/index.vue"),
      meta: {
        title: "通知中心",
        roles: ["student", "coach", "admin"]
      }
    }
  ]
} satisfies RouteConfigsTable;
