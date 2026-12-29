<script setup lang="ts">
/**
 * 教练端：课程报名学生详情页（/coach/schedules/:id/students）
 * - 从排课卡片“报名学生”组件点击进入；
 * - 展示课程摘要 + 所有报名学生的完整信息（按报名先后排序）；
 * - 支持按状态筛选、按姓名/账号/手机号搜索；
 * - 浅色/深色主题自适应（样式使用 --ai-* 变量）。
 */
import { computed, onMounted, ref, watch } from "vue";
import { useRoute, useRouter } from "vue-router";
import {
  ArrowLeft,
  Clock,
  Location,
  Phone,
  Refresh,
  Search,
  Tickets,
  User
} from "@element-plus/icons-vue";
import { getScheduleStudentsApi } from "@/api/coach";
import type {
  CoachEnrollmentStudent,
  CoachScheduleStudents
} from "@/api/coach";
import { formatDateTime } from "@/utils/date";

defineOptions({ name: "CoachScheduleStudents" });

const route = useRoute();
const router = useRouter();
const WEEKDAYS = ["周日", "周一", "周二", "周三", "周四", "周五", "周六"];

const loading = ref(false);
const detail = ref<CoachScheduleStudents | null>(null);
const error = ref("");
const keyword = ref("");
const statusFilter = ref("all");
let requestSeq = 0;

const scheduleId = computed(() => Number(route.params.id));

const schedule = computed(() => detail.value?.schedule || null);
const total = computed(() => detail.value?.total ?? 0);
const activeCount = computed(() => detail.value?.activeCount ?? 0);
const pendingCount = computed(() => detail.value?.pendingCount ?? 0);
const confirmedCount = computed(() => detail.value?.confirmedCount ?? 0);
const leavePendingCount = computed(() => detail.value?.leavePendingCount ?? 0);
const completedCount = computed(() => detail.value?.completedCount ?? 0);

const STATUS_TEXT: Record<string, string> = {
  pending: "待确认",
  confirmed: "已确认",
  leave_pending: "请假待审批",
  completed: "已完成"
};
const STATUS_TYPE: Record<string, "warning" | "primary" | "success" | "info"> =
  {
    pending: "warning",
    confirmed: "primary",
    leave_pending: "warning",
    completed: "success"
  };

const statusTabs = computed(() => [
  { value: "all", label: "全部", count: total.value },
  { value: "pending", label: "待确认", count: pendingCount.value },
  { value: "confirmed", label: "已确认", count: confirmedCount.value },
  {
    value: "leave_pending",
    label: "请假待审批",
    count: leavePendingCount.value
  },
  { value: "completed", label: "已完成", count: completedCount.value }
]);

/** 报名序号（按接口返回的报名时间升序，不受筛选影响） */
const orderMap = computed(() => {
  const map = new Map<number, number>();
  (detail.value?.students || []).forEach((s, i) => map.set(s.bookingId, i + 1));
  return map;
});

const filteredStudents = computed(() => {
  const list = detail.value?.students || [];
  const kw = keyword.value.trim().toLowerCase();
  return list.filter(s => {
    if (statusFilter.value !== "all" && s.status !== statusFilter.value) {
      return false;
    }
    if (!kw) return true;
    return [s.nickname, s.username, s.phone]
      .filter(Boolean)
      .some(v => String(v).toLowerCase().includes(kw));
  });
});

function shortTime(value?: string | null) {
  return value ? String(value).slice(0, 5) : "--:--";
}
function weekdayOf(date?: string | null) {
  if (!date) return "";
  return WEEKDAYS[new Date(`${date}T00:00:00`).getDay()] || "";
}
function initialOf(name?: string | null) {
  const text = (name || "").trim();
  return text ? Array.from(text)[0] : "?";
}
function avatarClass(student: CoachEnrollmentStudent) {
  return `enroll-avatar--c${Math.abs(Number(student.studentId) || 0) % 6}`;
}
function statusText(status?: string | null) {
  return STATUS_TEXT[status || ""] || status || "未知";
}
function statusType(status?: string | null) {
  return STATUS_TYPE[status || ""] || "info";
}
function dateTime(value?: string | null) {
  return value ? formatDateTime(value) || String(value) : "—";
}

function resetFilters() {
  keyword.value = "";
  statusFilter.value = "all";
}

function goBack() {
  router.push({ name: "CoachSchedules" });
}

async function load() {
  const id = scheduleId.value;
  if (!id || Number.isNaN(id) || id <= 0) {
    detail.value = null;
    error.value = "无效的课程编号";
    return;
  }
  const seq = ++requestSeq;
  loading.value = true;
  error.value = "";
  try {
    const res = await getScheduleStudentsApi(id);
    if (seq !== requestSeq) return;
    detail.value = res;
  } catch (e: any) {
    if (seq !== requestSeq) return;
    detail.value = null;
    error.value = e?.message || "获取报名学生失败";
  } finally {
    if (seq === requestSeq) loading.value = false;
  }
}

onMounted(() => void load());

watch(
  () => route.params.id,
  () => {
    if (route.name !== "CoachScheduleStudents") return;
    resetFilters();
    void load();
  }
);
</script>

<template>
  <div class="enroll-page p-6">
    <!-- 顶部操作 -->
    <div class="enroll-topbar">
      <el-button round @click="goBack">
        <template #icon><ArrowLeft /></template>
        返回排课管理
      </el-button>
      <el-button round :loading="loading" @click="load">
        <template #icon><Refresh /></template>
        刷新
      </el-button>
    </div>

    <!-- 课程摘要 Hero -->
    <el-card v-if="schedule" shadow="never" class="enroll-hero-card">
      <div class="enroll-hero">
        <div class="enroll-hero__main">
          <div class="enroll-hero__eyebrow">课程报名学生 · COURSE ROSTER</div>
          <div class="enroll-hero__row">
            <div class="enroll-date">
              <span class="enroll-date__day">{{
                schedule.scheduleDate?.slice(8, 10) || "--"
              }}</span>
              <span class="enroll-date__month">
                {{ Number(schedule.scheduleDate?.slice(5, 7)) }}月 ·
                {{ weekdayOf(schedule.scheduleDate) }}
              </span>
            </div>
            <div class="enroll-hero__info">
              <h1 class="enroll-hero__title">
                {{ shortTime(schedule.startTime) }} —
                {{ shortTime(schedule.endTime) }}
                <el-tag
                  :type="schedule.status === 1 ? 'success' : 'info'"
                  size="small"
                  effect="light"
                  round
                >
                  {{ schedule.status === 1 ? "启用中 · 可预约" : "已禁用" }}
                </el-tag>
              </h1>
              <div class="enroll-hero__meta">
                <span>
                  <el-icon><Location /></el-icon>
                  {{ schedule.venueName || "场地待定" }}
                </span>
                <span>
                  <el-icon><User /></el-icon>
                  教练 {{ schedule.coachName || "—" }}
                </span>
                <span>
                  <el-icon><Tickets /></el-icon>
                  排课编号 #{{ schedule.id }}
                </span>
                <span class="enroll-hero__date-full">
                  {{ schedule.scheduleDate }}
                  {{ weekdayOf(schedule.scheduleDate) }}
                </span>
              </div>
            </div>
          </div>
          <div class="enroll-hero__note">
            名单按<strong>报名时间先后</strong>排序：排课卡片鼠标悬浮展示前 5
            位，超过 5 位用“…”省略；本页展示全部报名学生信息。
          </div>
        </div>

        <div class="enroll-hero__stats">
          <div class="enroll-stat">
            <b>{{ total }}</b>
            <span>报名学生</span>
          </div>
          <div class="enroll-stat enroll-stat--blue">
            <b>{{ activeCount }}</b>
            <span>当前有效</span>
          </div>
          <div class="enroll-stat enroll-stat--amber">
            <b>{{ pendingCount }}</b>
            <span>待确认</span>
          </div>
          <div class="enroll-stat enroll-stat--green">
            <b>{{ completedCount }}</b>
            <span>已完成</span>
          </div>
        </div>
      </div>
    </el-card>

    <!-- 首次加载 / 错误 -->
    <el-card v-if="loading && !detail" shadow="never" class="mt-4">
      <div v-loading="true" class="enroll-loading-placeholder">
        正在加载报名学生…
      </div>
    </el-card>

    <el-card v-else-if="error && !detail" shadow="never" class="mt-4">
      <el-result icon="warning" title="无法查看报名学生" :sub-title="error">
        <template #extra>
          <el-button type="primary" round @click="load">重试</el-button>
          <el-button round @click="goBack">返回排课管理</el-button>
        </template>
      </el-result>
    </el-card>

    <!-- 报名学生名单 -->
    <el-card v-else-if="detail" shadow="never" class="enroll-list-card mt-4">
      <template #header>
        <div class="enroll-list-head">
          <div class="enroll-list-head__left">
            <span class="enroll-list-head__title">报名学生名单</span>
            <span class="enroll-list-head__sub">
              共 <b>{{ total }}</b> 人 · 按报名先后排序 · 全部学生信息
            </span>
          </div>
          <el-tag type="primary" effect="light" round>
            当前显示 {{ filteredStudents.length }} / {{ total }}
          </el-tag>
        </div>
      </template>

      <div class="enroll-toolbar">
        <div class="enroll-filters" role="tablist" aria-label="按报名状态筛选">
          <button
            v-for="tab in statusTabs"
            :key="tab.value"
            type="button"
            role="tab"
            class="enroll-filter"
            :class="{ 'is-active': statusFilter === tab.value }"
            :aria-selected="statusFilter === tab.value"
            @click="statusFilter = tab.value"
          >
            {{ tab.label }}
            <span class="enroll-filter__count">{{ tab.count }}</span>
          </button>
        </div>
        <el-input
          v-model="keyword"
          class="enroll-search"
          clearable
          placeholder="搜索姓名 / 账号 / 手机号"
          :prefix-icon="Search"
        />
      </div>

      <div class="enroll-list-hint">
        <span>
          报名序号 #1 最早报名；排课卡片 hover 展示前 5 位（#1 ~ #5），第 6
          位起以“…”省略
        </span>
        <span
          v-if="statusFilter !== 'all' || keyword.trim()"
          class="enroll-list-hint__reset"
        >
          <el-button text type="primary" size="small" @click="resetFilters">
            清空筛选
          </el-button>
        </span>
      </div>

      <el-empty
        v-if="filteredStudents.length === 0"
        :description="
          total === 0 ? '该课程暂无报名学生' : '没有符合筛选条件的学生'
        "
        :image-size="96"
      >
        <template v-if="total === 0">
          <div class="text-xs text-gray-400">
            学生预约该排课后，报名信息会出现在这里
          </div>
        </template>
        <el-button v-else round @click="resetFilters">清空筛选</el-button>
      </el-empty>

      <div v-else class="enroll-student-list">
        <div
          v-for="student in filteredStudents"
          :key="student.bookingId"
          class="enroll-student-card"
          :class="`is-${student.status}`"
        >
          <div class="enroll-student__head">
            <span
              class="enroll-student__order"
              :title="`报名序号 #${orderMap.get(student.bookingId)}`"
            >
              #{{ orderMap.get(student.bookingId) }}
            </span>
            <span
              class="enroll-avatar enroll-avatar--lg"
              :class="avatarClass(student)"
            >
              {{ initialOf(student.nickname) }}
            </span>
            <div class="enroll-student__who">
              <div class="enroll-student__name">
                {{ student.nickname }}
                <el-tag
                  :type="statusType(student.status)"
                  size="small"
                  effect="light"
                  round
                >
                  {{ statusText(student.status) }}
                </el-tag>
              </div>
              <div class="enroll-student__sub">
                <span>@{{ student.username || "—" }}</span>
                <i />
                <span>预约单号 #{{ student.bookingId }}</span>
                <i />
                <span>学生 ID {{ student.studentId }}</span>
              </div>
            </div>
            <div class="enroll-student__signup">
              <span class="enroll-student__signup-label">
                <el-icon><Clock /></el-icon>
                报名时间
              </span>
              <span class="enroll-student__signup-value">
                {{ dateTime(student.createTime) }}
              </span>
            </div>
          </div>

          <div class="enroll-student__grid">
            <div class="enroll-field">
              <span class="enroll-field__label">
                <el-icon><Phone /></el-icon>
                手机号
              </span>
              <span class="enroll-field__value">
                {{ student.phone || "未填写" }}
              </span>
            </div>
            <div class="enroll-field">
              <span class="enroll-field__label">学员分组</span>
              <span class="enroll-field__value">
                <el-tag
                  v-if="student.groupName"
                  type="info"
                  effect="plain"
                  size="small"
                  round
                >
                  {{ student.groupName }}
                </el-tag>
                <span v-else class="enroll-field__muted">未分组</span>
              </span>
            </div>
            <div class="enroll-field">
              <span class="enroll-field__label">剩余课时</span>
              <span class="enroll-field__value">
                <b class="enroll-hours">{{ student.remainingHours ?? "—" }}</b>
                <span class="enroll-field__muted">课时</span>
              </span>
            </div>
            <div class="enroll-field">
              <span class="enroll-field__label">确认时间</span>
              <span class="enroll-field__value">
                {{ dateTime(student.confirmTime) }}
              </span>
            </div>
          </div>

          <div
            v-if="student.leaveReason || student.leaveTime"
            class="enroll-leave"
          >
            <span class="enroll-leave__label">请假信息</span>
            <span v-if="student.leaveReason" class="enroll-leave__reason">
              原因：{{ student.leaveReason }}
            </span>
            <span v-if="student.leaveTime" class="enroll-leave__time">
              申请时间：{{ dateTime(student.leaveTime) }}
            </span>
          </div>
        </div>
      </div>
    </el-card>
  </div>
</template>

<style scoped>
.enroll-page {
  min-height: 100%;
}

.enroll-topbar {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 14px;
}

.enroll-hero-card,
.enroll-list-card {
  border-radius: 16px;
}

.enroll-hero {
  display: flex;
  flex-wrap: wrap;
  gap: 22px;
  align-items: stretch;
  justify-content: space-between;
}

.enroll-hero__main {
  flex: 1;
  min-width: min(100%, 420px);
}

.enroll-hero__eyebrow {
  margin-bottom: 12px;
  font-family: ui-monospace, "SFMono-Regular", Consolas, monospace;
  font-size: 10px;
  color: var(--ai-blue);
  letter-spacing: 1.2px;
}

.enroll-hero__row {
  display: flex;
  flex-wrap: wrap;
  gap: 14px;
  align-items: center;
}

.enroll-date {
  display: flex;
  flex-direction: column;
  flex: 0 0 74px;
  align-items: center;
  padding: 10px 6px;
  background: rgb(59 158 255 / 10%);
  border: 1px solid rgb(59 158 255 / 22%);
  border-radius: 14px;
}

.enroll-date__day {
  font-size: 28px;
  font-weight: 800;
  line-height: 1.05;
  color: transparent;
  background: linear-gradient(120deg, #1d4ed8, #7c3aed);
  -webkit-background-clip: text;
  background-clip: text;
  font-variant-numeric: tabular-nums;
}

.enroll-date__month {
  margin-top: 3px;
  font-size: 11px;
  color: var(--ai-text-3);
}

.enroll-hero__info {
  flex: 1;
  min-width: 220px;
}

.enroll-hero__title {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
  margin: 0 0 8px;
  font-size: clamp(22px, 2.4vw, 28px);
  font-weight: 800;
  line-height: 1.25;
  color: var(--ai-text);
  letter-spacing: 0.2px;
}

.enroll-hero__meta {
  display: flex;
  flex-wrap: wrap;
  gap: 6px 16px;
  align-items: center;
  font-size: 12px;
  color: var(--ai-text-3);
}

.enroll-hero__meta > span {
  display: inline-flex;
  gap: 4px;
  align-items: center;
}

.enroll-hero__meta .el-icon {
  color: var(--ai-blue);
}

.enroll-hero__date-full {
  font-family: ui-monospace, "SFMono-Regular", Consolas, monospace;
  font-size: 11px;
  color: var(--ai-text-4);
}

.enroll-hero__note {
  padding: 9px 11px;
  margin-top: 14px;
  font-size: 11.5px;
  line-height: 1.7;
  color: var(--ai-text-3);
  background: rgb(59 158 255 / 6%);
  border: 1px dashed rgb(59 158 255 / 22%);
  border-radius: 10px;
}

.enroll-hero__note strong {
  font-weight: 600;
  color: var(--ai-text-2);
}

.enroll-hero__stats {
  display: grid;
  grid-template-columns: repeat(4, minmax(70px, 1fr));
  gap: 8px;
  align-content: center;
  min-width: min(100%, 330px);
}

.enroll-stat {
  display: flex;
  flex-direction: column;
  gap: 2px;
  align-items: center;
  justify-content: center;
  min-width: 68px;
  padding: 11px 8px;
  background: rgb(148 163 184 / 6%);
  border: 1px solid var(--ai-border);
  border-radius: 12px;
}

.enroll-stat b {
  font-size: 22px;
  font-weight: 800;
  line-height: 1.15;
  color: var(--ai-text);
  font-variant-numeric: tabular-nums;
}

.enroll-stat span {
  font-size: 10.5px;
  color: var(--ai-text-3);
  white-space: nowrap;
}

.enroll-stat--blue b {
  color: var(--ai-blue);
}

.enroll-stat--amber b {
  color: #f59e0b;
}

.enroll-stat--green b {
  color: #10b981;
}

html.dark .enroll-stat--amber b {
  color: #fbbf24;
}

html.dark .enroll-stat--green b {
  color: #34d399;
}

.enroll-loading-placeholder {
  min-height: 180px;
}

.enroll-list-head {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
  justify-content: space-between;
}

.enroll-list-head__left {
  display: flex;
  flex-wrap: wrap;
  gap: 6px 10px;
  align-items: baseline;
}

.enroll-list-head__title {
  font-size: 15px;
  font-weight: 700;
  color: var(--ai-text);
}

.enroll-list-head__sub {
  font-size: 11.5px;
  color: var(--ai-text-3);
}

.enroll-list-head__sub b {
  color: var(--ai-text);
}

.enroll-toolbar {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 10px;
}

.enroll-filters {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  padding: 4px;
  background: rgb(148 163 184 / 7%);
  border: 1px solid var(--ai-border);
  border-radius: 11px;
}

.enroll-filter {
  display: inline-flex;
  gap: 5px;
  align-items: center;
  padding: 5px 10px;
  font: inherit;
  font-size: 12px;
  color: var(--ai-text-3);
  cursor: pointer;
  background: transparent;
  border: 1px solid transparent;
  border-radius: 8px;
  transition: all 0.16s ease;
}

.enroll-filter:hover {
  color: var(--ai-text);
  background: rgb(148 163 184 / 8%);
}

.enroll-filter.is-active {
  font-weight: 600;
  color: #fff;
  background: linear-gradient(135deg, #3b9eff, #2f7df6);
  box-shadow: 0 4px 12px rgb(47 125 246 / 24%);
}

.enroll-filter__count {
  min-width: 16px;
  padding: 0 4px;
  font-size: 10px;
  line-height: 16px;
  color: inherit;
  text-align: center;
  background: rgb(148 163 184 / 14%);
  border-radius: 999px;
}

.enroll-filter.is-active .enroll-filter__count {
  background: rgb(255 255 255 / 24%);
}

.enroll-search {
  width: 260px;
  max-width: 100%;
}

.enroll-list-hint {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 10px;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 12px;
  font-size: 11px;
  color: var(--ai-text-4);
}

.enroll-list-hint__reset {
  flex-shrink: 0;
}

.enroll-student-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.enroll-student-card {
  position: relative;
  padding: 13px 14px;
  overflow: hidden;
  background: rgb(148 163 184 / 4%);
  border: 1px solid var(--ai-border);
  border-radius: 14px;
  transition:
    border-color 0.18s ease,
    box-shadow 0.18s ease;
}

.enroll-student-card::before {
  position: absolute;
  top: 0;
  bottom: 0;
  left: 0;
  width: 3px;
  content: "";
  background: #94a3b8;
}

.enroll-student-card.is-pending::before {
  background: #f59e0b;
}

.enroll-student-card.is-confirmed::before {
  background: #3b9eff;
}

.enroll-student-card.is-leave_pending::before {
  background: #f59e0b;
}

.enroll-student-card.is-completed::before {
  background: #10b981;
}

.enroll-student-card:hover {
  border-color: rgb(59 158 255 / 32%);
  box-shadow: 0 6px 22px rgb(15 23 42 / 7%);
}

.enroll-student__head {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  align-items: center;
}

.enroll-student__order {
  flex: 0 0 30px;
  font-family: ui-monospace, "SFMono-Regular", Consolas, monospace;
  font-size: 11px;
  font-weight: 700;
  color: var(--ai-text-4);
  text-align: center;
}

.enroll-student__who {
  flex: 1;
  min-width: 160px;
}

.enroll-student__name {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  align-items: center;
  font-size: 15px;
  font-weight: 700;
  color: var(--ai-text);
}

.enroll-student__sub {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 8px;
  align-items: center;
  margin-top: 3px;
  font-family: ui-monospace, "SFMono-Regular", Consolas, monospace;
  font-size: 10.5px;
  color: var(--ai-text-4);
}

.enroll-student__sub i {
  width: 3px;
  height: 3px;
  background: var(--ai-text-4);
  border-radius: 50%;
  opacity: 0.6;
}

.enroll-student__signup {
  display: flex;
  flex-direction: column;
  gap: 2px;
  align-items: flex-end;
  flex-shrink: 0;
}

.enroll-student__signup-label {
  display: inline-flex;
  gap: 3px;
  align-items: center;
  font-size: 10px;
  color: var(--ai-text-4);
}

.enroll-student__signup-value {
  font-family: ui-monospace, "SFMono-Regular", Consolas, monospace;
  font-size: 11.5px;
  font-weight: 500;
  color: var(--ai-text-2);
  white-space: nowrap;
}

.enroll-student__grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 8px 14px;
  padding-top: 10px;
  margin-top: 10px;
  border-top: 1px dashed var(--ai-border);
}

.enroll-field {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.enroll-field__label {
  display: inline-flex;
  gap: 3px;
  align-items: center;
  font-size: 10px;
  color: var(--ai-text-4);
}

.enroll-field__value {
  display: inline-flex;
  flex-wrap: wrap;
  gap: 4px;
  align-items: center;
  font-size: 12.5px;
  font-weight: 500;
  color: var(--ai-text-2);
  overflow-wrap: anywhere;
}

.enroll-field__muted {
  font-weight: 400;
  color: var(--ai-text-4);
}

.enroll-hours {
  font-size: 15px;
  font-weight: 700;
  color: var(--ai-blue);
  font-variant-numeric: tabular-nums;
}

.enroll-leave {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 12px;
  align-items: center;
  padding: 7px 10px;
  margin-top: 9px;
  font-size: 11.5px;
  color: #b45309;
  background: rgb(251 191 36 / 9%);
  border: 1px solid rgb(251 191 36 / 22%);
  border-radius: 9px;
}

html.dark .enroll-leave {
  color: #fcd34d;
}

.enroll-leave__label {
  font-weight: 700;
}

.enroll-leave__time {
  color: var(--ai-text-3);
}

@media (max-width: 900px) {
  .enroll-student__grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 768px) {
  .enroll-hero {
    gap: 14px;
  }

  .enroll-hero__stats {
    width: 100%;
    min-width: 0;
  }

  .enroll-search {
    width: 100%;
  }

  .enroll-toolbar {
    align-items: stretch;
  }

  .enroll-filters {
    width: 100%;
    overflow-x: auto;
  }

  .enroll-student__signup {
    align-items: flex-start;
    width: 100%;
    padding-left: 40px;
  }
}

@media (max-width: 520px) {
  .enroll-student__grid {
    grid-template-columns: 1fr;
  }

  .enroll-hero__stats {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
</style>
