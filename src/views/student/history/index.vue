<template>
  <div class="p-6">
    <el-card shadow="never">
      <template #header>
        <span class="font-semibold">上课历史</span>
        <span class="ml-2 text-sm text-gray-400">已完成课程</span>
      </template>

      <el-table
        v-loading="loading"
        :data="historyList"
        stripe
        empty-text="暂无上课记录"
      >
        <el-table-column prop="coachName" label="教练" min-width="100" />
        <el-table-column prop="venueName" label="场地" min-width="100" />
        <el-table-column prop="scheduleDate" label="上课日期" min-width="120" />
        <el-table-column label="时间" min-width="110">
          <template #default="{ row }">
            {{ formatTimeRange(row.startTime, row.endTime) }}
          </template>
        </el-table-column>
        <el-table-column label="状态" min-width="90">
          <template #default="{ row }">
            <el-tag
              :type="getBookingStatus(row.status || 'completed').type"
              size="small"
            >
              {{ getBookingStatus(row.status || "completed").label }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="确认时间" min-width="160">
          <template #default="{ row }">
            {{ formatDateTime(row.confirmTime) }}
          </template>
        </el-table-column>
      </el-table>

      <div class="flex justify-end mt-4">
        <el-pagination
          :current-page="pageNum"
          :page-size="pageSize"
          :total="total"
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
import { ref, onMounted, onBeforeUnmount } from "vue";
import { ElMessage } from "element-plus";
import { getHistoryApi } from "@/api/student";
import type { BookingVO } from "@/api/student";
import { getBookingStatus } from "@/utils/bookingStatus";
import { formatDateTime, formatTimeRange } from "@/utils/date";
import { getFallbackPageNum, normalizePageResult } from "@/utils/pagination";
import { emitter } from "@/utils/mitt";

defineOptions({ name: "StudentHistory" });

const loading = ref(false);
const historyList = ref<BookingVO[]>([]);
const total = ref(0);
const pageNum = ref(1);
const pageSize = ref(10);

async function fetchHistory() {
  loading.value = true;
  try {
    const res = normalizePageResult(
      await getHistoryApi({ pageNum: pageNum.value, pageSize: pageSize.value }),
      pageNum.value,
      pageSize.value
    );
    total.value = res.total;
    const fallback = getFallbackPageNum(
      pageNum.value,
      res.list.length,
      res.total,
      pageSize.value
    );
    if (fallback !== null) {
      pageNum.value = fallback;
      return fetchHistory();
    }
    historyList.value = res.list;
  } catch (e: any) {
    ElMessage.error(e?.message || "获取上课历史失败");
  } finally {
    loading.value = false;
  }
}

function handlePageChange(page: number) {
  pageNum.value = page;
  fetchHistory();
}

function handleSizeChange(size: number) {
  pageSize.value = size;
  pageNum.value = 1;
  fetchHistory();
}

function handleNotification() {
  fetchHistory();
}

onMounted(() => {
  fetchHistory();
  emitter.on("notification", handleNotification);
});

onBeforeUnmount(() => {
  emitter.off("notification", handleNotification);
});
</script>
