<template>
  <div class="p-6 coach-schedules">
    <!-- 顶部：日期筛选 + 新增排课（仿小程序“排课”页） -->
    <el-card shadow="never" class="mb-4">
      <div class="sched-toolbar">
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
          <el-button round :loading="loading" @click="refresh">
            <template #icon><Refresh /></template>
            刷新
          </el-button>
          <el-button v-if="queryDate" round @click="handleReset"
            >重置</el-button
          >
        </div>
        <div v-if="canManageSchedule" class="flex flex-wrap items-center gap-2">
          <el-button round @click="openBatchDialog">
            <template #icon><Calendar /></template>
            重复添加
          </el-button>
          <el-button
            :type="showAddForm ? 'info' : 'primary'"
            round
            @click="toggleAddForm"
          >
            <template #icon><Plus /></template>
            {{ showAddForm ? "收起" : "新增排课" }}
          </el-button>
        </div>
      </div>

      <!-- 新增排课表单（卡片内联，仿小程序） -->
      <transition name="el-fade-in">
        <div v-if="showAddForm && canManageSchedule" class="add-form">
          <el-form
            ref="formRef"
            :model="form"
            :rules="rules"
            label-position="top"
            @submit.prevent="handleSubmit"
          >
            <div class="add-form__grid">
              <el-form-item label="日期" prop="scheduleDate">
                <el-date-picker
                  v-model="form.scheduleDate"
                  type="date"
                  format="YYYY-MM-DD"
                  value-format="YYYY-MM-DD"
                  placeholder="选择日期"
                  style="width: 100%"
                  :disabled-date="disabledDate"
                />
              </el-form-item>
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
              <el-form-item label="开始时间" prop="startTime">
                <el-time-picker
                  v-model="form.startTime"
                  format="HH:mm"
                  value-format="HH:mm"
                  placeholder="开始"
                  style="width: 100%"
                />
              </el-form-item>
              <el-form-item label="结束时间" prop="endTime">
                <el-time-picker
                  v-model="form.endTime"
                  format="HH:mm"
                  value-format="HH:mm"
                  placeholder="结束"
                  style="width: 100%"
                />
              </el-form-item>
            </div>
            <div class="add-form__actions">
              <span class="text-xs text-gray-400">
                添加后学生即可在“可预约时段”看到并预约；启用状态下同一教练/场地不可时间冲突
              </span>
              <div class="flex gap-2">
                <el-button round @click="showAddForm = false">取消</el-button>
                <el-button
                  type="primary"
                  round
                  :loading="submitLoading"
                  @click="handleSubmit"
                >
                  添加排课
                </el-button>
              </div>
            </div>
          </el-form>
        </div>
      </transition>
    </el-card>

    <!-- 我的排课卡片 -->
    <el-card shadow="never">
      <template #header>
        <div class="flex flex-wrap items-center justify-between gap-2">
          <div class="flex flex-wrap items-center gap-2">
            <span class="font-semibold">我的排课</span>
            <span class="text-xs text-gray-400">
              启用开关控制学生是否可预约 · 已约人数随预约变化 ·
              支持一键重复添加一天 / 一周 / 一个月
            </span>
          </div>
          <span class="text-sm text-gray-500">
            共 <b class="text-gray-800">{{ total }}</b> 个排课
          </span>
        </div>
      </template>

      <div v-loading="loading" class="sched-body">
        <el-empty
          v-if="!loading && scheduleList.length === 0"
          description="暂无排课"
          :image-size="96"
        >
          <div class="text-xs text-gray-400">
            点击右上角“新增排课”添加你的可预约时段
          </div>
        </el-empty>

        <div
          v-for="row in scheduleList"
          :key="row.id"
          class="coach-schedule-card"
          :class="{ 'is-off': row.status !== 1 }"
        >
          <div class="sched-date">
            <span class="sched-date__day">{{ dayOf(row.scheduleDate) }}</span>
            <span class="sched-date__month">
              {{ monthOf(row.scheduleDate) }}月 ·
              {{ weekdayOf(row.scheduleDate) }}
            </span>
          </div>
          <div class="sched-main">
            <div class="sched-time">
              <span class="time-start">{{ shortTime(row.startTime) }}</span>
              <span class="time-sep">—</span>
              <span class="time-end">{{ shortTime(row.endTime) }}</span>
            </div>
            <div class="sched-meta">
              <span class="meta-item">
                <el-icon><Location /></el-icon>
                {{ row.venueName }}
              </span>
              <span class="meta-item">
                <el-icon><User /></el-icon>
                已约 {{ row.bookedCount || 0 }} 人
              </span>
              <el-tag
                :type="row.status === 1 ? 'success' : 'info'"
                size="small"
                effect="light"
                round
              >
                {{ row.status === 1 ? "启用中 · 可预约" : "已禁用" }}
              </el-tag>
            </div>
            <!-- 查看课程报名学生：悬浮看前 5 位（>5 省略），点击进详情页看全部 -->
            <div class="sched-enroll">
              <ScheduleEnrollPreview :schedule="row" />
            </div>
          </div>
          <div class="sched-actions">
            <template v-if="canManageSchedule">
              <el-switch
                :model-value="row.status === 1"
                :loading="togglingId === row.id"
                inline-prompt
                active-text="启用"
                inactive-text="禁用"
                @change="
                  (val: boolean | string | number) => handleToggle(row, !!val)
                "
              />
              <el-button
                type="danger"
                plain
                round
                size="small"
                :loading="deletingId === row.id"
                @click="handleDelete(row)"
              >
                <template #icon><Delete /></template>
                删除
              </el-button>
            </template>
            <span v-else class="text-gray-400 text-sm">只读</span>
          </div>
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

    <!-- 重复添加时段：设定 20:00–22:00 等模板，一键铺到一天 / 一周 / 一个月 -->
    <BatchAddDialog
      v-model="showBatchDialog"
      :venues="venueList"
      @success="handleBatchSuccess"
    />
  </div>
</template>

<script setup lang="ts">
import { onBeforeUnmount, onMounted, reactive, ref } from "vue";
import { ElMessage, ElMessageBox } from "element-plus";
import {
  Calendar,
  Delete,
  Location,
  Plus,
  Refresh,
  User
} from "@element-plus/icons-vue";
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
import { getFallbackPageNum, normalizePageResult } from "@/utils/pagination";
import { emitter } from "@/utils/mitt";
import { hasPerms } from "@/utils/auth";
import ScheduleEnrollPreview from "@/components/ScheduleEnrollPreview/index.vue";
import BatchAddDialog from "./components/BatchAddDialog.vue";

defineOptions({ name: "CoachSchedules" });

/** 排课新增/启停/删除需要 coach:schedule:manage；无权限时为只读列表 */
const canManageSchedule = hasPerms("coach:schedule:manage");
const WEEKDAYS = ["周日", "周一", "周二", "周三", "周四", "周五", "周六"];

const loading = ref(false);
const scheduleList = ref<ScheduleVO[]>([]);
const venueList = ref<Venue[]>([]);
const total = ref(0);
const pageNum = ref(1);
const pageSize = ref(10);
const queryDate = ref("");
const showAddForm = ref(false);
const showBatchDialog = ref(false);
const submitLoading = ref(false);
const togglingId = ref<number | null>(null);
const deletingId = ref<number | null>(null);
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

function shortTime(v?: string | null) {
  return v ? String(v).slice(0, 5) : "--:--";
}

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

function disabledDate(time: Date) {
  return time < new Date(new Date().toDateString());
}

function openBatchDialog() {
  showAddForm.value = false;
  showBatchDialog.value = true;
}

/** 重复添加成功（弹窗内展示结果）：回到第一页、清空日期筛选并刷新排课列表 */
async function handleBatchSuccess() {
  queryDate.value = "";
  pageNum.value = 1;
  await fetchSchedules();
}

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

/** 教练端场地下拉：/coach/venues（仅启用、不分页） */
async function fetchVenues() {
  try {
    venueList.value = await getCoachVenuesApi();
  } catch (e: any) {
    ElMessage.error(e?.message || "获取场地列表失败");
  }
}

function handleSearch() {
  pageNum.value = 1;
  void fetchSchedules();
}

function handleReset() {
  queryDate.value = "";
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

function toggleAddForm() {
  showAddForm.value = !showAddForm.value;
  if (showAddForm.value) {
    form.venueId = null;
    form.scheduleDate = "";
    form.startTime = "";
    form.endTime = "";
    formRef.value?.clearValidate();
  }
}

async function handleSubmit() {
  if (!formRef.value || submitLoading.value) return;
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
      showAddForm.value = false;
      queryDate.value = form.scheduleDate;
      pageNum.value = 1;
      await fetchSchedules();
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
  deletingId.value = row.id;
  try {
    await deleteScheduleApi(row.id);
    ElMessage.success("已删除");
    await fetchSchedules();
  } catch (e: any) {
    if (e?.message) ElMessage.error(e.message);
  } finally {
    deletingId.value = null;
  }
}

/** 收到 WebSocket 通知后刷新排课（新预约会改变已约人数） */
function handleNotification() {
  void fetchSchedules();
}

onMounted(() => {
  void fetchVenues();
  void fetchSchedules();
  emitter.on("notification", handleNotification);
});

onBeforeUnmount(() => {
  emitter.off("notification", handleNotification);
});
</script>

<style scoped>
.coach-schedules {
  max-width: 1150px;
}

.sched-toolbar {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
  justify-content: space-between;
}

.add-form {
  padding-top: 14px;
  margin-top: 14px;
  border-top: 1px dashed #ebeef5;
}

.add-form__grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 10px 14px;
}

.add-form__actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
  justify-content: space-between;
  margin-top: 2px;
}

.sched-body {
  min-height: 160px;
}

.coach-schedule-card {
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

.coach-schedule-card:last-child {
  margin-bottom: 0;
}

.coach-schedule-card:hover {
  border-color: #c6e2ff;
  box-shadow: 0 2px 12px rgb(0 0 0 / 5%);
}

.coach-schedule-card.is-off {
  background: #fafafa;
}

.sched-date {
  display: flex;
  flex: 0 0 68px;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 6px 4px;
  color: #409eff;
  background: #ecf5ff;
  border-radius: 10px;
}

.sched-date__day {
  font-size: 22px;
  font-weight: 700;
  line-height: 1.15;
}

.sched-date__month {
  font-size: 11px;
  color: #6aa9f5;
  white-space: nowrap;
}

.sched-main {
  flex: 1;
  min-width: 220px;
}

.sched-time {
  display: flex;
  gap: 4px;
  align-items: baseline;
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

.sched-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 6px 14px;
  align-items: center;
  margin-top: 6px;
  font-size: 12px;
  color: #606266;
}

.sched-enroll {
  margin-top: 8px;
}

.meta-item {
  display: inline-flex;
  gap: 4px;
  align-items: center;
}

.sched-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
  justify-content: flex-end;
}

@media (max-width: 900px) {
  .add-form__grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 768px) {
  .coach-date {
    width: 100% !important;
  }

  .sched-toolbar > .flex {
    width: 100%;
  }

  .add-form__grid {
    grid-template-columns: 1fr;
  }

  .add-form__actions {
    align-items: stretch;
  }

  .add-form__actions > .flex {
    width: 100%;
  }

  .add-form__actions > .flex > .el-button {
    flex: 1;
  }

  .coach-schedule-card {
    padding: 12px;
  }

  .sched-main {
    min-width: 0;
    flex-basis: calc(100% - 84px);
  }

  .sched-actions {
    width: 100%;
    justify-content: flex-end;
    padding-top: 8px;
    border-top: 1px dashed #f0f2f5;
  }
}
</style>
