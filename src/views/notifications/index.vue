<template>
  <div class="p-6">
    <!-- 概览与操作 -->
    <el-card shadow="never" class="mb-4">
      <div class="flex flex-wrap items-center justify-between gap-3">
        <div class="flex flex-wrap items-center gap-3">
          <span class="font-semibold text-base">通知中心</span>
          <el-tag v-if="store.unreadCount > 0" type="danger" size="small" round>
            未读 {{ store.unreadCount }} 条
          </el-tag>
          <el-tag v-else type="info" size="small" round effect="plain">
            全部已读
          </el-tag>
          <el-tag
            :type="store.connected ? 'success' : 'info'"
            size="small"
            effect="plain"
            round
          >
            {{ store.connected ? "实时推送已连接" : "实时推送未连接" }}
          </el-tag>
        </div>
        <div class="flex flex-wrap items-center gap-2">
          <el-button :loading="store.loading" @click="handleRefresh">
            刷新
          </el-button>
          <el-button
            type="primary"
            plain
            :disabled="store.unreadCount === 0"
            @click="handleMarkAll"
          >
            全部已读
          </el-button>
          <el-button
            type="danger"
            plain
            :disabled="store.total === 0 && store.list.length === 0"
            @click="handleClear"
          >
            清空通知
          </el-button>
        </div>
      </div>
    </el-card>

    <!-- 通知列表 -->
    <el-card shadow="never">
      <el-table
        v-loading="store.loading"
        :data="store.list"
        :row-class-name="rowClassName"
        stripe
        empty-text="暂无通知"
      >
        <el-table-column label="状态" width="86">
          <template #default="{ row }">
            <el-tag v-if="Number(row.isRead) === 0" type="danger" size="small">
              未读
            </el-tag>
            <el-tag v-else type="info" size="small" effect="plain">已读</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="类型" min-width="120">
          <template #default="{ row }">
            <el-tag
              :type="getNotificationTypeMeta(row.type).type"
              size="small"
              effect="plain"
            >
              {{ getNotificationTypeMeta(row.type).label }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="标题" min-width="150">
          <template #default="{ row }">
            <span :class="Number(row.isRead) === 0 ? 'font-semibold' : ''">
              {{ row.title || getNotificationTypeMeta(row.type).title }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="内容" min-width="260">
          <template #default="{ row }">
            <span class="break-all">{{ row.content || "--" }}</span>
          </template>
        </el-table-column>
        <el-table-column label="关联预约" width="100">
          <template #default="{ row }">
            {{ row.bookingId ?? "--" }}
          </template>
        </el-table-column>
        <el-table-column label="通知时间" min-width="170">
          <template #default="{ row }">
            {{ formatDateTime(row.createTime) }}
          </template>
        </el-table-column>
        <el-table-column label="操作" width="110" fixed="right">
          <template #default="{ row }">
            <el-button
              v-if="Number(row.isRead) === 0"
              type="primary"
              link
              :loading="readingId === row.id"
              @click="handleRead(row)"
            >
              标为已读
            </el-button>
            <span v-else class="text-gray-400 text-sm">--</span>
          </template>
        </el-table-column>
      </el-table>

      <div class="flex justify-end mt-4">
        <el-pagination
          :current-page="store.pageNum"
          :page-size="store.pageSize"
          :total="store.total"
          :page-sizes="[10, 20, 50]"
          layout="total, sizes, prev, pager, next, jumper"
          background
          @current-change="handlePageChange"
          @size-change="handleSizeChange"
        />
      </div>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { ref, onMounted } from "vue";
import { ElMessage, ElMessageBox } from "element-plus";
import { useNotificationStoreHook } from "@/store/modules/notification";
import { getNotificationTypeMeta } from "@/utils/notification";
import { formatDateTime } from "@/utils/date";
import type { NotificationItem } from "@/api/types";

defineOptions({ name: "NotificationCenter" });

const store = useNotificationStoreHook();
const readingId = ref<number | null>(null);

function rowClassName({ row }: { row: NotificationItem }) {
  return Number(row.isRead) === 0 ? "unread-row" : "";
}

async function handleRefresh() {
  // 刷新当前页 + 未读数
  await store.refreshAll(store.pageNum);
}

/** 切页：拉取对应页（未读数保持不变，由接口/WS 维护） */
function handlePageChange(page: number) {
  void store.fetchList(page);
}

/** 修改每页条数：回到第一页重新拉取 */
function handleSizeChange(size: number) {
  store.pageSize = size;
  void store.fetchList(1);
}

async function handleRead(row: NotificationItem) {
  readingId.value = row.id;
  try {
    await store.markRead(row.id);
    ElMessage.success("已标为已读");
  } catch (e: any) {
    ElMessage.error(e?.message || "操作失败");
  } finally {
    readingId.value = null;
  }
}

async function handleMarkAll() {
  try {
    await store.markAllRead();
    ElMessage.success("已全部标为已读");
  } catch (e: any) {
    ElMessage.error(e?.message || "操作失败");
  }
}

async function handleClear() {
  try {
    await ElMessageBox.confirm(
      "确定清空全部通知吗？清空后无法恢复。",
      "清空通知",
      {
        type: "warning",
        confirmButtonText: "清空",
        cancelButtonText: "取消"
      }
    );
  } catch {
    return;
  }
  try {
    await store.clearAll();
    ElMessage.success("通知已清空");
  } catch (e: any) {
    ElMessage.error(e?.message || "清空失败");
  }
}

onMounted(() => {
  // connect() 幂等：已连接时不重复建连，同时会拉取一次最新通知列表
  store.connect();
});
</script>

<style scoped>
:deep(.el-table__body tr.unread-row > td.el-table__cell) {
  background-color: #fffaf0;
}
</style>
