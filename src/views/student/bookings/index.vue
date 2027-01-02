<template>
  <div class="p-6 student-bookings">
    <!-- 日期筛选（仿小程序：日期 + 全部日期 + 刷新） -->
    <el-card shadow="never" class="mb-4">
      <div class="flex flex-wrap items-center gap-2">
        <el-date-picker
          v-model="queryParams.date"
          class="bookings-date"
          type="date"
          format="YYYY-MM-DD"
          value-format="YYYY-MM-DD"
          placeholder="选择日期"
          clearable
          @change="handleSearch"
        />
        <el-button
          round
          :type="!queryParams.date ? 'primary' : 'default'"
          :plain="!!queryParams.date"
          @click="showAllDates"
        >
          全部日期
        </el-button>
        <el-button round :loading="loading" @click="fetchBookings">
          <template #icon><Refresh /></template>
          刷新
        </el-button>
        <span class="text-xs text-gray-400">
          {{
            queryParams.date
              ? `仅看 ${queryParams.date} 的预约`
              : "当前显示全部日期的预约"
          }}
        </span>
      </div>
    </el-card>

    <!-- 时段班课报名入口（仿小程序“我的预约”顶部入口） -->
    <div
      class="slot-entry"
      role="button"
      tabindex="0"
      @click="goSlots"
      @keyup.enter="goSlots"
    >
      <div class="slot-entry__icon">
        <el-icon :size="24"><Calendar /></el-icon>
      </div>
      <div class="slot-entry__body">
        <div class="slot-entry__title">时段班课报名</div>
        <div class="slot-entry__desc">
          先选时段登记意向，截止后按学员分组自动成班，分配教练时才扣课时
        </div>
      </div>
      <el-icon class="slot-entry__arrow"><ArrowRight /></el-icon>
    </div>

    <!-- 我的预约卡片 -->
    <el-card shadow="never">
      <template #header>
        <div class="flex flex-wrap items-center justify-between gap-2">
          <div class="flex flex-wrap items-center gap-2">
            <span class="font-semibold">我的预约</span>
            <span class="text-xs text-gray-400">
              待确认可取消；已确认可申请请假
            </span>
          </div>
          <span class="text-sm text-gray-500">
            共 <b class="text-gray-800">{{ total }}</b> 条
          </span>
        </div>
      </template>

      <div v-loading="loading" class="booking-list">
        <el-empty
          v-if="!loading && bookingList.length === 0"
          description="暂无预约记录"
          :image-size="96"
        >
          <div class="text-xs text-gray-400">
            去“可预约时段”预约课程，或报名“时段班课”
          </div>
        </el-empty>

        <div
          v-for="row in bookingList"
          :key="row.id"
          class="booking-card"
          :class="`status-${row.status}`"
        >
          <div class="booking-head">
            <div class="booking-who">
              <span class="who-avatar">{{ initialOf(row.coachName) }}</span>
              <div class="who-info">
                <div class="who-name">{{ row.coachName }}</div>
                <div class="who-sub">
                  {{ row.venueName }} · {{ row.scheduleDate }}
                  {{ weekdayOf(row.scheduleDate) }}
                </div>
              </div>
            </div>
            <el-tag
              :type="getBookingStatus(row.status).type"
              effect="light"
              round
              size="small"
            >
              {{ getBookingStatus(row.status).label }}
            </el-tag>
          </div>

          <div class="booking-time">
            <div class="time-block">
              <span class="time-label">开始</span>
              <span class="time-value">{{ shortTime(row.startTime) }}</span>
            </div>
            <div class="time-line">
              <span class="time-line__dot" />
              <span class="time-line__bar" />
              <span class="time-line__dot" />
            </div>
            <div class="time-block is-end">
              <span class="time-label">结束</span>
              <span class="time-value">{{ shortTime(row.endTime) }}</span>
            </div>
          </div>

          <div v-if="row.leaveReason || row.leaveTime" class="leave-reason">
            <span class="leave-reason__label">请假：</span>
            <span>{{ row.leaveReason || "已提交请假申请" }}</span>
            <span v-if="row.leaveTime" class="leave-reason__time">
              申请时间：{{ formatDateTime(row.leaveTime) }}
            </span>
          </div>

          <div class="booking-foot">
            <span class="booking-created">
              预约时间：{{ formatDateTime(row.createTime) }}
            </span>
            <div class="booking-actions">
              <el-button
                v-if="row.status === 'pending' && canCancelBooking"
                type="danger"
                plain
                round
                size="small"
                @click="handleCancel(row)"
              >
                取消预约
              </el-button>
              <el-button
                v-else-if="row.status === 'confirmed' && canLeaveBooking"
                type="warning"
                plain
                round
                size="small"
                @click="handleLeave(row)"
              >
                申请请假
              </el-button>
              <el-button
                v-else-if="row.status === 'completed' && row.commentId"
                type="primary"
                plain
                round
                size="small"
                :icon="ChatDotRound"
                @click="goComments"
              >
                查看评语
              </el-button>
              <span v-else class="no-action">
                {{ noActionText(row) }}
              </span>
            </div>
          </div>
        </div>
      </div>

      <div v-if="total > 0" class="mt-4 flex justify-end">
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

    <!-- 取消确认对话框 -->
    <el-dialog v-model="dialogVisible" title="取消预约" width="380px">
      <div class="text-center py-4">
        <el-icon class="text-4xl text-warning mb-3" :size="40">
          <WarningFilled />
        </el-icon>
        <p>确定取消该预约吗？</p>
        <p class="text-gray-400 text-sm mt-2">取消后无法恢复</p>
      </div>
      <template #footer>
        <el-button round @click="dialogVisible = false">返回</el-button>
        <el-button
          type="danger"
          round
          :loading="cancelLoading"
          @click="confirmCancel"
        >
          确认取消
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onBeforeUnmount, onMounted, reactive, ref } from "vue";
import { useRouter } from "vue-router";
import { ElMessage, ElMessageBox } from "element-plus";
import {
  ArrowRight,
  Calendar,
  ChatDotRound,
  Delete,
  Refresh,
  WarningFilled
} from "@element-plus/icons-vue";
import {
  getMyBookingsApi,
  cancelBookingApi,
  leaveBookingApi
} from "@/api/student";
import type { BookingVO } from "@/api/student";
import { getBookingStatus } from "@/utils/bookingStatus";
import {
  formatDateTime,
  formatTimeRange,
  isDateAfterToday
} from "@/utils/date";
import { getFallbackPageNum, normalizePageResult } from "@/utils/pagination";
import { emitter } from "@/utils/mitt";
import { hasPerms } from "@/utils/auth";

defineOptions({ name: "StudentBookings" });

const router = useRouter();
const WEEKDAYS = ["周日", "周一", "周二", "周三", "周四", "周五", "周六"];

/** 操作权限：取消预约 / 请假各自独立（静态角色权限码） */
const canCancelBooking = hasPerms("student:booking:cancel");
const canLeaveBooking = hasPerms("student:booking:leave");

const loading = ref(false);
const bookingList = ref<BookingVO[]>([]);
const total = ref(0);
const pageNum = ref(1);
const pageSize = ref(10);
const dialogVisible = ref(false);
const cancelLoading = ref(false);
const selectedBooking = ref<BookingVO | null>(null);

const queryParams = reactive({
  date: ""
});

function shortTime(v?: string | null) {
  return v ? String(v).slice(0, 5) : "--:--";
}

function initialOf(name?: string | null) {
  return name ? name.trim().charAt(0) || "?" : "?";
}

function weekdayOf(date?: string | null) {
  if (!date) return "";
  return WEEKDAYS[new Date(`${date}T00:00:00`).getDay()] || "";
}

function noActionText(row: BookingVO): string {
  if (row.status === "completed") return "已完成";
  if (row.status === "leave_pending") return "请假待教练审批";
  if (row.status === "cancelled") return "已取消";
  if (row.status === "rejected") return "已被教练拒绝";
  if (row.status === "no_confirm") return "教练未确认";
  if (row.status === "leave") return "已请假";
  return "--";
}

/** 查看教练评语（学生端“课堂评语”页） */
function goComments() {
  router.push("/student/comments");
}

async function fetchBookings() {
  loading.value = true;
  try {
    const params: any = {
      pageNum: pageNum.value,
      pageSize: pageSize.value
    };
    if (queryParams.date) params.date = queryParams.date;
    const res = normalizePageResult(
      await getMyBookingsApi(params),
      pageNum.value,
      pageSize.value
    );
    total.value = res.total;
    // 取消/请假后当前页可能为空：自动回退到有效页
    const fallback = getFallbackPageNum(
      pageNum.value,
      res.list.length,
      res.total,
      pageSize.value
    );
    if (fallback !== null) {
      pageNum.value = fallback;
      return fetchBookings();
    }
    bookingList.value = res.list;
  } catch (e: any) {
    ElMessage.error(e?.message || "获取预约记录失败");
  } finally {
    loading.value = false;
  }
}

function handleSearch() {
  pageNum.value = 1;
  void fetchBookings();
}

function showAllDates() {
  queryParams.date = "";
  pageNum.value = 1;
  void fetchBookings();
}

function handlePageChange(page: number) {
  pageNum.value = page;
  void fetchBookings();
}

function handleSizeChange(size: number) {
  pageSize.value = size;
  pageNum.value = 1;
  void fetchBookings();
}

function goSlots() {
  void router.push("/student/slots");
}

function handleCancel(row: BookingVO) {
  selectedBooking.value = row;
  dialogVisible.value = true;
}

async function confirmCancel() {
  if (!selectedBooking.value) return;
  cancelLoading.value = true;
  try {
    await cancelBookingApi(selectedBooking.value.id);
    ElMessage.success("预约已取消");
    dialogVisible.value = false;
    await fetchBookings();
  } catch (e: any) {
    ElMessage.error(e?.message || "取消失败");
  } finally {
    cancelLoading.value = false;
  }
}

/** 学生请假：仅 confirmed 可发起；原因必填；提前请假自动退课时，当天请假待教练审批 */
async function handleLeave(row: BookingVO) {
  try {
    const result: any = await ElMessageBox.prompt(
      "请填写请假原因（必填）。提前请假将自动取消并退还 1 课时；当天请假需等待教练审批。",
      "申请请假",
      {
        confirmButtonText: "提交申请",
        cancelButtonText: "取消",
        inputType: "textarea",
        inputPlaceholder: "请输入请假原因",
        inputValidator: (value: string) => {
          if (!value || !value.trim()) return "请输入请假原因";
          if (value.trim().length > 500) return "请假原因不能超过 500 个字符";
          return true;
        }
      }
    );
    const reason = String(result?.value || "").trim();
    if (!reason) {
      ElMessage.warning("请输入请假原因");
      return;
    }
    const isAdvance = isDateAfterToday(row.scheduleDate);
    await leaveBookingApi(row.id, reason);
    ElMessage.success(
      isAdvance ? "请假成功，已退还 1 课时" : "请假申请已提交，等待教练审批"
    );
    await fetchBookings();
  } catch (e: any) {
    if (e === "cancel" || e === "close") return;
    ElMessage.error(e?.message || "请假失败");
  }
}

/** 收到 WebSocket 通知后刷新列表（教练确认/拒绝、请假审批结果等） */
function handleNotification() {
  void fetchBookings();
}

onMounted(() => {
  void fetchBookings();
  emitter.on("notification", handleNotification);
});

onBeforeUnmount(() => {
  emitter.off("notification", handleNotification);
});
</script>

<style scoped>
.student-bookings {
  max-width: 1100px;
}

.slot-entry {
  display: flex;
  gap: 12px;
  align-items: center;
  padding: 14px 16px;
  margin-bottom: 14px;
  cursor: pointer;
  background: linear-gradient(135deg, #ecf5ff 0%, #f5f9ff 100%);
  border: 1px solid #c6e2ff;
  border-radius: 12px;
  outline: none;
  transition: all 0.15s ease;
}

.slot-entry:hover,
.slot-entry:focus-visible {
  border-color: #409eff;
  box-shadow: 0 4px 14px rgb(64 158 255 / 14%);
}

.slot-entry__icon {
  display: inline-flex;
  flex: 0 0 44px;
  align-items: center;
  justify-content: center;
  height: 44px;
  color: #409eff;
  background: #fff;
  border-radius: 12px;
  box-shadow: 0 2px 8px rgb(64 158 255 / 16%);
}

.slot-entry__body {
  flex: 1;
  min-width: 0;
}

.slot-entry__title {
  font-size: 15px;
  font-weight: 700;
  color: #303133;
}

.slot-entry__desc {
  margin-top: 3px;
  font-size: 12px;
  line-height: 1.6;
  color: #606266;
}

.slot-entry__arrow {
  flex: 0 0 auto;
  color: #409eff;
}

.booking-list {
  min-height: 160px;
}

.booking-card {
  padding: 14px 16px;
  margin-bottom: 12px;
  background: #fff;
  border: 1px solid #ebeef5;
  border-left: 4px solid #dcdfe6;
  border-radius: 10px;
  transition: box-shadow 0.15s ease;
}

.booking-card:last-child {
  margin-bottom: 0;
}

.booking-card:hover {
  box-shadow: 0 2px 12px rgb(0 0 0 / 5%);
}

.booking-card.status-pending {
  border-left-color: #e6a23c;
}

.booking-card.status-confirmed {
  border-left-color: #409eff;
}

.booking-card.status-completed {
  border-left-color: #67c23a;
}

.booking-card.status-leave_pending {
  border-left-color: #e6a23c;
}

.booking-card.status-rejected,
.booking-card.status-no_confirm {
  border-left-color: #f56c6c;
}

.booking-head {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
  justify-content: space-between;
}

.booking-who {
  display: flex;
  gap: 10px;
  align-items: center;
  min-width: 0;
}

.who-avatar {
  display: inline-flex;
  flex: 0 0 38px;
  align-items: center;
  justify-content: center;
  height: 38px;
  font-size: 15px;
  font-weight: 700;
  color: #409eff;
  background: #ecf5ff;
  border-radius: 50%;
}

.who-info {
  min-width: 0;
}

.who-name {
  font-size: 15px;
  font-weight: 700;
  color: #303133;
}

.who-sub {
  margin-top: 2px;
  font-size: 12px;
  color: #909399;
}

.booking-time {
  display: flex;
  gap: 12px;
  align-items: center;
  padding: 12px 14px;
  margin-top: 10px;
  background: #f8fafc;
  border-radius: 8px;
}

.time-block {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 54px;
}

.time-block.is-end {
  text-align: right;
}

.time-label {
  font-size: 11px;
  color: #a8abb2;
}

.time-value {
  font-size: 18px;
  font-weight: 700;
  color: #303133;
  font-variant-numeric: tabular-nums;
}

.time-line {
  display: flex;
  flex: 1;
  align-items: center;
  min-width: 30px;
}

.time-line__dot {
  width: 6px;
  height: 6px;
  background: #c0c4cc;
  border-radius: 50%;
}

.time-line__bar {
  flex: 1;
  height: 1px;
  background: linear-gradient(90deg, #c0c4cc, #d9ecff, #c0c4cc);
}

.leave-reason {
  padding: 8px 10px;
  margin-top: 10px;
  font-size: 13px;
  line-height: 1.6;
  color: #606266;
  background: #fdf6ec;
  border-radius: 6px;
}

.leave-reason__label {
  font-weight: 600;
  color: #b88230;
}

.leave-reason__time {
  display: block;
  margin-top: 2px;
  font-size: 11px;
  color: #a8abb2;
}

.booking-foot {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
  justify-content: space-between;
  padding-top: 10px;
  margin-top: 10px;
  border-top: 1px dashed #ebeef5;
}

.booking-created {
  font-size: 12px;
  color: #a8abb2;
}

.booking-actions {
  display: flex;
  gap: 8px;
  align-items: center;
}

.no-action {
  font-size: 12px;
  color: #a8abb2;
}

@media (max-width: 768px) {
  .bookings-date {
    width: 100% !important;
  }

  .booking-card {
    padding: 12px;
  }

  .booking-time {
    padding: 10px;
  }

  .booking-actions {
    width: 100%;
  }

  .booking-actions > .el-button {
    width: 100%;
  }
}
</style>
