<script setup lang="ts">
/**
 * 教练端“查看课程报名学生”组件（排课卡片内使用）：
 * - 默认展示前 5 位报名学生的头像（按报名先后），>5 时末尾用“…”省略；
 * - 鼠标悬浮展示前 5 位学生（姓名/状态/报名时间），>5 时用“…”提示还有更多；
 * - 点击整个组件或浮层进入报名学生详情页（完整名单）。
 */
import { computed, onActivated, onMounted, ref, watch } from "vue";
import { useRouter } from "vue-router";
import { ArrowRight, Clock, User } from "@element-plus/icons-vue";
import { getScheduleStudentsApi } from "@/api/coach";
import type {
  CoachEnrollmentStudent,
  CoachScheduleStudents
} from "@/api/coach";
import type { ScheduleVO } from "@/api/types";
import { formatDateTime } from "@/utils/date";

defineOptions({ name: "ScheduleEnrollPreview" });

const PREVIEW_LIMIT = 5;

const props = defineProps<{
  schedule: ScheduleVO;
}>();

const router = useRouter();
const loading = ref(false);
const data = ref<CoachScheduleStudents | null>(null);
const error = ref("");
let lastLoadAt = 0;
let requestSeq = 0;

const total = computed(() => data.value?.total ?? 0);
const previewStudents = computed(() =>
  (data.value?.students || []).slice(0, PREVIEW_LIMIT)
);
const moreCount = computed(() => Math.max(0, total.value - PREVIEW_LIMIT));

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

function initialOf(name?: string | null) {
  const text = (name || "").trim();
  return text ? Array.from(text)[0] : "?";
}
function statusText(status?: string | null) {
  return STATUS_TEXT[status || ""] || status || "未知";
}
function statusType(status?: string | null) {
  return STATUS_TYPE[status || ""] || "info";
}
function avatarClass(student: CoachEnrollmentStudent) {
  return `enroll-avatar--c${Math.abs(Number(student.studentId) || 0) % 6}`;
}
function shortDateTime(value?: string | null) {
  if (!value) return "";
  const formatted = formatDateTime(value);
  return formatted ? formatted.slice(5, 16) : String(value).slice(5, 16);
}
function shortClock(value?: string | null) {
  return value ? String(value).slice(0, 5) : "--:--";
}

async function load(force = false) {
  const id = Number(props.schedule?.id);
  if (!id) return;
  if (!force && Date.now() - lastLoadAt < 500) return;
  lastLoadAt = Date.now();
  const seq = ++requestSeq;
  loading.value = true;
  error.value = "";
  try {
    const res = await getScheduleStudentsApi(id);
    if (seq !== requestSeq) return;
    data.value = res;
  } catch (e: any) {
    if (seq !== requestSeq) return;
    error.value = e?.message || "获取报名学生失败";
  } finally {
    if (seq === requestSeq) loading.value = false;
  }
}

function goDetail() {
  const id = Number(props.schedule?.id);
  if (!id) return;
  router.push({
    name: "CoachScheduleStudents",
    params: { id: String(id) }
  });
}

function handlePopoverShow() {
  if (!data.value && !loading.value) {
    void load(true);
  }
}

onMounted(() => void load(true));
onActivated(() => void load());
watch(
  () => [
    props.schedule?.id,
    props.schedule?.bookedCount,
    props.schedule?.status
  ],
  () => void load(true)
);
</script>

<template>
  <el-popover
    placement="top-start"
    trigger="hover"
    :width="372"
    :show-after="120"
    :hide-after="100"
    :persistent="false"
    :teleported="true"
    popper-class="enroll-popover"
    @show="handlePopoverShow"
  >
    <template #reference>
      <button
        type="button"
        class="enroll-preview"
        :class="{
          'is-loading': loading && !data,
          'is-empty': !!data && total === 0,
          'is-error': !!error && !data
        }"
        :aria-label="
          data
            ? `查看课程报名学生，共 ${total} 人，点击进入详情页`
            : '查看课程报名学生'
        "
        :title="
          data
            ? `报名学生共 ${total} 人（含已完成）· 点击查看全部学生信息`
            : '查看课程报名学生'
        "
        @click="goDetail"
      >
        <span class="enroll-preview__label">
          <el-icon><User /></el-icon>
          报名学生
        </span>

        <template v-if="data && total > 0">
          <span class="enroll-preview__avatars">
            <span
              v-for="student in previewStudents"
              :key="student.bookingId"
              class="enroll-avatar enroll-avatar--sm"
              :class="avatarClass(student)"
              :title="student.nickname"
            >
              {{ initialOf(student.nickname) }}
            </span>
            <span
              v-if="total > PREVIEW_LIMIT"
              class="enroll-avatar enroll-avatar--sm enroll-avatar--more"
              aria-hidden="true"
              >…</span
            >
          </span>
          <span class="enroll-preview__count">{{ total }} 人</span>
          <el-icon class="enroll-preview__arrow"><ArrowRight /></el-icon>
        </template>
        <span v-else-if="data && total === 0" class="enroll-preview__empty">
          暂无人报名
          <el-icon class="enroll-preview__arrow"><ArrowRight /></el-icon>
        </span>
        <span v-else-if="loading" class="enroll-preview__hint">加载中…</span>
        <span v-else-if="error" class="enroll-preview__hint"
          >查看报名学生
          <el-icon class="enroll-preview__arrow"><ArrowRight /></el-icon>
        </span>
        <span v-else class="enroll-preview__hint">查看报名学生</span>
      </button>
    </template>

    <div
      class="enroll-pop"
      role="button"
      tabindex="0"
      aria-label="查看全部报名学生"
      @click="goDetail"
      @keyup.enter="goDetail"
    >
      <div class="enroll-pop__head">
        <div>
          <div class="enroll-pop__eyebrow">报名学生 · 含已完成</div>
          <div class="enroll-pop__title">
            {{ schedule.scheduleDate }}
            {{ shortClock(schedule.startTime) }} —
            {{ shortClock(schedule.endTime) }} — 共 <b>{{ total }}</b> 人
          </div>
        </div>
        <span v-if="loading && !data" class="enroll-pop__loading">加载中…</span>
      </div>

      <template v-if="data && total > 0">
        <div class="enroll-pop__list">
          <div
            v-for="(student, index) in previewStudents"
            :key="student.bookingId"
            class="enroll-pop__row"
          >
            <span
              class="enroll-avatar enroll-avatar--sm"
              :class="avatarClass(student)"
              >{{ initialOf(student.nickname) }}</span
            >
            <span class="enroll-pop__who">
              <span class="enroll-pop__name">
                <span class="enroll-pop__order">{{ index + 1 }}</span>
                {{ student.nickname }}
                <span class="enroll-pop__username"
                  >@{{ student.username || "—" }}</span
                >
              </span>
              <span class="enroll-pop__meta">
                {{ student.phone || "未填手机号" }}
                <template v-if="student.groupName">
                  · {{ student.groupName }}
                </template>
                · 剩余 {{ student.remainingHours ?? "—" }} 课时
              </span>
            </span>
            <span class="enroll-pop__side">
              <el-tag
                :type="statusType(student.status)"
                size="small"
                effect="light"
                round
              >
                {{ statusText(student.status) }}
              </el-tag>
              <span class="enroll-pop__time">
                <el-icon><Clock /></el-icon>
                {{ shortDateTime(student.createTime) }} 报名
              </span>
            </span>
          </div>
        </div>

        <div
          v-if="total > PREVIEW_LIMIT"
          class="enroll-pop__more"
          data-testid="enroll-more"
        >
          <span class="enroll-pop__dots">…</span>
          还有 <b>{{ moreCount }}</b> 位学生，点击查看全部
        </div>
        <div v-else class="enroll-pop__all">已展示全部报名学生</div>

        <div class="enroll-pop__foot">
          <span
            >按报名先后排序 · 仅展示前
            {{ Math.min(total, PREVIEW_LIMIT) }} 位</span
          >
          <span class="enroll-pop__go">
            查看全部 {{ total }} 位学生
            <el-icon><ArrowRight /></el-icon>
          </span>
        </div>
      </template>

      <div v-else-if="loading" class="enroll-pop__state">正在加载报名学生…</div>
      <div v-else-if="error" class="enroll-pop__state enroll-pop__state--error">
        {{ error }}，点击查看详情页
      </div>
      <div v-else class="enroll-pop__state">
        暂无人报名，学生预约后会出现在这里
      </div>
    </div>
  </el-popover>
</template>
