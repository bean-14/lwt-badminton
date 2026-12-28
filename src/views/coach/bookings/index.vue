<template>
  <div class="p-6">
    <!-- 筛选栏 -->
    <el-card shadow="never" class="mb-4">
      <el-form :inline="true" size="default">
        <el-form-item label="日期">
          <el-date-picker
            v-model="queryDate"
            type="date"
            format="YYYY-MM-DD"
            value-format="YYYY-MM-DD"
            placeholder="全部日期"
            clearable
            @change="handleSearch"
          />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="fetchBookings">刷新</el-button>
          <el-button @click="handleReset">重置</el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <!-- 预约列表 -->
    <el-card shadow="never">
      <template #header>
        <span class="font-semibold">学生预约</span>
      </template>

      <el-table
        v-loading="loading"
        :data="bookingList"
        stripe
        empty-text="暂无预约"
      >
        <el-table-column prop="studentName" label="学生" min-width="100" />
        <el-table-column prop="venueName" label="场地" min-width="100" />
        <el-table-column prop="scheduleDate" label="日期" min-width="120" />
        <el-table-column label="时间" min-width="110">
          <template #default="{ row }">
            {{ formatTimeRange(row.startTime, row.endTime) }}
          </template>
        </el-table-column>
        <el-table-column label="状态" min-width="110">
          <template #default="{ row }">
            <el-tag :type="getBookingStatus(row.status).type" size="small">
              {{ getBookingStatus(row.status).label }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="请假信息" min-width="180">
          <template #default="{ row }">
            <div v-if="row.leaveReason || row.leaveTime" class="text-sm">
              <div v-if="row.leaveReason" class="text-gray-700 break-all">
                原因：{{ row.leaveReason }}
              </div>
              <div v-if="row.leaveTime" class="text-xs text-gray-400 mt-1">
                申请时间：{{ formatDateTime(row.leaveTime) }}
              </div>
            </div>
            <span v-else class="text-gray-400">--</span>
          </template>
        </el-table-column>
        <el-table-column label="预约时间" min-width="160">
          <template #default="{ row }">
            {{ formatDateTime(row.createTime) }}
          </template>
        </el-table-column>
        <el-table-column label="操作" min-width="170" fixed="right">
          <template #default="{ row }">
            <template v-if="row.status === 'pending'">
              <el-button
                v-if="canConfirmBooking"
                type="success"
                size="small"
                @click="handleConfirm(row)"
              >
                确认预约
              </el-button>
              <el-button
                v-if="canRejectBooking"
                type="danger"
                size="small"
                @click="handleReject(row)"
              >
                拒绝
              </el-button>
            </template>
            <template v-else-if="row.status === 'leave_pending'">
              <el-button
                v-if="canHandleLeave"
                type="success"
                size="small"
                @click="handleLeave(row, 'approve')"
              >
                同意请假
              </el-button>
              <el-button
                v-if="canHandleLeave"
                type="danger"
                size="small"
                @click="handleLeave(row, 'reject')"
              >
                拒绝
              </el-button>
            </template>
            <span v-if="!hasRowActions(row)" class="text-gray-400 text-sm">
              --
            </span>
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
import { ElMessage, ElMessageBox } from "element-plus";
import {
  getCoachBookingsApi,
  confirmBookingApi,
  rejectBookingApi,
  handleLeaveApi
} from "@/api/coach";
import type { BookingVO } from "@/api/coach";
import { getBookingStatus } from "@/utils/bookingStatus";
import { formatDateTime, formatTimeRange } from "@/utils/date";
import { getFallbackPageNum, normalizePageResult } from "@/utils/pagination";
import { emitter } from "@/utils/mitt";
import { hasPerms } from "@/utils/auth";

defineOptions({ name: "CoachBookings" });

/** 操作权限：确认/拒绝预约、处理请假各自独立（静态角色权限码） */
const canConfirmBooking = hasPerms("coach:booking:confirm");
const canRejectBooking = hasPerms("coach:booking:reject");
const canHandleLeave = hasPerms("coach:leave:handle");

/** 当前行是否有可执行操作（无权限时展示 -- 占位） */
function hasRowActions(row: BookingVO): boolean {
  if (row.status === "pending") return canConfirmBooking || canRejectBooking;
  if (row.status === "leave_pending") return canHandleLeave;
  return false;
}

const loading = ref(false);
const bookingList = ref<BookingVO[]>([]);
const total = ref(0);
const pageNum = ref(1);
const pageSize = ref(10);
const queryDate = ref("");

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
  fetchBookings();
}

function handleReset() {
  queryDate.value = "";
  pageNum.value = 1;
  fetchBookings();
}

function handlePageChange(page: number) {
  pageNum.value = page;
  fetchBookings();
}

function handleSizeChange(size: number) {
  pageSize.value = size;
  pageNum.value = 1;
  fetchBookings();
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
    fetchBookings();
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
    fetchBookings();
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
    fetchBookings();
  } catch (e: any) {
    ElMessage.error(e?.message || "处理失败");
  }
}

/** 收到 WebSocket 通知后刷新列表（新预约/请假申请/学生取消等） */
function handleNotification() {
  fetchBookings();
}

onMounted(() => {
  fetchBookings();
  emitter.on("notification", handleNotification);
});

onBeforeUnmount(() => {
  emitter.off("notification", handleNotification);
});
</script>
