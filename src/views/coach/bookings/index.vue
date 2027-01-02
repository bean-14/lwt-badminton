<template>
  <div class="p-6 coach-bookings">
    <!-- 日期筛选 -->
    <el-card shadow="never" class="mb-4">
      <div class="flex flex-wrap items-center gap-2">
        <el-date-picker
          v-model="queryDate"
          class="coach-date"
          type="date"
          format="YYYY-MM-DD"
          value-format="YYYY-MM-DD"
          placeholder="全部日期"
          clearable
          @change="handleSearch"
        />
        <el-button round :loading="loading" @click="fetchBookings">
          <template #icon><Refresh /></template>
          刷新
        </el-button>
        <el-button round @click="handleReset">重置</el-button>
        <span class="text-xs text-gray-400">
          待确认/请假待审批可直接处理；处理结果会实时通知学生
        </span>
      </div>
    </el-card>

    <!-- 学生预约卡片（仿小程序“预约”页） -->
    <el-card shadow="never">
      <template #header>
        <div class="flex flex-wrap items-center justify-between gap-2">
          <div class="flex flex-wrap items-center gap-2">
            <span class="font-semibold">学生预约</span>
            <span class="text-xs text-gray-400">
              接收预约会扣学生 1 课时；拒绝/请假按提示处理
            </span>
          </div>
          <span class="text-sm text-gray-500">
            共 <b class="text-gray-800">{{ total }}</b> 条
          </span>
        </div>
      </template>

      <div v-loading="loading" class="coach-booking-list">
        <el-empty
          v-if="!loading && bookingList.length === 0"
          description="暂无预约"
          :image-size="96"
        >
          <div class="text-xs text-gray-400">
            学生预约你的排课后会显示在这里
          </div>
        </el-empty>

        <div
          v-for="row in bookingList"
          :key="row.id"
          class="coach-booking-card"
          :class="`status-${row.status}`"
        >
          <div class="cb-head">
            <div class="cb-student">
              <span class="cb-avatar">{{ initialOf(row.studentName) }}</span>
              <div class="cb-who">
                <div class="cb-name">{{ row.studentName }}</div>
                <div class="cb-sub">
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

          <div class="cb-time">
            <span class="cb-time__clock">
              <el-icon><Clock /></el-icon>
              {{ shortTime(row.startTime) }} - {{ shortTime(row.endTime) }}
            </span>
            <span class="cb-time__venue">
              <el-icon><Location /></el-icon>
              {{ row.venueName }}
            </span>
          </div>

          <div v-if="row.leaveReason || row.leaveTime" class="cb-leave">
            <span class="cb-leave__label">请假：</span>
            <span>{{ row.leaveReason || "已提交请假申请" }}</span>
            <span v-if="row.leaveTime" class="cb-leave__time">
              申请时间：{{ formatDateTime(row.leaveTime) }}
            </span>
          </div>

          <!-- 已完成课程：课后评语（已写显示内容，待写提示撰写；具体写入走弹窗） -->
          <div
            v-if="row.status === 'completed'"
            class="cb-comment"
            :class="row.commentId ? 'is-done' : 'is-pending'"
          >
            <template v-if="row.commentId">
              <div class="cb-comment__top">
                <span class="cb-comment__label">
                  <el-icon><ChatDotRound /></el-icon>
                  教练评语
                </span>
                <span v-if="row.commentRating" class="cb-comment__rating">
                  <el-icon
                    v-for="n in 5"
                    :key="n"
                    class="cb-comment__star"
                    :class="{ 'is-on': n <= row.commentRating }"
                  >
                    <StarFilled v-if="n <= row.commentRating" />
                    <Star v-else />
                  </el-icon>
                  {{ row.commentRating }}.0
                </span>
                <span v-else class="cb-comment__none">未评分</span>
                <span
                  v-for="tag in row.commentTags || []"
                  :key="tag"
                  class="cb-comment__tag"
                >
                  {{ tag }}
                </span>
              </div>
              <div class="cb-comment__content">{{ row.commentContent }}</div>
              <div v-if="row.commentTime" class="cb-comment__time">
                评语时间：{{ formatDateTime(row.commentTime) }}
              </div>
            </template>
            <div v-else class="cb-comment__empty">
              <el-icon><EditPen /></el-icon>
              <span>还没有写评语，课后为学生记录一句鼓励与建议吧</span>
            </div>
          </div>

          <div class="cb-foot">
            <span class="cb-created">
              预约时间：{{ formatDateTime(row.createTime) }}
            </span>
            <div class="cb-actions">
              <template v-if="row.status === 'pending'">
                <el-button
                  v-if="canRejectBooking"
                  type="danger"
                  plain
                  round
                  size="small"
                  @click="handleReject(row)"
                >
                  拒绝
                </el-button>
                <el-button
                  v-if="canConfirmBooking"
                  type="success"
                  round
                  size="small"
                  @click="handleConfirm(row)"
                >
                  接收预约
                </el-button>
              </template>
              <template v-else-if="row.status === 'leave_pending'">
                <template v-if="canHandleLeave">
                  <el-button
                    type="danger"
                    plain
                    round
                    size="small"
                    @click="handleLeave(row, 'reject')"
                  >
                    拒绝请假
                  </el-button>
                  <el-button
                    type="success"
                    round
                    size="small"
                    @click="handleLeave(row, 'approve')"
                  >
                    同意请假
                  </el-button>
                </template>
                <span v-else class="no-action">等待处理</span>
              </template>
              <template v-else-if="row.status === 'completed'">
                <el-button
                  v-if="canWriteComment"
                  :type="row.commentId ? 'default' : 'primary'"
                  round
                  size="small"
                  :icon="EditPen"
                  class="cb-comment-btn"
                  @click="openComment(row)"
                >
                  {{ row.commentId ? "修改评语" : "写评语" }}
                </el-button>
                <span v-else class="no-action">已完成</span>
              </template>
              <span v-else class="no-action">{{ noActionText(row) }}</span>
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

    <!-- 撰写 / 修改课后评语（与“课堂评语”页共用同一个编辑器） -->
    <CommentEditorDialog
      v-model="commentDialogVisible"
      :target="commentTarget"
      @saved="handleCommentSaved"
    />
  </div>
</template>

<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref } from "vue";
import { ElMessage, ElMessageBox } from "element-plus";
import {
  ChatDotRound,
  Clock,
  EditPen,
  Location,
  Refresh,
  Star,
  StarFilled
} from "@element-plus/icons-vue";
import {
  getCoachBookingsApi,
  confirmBookingApi,
  rejectBookingApi,
  handleLeaveApi
} from "@/api/coach";
import type { BookingVO } from "@/api/coach";
import { getBookingStatus } from "@/utils/bookingStatus";
import { formatDateTime } from "@/utils/date";
import { getFallbackPageNum, normalizePageResult } from "@/utils/pagination";
import { emitter } from "@/utils/mitt";
import { hasPerms } from "@/utils/auth";
import CommentEditorDialog from "@/views/coach/comments/components/CommentEditorDialog.vue";
import type { CommentEditorTarget } from "@/views/coach/comments/components/CommentEditorDialog.vue";

defineOptions({ name: "CoachBookings" });

/** 操作权限：确认/拒绝预约、处理请假各自独立（静态角色权限码） */
const canConfirmBooking = hasPerms("coach:booking:confirm");
const canRejectBooking = hasPerms("coach:booking:reject");
const canHandleLeave = hasPerms("coach:leave:handle");
const canWriteComment = hasPerms("coach:comment:manage");
const WEEKDAYS = ["周日", "周一", "周二", "周三", "周四", "周五", "周六"];

const loading = ref(false);
const bookingList = ref<BookingVO[]>([]);
const total = ref(0);
const pageNum = ref(1);
const pageSize = ref(10);
const queryDate = ref("");
const commentDialogVisible = ref(false);
const commentTarget = ref<CommentEditorTarget | null>(null);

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
  if (row.status === "cancelled") return "已取消";
  if (row.status === "rejected") return "已拒绝";
  if (row.status === "no_confirm") return "未确认";
  if (row.status === "leave") return "已请假";
  return "--";
}

async function fetchBookings() {
  loading.value = true;
  try {
    const params: any = {
      pageNum: pageNum.value,
      pageSize: pageSize.value
    };
    if (queryDate.value) params.date = queryDate.value;
    const res = normalizePageResult(
      await getCoachBookingsApi(params),
      pageNum.value,
      pageSize.value
    );
    total.value = res.total;
    // 处理预约后当前页可能为空，自动回退到有效页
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
    ElMessage.error(e?.message || "获取预约列表失败");
  } finally {
    loading.value = false;
  }
}

function handleSearch() {
  pageNum.value = 1;
  void fetchBookings();
}

function handleReset() {
  queryDate.value = "";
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

/** 确认预约（pending → confirmed，并扣除学生 1 课时） */
async function handleConfirm(row: BookingVO) {
  try {
    await ElMessageBox.confirm(
      `确认接收学生 ${row.studentName} 的预约？确认后将扣除 1 课时。`,
      "确认预约",
      {
        type: "warning",
        confirmButtonText: "确认预约",
        cancelButtonText: "返回"
      }
    );
  } catch {
    return;
  }
  try {
    await confirmBookingApi(row.id);
    ElMessage.success("已确认预约，课时已扣除");
    await fetchBookings();
  } catch (e: any) {
    ElMessage.error(e?.message || "确认失败");
  }
}

/** 拒绝预约（仅 pending 可拒绝） */
async function handleReject(row: BookingVO) {
  try {
    await ElMessageBox.confirm(
      `确定拒绝学生 ${row.studentName} 的预约吗？拒绝后该预约不可恢复。`,
      "拒绝预约",
      {
        type: "warning",
        confirmButtonText: "拒绝预约",
        cancelButtonText: "返回"
      }
    );
  } catch {
    return;
  }
  try {
    await rejectBookingApi(row.id);
    ElMessage.success("已拒绝该预约");
    await fetchBookings();
  } catch (e: any) {
    ElMessage.error(e?.message || "拒绝失败");
  }
}

/** 处理学生请假申请：approve=同意并退还 1 课时；reject=拒绝（恢复为已确认） */
async function handleLeave(row: BookingVO, action: "approve" | "reject") {
  const approved = action === "approve";
  try {
    await ElMessageBox.confirm(
      approved
        ? `同意学生 ${row.studentName} 的请假申请？同意后将取消该预约并退还 1 课时。`
        : `拒绝学生 ${row.studentName} 的请假申请？拒绝后预约恢复为已确认，课时不退。`,
      approved ? "同意请假" : "拒绝请假",
      {
        type: "warning",
        confirmButtonText: approved ? "同意请假" : "拒绝请假",
        cancelButtonText: "返回"
      }
    );
  } catch {
    return;
  }
  try {
    await handleLeaveApi(row.id, action);
    ElMessage.success(
      approved ? "已同意请假，已退还 1 课时" : "已拒绝请假，预约恢复为已确认"
    );
    await fetchBookings();
  } catch (e: any) {
    ElMessage.error(e?.message || "处理失败");
  }
}

/** 收到 WebSocket 通知后刷新列表（新预约/请假申请/学生取消等） */
function handleNotification() {
  void fetchBookings();
}

/** 打开评语编辑器：把预约行 + 已附带的评语字段转成编辑器 target */
function openComment(row: BookingVO) {
  commentTarget.value = {
    bookingId: row.id,
    studentName: row.studentName,
    scheduleDate: row.scheduleDate,
    startTime: row.startTime,
    endTime: row.endTime,
    venueName: row.venueName,
    comment: row.commentId
      ? {
          id: row.commentId,
          bookingId: row.id,
          coachId: row.coachId,
          coachName: row.coachName,
          studentId: row.studentId,
          studentName: row.studentName,
          venueName: row.venueName,
          scheduleDate: row.scheduleDate,
          startTime: row.startTime,
          endTime: row.endTime,
          rating: row.commentRating ?? null,
          content: row.commentContent || "",
          tags: row.commentTags || [],
          updateTime: row.commentTime ?? null
        }
      : null
  };
  commentDialogVisible.value = true;
}

async function handleCommentSaved() {
  await fetchBookings();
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
.coach-bookings {
  max-width: 1100px;
}

.coach-booking-list {
  min-height: 160px;
}

.coach-booking-card {
  padding: 14px 16px;
  margin-bottom: 12px;
  background: #fff;
  border: 1px solid #ebeef5;
  border-left: 4px solid #dcdfe6;
  border-radius: 10px;
  transition: box-shadow 0.15s ease;
}

.coach-booking-card:last-child {
  margin-bottom: 0;
}

.coach-booking-card:hover {
  box-shadow: 0 2px 12px rgb(0 0 0 / 5%);
}

.coach-booking-card.status-pending {
  border-left-color: #e6a23c;
}

.coach-booking-card.status-confirmed {
  border-left-color: #409eff;
}

.coach-booking-card.status-completed {
  border-left-color: #67c23a;
}

.coach-booking-card.status-leave_pending {
  border-left-color: #e6a23c;
}

.coach-booking-card.status-rejected,
.coach-booking-card.status-no_confirm {
  border-left-color: #f56c6c;
}

.cb-head {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
  justify-content: space-between;
}

.cb-student {
  display: flex;
  gap: 10px;
  align-items: center;
  min-width: 0;
}

.cb-avatar {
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

.cb-who {
  min-width: 0;
}

.cb-name {
  font-size: 15px;
  font-weight: 700;
  color: #303133;
}

.cb-sub {
  margin-top: 2px;
  font-size: 12px;
  color: #909399;
}

.cb-time {
  display: flex;
  flex-wrap: wrap;
  gap: 6px 16px;
  padding: 9px 12px;
  margin-top: 10px;
  font-size: 13px;
  color: #606266;
  background: #f8fafc;
  border-radius: 8px;
}

.cb-time__clock,
.cb-time__venue {
  display: inline-flex;
  gap: 4px;
  align-items: center;
}

.cb-time__clock {
  font-weight: 600;
  color: #303133;
}

.cb-leave {
  padding: 8px 10px;
  margin-top: 10px;
  font-size: 13px;
  line-height: 1.6;
  color: #606266;
  background: #fdf6ec;
  border-radius: 6px;
}

.cb-leave__label {
  font-weight: 600;
  color: #b88230;
}

.cb-leave__time {
  display: block;
  margin-top: 2px;
  font-size: 11px;
  color: #a8abb2;
}

/* 课后评语块（已完成卡片内；浅/深主题用 --ai-* 变量） */
.cb-comment {
  padding: 8px 10px;
  margin-top: 9px;
  border: 1px solid var(--ai-border, rgb(15 23 42 / 9%));
  border-radius: 9px;
}

.cb-comment.is-done {
  background: rgb(16 185 129 / 6%);
  border-color: rgb(16 185 129 / 20%);
}

.cb-comment.is-pending {
  background: rgb(245 158 11 / 5%);
  border-color: rgb(245 158 11 / 24%);
  border-style: dashed;
}

.cb-comment__top {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 8px;
  align-items: center;
  margin-bottom: 3px;
}

.cb-comment__label {
  display: inline-flex;
  gap: 3px;
  align-items: center;
  font-size: 11px;
  font-weight: 600;
  color: var(--ai-text-2, #475569);
}

.cb-comment__label .el-icon {
  color: var(--ai-blue, #3b9eff);
}

.cb-comment__rating {
  display: inline-flex;
  gap: 1px;
  align-items: center;
  font-size: 11px;
  font-weight: 700;
  color: #d97706;
  font-variant-numeric: tabular-nums;
}

.cb-comment__star {
  font-size: 12px;
  color: #cbd5e1;
}

html.dark .cb-comment__star {
  color: #475569;
}

.cb-comment__star.is-on {
  color: #f59e0b;
}

html.dark .cb-comment__star.is-on {
  color: #f59e0b;
}

.cb-comment__none {
  font-size: 10.5px;
  color: var(--ai-text-4, #94a3b8);
}

.cb-comment__tag {
  padding: 0 6px;
  font-size: 10px;
  line-height: 17px;
  color: var(--ai-blue, #3b9eff);
  background: rgb(59 158 255 / 9%);
  border: 1px solid rgb(59 158 255 / 18%);
  border-radius: 999px;
}

.cb-comment__content {
  font-size: 12.5px;
  line-height: 1.75;
  color: var(--ai-text-2, #475569);
  white-space: pre-wrap;
  word-break: break-word;
}

.cb-comment__time {
  margin-top: 3px;
  font-size: 10px;
  color: var(--ai-text-4, #94a3b8);
}

.cb-comment__empty {
  display: flex;
  gap: 5px;
  align-items: center;
  font-size: 11.5px;
  color: var(--ai-text-3, #64748b);
}

.cb-comment__empty .el-icon {
  color: #d97706;
}

.cb-foot {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
  justify-content: space-between;
  padding-top: 10px;
  margin-top: 10px;
  border-top: 1px dashed #ebeef5;
}

.cb-created {
  font-size: 12px;
  color: #a8abb2;
}

.cb-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
}

.no-action {
  font-size: 12px;
  color: #a8abb2;
}

@media (max-width: 768px) {
  .coach-date {
    width: 100% !important;
  }

  .coach-booking-card {
    padding: 12px;
  }

  .cb-actions {
    width: 100%;
  }

  .cb-actions > .el-button {
    flex: 1;
  }
}
</style>
