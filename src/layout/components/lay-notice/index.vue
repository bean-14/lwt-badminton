<script setup lang="ts">
import { computed, ref } from "vue";
import { useRouter } from "vue-router";
import { ElMessage } from "element-plus";
import type { DropdownInstance } from "element-plus";
import BellIcon from "@iconify-icons/ep/bell";
import { useNotificationStoreHook } from "@/store/modules/notification";
import { getNotificationTypeMeta } from "@/utils/notification";
import { formatDateTime } from "@/utils/date";
import type { NotificationItem } from "@/api/types";

/** 顶部铃铛：接入通知中心 store，展示未读数 + 最近通知，可单条/全部已读并跳转通知中心 */
const router = useRouter();
const store = useNotificationStoreHook();
const dropdownRef = ref<DropdownInstance>();
const acting = ref(false);

const recentList = computed(() => store.list.slice(0, 8));

function closeDropdown() {
  dropdownRef.value?.handleClose();
}

function goNotifications() {
  closeDropdown();
  router.push("/notifications");
}

/** 打开铃铛时校准未读数；若通知中心停留在第 2+ 页，则拉回第一页展示最近通知 */
function handleVisibleChange(visible: boolean) {
  if (!visible) return;
  void store.fetchUnreadCount();
  if (store.pageNum !== 1) {
    void store.fetchList(1);
  }
}

async function handleItemClick(item: NotificationItem) {
  if (Number(item.isRead) === 0) {
    try {
      await store.markRead(item.id);
    } catch {
      // 单条已读失败时静默，不阻塞查看通知中心
    }
  }
}

async function handleReadAll() {
  if (acting.value || store.unreadCount === 0) return;
  acting.value = true;
  try {
    await store.markAllRead();
    ElMessage.success("已全部标为已读");
  } catch (e: any) {
    ElMessage.error(e?.message || "操作失败");
  } finally {
    acting.value = false;
  }
}
</script>

<template>
  <el-dropdown
    ref="dropdownRef"
    trigger="click"
    placement="bottom-end"
    @visible-change="handleVisibleChange"
  >
    <span
      :class="[
        'dropdown-badge',
        'navbar-bg-hover',
        'select-none',
        store.unreadCount !== 0 && 'mr-[10px]'
      ]"
    >
      <el-badge
        :value="store.unreadCount === 0 ? '' : store.unreadCount"
        :max="99"
      >
        <span class="header-notice-icon">
          <IconifyIconOffline :icon="BellIcon" />
        </span>
      </el-badge>
    </span>
    <template #dropdown>
      <div class="notice-panel">
        <div class="notice-panel__header">
          <span class="font-semibold">通知中心</span>
          <div class="flex items-center gap-1">
            <el-button
              v-if="store.unreadCount > 0"
              text
              type="primary"
              size="small"
              :loading="acting"
              @click="handleReadAll"
            >
              全部已读
            </el-button>
            <el-button
              text
              type="primary"
              size="small"
              @click="goNotifications"
            >
              查看全部
            </el-button>
          </div>
        </div>
        <el-scrollbar max-height="360px">
          <el-empty
            v-if="store.list.length === 0"
            description="暂无通知"
            :image-size="56"
          />
          <div v-else>
            <div
              v-for="item in recentList"
              :key="item.id"
              class="notice-item"
              :class="{ 'is-unread': Number(item.isRead) === 0 }"
              @click="handleItemClick(item)"
            >
              <div class="notice-item__top">
                <el-tag
                  :type="getNotificationTypeMeta(item.type).type"
                  size="small"
                  effect="plain"
                >
                  {{ getNotificationTypeMeta(item.type).label }}
                </el-tag>
                <span class="notice-item__time">
                  {{ formatDateTime(item.createTime) }}
                </span>
              </div>
              <div class="notice-item__title">
                {{ item.title || getNotificationTypeMeta(item.type).title }}
              </div>
              <div class="notice-item__content">
                {{ item.content || "--" }}
              </div>
            </div>
          </div>
        </el-scrollbar>
        <div class="notice-panel__footer" @click="goNotifications">
          查看全部通知
        </div>
      </div>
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

.notice-panel {
  width: 340px;

  &__header {
    display: flex;
    align-items: center;
    justify-content: space-between;
    padding: 10px 14px;
    border-bottom: 1px solid var(--el-border-color-lighter);
  }

  &__footer {
    padding: 9px 14px;
    font-size: 13px;
    color: var(--el-color-primary);
    text-align: center;
    cursor: pointer;
    border-top: 1px solid var(--el-border-color-lighter);

    &:hover {
      background-color: var(--el-fill-color-light);
    }
  }
}

.notice-item {
  padding: 10px 14px;
  cursor: pointer;
  border-bottom: 1px solid var(--el-border-color-extra-light);
  transition: background-color 0.2s;

  &:hover {
    background-color: var(--el-fill-color-light);
  }

  &.is-unread {
    background-color: #fffaf0;
  }

  &__top {
    display: flex;
    align-items: center;
    justify-content: space-between;
    margin-bottom: 4px;
  }

  &__time {
    font-size: 12px;
    color: var(--el-text-color-secondary);
  }

  &__title {
    font-size: 14px;
    font-weight: 600;
    color: var(--el-text-color-primary);
  }

  &__content {
    margin-top: 2px;
    font-size: 13px;
    line-height: 1.5;
    color: var(--el-text-color-regular);
    word-break: break-all;
  }
}
</style>
