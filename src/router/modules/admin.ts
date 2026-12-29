export default {
  path: "/admin",
  redirect: "/admin/dashboard",
  meta: {
    icon: "ep:setting",
    title: "管理端",
    rank: 3,
    roles: ["admin"]
  },
  children: [
    {
      path: "/admin/dashboard",
      name: "AdminDashboard",
      component: () => import("@/views/admin/dashboard/index.vue"),
      meta: {
        title: "数据看板",
        roles: ["admin"]
      }
    },
    {
      path: "/admin/class-history",
      name: "AdminClassHistory",
      component: () => import("@/views/admin/class-history/index.vue"),
      meta: {
        title: "上课历史",
        roles: ["admin"]
      }
    },
    {
      path: "/admin/venues",
      name: "AdminVenues",
      component: () => import("@/views/admin/venues/index.vue"),
      meta: {
        title: "场地管理",
        roles: ["admin"]
      }
    },
    {
      path: "/admin/users",
      name: "AdminUsers",
      component: () => import("@/views/admin/users/index.vue"),
      meta: {
        title: "用户管理",
        roles: ["admin"]
      }
    },
    {
      path: "/admin/recharge",
      name: "AdminRecharge",
      component: () => import("@/views/admin/recharge/index.vue"),
      meta: {
        title: "课时充值",
        roles: ["admin"]
      }
    },
    {
      path: "/admin/student-groups",
      name: "AdminStudentGroups",
      component: () => import("@/views/admin/student-groups/index.vue"),
      meta: {
        title: "学员分组",
        roles: ["admin"]
      }
    },
    {
      path: "/admin/time-slots",
      name: "AdminTimeSlots",
      component: () => import("@/views/admin/time-slots/index.vue"),
      meta: {
        title: "时段班课",
        roles: ["admin"]
      }
    },
    {
      path: "/admin/slot-classes",
      name: "AdminSlotClasses",
      component: () => import("@/views/admin/slot-classes/index.vue"),
      meta: {
        title: "成班分配",
        roles: ["admin"]
      }
    }
  ]
} satisfies RouteConfigsTable;
