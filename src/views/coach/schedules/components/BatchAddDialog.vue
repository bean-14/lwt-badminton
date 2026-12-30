<script setup lang="ts">
/**
 * 教练端“重复添加时段”对话框：
 * - 设定时段模板（场地 + 开始/结束时间，默认 20:00–22:00 晚间训练，可一键切换快捷模板）；
 * - 选择起始日期与重复范围：一天（1 天）/ 一周（连续 7 天）/ 一个月（连续 30 天）；
 * - 点“一键添加 N 个时段”调用 POST /coach/schedule/batch；
 * - 后端逐日校验：冲突/场地被占用/已过期日期自动跳过并列出原因，其余日期创建成功（部分成功）；
 * - 记住上次模板（localStorage），下次打开自动带出。
 */
import { computed, nextTick, ref, watch } from "vue";
import { ElMessage } from "element-plus";
import type { FormInstance, FormRules } from "element-plus";
import {
  Calendar,
  CircleCheck,
  Clock,
  InfoFilled,
  Location,
  WarningFilled
} from "@element-plus/icons-vue";
import { addSchedulesBatchApi } from "@/api/coach";
import type {
  ScheduleBatchRange,
  ScheduleBatchResult,
  Venue
} from "@/api/coach";

defineOptions({ name: "CoachScheduleBatchDialog" });

const TEMPLATE_KEY = "lwt-coach-schedule-template-v1";

const props = defineProps<{
  modelValue: boolean;
  venues: Venue[];
}>();

const emit = defineEmits<{
  (e: "update:modelValue", value: boolean): void;
  (e: "success", result: ScheduleBatchResult): void;
}>();

type RangeOption = {
  value: ScheduleBatchRange;
  label: string;
  days: number;
  hint: string;
};

const RANGE_OPTIONS: RangeOption[] = [
  { value: "day", label: "一天", days: 1, hint: "仅起始日当天" },
  { value: "week", label: "一周", days: 7, hint: "连续 7 天" },
  { value: "month", label: "一个月", days: 30, hint: "连续 30 天" }
];

const QUICK_TEMPLATES = [
  { label: "晚间训练", start: "20:00", end: "22:00" },
  { label: "上午训练", start: "09:00", end: "11:00" },
  { label: "下午训练", start: "14:00", end: "16:00" }
];

const formRef = ref<FormInstance>();
const submitting = ref(false);
const result = ref<ScheduleBatchResult | null>(null);
const remembered = ref(false);

const form = ref<{
  venueId: number | null;
  startDate: string;
  startTime: string;
  endTime: string;
  range: ScheduleBatchRange;
}>({
  venueId: null,
  startDate: "",
  startTime: "20:00",
  endTime: "22:00",
  range: "week"
});

const rules: FormRules = {
  venueId: [{ required: true, message: "请选择场地", trigger: "change" }],
  startDate: [{ required: true, message: "请选择起始日期", trigger: "change" }],
  startTime: [{ required: true, message: "请选择开始时间", trigger: "change" }],
  endTime: [{ required: true, message: "请选择结束时间", trigger: "change" }]
};

/* ---------- 日期工具（按本地日历日计算，避免时区偏移） ---------- */
function pad2(n: number) {
  return String(n).padStart(2, "0");
}
function dateToStr(d: Date) {
  return `${d.getFullYear()}-${pad2(d.getMonth() + 1)}-${pad2(d.getDate())}`;
}
function todayStr() {
  return dateToStr(new Date());
}
function addDaysStr(dateStr: string, days: number) {
  const [y, m, d] = String(dateStr || "")
    .split("-")
    .map(Number);
  const dt = new Date(y, (m || 1) - 1, (d || 1) + days);
  return dateToStr(dt);
}
function tomorrowStr() {
  return addDaysStr(todayStr(), 1);
}
function shortDate(dateStr?: string | null) {
  return dateStr ? String(dateStr).slice(5) : "";
}
function shortTime(value?: string | null) {
  return value ? String(value).slice(0, 5) : "--:--";
}

function disabledDate(time: Date) {
  const day = new Date(
    time.getFullYear(),
    time.getMonth(),
    time.getDate()
  ).getTime();
  const now = new Date();
  const today = new Date(
    now.getFullYear(),
    now.getMonth(),
    now.getDate()
  ).getTime();
  return day < today;
}

/* ---------- 模板记忆 ---------- */
function readSavedTemplate(): any {
  try {
    return JSON.parse(localStorage.getItem(TEMPLATE_KEY) || "null") || {};
  } catch {
    return {};
  }
}
function initForm() {
  const saved = readSavedTemplate();
  const ids = (props.venues || [])
    .map(v => Number(v.id))
    .filter(v => Number.isFinite(v));
  const savedVenue = Number(saved.venueId);
  form.value.venueId = ids.includes(savedVenue) ? savedVenue : (ids[0] ?? null);
  form.value.startDate = tomorrowStr();
  form.value.startTime = saved.startTime || "20:00";
  form.value.endTime = saved.endTime || "22:00";
  form.value.range = ["day", "week", "month"].includes(saved.range)
    ? saved.range
    : "week";
  remembered.value = !!(
    saved.startTime ||
    saved.endTime ||
    saved.range ||
    saved.venueId
  );
  result.value = null;
  nextTick(() => formRef.value?.clearValidate());
}
function saveTemplate() {
  try {
    localStorage.setItem(
      TEMPLATE_KEY,
      JSON.stringify({
        venueId: form.value.venueId,
        startTime: form.value.startTime,
        endTime: form.value.endTime,
        range: form.value.range
      })
    );
  } catch {
    /* localStorage 不可用时忽略 */
  }
}

watch(
  () => props.modelValue,
  open => {
    if (open) initForm();
  }
);
// 场地列表异步加载完成时，若尚未选场地则补选第一个
watch(
  () => props.venues?.length,
  () => {
    if (
      props.modelValue &&
      form.value.venueId == null &&
      props.venues?.length
    ) {
      form.value.venueId = Number(props.venues[0].id);
    }
  }
);

/* ---------- 预览 ---------- */
const selectedRange = computed(
  () =>
    RANGE_OPTIONS.find(o => o.value === form.value.range) || RANGE_OPTIONS[1]
);
const previewEndDate = computed(() =>
  form.value.startDate
    ? addDaysStr(form.value.startDate, selectedRange.value.days - 1)
    : ""
);
const previewCount = computed(() => selectedRange.value.days);
const venueName = computed(
  () =>
    (props.venues || []).find(v => Number(v.id) === Number(form.value.venueId))
      ?.name || "未选择场地"
);
const rangeCards = computed(() =>
  RANGE_OPTIONS.map(o => ({
    ...o,
    endDate: form.value.startDate
      ? addDaysStr(form.value.startDate, o.days - 1)
      : ""
  }))
);
const previewText = computed(() => {
  if (!form.value.startDate) return "请选择起始日期";
  const n = selectedRange.value.days;
  return `将从 ${form.value.startDate} 起，连续 ${n} 天（至 ${previewEndDate.value}），每天在「${venueName.value}」添加 ${shortTime(form.value.startTime)}–${shortTime(form.value.endTime)} 时段，共 ${n} 个时段`;
});
const canSubmit = computed(
  () =>
    !!form.value.venueId &&
    !!form.value.startDate &&
    !!form.value.startTime &&
    !!form.value.endTime &&
    !submitting.value
);

const rangeLabel = computed(() => selectedRange.value.label);
const resultTitle = computed(() => {
  if (!result.value) return "";
  return `已添加 ${result.value.created} 个时段${result.value.skipped > 0 ? `，跳过 ${result.value.skipped} 个` : ""}`;
});

function applyQuick(q: { start: string; end: string }) {
  form.value.startTime = q.start;
  form.value.endTime = q.end;
  nextTick(() => formRef.value?.clearValidate(["startTime", "endTime"]));
}

function close() {
  if (submitting.value) return;
  emit("update:modelValue", false);
}
function onVisibleChange(value: boolean) {
  if (!value && submitting.value) return;
  emit("update:modelValue", value);
}

async function submit() {
  if (submitting.value || !formRef.value) return;
  const valid = await formRef.value.validate().catch(() => false);
  if (!valid) return;
  if (!form.value.venueId) {
    ElMessage.warning("请选择场地");
    return;
  }
  if (form.value.startTime >= form.value.endTime) {
    ElMessage.warning("结束时间必须晚于开始时间");
    return;
  }
  if (form.value.startDate < todayStr()) {
    ElMessage.warning("起始日期不能早于今天");
    return;
  }
  submitting.value = true;
  try {
    const res = await addSchedulesBatchApi({
      venueId: Number(form.value.venueId),
      startDate: form.value.startDate,
      startTime: form.value.startTime,
      endTime: form.value.endTime,
      range: form.value.range
    });
    result.value = res;
    remembered.value = true;
    saveTemplate();
    emit("success", res);
    if (res.created > 0) {
      ElMessage.success(
        `已添加 ${res.created} 个时段${res.skipped ? `，跳过 ${res.skipped} 个` : ""}`
      );
    } else {
      ElMessage.warning("没有添加任何时段，请查看跳过原因");
    }
  } catch (e: any) {
    ElMessage.error(e?.message || "重复添加时段失败");
  } finally {
    submitting.value = false;
  }
}

function continueAdd() {
  if (!result.value) return;
  const nextStart = addDaysStr(result.value.endDate, 1);
  result.value = null;
  form.value.startDate = nextStart;
  nextTick(() => formRef.value?.clearValidate());
}
</script>

<template>
  <el-dialog
    :model-value="modelValue"
    class="batch-dialog"
    width="640px"
    :show-close="!submitting"
    :close-on-click-modal="false"
    :close-on-press-escape="!submitting"
    append-to-body
    @update:model-value="onVisibleChange"
  >
    <template #header>
      <div class="batch-head">
        <span class="batch-head__icon"
          ><el-icon><Calendar /></el-icon
        ></span>
        <div class="batch-head__text">
          <div class="batch-head__title">重复添加时段</div>
          <div class="batch-head__sub">
            设定好一个时段模板，一键铺到一天 / 一周 / 一个月
          </div>
        </div>
      </div>
    </template>

    <div class="batch-body">
      <template v-if="!result">
        <!-- 模板 -->
        <div class="batch-section-title">
          <span class="batch-section-title__left">
            <el-icon><Clock /></el-icon>
            时段模板
          </span>
          <span v-if="remembered" class="batch-remembered">
            已载入上次模板，修改后会自动记住
          </span>
        </div>
        <el-form
          ref="formRef"
          :model="form"
          :rules="rules"
          label-position="top"
          class="batch-form"
          @submit.prevent
        >
          <div class="batch-grid">
            <el-form-item
              label="场地"
              prop="venueId"
              class="batch-field batch-field--venue"
            >
              <el-select
                v-model="form.venueId"
                placeholder="选择场地"
                style="width: 100%"
              >
                <el-option
                  v-for="venue in venues"
                  :key="venue.id"
                  :label="venue.name"
                  :value="venue.id!"
                >
                  <span class="batch-venue-option">
                    <el-icon><Location /></el-icon>
                    {{ venue.name }}
                    <span v-if="venue.location" class="batch-venue-option__loc">
                      {{ venue.location }}
                    </span>
                  </span>
                </el-option>
              </el-select>
            </el-form-item>
            <el-form-item label="开始时间" prop="startTime" class="batch-field">
              <el-time-picker
                v-model="form.startTime"
                format="HH:mm"
                value-format="HH:mm"
                placeholder="开始"
                style="width: 100%"
              />
            </el-form-item>
            <el-form-item label="结束时间" prop="endTime" class="batch-field">
              <el-time-picker
                v-model="form.endTime"
                format="HH:mm"
                value-format="HH:mm"
                placeholder="结束"
                style="width: 100%"
              />
            </el-form-item>
          </div>

          <div class="batch-quick">
            <span class="batch-quick__label">快捷模板：</span>
            <button
              v-for="q in QUICK_TEMPLATES"
              :key="q.label"
              type="button"
              class="batch-quick__btn"
              :class="{
                'is-active':
                  form.startTime === q.start && form.endTime === q.end
              }"
              @click="applyQuick(q)"
            >
              {{ q.label }}
              <span class="batch-quick__time">{{ q.start }}–{{ q.end }}</span>
            </button>
          </div>

          <div class="batch-divider" />

          <!-- 重复范围 -->
          <div class="batch-section-title">
            <span class="batch-section-title__left">
              <el-icon><Calendar /></el-icon>
              重复范围
            </span>
            <span class="batch-remembered">起始日期起连续添加（含起始日）</span>
          </div>
          <el-form-item
            label="起始日期"
            prop="startDate"
            class="batch-date-field"
          >
            <el-date-picker
              v-model="form.startDate"
              type="date"
              format="YYYY-MM-DD"
              value-format="YYYY-MM-DD"
              placeholder="选择起始日期"
              :disabled-date="disabledDate"
              :clearable="false"
              style="width: 100%"
            />
          </el-form-item>
        </el-form>
        <div class="batch-ranges" role="radiogroup" aria-label="重复范围">
          <button
            v-for="option in rangeCards"
            :key="option.value"
            type="button"
            role="radio"
            class="batch-range-card"
            :class="{ 'is-active': form.range === option.value }"
            :aria-checked="form.range === option.value"
            @click="form.range = option.value"
          >
            <span class="batch-range-card__top">
              <span class="batch-range-card__label">{{ option.label }}</span>
              <span class="batch-range-card__radio" aria-hidden="true" />
            </span>
            <span class="batch-range-card__days">{{ option.days }} 天</span>
            <span class="batch-range-card__hint">{{ option.hint }}</span>
            <span class="batch-range-card__dates">
              {{
                option.endDate
                  ? `${shortDate(form.startDate)} ~ ${shortDate(option.endDate)}`
                  : "先选择起始日期"
              }}
            </span>
          </button>
        </div>

        <!-- 预览 / 说明 -->
        <div class="batch-preview">
          <div class="batch-preview__head">
            <el-icon><InfoFilled /></el-icon>
            添加预览
            <span class="batch-preview__badge">{{ previewCount }} 个时段</span>
          </div>
          <div class="batch-preview__text">{{ previewText }}</div>
          <div class="batch-preview__note">
            已存在排课、与已有排课时间冲突、场地被其他教练占用、或已被过去的日期会自动跳过，并列出原因；其余日期正常添加。每次最多
            30 天。
          </div>
        </div>
      </template>

      <!-- 结果 -->
      <div v-else class="batch-result" data-testid="batch-result">
        <div
          class="batch-result__banner"
          :class="
            result.created > 0
              ? result.skipped > 0
                ? 'is-warning'
                : 'is-success'
              : 'is-warning'
          "
        >
          <span class="batch-result__banner-icon">
            <el-icon v-if="result.created > 0 && result.skipped === 0"
              ><CircleCheck
            /></el-icon>
            <el-icon v-else><WarningFilled /></el-icon>
          </span>
          <div class="batch-result__banner-text">
            <div class="batch-result__title">
              {{ resultTitle }}
            </div>
            <div class="batch-result__sub">
              {{ result.startDate }} ~ {{ result.endDate }} · 每天
              {{ shortTime(result.startTime) }}–{{
                shortTime(result.endTime)
              }}
              · {{ result.venueName || venueName }} · 计划
              {{ result.requested }} 个（{{ rangeLabel }}）
            </div>
          </div>
        </div>

        <div v-if="result.createdDates?.length" class="batch-result__block">
          <div class="batch-result__block-title">
            新增成功（{{ result.created }}）
          </div>
          <div class="batch-created-list">
            <span
              v-for="date in result.createdDates"
              :key="date"
              class="batch-created-chip"
            >
              {{ shortDate(date) }}
            </span>
          </div>
        </div>

        <div v-if="result.skippedDetails?.length" class="batch-result__block">
          <div class="batch-result__block-title is-skipped">
            已跳过（{{ result.skipped }}）
          </div>
          <div class="batch-skipped-list">
            <div
              v-for="item in result.skippedDetails"
              :key="item.date"
              class="batch-skipped-item"
            >
              <span class="batch-skipped-item__date">{{ item.date }}</span>
              <span class="batch-skipped-item__reason">{{ item.reason }}</span>
            </div>
          </div>
        </div>

        <div v-if="result.created === 0" class="batch-result__empty">
          没有添加任何时段：请调整起始日期 / 时间 /
          场地，或先处理已冲突的排课后重试。
        </div>
        <div v-if="result.created > 0" class="batch-result__tip">
          排课列表已刷新；可点击“继续添加”从
          {{ addDaysStr(result.endDate, 1) }} 起再铺一段，或点击“完成”查看排课。
        </div>
      </div>
    </div>

    <template #footer>
      <div class="batch-footer">
        <template v-if="!result">
          <span class="batch-footer__hint"> 一键添加 · 冲突日期自动跳过 </span>
          <div class="batch-footer__btns">
            <el-button round :disabled="submitting" @click="close">
              取消
            </el-button>
            <el-button
              type="primary"
              round
              class="batch-submit"
              :loading="submitting"
              :disabled="!canSubmit"
              @click="submit"
            >
              <template #icon><Calendar /></template>
              一键添加 {{ previewCount }} 个时段
            </el-button>
          </div>
        </template>
        <template v-else>
          <span class="batch-footer__hint"> 结果已生成；可继续添加下一段 </span>
          <div class="batch-footer__btns">
            <el-button round @click="continueAdd">继续添加</el-button>
            <el-button type="primary" round @click="close">完成</el-button>
          </div>
        </template>
      </div>
    </template>
  </el-dialog>
</template>

<style scoped>
.batch-head {
  display: flex;
  gap: 10px;
  align-items: center;
}

.batch-head__icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 36px;
  height: 36px;
  font-size: 18px;
  color: #fff;
  background: linear-gradient(135deg, #3b9eff, #6d6afc);
  border-radius: 11px;
  box-shadow: 0 6px 16px rgb(59 130 246 / 28%);
}

.batch-head__title {
  font-size: 17px;
  font-weight: 700;
  color: var(--ai-text);
}

.batch-head__sub {
  margin-top: 2px;
  font-size: 11.5px;
  color: var(--ai-text-3);
}

.batch-body {
  font-size: 13px;
  color: var(--ai-text-2);
}

.batch-section-title {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 10px;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 10px;
  font-size: 12px;
  font-weight: 600;
  color: var(--ai-text);
}

.batch-section-title__left {
  display: inline-flex;
  gap: 5px;
  align-items: center;
}

.batch-section-title__left .el-icon {
  color: var(--ai-blue);
}

.batch-remembered {
  font-size: 10.5px;
  font-weight: 400;
  color: var(--ai-text-4);
}

.batch-form :deep(.el-form-item) {
  margin-bottom: 0;
}

.batch-form :deep(.el-form-item__label) {
  padding-bottom: 4px !important;
  font-size: 11.5px;
  line-height: 1.4;
  color: var(--ai-text-3) !important;
}

.batch-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.1fr) minmax(0, 1fr) minmax(0, 1fr);
  gap: 10px;
  align-items: start;
}

.batch-field {
  min-width: 0;
}

.batch-venue-option {
  display: inline-flex;
  gap: 4px;
  align-items: center;
}

.batch-venue-option__loc {
  font-size: 11px;
  color: var(--ai-text-4);
}

.batch-quick {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  align-items: center;
  margin-top: 11px;
}

.batch-quick__label {
  font-size: 11px;
  color: var(--ai-text-4);
}

.batch-quick__btn {
  display: inline-flex;
  gap: 5px;
  align-items: center;
  padding: 4px 9px;
  font: inherit;
  font-size: 11px;
  color: var(--ai-text-2);
  cursor: pointer;
  background: rgb(148 163 184 / 8%);
  border: 1px solid var(--ai-border);
  border-radius: 999px;
  transition: all 0.16s ease;
}

.batch-quick__btn:hover {
  color: var(--ai-blue);
  background: rgb(59 158 255 / 9%);
  border-color: rgb(59 158 255 / 36%);
}

.batch-quick__btn.is-active {
  font-weight: 600;
  color: var(--ai-blue);
  background: rgb(59 158 255 / 12%);
  border-color: rgb(59 158 255 / 45%);
}

.batch-quick__time {
  font-family: ui-monospace, "SFMono-Regular", Consolas, monospace;
  font-size: 10px;
  opacity: 0.8;
}

.batch-divider {
  height: 1px;
  margin: 14px 0 12px;
  background: var(--ai-border);
}

.batch-date-field {
  max-width: 240px;
  margin-bottom: 10px !important;
}

.batch-ranges {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 8px;
}

.batch-range-card {
  display: flex;
  flex-direction: column;
  gap: 2px;
  align-items: flex-start;
  padding: 9px 10px;
  font: inherit;
  text-align: left;
  cursor: pointer;
  background: rgb(148 163 184 / 6%);
  border: 1px solid var(--ai-border);
  border-radius: 11px;
  transition: all 0.16s ease;
}

.batch-range-card:hover {
  background: rgb(59 158 255 / 7%);
  border-color: rgb(59 158 255 / 32%);
}

.batch-range-card.is-active {
  background: linear-gradient(
    135deg,
    rgb(59 158 255 / 14%),
    rgb(109 106 252 / 10%)
  );
  border-color: rgb(59 158 255 / 55%);
  box-shadow: 0 4px 14px rgb(59 130 246 / 12%);
}

.batch-range-card__top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: 100%;
}

.batch-range-card__label {
  font-size: 13px;
  font-weight: 700;
  color: var(--ai-text);
}

.batch-range-card.is-active .batch-range-card__label {
  color: var(--ai-blue);
}

.batch-range-card__radio {
  width: 13px;
  height: 13px;
  background: transparent;
  border: 1.5px solid var(--ai-border-strong);
  border-radius: 50%;
}

.batch-range-card.is-active .batch-range-card__radio {
  background: var(--ai-blue);
  border-color: var(--ai-blue);
  box-shadow: inset 0 0 0 3px var(--ai-surface-solid, #fff);
}

.batch-range-card__days {
  font-size: 11px;
  font-weight: 600;
  color: var(--ai-text-2);
}

.batch-range-card__hint {
  font-size: 10px;
  color: var(--ai-text-4);
}

.batch-range-card__dates {
  margin-top: 3px;
  font-family: ui-monospace, "SFMono-Regular", Consolas, monospace;
  font-size: 10px;
  color: var(--ai-text-3);
}

.batch-preview {
  padding: 10px 11px;
  margin-top: 12px;
  background: rgb(59 158 255 / 6%);
  border: 1px dashed rgb(59 158 255 / 28%);
  border-radius: 11px;
}

.batch-preview__head {
  display: flex;
  flex-wrap: wrap;
  gap: 5px;
  align-items: center;
  font-size: 11.5px;
  font-weight: 600;
  color: var(--ai-text);
}

.batch-preview__head .el-icon {
  color: var(--ai-blue);
}

.batch-preview__badge {
  padding: 1px 7px;
  margin-left: auto;
  font-size: 10px;
  font-weight: 600;
  color: var(--ai-blue);
  background: rgb(59 158 255 / 12%);
  border-radius: 999px;
}

.batch-preview__text {
  margin-top: 5px;
  font-size: 12px;
  line-height: 1.65;
  color: var(--ai-text-2);
}

.batch-preview__note {
  margin-top: 5px;
  font-size: 10.5px;
  line-height: 1.6;
  color: var(--ai-text-4);
}

/* 结果 */
.batch-result__banner {
  display: flex;
  gap: 10px;
  align-items: center;
  padding: 12px 13px;
  border: 1px solid transparent;
  border-radius: 13px;
}

.batch-result__banner.is-success {
  color: var(--ai-text);
  background: rgb(16 185 129 / 10%);
  border-color: rgb(16 185 129 / 28%);
}

.batch-result__banner.is-warning {
  color: var(--ai-text);
  background: rgb(245 158 11 / 10%);
  border-color: rgb(245 158 11 / 30%);
}

.batch-result__banner-icon {
  display: inline-flex;
  flex-shrink: 0;
  align-items: center;
  justify-content: center;
  width: 32px;
  height: 32px;
  font-size: 18px;
  border-radius: 10px;
}

.batch-result__banner.is-success .batch-result__banner-icon {
  color: #059669;
  background: rgb(16 185 129 / 14%);
}

.batch-result__banner.is-warning .batch-result__banner-icon {
  color: #b45309;
  background: rgb(245 158 11 / 14%);
}

html.dark .batch-result__banner.is-success .batch-result__banner-icon {
  color: #6ee7b7;
}

html.dark .batch-result__banner.is-warning .batch-result__banner-icon {
  color: #fcd34d;
}

.batch-result__title {
  font-size: 14px;
  font-weight: 700;
  color: var(--ai-text);
}

.batch-result__sub {
  margin-top: 2px;
  font-size: 11px;
  line-height: 1.5;
  color: var(--ai-text-3);
}

.batch-result__block {
  margin-top: 12px;
}

.batch-result__block-title {
  margin-bottom: 6px;
  font-size: 11.5px;
  font-weight: 600;
  color: #059669;
}

.batch-result__block-title.is-skipped {
  color: #b45309;
}

html.dark .batch-result__block-title {
  color: #6ee7b7;
}

html.dark .batch-result__block-title.is-skipped {
  color: #fcd34d;
}

.batch-created-list {
  display: flex;
  flex-wrap: wrap;
  gap: 5px;
}

.batch-created-chip {
  padding: 2px 7px;
  font-family: ui-monospace, "SFMono-Regular", Consolas, monospace;
  font-size: 10.5px;
  color: var(--ai-text-2);
  background: rgb(16 185 129 / 8%);
  border: 1px solid rgb(16 185 129 / 22%);
  border-radius: 6px;
}

.batch-skipped-list {
  display: flex;
  flex-direction: column;
  gap: 5px;
  max-height: 180px;
  overflow-y: auto;
}

.batch-skipped-item {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 8px;
  align-items: baseline;
  padding: 6px 8px;
  font-size: 11.5px;
  background: rgb(245 158 11 / 7%);
  border: 1px solid rgb(245 158 11 / 20%);
  border-radius: 8px;
}

.batch-skipped-item__date {
  font-family: ui-monospace, "SFMono-Regular", Consolas, monospace;
  font-weight: 600;
  color: #b45309;
}

html.dark .batch-skipped-item__date {
  color: #fcd34d;
}

.batch-skipped-item__reason {
  color: var(--ai-text-2);
}

.batch-result__empty,
.batch-result__tip {
  padding: 8px 10px;
  margin-top: 10px;
  font-size: 11px;
  line-height: 1.6;
  color: var(--ai-text-3);
  background: rgb(148 163 184 / 6%);
  border-radius: 9px;
}

.batch-footer {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
  justify-content: space-between;
}

.batch-footer__hint {
  font-size: 11px;
  color: var(--ai-text-4);
}

.batch-footer__btns {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
  justify-content: flex-end;
  margin-left: auto;
}

@media (max-width: 720px) {
  .batch-grid {
    grid-template-columns: 1fr 1fr;
  }

  .batch-field--venue {
    grid-column: 1 / -1;
  }

  .batch-date-field {
    max-width: none;
  }

  .batch-ranges {
    grid-template-columns: 1fr;
  }

  .batch-range-card {
    display: grid;
    grid-template-columns: auto auto 1fr;
    gap: 2px 8px;
    align-items: center;
  }

  .batch-range-card__top {
    display: contents;
  }

  .batch-range-card__radio {
    order: 3;
    justify-self: end;
  }

  .batch-range-card__days {
    order: 1;
  }

  .batch-range-card__hint {
    display: none;
  }

  .batch-range-card__dates {
    grid-column: 1 / -1;
    margin-top: 0;
  }

  .batch-head__sub {
    font-size: 10.5px;
  }

  .batch-footer {
    align-items: stretch;
  }

  .batch-footer__hint {
    width: 100%;
    text-align: left;
  }

  .batch-footer__btns {
    width: 100%;
  }

  .batch-footer__btns .el-button {
    flex: 1;
    margin-left: 0;
  }
}
</style>
