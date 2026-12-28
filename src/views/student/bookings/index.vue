<template>
  <div class="p-6">
    <!-- 筛选栏 -->
    <el-card shadow="never" class="mb-4">
      <el-form :inline="true" :model="queryParams" size="default">
        <el-form-item label="日期">
          <el-date-picker
            v-model="queryParams.date"
            type="date"
            format="YYYY-MM-DD"
            value-format="YYYY-MM-DD"
            placeholder="全部日期"
            clearable
          />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="handleSearch">查询</el-button>
          <el-button @click="handleReset">重置</el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <!-- 预约列表 -->
    <el-card shadow="never">
      <template #header>
        <span class="font-semibold">我的预约</span>
      </template>

      <el-table
        v-loading="loading"
        :data="bookingList"
        stripe
        empty-text="暂无预约记录"
      >
        <el-table-column prop="coachName" label="教练" min-width="100" />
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
        <el-table-column label="操作" min-width="140" fixed="right">
          <template #default="{ row }">
            <el-button
              v-if="row.status === 'pending' && canCancelBooking"
              type="danger"
              size="small"
              @click="handleCancel(row)"
            >
              取消预约
            </el-button>
            <el-button
              v-else-if="row.status === 'confirmed' && canLeaveBooking"
              type="warning"
              size="small"
              @click="handleLeave(row)"
            >
              请假
            </el-button>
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
        <el-button @click="dialogVisible = false">返回</el-button>
        <el-button
          type="danger"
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
import { ref, reactive, onMounted, onBeforeUnmount } from "vue";
import { ElMessage, ElMessageBox } from "element-plus";
import { WarningFilled } from "@element-plus/icons-vue";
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

/** 操作权限：取消预约 / 请假各自独立（静态角色权限码） */
const canCancelBooking = hasPerms("student:booking:cancel");
const canLeaveBooking = hasPerms("student:booking:leave");

/** 当前行是否有可执行操作（无权限时展示 -- 占位） */
function hasRowActions(row: BookingVO): boolean {
  return (
    (row.status === "pending" && canCancelBooking) ||
    (row.status === "confirmed" && canLeaveBooking)
  );
}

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
  fetchBookings();
}

function handleReset() {
  queryParams.date = "";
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
    fetchBookings();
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
    // 提前请假：后端自动取消并退课时；当天请假：进入 leave_pending 待教练审批
    const isAdvance = isDateAfterToday(row.scheduleDate);
    await leaveBookingApi(row.id, reason);
    ElMessage.success(
      isAdvance ? "请假成功，已退还 1 课时" : "请假申请已提交，等待教练审批"
    );
    fetchBookings();
  } catch (e: any) {
    // ElMessageBox 取消（"cancel"）或关闭（"close"）不提示错误
    if (e === "cancel" || e === "close") return;
    ElMessage.error(e?.message || "请假失败");
  }
}

/** 收到 WebSocket 通知后刷新列表（教练确认/拒绝、请假审批结果等） */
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
