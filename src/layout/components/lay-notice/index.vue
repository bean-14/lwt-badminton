<script setup lang="ts">
import { ref, computed, onMounted, onBeforeUnmount } from "vue";
import dayjs from "dayjs";
import { noticesData } from "./data";
import { emitter } from "@/utils/mitt";
import NoticeList from "./components/NoticeList.vue";
import BellIcon from "@iconify-icons/ep/bell";
import {
  getNotificationsApi,
  readAllNotificationsApi,
  clearNotificationsApi,
  type NotificationItem
} from "@/api/user";
import { ElMessageBox, ElMessage } from "element-plus";

const notices = ref(noticesData);
const activeKey = ref(noticesData[0]?.key);
const dropdownVisible = ref(false);

const noticesNum = computed(() => {
  return notices.value.reduce((sum, tab) => sum + tab.list.length, 0);
});

const getLabel = computed(
  () => (item: any) =>
    item.name + (item.list.length > 0 ? `(${item.list.length})` : "")
);

function formatTime(t: string) {
  return t ? dayjs(t).format("MM-DD HH:mm") : dayjs().format("HH:mm:ss");
}

async function loadNotifications() {
  try {
    const list = await getNotificationsApi();
    const noticeTab = notices.value.find(t => t.key === "1");
    if (!noticeTab) return;
    noticeTab.list = list.map((n: NotificationItem) => ({
      avatar: "",
      title: n.title,
      description: n.content || "",
      datetime: formatTime(n.createTime),
      type: n.type,
      status: (n.isRead ? "info" : "primary") as any
    }));
  } catch (_) {}
}

async function handleOpen() {
  dropdownVisible.value = true;
  // 打开时标记已读并刷新
  try {
    await readAllNotificationsApi();
  } catch (_) {}
  loadNotifications();
}

async function handleClear() {
  try {
    await ElMessageBox.confirm("确定要删除所有通知吗？", "清空通知", {
      type: "warning"
    });
    await clearNotificationsApi();
    ElMessage.success("已清空");
    loadNotifications();
  } catch (_) {}
}

function onWebSocketMessage(msg: {
  title: string;
  description: string;
  type: string;
}) {
  const noticeTab = notices.value.find(t => t.key === "1");
  if (!noticeTab) return;
  noticeTab.list.unshift({
    avatar: "",
    title: msg.title,
    description: msg.description,
    datetime: dayjs().format("HH:mm:ss"),
    type: msg.type,
    status: msg.type as any
  });
  if (noticeTab.list.length > 50) {
    noticeTab.list.length = 50;
  }
  activeKey.value = "1";
}

onMounted(() => {
  loadNotifications();
  emitter.on("websocketMessage", onWebSocketMessage);
});

onBeforeUnmount(() => {
  emitter.off("websocketMessage", onWebSocketMessage);
});
</script>

<template>
  <el-dropdown
    trigger="click"
    placement="bottom-end"
    :hide-on-click="false"
    @visible-change="v => v && handleOpen()"
  >
    <span
      :class="[
        'dropdown-badge',
        'navbar-bg-hover',
        'select-none',
        Number(noticesNum) !== 0 && 'mr-[10px]'
      ]"
    >
      <el-badge :value="Number(noticesNum) === 0 ? '' : noticesNum" :max="99">
        <span class="header-notice-icon">
          <IconifyIconOffline :icon="BellIcon" />
        </span>
      </el-badge>
    </span>
    <template #dropdown>
      <el-dropdown-menu>
        <el-tabs
          v-model="activeKey"
          :stretch="true"
          class="dropdown-tabs"
          :style="{ width: notices.length === 0 ? '200px' : '380px' }"
        >
          <el-empty
            v-if="notices.length === 0"
            description="暂无消息"
            :image-size="60"
          />
          <span v-else>
            <template v-for="item in notices" :key="item.key">
              <el-tab-pane :label="getLabel(item)" :name="`${item.key}`">
                <el-scrollbar max-height="330px">
                  <div class="noticeList-container">
                    <NoticeList :list="item.list" :emptyText="item.emptyText" />
                  </div>
                </el-scrollbar>
                <div v-if="item.list.length > 0" class="clear-btn-wrap">
                  <el-button
                    text
                    size="small"
                    type="danger"
                    @click="handleClear"
                  >
                    清空通知
                  </el-button>
                </div>
              </el-tab-pane>
            </template>
          </span>
        </el-tabs>
      </el-dropdown-menu>
    </template>
  </el-dropdown>
</template>

<style lang="scss" scoped>
.dropdown-badge {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 40px;
  height: 48px;
  cursor: pointer;

  .header-notice-icon {
    font-size: 18px;
  }
}

.dropdown-tabs {
  .noticeList-container {
    padding: 15px 24px 0;
  }

  :deep(.el-tabs__header) {
    margin: 0;
  }

  :deep(.el-tabs__nav-wrap)::after {
    height: 1px;
  }

  :deep(.el-tabs__nav-wrap) {
    padding: 0 36px;
  }
}

.clear-btn-wrap {
  text-align: center;
  padding: 8px 0 12px;
  border-top: 1px solid #f0f0f0;
}
</style>
