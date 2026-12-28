<template>
  <div class="p-6 space-y-4">
    <el-card shadow="never">
      <template #header>
        <div class="flex items-center justify-between flex-wrap gap-3">
          <div>
            <span class="font-semibold">时段模板</span>
            <span class="text-sm text-gray-500 ml-3">
              报名截止后系统按学员分组自动结算成班；管理员分配教练时才扣课时
            </span>
          </div>
          <div class="flex items-center gap-2">
            <el-button :loading="expanding" @click="handleExpand"
              >立即生成未来 14 天时段</el-button
            >
            <el-button type="primary" @click="showCreateDialog">
              <template #icon><Plus /></template>
              新增模板
            </el-button>
          </div>
        </div>
      </template>

      <el-table
        v-loading="templatesLoading"
        :data="templates"
        stripe
        empty-text="暂无时段模板"
      >
        <el-table-column prop="title" label="标题" min-width="150" />
        <el-table-column label="周期" width="90">
          <template #default="{ row }">
            <el-tag :type="row.recurrence === 'WEEKLY' ? 'primary' : 'warning'">
              {{ row.recurrence === "WEEKLY" ? "每周重复" : "单次" }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="venueName" label="场地" min-width="110" />
        <el-table-column label="时间档" min-width="280">
          <template #default="{ row }">
            <span class="text-sm">{{ daySummary(row) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="生效范围" min-width="190">
          <template #default="{ row }">
            <span v-if="row.recurrence === 'WEEKLY'" class="text-sm">
              {{ row.activeFrom || "-" }} 至 {{ row.activeUntil || "长期" }}
            </span>
            <span v-else class="text-sm">按单次日期</span>
          </template>
        </el-table-column>
        <el-table-column label="截止/开班" width="125">
          <template #default="{ row }">
            <span class="text-sm"
              >提前 {{ row.signupCutoffHours }}h / 最低
              {{ row.minGroupSize }} 人</span
            >
          </template>
        </el-table-column>
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <el-tag :type="row.status === 'ACTIVE' ? 'success' : 'info'">
              {{ row.status === "ACTIVE" ? "启用" : "已停用" }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="300" fixed="right">
          <template #default="{ row }">
            <el-button size="small" @click="showEditDialog(row)"
              >编辑</el-button
            >
            <el-button
              v-if="row.status === 'ACTIVE'"
              size="small"
              type="warning"
              plain
              @click="handleDisable(row)"
            >
              停用
            </el-button>
            <el-button
              size="small"
              type="danger"
              plain
              @click="handleCancelInstances(row)"
            >
              取消未结算时段
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-card shadow="never">
      <template #header>
        <div class="flex items-center justify-between flex-wrap gap-3">
          <span class="font-semibold">时段实例（可报名档期）</span>
          <div class="flex items-center gap-3">
            <el-select
              v-model="slotTemplateFilter"
              style="width: 210px"
              @change="searchSlots"
            >
              <el-option label="全部模板" :value="0" />
              <el-option
                v-for="t in templates"
                :key="t.id"
                :label="`${t.title}（#${t.id}）`"
                :value="t.id"
              />
            </el-select>
            <el-select
              v-model="slotStatusFilter"
              style="width: 130px"
              @change="searchSlots"
            >
              <el-option label="全部状态" value="ALL" />
              <el-option label="可报名" value="OPEN" />
              <el-option label="已截止" value="CLOSED" />
              <el-option label="已结算" value="SETTLED" />
              <el-option label="已取消" value="CANCELLED" />
            </el-select>
            <el-button @click="loadSlots">刷新</el-button>
          </div>
        </div>
      </template>

      <el-table
        v-loading="slotsLoading"
        :data="slots"
        stripe
        empty-text="暂无时段实例。可新增模板，或点模板区“立即生成未来 14 天时段”。"
      >
        <el-table-column label="日期" width="115">
          <template #default="{ row }">{{ row.scheduleDate }}</template>
        </el-table-column>
        <el-table-column label="时间" width="115">
          <template #default="{ row }">
            {{ shortTime(row.startTime) }}-{{ shortTime(row.endTime) }}
          </template>
        </el-table-column>
        <el-table-column prop="title" label="标题" min-width="150" />
        <el-table-column prop="venueName" label="场地" min-width="110" />
        <el-table-column label="报名截止" min-width="150">
          <template #default="{ row }">{{
            formatDateTime(row.signupDeadline)
          }}</template>
        </el-table-column>
        <el-table-column label="已报名" width="80">
          <template #default="{ row }">{{ row.signupCount ?? 0 }}</template>
        </el-table-column>
        <el-table-column label="最低开班" width="90">
          <template #default="{ row }">{{ row.minGroupSize }}</template>
        </el-table-column>
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag :type="slotTagType(row.status)">
              {{ slotStatusText(row.status) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="120" fixed="right">
          <template #default="{ row }">
            <el-button
              v-if="row.status === 'OPEN' || row.status === 'CLOSED'"
              type="danger"
              size="small"
              plain
              @click="handleCancelSlot(row)"
            >
              取消时段
            </el-button>
            <span v-else class="text-gray-400 text-sm">-</span>
          </template>
        </el-table-column>
      </el-table>

      <div class="flex justify-end mt-4">
        <el-pagination
          :current-page="slotPageNum"
          :page-size="slotPageSize"
          :total="slotTotal"
          :page-sizes="[10, 20, 50, 100]"
          layout="total, sizes, prev, pager, next, jumper"
          background
          @current-change="handleSlotPageChange"
          @size-change="handleSlotSizeChange"
        />
      </div>
    </el-card>

    <el-dialog
      v-model="dialogVisible"
      :title="isEdit ? '编辑时段模板' : '新增时段模板'"
      width="860px"
      :close-on-click-modal="false"
      top="5vh"
    >
      <el-form :model="form" label-width="110px">
        <el-form-item label="标题" required>
          <el-input
            v-model="form.title"
            maxlength="80"
            show-word-limit
            placeholder="面向学员展示的标题"
          />
        </el-form-item>
        <el-form-item label="场地" required>
          <el-select
            v-model="form.venueId"
            placeholder="选择场地"
            style="width: 260px"
          >
            <el-option
              v-for="v in venues"
              :key="v.id"
              :label="v.status === 1 ? v.name : `${v.name}（已禁用）`"
              :value="v.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="重复方式" required>
          <el-radio-group
            v-model="form.recurrence"
            :disabled="isEdit"
            @change="onRecurrenceChange"
          >
            <el-radio value="WEEKLY">每周重复（按星期）</el-radio>
            <el-radio value="ONCE">单次</el-radio>
          </el-radio-group>
          <span v-if="isEdit" class="text-gray-400 text-sm ml-3"
            >重复方式创建后不能修改</span
          >
        </el-form-item>
        <template v-if="form.recurrence === 'WEEKLY'">
          <el-form-item label="生效日期">
            <el-date-picker
              v-model="form.activeFrom"
              type="date"
              value-format="YYYY-MM-DD"
              placeholder="开始日期（含）"
            />
            <span class="mx-2">至</span>
            <el-date-picker
              v-model="form.activeUntil"
              type="date"
              value-format="YYYY-MM-DD"
              placeholder="结束日期（含，可空）"
            />
          </el-form-item>
        </template>
        <el-form-item label="报名截止">
          <el-input-number
            v-model="form.signupCutoffHours"
            :min="1"
            :max="720"
          />
          <span class="ml-2 text-sm text-gray-500"
            >小时（开课前 N 小时截止报名）</span
          >
        </el-form-item>
        <el-form-item label="最低开班人数">
          <el-input-number v-model="form.minGroupSize" :min="1" :max="200" />
          <span class="ml-2 text-sm text-gray-500"
            >每个分组报名人数达到该值才成班（1 即允许单人班）</span
          >
        </el-form-item>
        <el-form-item v-if="isEdit" label="状态">
          <el-radio-group v-model="form.status">
            <el-radio value="ACTIVE">启用</el-radio>
            <el-radio value="DISABLED">停用</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="时间档" required>
          <div class="w-full space-y-2">
            <div
              v-for="(day, index) in form.days"
              :key="index"
              class="flex flex-wrap items-center gap-2"
            >
              <template v-if="form.recurrence === 'WEEKLY'">
                <el-select
                  v-model="day.dayOfWeek"
                  placeholder="星期"
                  style="width: 110px"
                >
                  <el-option
                    v-for="n in 7"
                    :key="n"
                    :label="weekName(n)"
                    :value="n"
                  />
                </el-select>
              </template>
              <template v-else>
                <el-date-picker
                  v-model="day.occurrenceDate"
                  type="date"
                  value-format="YYYY-MM-DD"
                  placeholder="单次日期"
                  style="width: 150px"
                />
              </template>
              <el-time-picker
                v-model="day.startTime"
                value-format="HH:mm:ss"
                format="HH:mm"
                placeholder="开始"
                style="width: 120px"
              />
              <span>至</span>
              <el-time-picker
                v-model="day.endTime"
                value-format="HH:mm:ss"
                format="HH:mm"
                placeholder="结束"
                style="width: 120px"
              />
              <el-button
                type="danger"
                link
                :disabled="form.days.length <= 1"
                @click="removeDay(index)"
              >
                删除
              </el-button>
            </div>
            <el-button type="primary" plain size="small" @click="addDay">
              + 添加时间档
            </el-button>
            <div class="text-xs text-gray-400 leading-5">
              每周模板可加多天、同一天可加多个不同起止时刻；单次模板每个时间档填一个日期。
            </div>
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button
          type="primary"
          :loading="submitLoading"
          @click="handleSubmit"
        >
          {{ isEdit ? "保存修改" : "创建模板" }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, onMounted } from "vue";
import { ElMessage, ElMessageBox } from "element-plus";
import { Plus } from "@element-plus/icons-vue";
import {
  listTimeSlotTemplatesApi,
  createTimeSlotTemplateApi,
  updateTimeSlotTemplateApi,
  disableTimeSlotTemplateApi,
  cancelTemplateInstancesApi,
  expandWeeklyTimeSlotsApi,
  listTimeSlotsApi,
  cancelTimeSlotApi
} from "@/api/slotclass";
import type {
  TimeSlotTemplate,
  TimeSlotItem,
  TemplateCreatePayload,
  TemplateUpdatePayload
} from "@/api/slotclass";
import { getVenuesApi } from "@/api/admin";
import type { Venue } from "@/api/admin";
import { getFallbackPageNum, normalizePageResult } from "@/utils/pagination";

defineOptions({ name: "AdminTimeSlots" });

type DayForm = {
  dayOfWeek: number | null;
  occurrenceDate: string;
  startTime: string;
  endTime: string;
};

type TemplateForm = {
  id: number | null;
  title: string;
  venueId: number | undefined;
  recurrence: "WEEKLY" | "ONCE";
  activeFrom: string;
  activeUntil: string;
  signupCutoffHours: number;
  minGroupSize: number;
  status: "ACTIVE" | "DISABLED";
  version: number;
  days: DayForm[];
};

const templates = ref<TimeSlotTemplate[]>([]);
const templatesLoading = ref(false);
const venues = ref<Venue[]>([]);

const slots = ref<TimeSlotItem[]>([]);
const slotsLoading = ref(false);
const slotTotal = ref(0);
const slotPageNum = ref(1);
const slotPageSize = ref(10);
const slotStatusFilter = ref("ALL");
const slotTemplateFilter = ref(0);

const dialogVisible = ref(false);
const isEdit = ref(false);
const submitLoading = ref(false);
const expanding = ref(false);

const form = reactive<TemplateForm>({
  id: null,
  title: "",
  venueId: undefined,
  recurrence: "WEEKLY",
  activeFrom: "",
  activeUntil: "",
  signupCutoffHours: 24,
  minGroupSize: 1,
  status: "ACTIVE",
  version: 0,
  days: []
});

function pad(n: number) {
  return String(n).padStart(2, "0");
}

function toDateString(date: Date) {
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;
}

function todayString() {
  return toDateString(new Date());
}

function addDaysString(days: number) {
  const d = new Date();
  d.setDate(d.getDate() + days);
  return toDateString(d);
}

function weekName(n?: number | null) {
  const names = ["", "周一", "周二", "周三", "周四", "周五", "周六", "周日"];
  return names[n || 0] || "-";
}

function shortTime(value?: string | null) {
  return value ? value.slice(0, 5) : "";
}

function formatDateTime(value?: string | null) {
  if (!value) return "-";
  return value.replace("T", " ").slice(0, 16);
}

function daySummary(row: TimeSlotTemplate) {
  if (!row.days || row.days.length === 0) return "-";
  return row.days
    .map(d => {
      if (row.recurrence === "WEEKLY") {
        return `${weekName(d.dayOfWeek)} ${shortTime(d.startTime)}-${shortTime(d.endTime)}`;
      }
      return `${d.occurrenceDate || "-"} ${shortTime(d.startTime)}-${shortTime(d.endTime)}`;
    })
    .join("；");
}

function slotStatusText(status: string) {
  const map: Record<string, string> = {
    OPEN: "可报名",
    CLOSED: "已截止",
    SETTLED: "已结算",
    CANCELLED: "已取消"
  };
  return map[status] || status;
}

function slotTagType(status: string) {
  if (status === "OPEN") return "success";
  if (status === "CLOSED") return "warning";
  if (status === "SETTLED") return "info";
  if (status === "CANCELLED") return "danger";
  return "info";
}

async function loadVenues() {
  try {
    const res = normalizePageResult(
      await getVenuesApi({ pageNum: 1, pageSize: 100 }),
      1,
      100
    );
    venues.value = res.list;
  } catch (e: any) {
    ElMessage.error(e?.message || "获取场地失败");
  }
}

async function loadTemplates() {
  templatesLoading.value = true;
  try {
    const res = normalizePageResult(
      await listTimeSlotTemplatesApi({ pageNum: 1, pageSize: 100 }),
      1,
      100
    );
    templates.value = res.list;
  } catch (e: any) {
    ElMessage.error(e?.message || "获取时段模板失败");
  } finally {
    templatesLoading.value = false;
  }
}

async function loadSlots() {
  slotsLoading.value = true;
  try {
    const params: any = {
      pageNum: slotPageNum.value,
      pageSize: slotPageSize.value
    };
    if (slotStatusFilter.value !== "ALL")
      params.status = slotStatusFilter.value;
    if (slotTemplateFilter.value) params.templateId = slotTemplateFilter.value;
    const res = normalizePageResult(
      await listTimeSlotsApi(params),
      slotPageNum.value,
      slotPageSize.value
    );
    slotTotal.value = res.total;
    const fallback = getFallbackPageNum(
      slotPageNum.value,
      res.list.length,
      res.total,
      slotPageSize.value
    );
    if (fallback !== null) {
      slotPageNum.value = fallback;
      return loadSlots();
    }
    slots.value = res.list;
  } catch (e: any) {
    ElMessage.error(e?.message || "获取时段实例失败");
  } finally {
    slotsLoading.value = false;
  }
}

function searchSlots() {
  slotPageNum.value = 1;
  loadSlots();
}

function handleSlotPageChange(page: number) {
  slotPageNum.value = page;
  loadSlots();
}

function handleSlotSizeChange(size: number) {
  slotPageSize.value = size;
  slotPageNum.value = 1;
  loadSlots();
}

function nextRecurrenceDay(
  defaultDay: DayForm,
  recurrence: "WEEKLY" | "ONCE"
): DayForm {
  if (recurrence === "WEEKLY") {
    return {
      ...defaultDay,
      dayOfWeek: defaultDay.dayOfWeek ?? 1,
      occurrenceDate: ""
    };
  }
  return {
    ...defaultDay,
    dayOfWeek: null,
    occurrenceDate: defaultDay.occurrenceDate || todayString()
  };
}

function showCreateDialog() {
  isEdit.value = false;
  Object.assign(form, {
    id: null,
    title: "",
    venueId: undefined,
    recurrence: "WEEKLY",
    activeFrom: todayString(),
    activeUntil: addDaysString(30),
    signupCutoffHours: 24,
    minGroupSize: 1,
    status: "ACTIVE",
    version: 0,
    days: [
      {
        dayOfWeek: 1,
        occurrenceDate: "",
        startTime: "19:00:00",
        endTime: "20:00:00"
      }
    ]
  });
  dialogVisible.value = true;
}

function showEditDialog(row: TimeSlotTemplate) {
  isEdit.value = true;
  Object.assign(form, {
    id: row.id,
    title: row.title,
    venueId: row.venueId,
    recurrence: row.recurrence,
    activeFrom: row.activeFrom || "",
    activeUntil: row.activeUntil || "",
    signupCutoffHours: row.signupCutoffHours,
    minGroupSize: row.minGroupSize,
    status: row.status,
    version: row.version,
    days: (row.days || []).map(d => ({
      dayOfWeek: d.dayOfWeek ?? null,
      occurrenceDate: d.occurrenceDate || "",
      startTime: d.startTime,
      endTime: d.endTime
    }))
  });
  if (form.days.length === 0) {
    form.days.push(
      nextRecurrenceDay(
        {
          dayOfWeek: 1,
          occurrenceDate: "",
          startTime: "19:00:00",
          endTime: "20:00:00"
        },
        form.recurrence
      )
    );
  }
  dialogVisible.value = true;
}

function onRecurrenceChange(value: string | number | boolean | undefined) {
  const recurrence = value === "ONCE" ? "ONCE" : "WEEKLY";
  form.days = form.days.map(day => nextRecurrenceDay(day, recurrence));
  if (recurrence === "WEEKLY" && !form.activeFrom) {
    form.activeFrom = todayString();
  }
  if (recurrence === "WEEKLY" && !form.activeUntil) {
    form.activeUntil = addDaysString(30);
  }
}

function addDay() {
  form.days.push(
    nextRecurrenceDay(
      {
        dayOfWeek: 1,
        occurrenceDate: "",
        startTime: "19:00:00",
        endTime: "20:00:00"
      },
      form.recurrence
    )
  );
}

function removeDay(index: number) {
  if (form.days.length <= 1) return;
  form.days.splice(index, 1);
}

function validateForm(): string | null {
  if (!form.title.trim()) return "请填写标题";
  if (!form.venueId) return "请选择场地";
  if (form.recurrence === "WEEKLY") {
    if (!form.activeFrom) return "请选择生效开始日期";
    if (form.activeUntil && form.activeUntil < form.activeFrom) {
      return "生效结束日期不能早于开始日期";
    }
  }
  if (!form.days.length) return "至少添加一个时间档";
  for (let i = 0; i < form.days.length; i++) {
    const day = form.days[i];
    if (form.recurrence === "WEEKLY" && !day.dayOfWeek)
      return `第 ${i + 1} 个时间档未选择星期`;
    if (form.recurrence === "ONCE" && !day.occurrenceDate)
      return `第 ${i + 1} 个时间档未选择日期`;
    if (!day.startTime || !day.endTime)
      return `第 ${i + 1} 个时间档未填完整时间`;
    if (day.endTime <= day.startTime)
      return `第 ${i + 1} 个时间档结束时间必须晚于开始时间`;
  }
  return null;
}

function buildPayload(): TemplateCreatePayload {
  const isWeekly = form.recurrence === "WEEKLY";
  return {
    title: form.title.trim(),
    venueId: form.venueId as number,
    recurrence: form.recurrence,
    activeFrom: isWeekly ? form.activeFrom : null,
    activeUntil: isWeekly ? form.activeUntil || null : null,
    signupCutoffHours: Number(form.signupCutoffHours),
    minGroupSize: Number(form.minGroupSize),
    days: form.days.map(day => ({
      dayOfWeek: isWeekly ? day.dayOfWeek : null,
      occurrenceDate: isWeekly ? null : day.occurrenceDate,
      startTime: day.startTime,
      endTime: day.endTime
    }))
  };
}

async function handleSubmit() {
  const message = validateForm();
  if (message) {
    ElMessage.warning(message);
    return;
  }
  submitLoading.value = true;
  try {
    if (isEdit.value && form.id) {
      const payload: TemplateUpdatePayload = {
        ...buildPayload(),
        status: form.status,
        version: form.version
      };
      await updateTimeSlotTemplateApi(form.id, payload);
      ElMessage.success("模板已更新");
    } else {
      await createTimeSlotTemplateApi(buildPayload());
      ElMessage.success(
        form.recurrence === "WEEKLY"
          ? "模板已创建，并已生成未来 14 天时段"
          : "模板已创建，时段实例已生成"
      );
    }
    dialogVisible.value = false;
    await Promise.all([loadTemplates(), loadSlots()]);
  } catch (e: any) {
    ElMessage.error(e?.message || "保存模板失败");
  } finally {
    submitLoading.value = false;
  }
}

async function handleDisable(row: TimeSlotTemplate) {
  try {
    await ElMessageBox.confirm(
      `停用后不再按该模板生成新时段，已生成的时段仍有独立生命周期。确定停用「${row.title}」？`,
      "停用模板",
      { type: "warning", confirmButtonText: "停用", cancelButtonText: "取消" }
    );
  } catch {
    return;
  }
  try {
    await disableTimeSlotTemplateApi(row.id, row.version);
    ElMessage.success("模板已停用");
    await loadTemplates();
  } catch (e: any) {
    ElMessage.error(e?.message || "停用失败");
  }
}

async function handleCancelInstances(row: TimeSlotTemplate) {
  try {
    await ElMessageBox.confirm(
      `将取消「${row.title}」下所有尚未结算的时段（可报名/已截止），已报名学员的报名会作废并通知。确定继续？`,
      "取消未结算时段",
      {
        type: "warning",
        confirmButtonText: "取消时段",
        cancelButtonText: "返回"
      }
    );
  } catch {
    return;
  }
  try {
    const res = await cancelTemplateInstancesApi(row.id, row.version);
    ElMessage.success(`已取消 ${res.cancelled} 个未结算时段`);
    await Promise.all([loadTemplates(), loadSlots()]);
  } catch (e: any) {
    ElMessage.error(e?.message || "操作失败");
  }
}

async function handleExpand() {
  expanding.value = true;
  try {
    const res = await expandWeeklyTimeSlotsApi();
    ElMessage.success(`已按每周模板生成时段：本次新增 ${res.created} 个`);
    await loadSlots();
  } catch (e: any) {
    ElMessage.error(e?.message || "生成时段失败");
  } finally {
    expanding.value = false;
  }
}

async function handleCancelSlot(row: TimeSlotItem) {
  try {
    await ElMessageBox.confirm(
      `确定取消 ${row.scheduleDate} ${shortTime(row.startTime)}「${row.title}」吗？已报名学员的报名会作废并收到通知，课时不受影响（尚未扣课时）。`,
      "取消时段",
      {
        type: "warning",
        confirmButtonText: "取消时段",
        cancelButtonText: "返回"
      }
    );
  } catch {
    return;
  }
  try {
    await cancelTimeSlotApi(row.id, row.version);
    ElMessage.success("时段已取消");
    await loadSlots();
  } catch (e: any) {
    ElMessage.error(e?.message || "取消时段失败");
  }
}

onMounted(() => {
  loadVenues();
  loadTemplates();
  loadSlots();
});
</script>
