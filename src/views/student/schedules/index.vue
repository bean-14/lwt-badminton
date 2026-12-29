<template>
  <div class="p-6 student-schedules">
    <!-- 顶部：日期 + 刷新 + 教练胶囊（仿小程序“预约”页） -->
    <el-card shadow="never" class="sched-top mb-4">
      <div class="sched-top__row">
        <div class="flex flex-wrap items-center gap-2">
          <el-date-picker
            v-model="queryParams.date"
            class="sched-date"
            type="date"
            format="YYYY-MM-DD"
            value-format="YYYY-MM-DD"
            placeholder="全部日期"
            :disabled-date="disabledDate"
            @change="handleDateChange"
          />
          <el-button round :loading="loading" @click="refresh">
            <template #icon><Refresh /></template>
            刷新
          </el-button>
        </div>
        <span class="sched-top__hint">
          <template v-if="queryParams.date">
            {{ queryParams.date }} {{ weekdayOf(queryParams.date) }}
          </template>
          <template v-else>全部日期 · 仅显示未过期的可预约时段</template>
          <template v-if="queryParams.coachId"> · 已按教练筛选 </template>
        </span>
      </div>

      <div class="coach-pills" role="tablist" aria-label="教练筛选">
        <button
          type="button"
          class="coach-pill"
          :class="{ 'is-active': !queryParams.coachId }"
          @click="selectCoach(undefined)"
        >
          全部教练
        </button>
        <button
          v-for="c in coachList"
          :key="c.id"
          type="button"
          class="coach-pill"
          :class="{ 'is-active': queryParams.coachId === c.id }"
          @click="selectCoach(c.id)"
        >
          <span class="pill-avatar">{{
            initialOf(c.nickname || c.username)
          }}</span>
          <span>{{ c.nickname || c.username }}</span>
        </button>
      </div>
    </el-card>

    <!-- 可用时段卡片 -->
    <el-card shadow="never">
      <template #header>
        <div class="flex flex-wrap items-center justify-between gap-2">
          <div class="flex flex-wrap items-center gap-2">
            <span class="font-semibold">可预约时段</span>
            <span class="text-xs text-gray-400">
              同一时段可多名学生预约 · 预约后需教练确认
            </span>
          </div>
          <span class="text-sm text-gray-500">
            共 <b class="text-gray-800">{{ total }}</b> 个时段
          </span>
        </div>
      </template>

      <div v-loading="loading" class="sched-list">
        <el-empty
          v-if="!loading && enrichedSchedules.length === 0"
          description="暂无可用时段"
          :image-size="96"
        >
          <div class="text-xs text-gray-400">试试换个日期或教练</div>
        </el-empty>

        <div
          v-for="row in enrichedSchedules"
          :key="row.id"
          class="schedule-card"
          :class="{
            'is-booked': !!row._bookingStatus,
            'is-off': row.status !== 1
          }"
        >
          <div class="schedule-time">
            <span class="time-start">{{ shortTime(row.startTime) }}</span>
            <span class="time-sep">—</span>
            <span class="time-end">{{ shortTime(row.endTime) }}</span>
            <span class="time-date">{{ shortDate(row.scheduleDate) }}</span>
          </div>
          <div class="schedule-info">
            <div class="schedule-tags">
              <span class="meta-tag">
                <el-icon><User /></el-icon>
                {{ row.coachName }}
              </span>
              <span class="meta-tag">
                <el-icon><Location /></el-icon>
                {{ row.venueName }}
              </span>
              <span class="meta-tag">
                <el-icon><Calendar /></el-icon>
                {{ row.scheduleDate }} {{ weekdayOf(row.scheduleDate) }}
              </span>
            </div>
            <div class="schedule-sub">
              已约 {{ row.bookedCount || 0 }} 人
              <span class="dot">·</span>
              {{ row.status === 1 ? "可预约" : "已停用" }}
              <template v-if="row._bookingStatus === 'confirmed'">
                <span class="dot">·</span>已确认，请按时到场
              </template>
              <template v-else-if="row._bookingStatus === 'pending'">
                <span class="dot">·</span>等待教练确认
              </template>
            </div>
          </div>
          <el-button
            :type="buttonType(row)"
            :plain="!!row._bookingStatus"
            round
            :disabled="isDisabled(row)"
            :loading="bookingId === row.id"
            @click="handleBook(row)"
          >
            {{ buttonText(row) }}
          </el-button>
        </div>
      </div>

      <div v-if="total > 0" class="mt-4 flex justify-end">
        <el-pagination
          :current-page="pageNum"
          :page-size="pageSize"
          :total="total"
          :page-sizes="[10, 20, 50]"
          layout="total, sizes, prev, pager, next"
          background
          @current-change="handlePageChange"
          @size-change="handleSizeChange"
        />
      </div>
    </el-card>

    <!-- 确认预约对话框 -->
    <el-dialog v-model="dialogVisible" title="确认预约" width="420px">
      <div v-if="selectedSchedule" class="confirm-box">
        <div class="confirm-icon">
          <el-icon :size="34"><Calendar /></el-icon>
        </div>
        <div class="confirm-title">
          {{ selectedSchedule.coachName }} · {{ selectedSchedule.venueName }}
        </div>
        <div class="confirm-sub">
          {{ selectedSchedule.scheduleDate }}
          {{ weekdayOf(selectedSchedule.scheduleDate) }}
          {{ shortTime(selectedSchedule.startTime) }}-{{
            shortTime(selectedSchedule.endTime)
          }}
        </div>
        <div class="confirm-tip">
          预约后需等待教练确认；确认后扣 1
          课时。请按时到场，如需取消请在“我的预约”操作。
        </div>
      </div>
      <template #footer>
        <el-button round @click="dialogVisible = false">再想想</el-button>
        <el-button
          type="primary"
          round
          :loading="bookingLoading"
          @click="confirmBook"
        >
          确认预约
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref } from "vue";
import { ElMessage } from "element-plus";
import { Calendar, Location, Refresh, User } from "@element-plus/icons-vue";
import {
  getSchedulesApi,
  bookApi,
  getCoachesApi,
  getMyBookingsApi
} from "@/api/student";
import type { BookingVO, ScheduleVO, CoachInfo } from "@/api/student";
import {
  fetchAllPages,
  getFallbackPageNum,
  normalizePageResult
} from "@/utils/pagination";
import { emitter } from "@/utils/mitt";
import { hasPerms } from "@/utils/auth";

defineOptions({ name: "StudentSchedules" });

/** 预约操作需要 student:booking:create；无权限时仅可浏览时段 */
const canCreateBooking = hasPerms("student:booking:create");
const ACTIVE_STATUSES = ["pending", "confirmed", "leave_pending"];

type ScheduleRow = ScheduleVO & {
  _bookingStatus?: "" | string;
  _weekday?: string;
};

const loading = ref(false);
const scheduleList = ref<ScheduleVO[]>([]);
/** 当前学生的全部预约（用于判断各日期时段的按钮状态/时间冲突） */
const myBookings = ref<BookingVO[]>([]);
const coachList = ref<CoachInfo[]>([]);
const total = ref(0);
const pageNum = ref(1);
const pageSize = ref(10);
const dialogVisible = ref(false);
const bookingLoading = ref(false);
const bookingId = ref<number | null>(null);
const selectedSchedule = ref<ScheduleVO | null>(null);

const WEEKDAYS = ["周日", "周一", "周二", "周三", "周四", "周五", "周六"];
const queryParams = reactive({
  date: "" as string,
  coachId: undefined as number | undefined
});

function disabledDate(time: Date) {
  return time < new Date(new Date().toDateString());
}

function shortTime(v?: string | null) {
  return v ? String(v).slice(0, 5) : "--:--";
}

function shortDate(date?: string | null) {
  return date ? date.slice(5) : "";
}

function weekdayOf(date?: string | null) {
  if (!date) return "";
  return WEEKDAYS[new Date(`${date}T00:00:00`).getDay()] || "";
}

function initialOf(name?: string | null) {
  return name ? name.trim().charAt(0) || "?" : "?";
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

function overlaps(
  aStart?: string,
  aEnd?: string,
  bStart?: string,
  bEnd?: string
) {
  const as = minutes(aStart);
  const ae = minutes(aEnd);
  const bs = minutes(bStart);
  const be = minutes(bEnd);
  if (as === null || ae === null || bs === null || be === null) return false;
  return as < be && ae > bs;
}

/** 计算当前学生每个时段的预约状态（与小程序一致：同教练同时段→展示预约状态；跨教练冲突→时段冲突） */
const enrichedSchedules = computed<ScheduleRow[]>(() => {
  const active = myBookings.value.filter(b =>
    ACTIVE_STATUSES.includes(b.status)
  );
  return scheduleList.value.map(s => {
    let status = "";
    const own = active.find(
      b =>
        Number(b.coachId) === Number(s.coachId) &&
        b.scheduleDate === s.scheduleDate &&
        overlaps(b.startTime, b.endTime, s.startTime, s.endTime)
    );
    if (own) {
      status = own.status;
    } else {
      const conflict = active.some(
        b =>
          b.scheduleDate === s.scheduleDate &&
          overlaps(b.startTime, b.endTime, s.startTime, s.endTime)
      );
      if (conflict) status = "time_conflict";
    }
    return { ...s, _bookingStatus: status };
  });
});

function buttonText(row: ScheduleRow) {
  switch (row._bookingStatus) {
    case "confirmed":
      return "已确认";
    case "pending":
      return "待教练确认";
    case "leave_pending":
      return "请假待审批";
    case "time_conflict":
      return "时段冲突";
    default:
      return row.status === 1 ? "预约" : "不可预约";
  }
}

function buttonType(row: ScheduleRow) {
  if (row._bookingStatus === "confirmed") return "success";
  if (row._bookingStatus) return "info";
  return "primary";
}

function isDisabled(row: ScheduleRow) {
  return !canCreateBooking || row.status !== 1 || !!row._bookingStatus;
}

async function fetchSchedules() {
  loading.value = true;
  try {
    const params: any = {
      pageNum: pageNum.value,
      pageSize: pageSize.value
    };
    if (queryParams.date) params.date = queryParams.date;
    if (queryParams.coachId) params.coachId = queryParams.coachId;
    // 我的预约用于判断按钮状态/时段冲突；失败不阻塞排课展示
    const bookingsP = fetchAllPages(
      (p: { pageNum: number; pageSize: number }) =>
        getMyBookingsApi({
          ...p,
          ...(queryParams.date ? { date: queryParams.date } : {})
        }),
      100
    ).catch(() => [] as BookingVO[]);
    const [schedulesRes, bookingsRes] = await Promise.all([
      getSchedulesApi(params),
      bookingsP
    ]);
    const res = normalizePageResult(
      schedulesRes,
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
      return fetchSchedules();
    }
    scheduleList.value = res.list;
    myBookings.value = Array.isArray(bookingsRes) ? bookingsRes : [];
  } catch (e: any) {
    scheduleList.value = [];
    myBookings.value = [];
    ElMessage.error(e?.message || "获取时段列表失败");
  } finally {
    loading.value = false;
  }
}

async function fetchCoaches() {
  try {
    coachList.value = await getCoachesApi();
  } catch {
    // 教练胶囊失败不阻塞时段展示
  }
}

function handleDateChange() {
  pageNum.value = 1;
  void fetchSchedules();
}

function selectCoach(id?: number) {
  queryParams.coachId = queryParams.coachId === id ? undefined : id;
  pageNum.value = 1;
  void fetchSchedules();
}

function refresh() {
  void fetchSchedules();
}

function handlePageChange(page: number) {
  pageNum.value = page;
  void fetchSchedules();
}

function handleSizeChange(size: number) {
  pageSize.value = size;
  pageNum.value = 1;
  void fetchSchedules();
}

function handleBook(row: ScheduleRow) {
  if (bookingId.value) return;
  if (row._bookingStatus) {
    ElMessage.info("该时段你已有预约或存在时间冲突，不可重复预约");
    return;
  }
  if (row.status !== 1 || !canCreateBooking) return;
  selectedSchedule.value = row;
  dialogVisible.value = true;
}

async function confirmBook() {
  if (!selectedSchedule.value || bookingId.value) return;
  bookingId.value = selectedSchedule.value.id;
  bookingLoading.value = true;
  try {
    await bookApi(selectedSchedule.value.id);
    ElMessage.success("预约成功，等待教练确认");
    dialogVisible.value = false;
    await fetchSchedules();
  } catch (e: any) {
    ElMessage.error(e?.message || "预约失败");
  } finally {
    bookingLoading.value = false;
    bookingId.value = null;
  }
}

/** 收到 WebSocket 通知后刷新列表（教练确认/拒绝、请假审批等会改变按钮状态） */
function handleNotification() {
  void fetchSchedules();
}

onMounted(() => {
  void fetchCoaches();
  void fetchSchedules();
  emitter.on("notification", handleNotification);
});

onBeforeUnmount(() => {
  emitter.off("notification", handleNotification);
});
</script>

<style scoped>
.student-schedules {
  max-width: 1200px;
}

.sched-top__row {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
  justify-content: space-between;
}

.sched-top__hint {
  font-size: 12px;
  color: #909399;
}

.coach-pills {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  padding-top: 12px;
  margin-top: 12px;
  border-top: 1px dashed #ebeef5;
  scrollbar-width: none;
}

.coach-pills::-webkit-scrollbar {
  display: none;
}

.coach-pill {
  display: inline-flex;
  gap: 6px;
  align-items: center;
  padding: 5px 12px 5px 6px;
  font: inherit;
  font-size: 13px;
  color: #606266;
  white-space: nowrap;
  cursor: pointer;
  background: #f5f7fa;
  border: 1px solid transparent;
  border-radius: 999px;
  transition: all 0.15s ease;
}

.coach-pill:hover {
  color: #409eff;
  background: #ecf5ff;
}

.coach-pill.is-active {
  font-weight: 600;
  color: #409eff;
  background: #ecf5ff;
  border-color: #b3d8ff;
}

.pill-avatar {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 24px;
  height: 24px;
  font-size: 12px;
  font-weight: 600;
  color: #409eff;
  background: #fff;
  border-radius: 50%;
}

.coach-pill.is-active .pill-avatar {
  color: #fff;
  background: #409eff;
}

.sched-list {
  min-height: 160px;
}

.schedule-card {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  align-items: center;
  padding: 14px 16px;
  margin-bottom: 10px;
  background: #fff;
  border: 1px solid #ebeef5;
  border-radius: 10px;
  transition: all 0.15s ease;
}

.schedule-card:last-child {
  margin-bottom: 0;
}

.schedule-card:hover {
  border-color: #c6e2ff;
  box-shadow: 0 2px 12px rgb(0 0 0 / 5%);
}

.schedule-card.is-booked {
  background: #f8fcf5;
  border-color: #d9efc9;
}

.schedule-card.is-off {
  background: #fafafa;
  opacity: 0.78;
}

.schedule-time {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  align-items: baseline;
  min-width: 170px;
}

.time-start,
.time-end {
  font-size: 18px;
  font-weight: 700;
  color: #303133;
  font-variant-numeric: tabular-nums;
}

.time-sep {
  color: #c0c4cc;
}

.time-date {
  width: 100%;
  font-size: 12px;
  color: #909399;
}

.schedule-info {
  flex: 1;
  min-width: 220px;
}

.schedule-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.meta-tag {
  display: inline-flex;
  gap: 4px;
  align-items: center;
  padding: 2px 8px;
  font-size: 12px;
  color: #606266;
  background: #f4f7fa;
  border-radius: 5px;
}

.schedule-sub {
  margin-top: 6px;
  font-size: 12px;
  color: #909399;
}

.dot {
  margin: 0 2px;
  color: #c0c4cc;
}

.confirm-box {
  padding: 6px 4px;
  text-align: center;
}

.confirm-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 64px;
  height: 64px;
  margin-bottom: 10px;
  color: #409eff;
  background: #ecf5ff;
  border-radius: 50%;
}

.confirm-title {
  font-size: 16px;
  font-weight: 600;
  color: #303133;
}

.confirm-sub {
  margin-top: 6px;
  font-size: 14px;
  color: #606266;
}

.confirm-tip {
  padding: 8px 10px;
  margin-top: 12px;
  font-size: 12px;
  line-height: 1.7;
  color: #909399;
  text-align: left;
  background: #f8fafc;
  border-radius: 6px;
}

@media (max-width: 768px) {
  .coach-pills {
    flex-wrap: nowrap;
    padding-bottom: 4px;
    overflow-x: auto;
    -webkit-overflow-scrolling: touch;
  }

  .sched-date {
    width: 100% !important;
  }

  .sched-top__row > .flex {
    width: 100%;
  }

  .schedule-card {
    padding: 12px;
  }

  .schedule-time {
    min-width: 0;
  }

  .schedule-info {
    min-width: 0;
    flex-basis: 100%;
  }

  .schedule-card > .el-button {
    width: 100%;
  }
}
</style>
