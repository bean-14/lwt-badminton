<template>
  <div class="p-6 student-history">
    <!-- 统计头部（仿小程序“上课历史”：已上课时 / 教练数 / 总时长） -->
    <div class="history-hero">
      <div class="history-hero__title">上课历史</div>
      <div class="history-hero__sub">已完成课程记录 · 仅供查看</div>
      <div class="history-stats">
        <div class="history-stat">
          <span class="history-stat__num">{{ stats.total }}</span>
          <span class="history-stat__label">已上课时</span>
        </div>
        <div class="history-stat__divider" />
        <div class="history-stat">
          <span class="history-stat__num">{{ stats.coaches }}</span>
          <span class="history-stat__label">教练数</span>
        </div>
        <div class="history-stat__divider" />
        <div class="history-stat">
          <span class="history-stat__num">{{ stats.hours }}</span>
          <span class="history-stat__label">总时长(时)</span>
        </div>
      </div>
    </div>

    <el-card shadow="never">
      <template #header>
        <div class="flex flex-wrap items-center justify-between gap-2">
          <div class="flex flex-wrap items-center gap-2">
            <span class="font-semibold">上课记录</span>
            <span class="text-xs text-gray-400">
              共 {{ records.length }} 条 · 按上课日期倒序
            </span>
          </div>
          <el-button round :loading="loading" @click="fetchHistory">
            <template #icon><Refresh /></template>
            刷新
          </el-button>
        </div>
      </template>

      <div v-loading="loading" class="history-body">
        <el-empty
          v-if="!loading && records.length === 0"
          description="还没有上课记录"
          :image-size="96"
        >
          <div class="text-xs text-gray-400">
            预约课程后，完成的课程会显示在这里
          </div>
        </el-empty>

        <div v-for="item in pagedRecords" :key="item.id" class="record-card">
          <div class="date-badge">
            <span class="date-badge__day">{{ dayOf(item.scheduleDate) }}</span>
            <span class="date-badge__month">
              {{ monthOf(item.scheduleDate) }}月
            </span>
          </div>
          <div class="record-main">
            <div class="record-top">
              <span class="record-coach">{{ item.coachName || "教练" }}</span>
              <span class="record-venue">{{ item.venueName || "场地" }}</span>
            </div>
            <div class="record-meta">
              <span class="record-meta__item">
                <el-icon><Calendar /></el-icon>
                {{ item.scheduleDate }} {{ weekdayOf(item.scheduleDate) }}
              </span>
              <span class="record-meta__item">
                <el-icon><Clock /></el-icon>
                {{ formatTimeRange(item.startTime, item.endTime) }}
              </span>
            </div>
          </div>
          <el-tag
            :type="getBookingStatus(item.status || 'completed').type"
            effect="light"
            round
            size="small"
          >
            {{ getBookingStatus(item.status || "completed").label }}
          </el-tag>
        </div>
      </div>

      <div v-if="records.length > 0" class="mt-4 flex justify-end">
        <el-pagination
          :current-page="pageNum"
          :page-size="pageSize"
          :total="records.length"
          :page-sizes="[10, 20, 50]"
          layout="total, sizes, prev, pager, next"
          background
          @current-change="handlePageChange"
          @size-change="handleSizeChange"
        />
      </div>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from "vue";
import { ElMessage } from "element-plus";
import { Calendar, Clock, Refresh } from "@element-plus/icons-vue";
import { getHistoryApi } from "@/api/student";
import type { BookingVO } from "@/api/student";
import { getBookingStatus } from "@/utils/bookingStatus";
import { formatTimeRange } from "@/utils/date";
import { fetchAllPages } from "@/utils/pagination";
import { emitter } from "@/utils/mitt";

defineOptions({ name: "StudentHistory" });

const WEEKDAYS = ["周日", "周一", "周二", "周三", "周四", "周五", "周六"];

const loading = ref(false);
const records = ref<BookingVO[]>([]);
const pageNum = ref(1);
const pageSize = ref(10);

function dayOf(date?: string | null) {
  return date ? date.slice(8, 10) : "--";
}

function monthOf(date?: string | null) {
  return date ? Number(date.slice(5, 7)) : "--";
}

function weekdayOf(date?: string | null) {
  if (!date) return "";
  return WEEKDAYS[new Date(`${date}T00:00:00`).getDay()] || "";
}

function minutes(v?: string | null) {
  if (!v) return null;
  const parts = String(v).split(":");
  if (parts.length < 2) return null;
  const h = Number(parts[0]);
  const m = Number(parts[1]);
  if (Number.isNaN(h) || Number.isNaN(m)) return null;
  return h * 60 + m;
}

/** 与小程序一致：按全部已加载记录统计 已上课时 / 教练数 / 总时长(时) */
const stats = computed(() => {
  const coachSet = new Set<string>();
  let totalMinutes = 0;
  records.value.forEach(r => {
    coachSet.add(r.coachName || "未知教练");
    const start = minutes(r.startTime);
    const end = minutes(r.endTime);
    if (start !== null && end !== null && end > start) {
      totalMinutes += end - start;
    }
  });
  return {
    total: records.value.length,
    coaches: coachSet.size,
    hours: (totalMinutes / 60).toFixed(1)
  };
});

const pagedRecords = computed(() => {
  const start = (pageNum.value - 1) * pageSize.value;
  return records.value.slice(start, start + pageSize.value);
});

async function fetchHistory() {
  loading.value = true;
  try {
    // 拉取全部已完成记录：既用于列表，也用于顶部统计（数据量大时可改服务端统计）
    const all = await fetchAllPages(
      (params: { pageNum: number; pageSize: number }) => getHistoryApi(params),
      100
    );
    records.value = Array.isArray(all) ? all : [];
    const maxPage = Math.max(
      1,
      Math.ceil(records.value.length / pageSize.value)
    );
    if (pageNum.value > maxPage) pageNum.value = maxPage;
  } catch (e: any) {
    ElMessage.error(e?.message || "获取上课历史失败");
  } finally {
    loading.value = false;
  }
}

function handlePageChange(page: number) {
  pageNum.value = page;
}

function handleSizeChange(size: number) {
  pageSize.value = size;
  pageNum.value = 1;
}

function handleNotification() {
  void fetchHistory();
}

onMounted(() => {
  void fetchHistory();
  emitter.on("notification", handleNotification);
});

onBeforeUnmount(() => {
  emitter.off("notification", handleNotification);
});
</script>

<style scoped>
.student-history {
  max-width: 1100px;
}

.history-hero {
  padding: 20px 22px;
  margin-bottom: 14px;
  color: #fff;
  background: linear-gradient(135deg, #409eff 0%, #2b7cff 55%, #1f66e5 100%);
  border-radius: 12px;
  box-shadow: 0 6px 18px rgb(64 158 255 / 20%);
}

.history-hero__title {
  font-size: 22px;
  font-weight: 700;
}

.history-hero__sub {
  margin-top: 4px;
  font-size: 12px;
  color: rgb(255 255 255 / 82%);
}

.history-stats {
  display: flex;
  gap: 12px;
  align-items: center;
  justify-content: space-around;
  padding: 12px 8px 2px;
  margin-top: 14px;
}

.history-stat {
  display: flex;
  flex: 1;
  flex-direction: column;
  gap: 2px;
  align-items: center;
}

.history-stat__num {
  font-size: 26px;
  font-weight: 700;
  line-height: 1.2;
  font-variant-numeric: tabular-nums;
}

.history-stat__label {
  font-size: 12px;
  color: rgb(255 255 255 / 82%);
}

.history-stat__divider {
  width: 1px;
  height: 30px;
  background: rgb(255 255 255 / 28%);
}

.history-body {
  min-height: 160px;
}

.record-card {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  align-items: center;
  padding: 12px 14px;
  margin-bottom: 10px;
  background: #fff;
  border: 1px solid #ebeef5;
  border-radius: 10px;
  transition: box-shadow 0.15s ease;
}

.record-card:last-child {
  margin-bottom: 0;
}

.record-card:hover {
  box-shadow: 0 2px 12px rgb(0 0 0 / 5%);
}

.date-badge {
  display: flex;
  flex: 0 0 54px;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  height: 54px;
  color: #409eff;
  background: #ecf5ff;
  border-radius: 10px;
}

.date-badge__day {
  font-size: 20px;
  font-weight: 700;
  line-height: 1.15;
}

.date-badge__month {
  font-size: 11px;
  color: #6aa9f5;
}

.record-main {
  flex: 1;
  min-width: 200px;
}

.record-top {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: baseline;
}

.record-coach {
  font-size: 15px;
  font-weight: 700;
  color: #303133;
}

.record-venue {
  font-size: 13px;
  color: #606266;
}

.record-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 14px;
  margin-top: 5px;
  font-size: 12px;
  color: #909399;
}

.record-meta__item {
  display: inline-flex;
  gap: 4px;
  align-items: center;
}

@media (max-width: 768px) {
  .history-hero {
    padding: 14px;
  }

  .history-hero__title {
    font-size: 19px;
  }

  .history-stat__num {
    font-size: 22px;
  }

  .record-card {
    padding: 10px;
  }
}
</style>
