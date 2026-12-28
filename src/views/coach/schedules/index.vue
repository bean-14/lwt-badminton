<template>
  <div class="p-6">
    <!-- 操作栏 -->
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
          <el-button
            v-if="canManageSchedule"
            type="primary"
            @click="showAddDialog"
          >
            <template #icon><Plus /></template>
            新增排课
          </el-button>
          <el-button @click="handleReset">重置</el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <!-- 排课列表 -->
    <el-card shadow="never">
      <template #header>
        <span class="font-semibold">我的排课</span>
      </template>

      <el-table
        v-loading="loading"
        :data="scheduleList"
        stripe
        empty-text="暂无排课"
      >
        <el-table-column prop="venueName" label="场地" min-width="100" />
        <el-table-column prop="scheduleDate" label="日期" min-width="120" />
        <el-table-column label="时间" min-width="110">
          <template #default="{ row }">
            {{ formatTimeRange(row.startTime, row.endTime) }}
          </template>
        </el-table-column>
        <el-table-column label="已约人数" min-width="90">
          <template #default="{ row }">
            <span class="text-gray-600"
              >已约 {{ row.bookedCount ?? 0 }} 人</span
            >
          </template>
        </el-table-column>
        <el-table-column label="启用状态" min-width="130">
          <template #default="{ row }">
            <div class="flex items-center gap-2">
              <el-switch
                v-if="canManageSchedule"
                :model-value="row.status === 1"
                :loading="togglingId === row.id"
                :disabled="togglingId !== null && togglingId !== row.id"
                @change="
                  (val: boolean | string | number) => handleToggle(row, !!val)
                "
              />
              <el-tag
                v-else
                :type="row.status === 1 ? 'success' : 'info'"
                size="small"
              >
                {{ row.status === 1 ? "启用" : "禁用" }}
              </el-tag>
              <span
                v-if="canManageSchedule"
                class="text-sm"
                :class="row.status === 1 ? 'text-green-600' : 'text-gray-400'"
              >
                {{ row.status === 1 ? "启用" : "禁用" }}
              </span>
            </div>
          </template>
        </el-table-column>
        <el-table-column
          v-if="canManageSchedule"
          label="操作"
          min-width="120"
          fixed="right"
        >
          <template #default="{ row }">
            <el-button type="danger" size="small" @click="handleDelete(row)">
              删除
            </el-button>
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

    <!-- 新增排课对话框 -->
    <el-dialog
      v-model="dialogVisible"
      title="新增排课"
      width="500px"
      :close-on-click-modal="false"
    >
      <el-form
        ref="formRef"
        :model="form"
        :rules="rules"
        label-width="90px"
        size="default"
      >
        <el-form-item label="场地" prop="venueId">
          <el-select
            v-model="form.venueId"
            placeholder="选择场地"
            style="width: 100%"
          >
            <el-option
              v-for="venue in venueList"
              :key="venue.id"
              :label="venue.name"
              :value="venue.id!"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="日期" prop="scheduleDate">
          <el-date-picker
            v-model="form.scheduleDate"
            type="date"
            format="YYYY-MM-DD"
            value-format="YYYY-MM-DD"
            placeholder="选择日期"
            style="width: 100%"
            :disabled-date="d => d < new Date(new Date().toDateString())"
          />
        </el-form-item>
        <el-form-item label="开始时间" prop="startTime">
          <el-time-picker
            v-model="form.startTime"
            format="HH:mm"
            value-format="HH:mm"
            placeholder="选择开始时间"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="结束时间" prop="endTime">
          <el-time-picker
            v-model="form.endTime"
            format="HH:mm"
            value-format="HH:mm"
            placeholder="选择结束时间"
            style="width: 100%"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button
          type="primary"
          :loading="submitLoading"
          @click="handleSubmit"
        >
          保存
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, onMounted, onBeforeUnmount } from "vue";
import { ElMessage, ElMessageBox } from "element-plus";
import { Plus } from "@element-plus/icons-vue";
import {
  addScheduleApi,
  getMySchedulesApi,
  deleteScheduleApi,
  toggleScheduleApi,
  getCoachVenuesApi
} from "@/api/coach";
import { useUserStoreHook } from "@/store/modules/user";
import type { ScheduleVO, Venue } from "@/api/coach";
import type { FormInstance } from "element-plus";
import { formatTimeRange } from "@/utils/date";
import { getFallbackPageNum, normalizePageResult } from "@/utils/pagination";
import { emitter } from "@/utils/mitt";
import { hasPerms } from "@/utils/auth";

defineOptions({ name: "CoachSchedules" });

/** 排课新增/启停/删除需要 coach:schedule:manage；无权限时为只读列表 */
const canManageSchedule = hasPerms("coach:schedule:manage");

const loading = ref(false);
const scheduleList = ref<ScheduleVO[]>([]);
const venueList = ref<Venue[]>([]);
const total = ref(0);
const pageNum = ref(1);
const pageSize = ref(10);
const queryDate = ref("");
const dialogVisible = ref(false);
const submitLoading = ref(false);
const togglingId = ref<number | null>(null);
const formRef = ref<FormInstance>();

const form = reactive({
  venueId: null as number | null,
  scheduleDate: "",
  startTime: "",
  endTime: ""
});

const rules = {
  venueId: [{ required: true, message: "请选择场地", trigger: "change" }],
  scheduleDate: [{ required: true, message: "请选择日期", trigger: "change" }],
  startTime: [{ required: true, message: "请选择开始时间", trigger: "change" }],
  endTime: [{ required: true, message: "请选择结束时间", trigger: "change" }]
};

async function fetchSchedules() {
  loading.value = true;
  try {
    const params: any = {
      pageNum: pageNum.value,
      pageSize: pageSize.value
    };
    if (queryDate.value) params.date = queryDate.value;
    const res = normalizePageResult(
      await getMySchedulesApi(params),
      pageNum.value,
      pageSize.value
    );
    total.value = res.total;
    // 删除后当前页为空自动回退到有效页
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
  } catch (e: any) {
    ElMessage.error(e?.message || "获取排课失败");
  } finally {
    loading.value = false;
  }
}

/** 教练端场地下拉：改调 /coach/venues（仅启用、不分页），不再调用管理员专属接口 */
async function fetchVenues() {
  try {
    venueList.value = await getCoachVenuesApi();
  } catch (e: any) {
    ElMessage.error(e?.message || "获取场地列表失败");
  }
}

function handleSearch() {
  pageNum.value = 1;
  fetchSchedules();
}

function handleReset() {
  queryDate.value = "";
  pageNum.value = 1;
  fetchSchedules();
}

function handlePageChange(page: number) {
  pageNum.value = page;
  fetchSchedules();
}

function handleSizeChange(size: number) {
  pageSize.value = size;
  pageNum.value = 1;
  fetchSchedules();
}

function showAddDialog() {
  form.venueId = null;
  form.scheduleDate = "";
  form.startTime = "";
  form.endTime = "";
  dialogVisible.value = true;
}

async function handleSubmit() {
  if (!formRef.value) return;
  await formRef.value.validate(async valid => {
    if (!valid) return;
    if (form.endTime <= form.startTime) {
      ElMessage.warning("结束时间必须晚于开始时间");
      return;
    }
    submitLoading.value = true;
    try {
      const userStore = useUserStoreHook();
      await addScheduleApi({
        coachId: userStore.userId,
        venueId: form.venueId!,
        scheduleDate: form.scheduleDate,
        startTime: form.startTime,
        endTime: form.endTime
      });
      ElMessage.success("排课成功");
      dialogVisible.value = false;
      // 切到新排课所在日期并回到第一页，确保新排课可见
      queryDate.value = form.scheduleDate;
      pageNum.value = 1;
      fetchSchedules();
    } catch (e: any) {
      ElMessage.error(e?.message || "排课失败");
    } finally {
      submitLoading.value = false;
    }
  });
}

/** 启用/禁用排课：启用时后端会校验同教练/同场地冲突，冲突则提示并回滚开关 */
async function handleToggle(row: ScheduleVO, enable: boolean) {
  if (togglingId.value !== null) return;
  togglingId.value = row.id;
  try {
    await toggleScheduleApi(row.id, enable);
    row.status = enable ? 1 : 0;
    ElMessage.success(enable ? "已启用该排课" : "已禁用该排课");
  } catch (e: any) {
    ElMessage.error(e?.message || "操作失败");
  } finally {
    togglingId.value = null;
  }
}

async function handleDelete(row: ScheduleVO) {
  try {
    await ElMessageBox.confirm(
      "确定删除该排课？已有有效预约（待确认/已确认/请假待审批）的时段无法删除。",
      "提示",
      {
        type: "warning",
        confirmButtonText: "删除",
        cancelButtonText: "取消"
      }
    );
  } catch {
    return;
  }
  try {
    await deleteScheduleApi(row.id);
    ElMessage.success("已删除");
    fetchSchedules();
  } catch (e: any) {
    if (e?.message) ElMessage.error(e.message);
  }
}

/** 收到 WebSocket 通知后刷新排课（新预约会改变已约人数） */
function handleNotification() {
  fetchSchedules();
}

onMounted(() => {
  fetchVenues();
  fetchSchedules();
  emitter.on("notification", handleNotification);
});

onBeforeUnmount(() => {
  emitter.off("notification", handleNotification);
});
</script>
