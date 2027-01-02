export default {
  path: "/coach",
  redirect: "/coach/schedules",
  meta: {
    icon: "ep:basketball",
    title: "教练端",
    rank: 2,
    roles: ["coach"]
  },
  children: [
    {
      path: "/coach/schedules",
      name: "CoachSchedules",
      component: () => import("@/views/coach/schedules/index.vue"),
      meta: {
        title: "排课管理",
        roles: ["coach"]
      }
    },
    {
      // 排课卡片“报名学生”组件点击进入的详情页（不在侧边栏显示）
      path: "/coach/schedules/:id/students",
      name: "CoachScheduleStudents",
      component: () => import("@/views/coach/schedule-students/index.vue"),
      meta: {
        title: "报名学生",
        roles: ["coach"],
        showLink: false
      }
    },
    {
      path: "/coach/bookings",
      name: "CoachBookings",
      component: () => import("@/views/coach/bookings/index.vue"),
      meta: {
        title: "预约列表",
        roles: ["coach"]
      }
    },
    {
      path: "/coach/comments",
      name: "CoachComments",
      component: () => import("@/views/coach/comments/index.vue"),
      meta: {
        title: "课堂评语",
        roles: ["coach"]
      }
    },
    {
      path: "/coach/info",
      name: "CoachInfo",
      component: () => import("@/views/coach/info/index.vue"),
      meta: {
        title: "个人信息",
        roles: ["coach"]
      }
    }
  ]
} satisfies RouteConfigsTable;
