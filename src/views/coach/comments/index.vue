<template>
  <div class="p-6 coach-comments">
    <!-- 头部：说明 + 统计 -->
    <div class="comments-hero">
      <div class="comments-hero__main">
        <div class="comments-hero__eyebrow">
          <el-icon><ChatDotRound /></el-icon>
          COACH · 课后反馈
        </div>
        <div class="comments-hero__title">课堂评语</div>
        <div class="comments-hero__sub">
          每节课后，为学生记录一句鼓励与下一次练习建议。写下的评语会展示在学生端「课堂评语」与「上课历史」；同一节课的每位学生各写一条，可随时修改或撤回。
        </div>
      </div>
      <div class="comments-hero__stats">
        <div class="comments-stat">
          <div class="comments-stat__num">{{ summary.total }}</div>
          <div class="comments-stat__label">已完成课次</div>
        </div>
        <div class="comments-stat is-done">
          <div class="comments-stat__num">{{ summary.commented }}</div>
          <div class="comments-stat__label">已写评语</div>
        </div>
        <div class="comments-stat is-pending">
          <div class="comments-stat__num">{{ summary.pending }}</div>
          <div class="comments-stat__label">待写评语</div>
        </div>
        <div class="comments-stat is-rating">
          <div class="comments-stat__num">
            {{
              summary.averageRating == null
                ? "—"
                : summary.averageRating.toFixed(1)
            }}
            <small v-if="summary.averageRating != null">/5</small>
          </div>
          <div class="comments-stat__label">
            平均评分<span v-if="summary.ratedCount > 0"
              >（{{ summary.ratedCount }} 条）</span
            >
          </div>
        </div>
      </div>
    </div>

    <el-card shadow="never" class="comments-panel">
      <template #header>
        <div class="comments-toolbar">
          <div class="comments-tabs" role="tablist" aria-label="评语筛选">
            <button
              v-for="tab in tabs"
              :key="tab.key"
              type="button"
              role="tab"
              class="comments-tab"
              :class="{ 'is-active': statusFilter === tab.key }"
              :aria-selected="statusFilter === tab.key"
              @click="switchTab(tab.key)"
            >
              {{ tab.label }}
              <span class="comments-tab__count">{{ tab.count }}</span>
            </button>
          </div>
          <div class="comments-search">
            <el-input
              v-model="keyword"
              class="comments-search__input"
              placeholder="搜索学生昵称 / 用户名"
              clearable
              :prefix-icon="Search"
              @keyup.enter="handleSearch"
              @clear="handleSearch"
            />
            <el-button
              type="primary"
              round
              :icon="Search"
              @click="handleSearch"
            >
              搜索
            </el-button>
            <el-button
              round
              :icon="Refresh"
              :loading="loading"
              @click="fetchAll"
            >
              刷新
            </el-button>
          </div>
        </div>
        <div class="comments-hint">
          <el-icon><InfoFilled /></el-icon>
          仅
          <b>已完成</b>
          的课程可写评语；待写优先展示，写完后自动归入“已写评语”。评语 1~500
          字，评分与标签可选。
          <span v-if="keyword.trim()" class="comments-hint__kw">
            当前搜索：<b>{{ keyword.trim() }}</b>
            <button type="button" @click="resetSearch">清除</button>
          </span>
        </div>
      </template>

      <div v-loading="loading" class="comments-list">
        <el-empty
          v-if="!loading && tasks.length === 0"
          :description="emptyText"
          :image-size="96"
        >
          <div class="text-xs text-gray-400">
            {{ emptyHint }}
          </div>
          <el-button
            v-if="statusFilter !== 'all' || keyword.trim()"
            round
            class="mt-3"
            @click="resetFilters"
          >
            查看全部课次
          </el-button>
        </el-empty>

        <div
          v-for="row in tasks"
          :key="row.bookingId"
          class="comment-card"
          :class="row.comment ? 'is-done' : 'is-pending'"
          :data-booking-id="row.bookingId"
        >
          <div class="cc-head">
            <div class="cc-student">
              <span class="cc-avatar">{{ initialOf(row.studentName) }}</span>
              <div class="cc-who">
                <div class="cc-name">
                  {{ row.studentName }}
                  <span class="cc-lesson">已完成课程</span>
                </div>
                <div class="cc-meta">
                  <span class="cc-meta__item">
                    <el-icon><Calendar /></el-icon>
                    {{ row.scheduleDate }} {{ weekdayOf(row.scheduleDate) }}
                  </span>
                  <span class="cc-meta__item">
                    <el-icon><Clock /></el-icon>
                    {{ shortTime(row.startTime) }}–{{ shortTime(row.endTime) }}
                  </span>
                  <span class="cc-meta__item">
                    <el-icon><Location /></el-icon>
                    {{ row.venueName || "场地" }}
                  </span>
                </div>
              </div>
            </div>
            <el-tag
              :type="row.comment ? 'success' : 'warning'"
              effect="light"
              round
              size="small"
              class="cc-status"
            >
              {{ row.comment ? "已写评语" : "待写评语" }}
            </el-tag>
          </div>

          <!-- 已写：评分 + 标签 + 正文 -->
          <div v-if="row.comment" class="cc-comment">
            <div class="cc-comment__top">
              <div class="cc-rating">
                <template v-if="row.comment.rating">
                  <el-icon
                    v-for="n in 5"
                    :key="n"
                    class="cc-rating__star"
                    :class="{ 'is-on': n <= row.comment.rating }"
                  >
                    <StarFilled v-if="n <= row.comment.rating" />
                    <Star v-else />
                  </el-icon>
                  <span class="cc-rating__value"
                    >{{ row.comment.rating }}.0</span
                  >
                </template>
                <span v-else class="cc-rating__none">未评分</span>
              </div>
              <div v-if="row.comment.tags?.length" class="cc-tags">
                <span v-for="tag in row.comment.tags" :key="tag" class="cc-tag">
                  {{ tag }}
                </span>
              </div>
            </div>
            <div class="cc-content">{{ row.comment.content }}</div>
            <div class="cc-updated">
              最近更新：{{ formatDateTime(row.comment.updateTime) }}
              <span
                v-if="
                  row.comment.createTime &&
                  row.comment.updateTime !== row.comment.createTime
                "
              >
                · 首次撰写：{{ formatDateTime(row.comment.createTime) }}
              </span>
            </div>
          </div>
          <!-- 待写 -->
          <div v-else class="cc-pending">
            <el-icon><EditPen /></el-icon>
            <div>
              <div class="cc-pending__title">还没有写评语</div>
              <div class="cc-pending__sub">
                课后花 1 分钟，记录
                {{ row.studentName }} 今天的课堂表现、进步点与练习建议吧。
              </div>
            </div>
          </div>

          <div class="cc-foot">
            <span class="cc-foot__hint">
              {{
                row.comment
                  ? "评语已同步给学生，可随时修改或撤回"
                  : "仅已完成课程可写；保存后学生即可看到"
              }}
            </span>
            <div class="cc-actions">
              <template v-if="canManageComment">
                <el-button
                  v-if="row.comment"
                  text
                  type="danger"
                  size="small"
                  :icon="Delete"
                  class="cc-withdraw"
                  @click="withdraw(row)"
                >
                  撤回
                </el-button>
                <el-button
                  :type="row.comment ? 'default' : 'primary'"
                  round
                  :icon="EditPen"
                  class="cc-write"
                  @click="openEditor(row)"
                >
                  {{ row.comment ? "修改评语" : "写评语" }}
                </el-button>
              </template>
              <span v-else class="cc-no-perm">当前账号无评语撰写权限</span>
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
          layout="total, sizes, prev, pager, next"
          background
          @current-change="handlePageChange"
          @size-change="handleSizeChange"
        />
      </div>
    </el-card>

    <!-- 撰写 / 修改评语 -->
    <CommentEditorDialog
      v-model="editorVisible"
      :target="editorTarget"
      @saved="handleSaved"
    />
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from "vue";
import { ElMessage, ElMessageBox } from "element-plus";
import {
  Calendar,
  ChatDotRound,
  Clock,
  Delete,
  EditPen,
  InfoFilled,
  Location,
  Refresh,
  Search,
  Star,
  StarFilled
} from "@element-plus/icons-vue";
import {
  deleteCourseCommentApi,
  getCommentSummaryApi,
  getCommentTasksApi
} from "@/api/coach";
import type {
  CoachCommentSummary,
  CoachCommentTask,
  CourseComment
} from "@/api/coach";
import { formatDateTime } from "@/utils/date";
import { getFallbackPageNum, normalizePageResult } from "@/utils/pagination";
import { hasPerms } from "@/utils/auth";
import CommentEditorDialog from "./components/CommentEditorDialog.vue";
import type { CommentEditorTarget } from "./components/CommentEditorDialog.vue";

defineOptions({ name: "CoachComments" });

const WEEKDAYS = ["周日", "周一", "周二", "周三", "周四", "周五", "周六"];
const canManageComment = hasPerms("coach:comment:manage");

const loading = ref(false);
const tasks = ref<CoachCommentTask[]>([]);
const total = ref(0);
const pageNum = ref(1);
const pageSize = ref(10);
const statusFilter = ref<"all" | "pending" | "done">("all");
const keyword = ref("");

const summary = reactive<CoachCommentSummary>({
  total: 0,
  commented: 0,
  pending: 0,
  ratedCount: 0,
  averageRating: null
});

const editorVisible = ref(false);
const editorTarget = ref<CommentEditorTarget | null>(null);

const tabs = computed(() => [
  { key: "all" as const, label: "全部", count: summary.total },
  { key: "pending" as const, label: "待写评语", count: summary.pending },
  { key: "done" as const, label: "已写评语", count: summary.commented }
]);

const emptyText = computed(() => {
  if (keyword.value.trim()) return "没有找到匹配的学生课次";
  if (statusFilter.value === "pending")
    return "太棒了，所有已完成课程都写好评语了";
  if (statusFilter.value === "done") return "还没有写过评语";
  return "还没有已完成课程";
});
const emptyHint = computed(() => {
  if (keyword.value.trim()) return "换个学生昵称 / 用户名试试，或清除搜索条件";
  if (statusFilter.value === "pending")
    return "可以切到“全部”或“已写评语”查看已写内容";
  if (statusFilter.value === "done")
    return "完成课程后，可在“待写评语”中为每位学生撰写";
  return "学生完成课程后，这里会出现待写评语的任务";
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

async function fetchSummary() {
  try {
    const s = await getCommentSummaryApi();
    summary.total = Number(s?.total ?? 0);
    summary.commented = Number(s?.commented ?? 0);
    summary.pending = Number(s?.pending ?? 0);
    summary.ratedCount = Number(s?.ratedCount ?? 0);
    summary.averageRating =
      s?.averageRating == null ? null : Number(s.averageRating);
  } catch (e: any) {
    // 权限/网络错误由列表请求统一提示，避免重复弹窗
  }
}

async function fetchTasks() {
  loading.value = true;
  try {
    const params: any = {
      pageNum: pageNum.value,
      pageSize: pageSize.value,
      status: statusFilter.value
    };
    const kw = keyword.value.trim();
    if (kw) params.keyword = kw;
    const res = normalizePageResult(
      await getCommentTasksApi(params),
      pageNum.value,
      pageSize.value
    );
    tasks.value = res.list as CoachCommentTask[];
    total.value = res.total;
    // 撤回/筛选后当前页可能为空，回退到有效页
    const fallback = getFallbackPageNum(
      pageNum.value,
      tasks.value.length,
      total.value,
      pageSize.value
    );
    if (fallback != null && fallback !== pageNum.value) {
      pageNum.value = fallback;
      await fetchTasks();
    }
  } catch (e: any) {
    ElMessage.error(e?.message || "获取课堂评语列表失败");
  } finally {
    loading.value = false;
  }
}

async function fetchAll() {
  await Promise.all([fetchSummary(), fetchTasks()]);
}

function switchTab(key: "all" | "pending" | "done") {
  if (statusFilter.value === key) return;
  statusFilter.value = key;
  pageNum.value = 1;
  fetchTasks();
}
function handleSearch() {
  pageNum.value = 1;
  fetchAll();
}
function resetSearch() {
  keyword.value = "";
  pageNum.value = 1;
  fetchAll();
}
function resetFilters() {
  statusFilter.value = "all";
  keyword.value = "";
  pageNum.value = 1;
  fetchAll();
}
function handlePageChange(p: number) {
  pageNum.value = p;
  fetchTasks();
}
function handleSizeChange(s: number) {
  pageSize.value = s;
  pageNum.value = 1;
  fetchTasks();
}

function openEditor(row: CoachCommentTask) {
  editorTarget.value = {
    bookingId: row.bookingId,
    studentName: row.studentName,
    scheduleDate: row.scheduleDate,
    startTime: row.startTime,
    endTime: row.endTime,
    venueName: row.venueName,
    comment: row.comment
  };
  editorVisible.value = true;
}

async function handleSaved(_comment: CourseComment) {
  await fetchAll();
}

async function withdraw(row: CoachCommentTask) {
  try {
    await ElMessageBox.confirm(
      `确认撤回对「${row.studentName}」${row.scheduleDate} 这节课的评语吗？撤回后学生端将不再显示，可随时重新撰写。`,
      "撤回评语",
      {
        type: "warning",
        confirmButtonText: "确认撤回",
        cancelButtonText: "再想想",
        confirmButtonClass: "el-button--danger"
      }
    );
  } catch {
    return;
  }
  try {
    await deleteCourseCommentApi(row.bookingId);
    ElMessage.success("评语已撤回");
    await fetchAll();
  } catch (e: any) {
    ElMessage.error(e?.message || "撤回评语失败");
  }
}

onMounted(() => {
  fetchAll();
});
</script>

<style scoped>
.coach-comments {
  max-width: 1240px;
}

/* ---------- 头部 ---------- */
.comments-hero {
  position: relative;
  display: flex;
  flex-wrap: wrap;
  gap: 16px 24px;
  align-items: center;
  justify-content: space-between;
  padding: 18px 20px;
  margin-bottom: 16px;
  overflow: hidden;
  background: radial-gradient(
      480px 180px at 100% 0%,
      rgb(139 92 246 / 16%),
      transparent 70%
    ),
    radial-gradient(
      420px 180px at 0% 100%,
      rgb(20 184 166 / 12%),
      transparent 70%
    ),
    linear-gradient(135deg, rgb(59 158 255 / 12%), rgb(139 92 246 / 7%));
  border: 1px solid var(--ai-border);
  border-radius: 16px;
}

.comments-hero__main {
  flex: 1 1 330px;
  min-width: 0;
}

.comments-hero__eyebrow {
  display: inline-flex;
  gap: 5px;
  align-items: center;
  font-size: 10.5px;
  font-weight: 700;
  color: var(--ai-blue);
  letter-spacing: 0.6px;
}

.comments-hero__title {
  margin-top: 4px;
  font-size: 23px;
  font-weight: 800;
  color: var(--ai-text);
  letter-spacing: 0.2px;
}

.comments-hero__sub {
  max-width: 620px;
  margin-top: 4px;
  font-size: 12px;
  line-height: 1.75;
  color: var(--ai-text-3);
}

.comments-hero__stats {
  display: grid;
  flex: 0 1 500px;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 8px;
}

.comments-stat {
  padding: 9px 10px;
  text-align: center;
  background: rgb(255 255 255 / 58%);
  border: 1px solid var(--ai-border);
  border-radius: 11px;
  backdrop-filter: blur(6px);
}

html.dark .comments-stat {
  background: rgb(13 20 28 / 58%);
}

.comments-stat__num {
  font-size: 22px;
  font-weight: 800;
  line-height: 1.15;
  color: var(--ai-text);
  font-variant-numeric: tabular-nums;
}

.comments-stat__num small {
  margin-left: 1px;
  font-size: 10px;
  font-weight: 500;
  color: var(--ai-text-4);
}

.comments-stat__label {
  margin-top: 2px;
  font-size: 10px;
  color: var(--ai-text-3);
  white-space: nowrap;
}

.comments-stat.is-done .comments-stat__num {
  color: #059669;
}

.comments-stat.is-pending .comments-stat__num {
  color: #d97706;
}

.comments-stat.is-rating .comments-stat__num {
  color: #f59e0b;
}

html.dark .comments-stat.is-done .comments-stat__num {
  color: #6ee7b7;
}

html.dark .comments-stat.is-pending .comments-stat__num {
  color: #fcd34d;
}

/* ---------- 工具栏 ---------- */
.comments-panel {
  border-radius: 16px;
}

.comments-panel :deep(.el-card__header) {
  padding: 12px 16px 10px;
  border-bottom: 1px solid var(--ai-border);
}

.comments-panel :deep(.el-card__body) {
  padding: 14px 16px 18px;
}

.comments-toolbar {
  display: flex;
  flex-wrap: wrap;
  gap: 8px 12px;
  align-items: center;
  justify-content: space-between;
}

.comments-tabs {
  display: inline-flex;
  flex-wrap: wrap;
  gap: 4px;
  padding: 3px;
  background: rgb(148 163 184 / 8%);
  border-radius: 999px;
}

.comments-tab {
  display: inline-flex;
  gap: 5px;
  align-items: center;
  padding: 6px 12px;
  font: inherit;
  font-size: 12.5px;
  font-weight: 500;
  color: var(--ai-text-2);
  cursor: pointer;
  background: transparent;
  border: 0;
  border-radius: 999px;
  transition: all 0.16s ease;
}

.comments-tab:hover {
  color: var(--ai-text);
}

.comments-tab.is-active {
  font-weight: 700;
  color: var(--ai-blue);
  background: var(--ai-surface-solid);
  box-shadow: 0 2px 8px rgb(15 23 42 / 8%);
}

.comments-tab__count {
  min-width: 17px;
  padding: 0 5px;
  font-size: 10px;
  font-weight: 700;
  line-height: 16px;
  color: var(--ai-text-3);
  text-align: center;
  background: rgb(148 163 184 / 15%);
  border-radius: 999px;
  font-variant-numeric: tabular-nums;
}

.comments-tab.is-active .comments-tab__count {
  color: #fff;
  background: var(--ai-blue);
}

.comments-search {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  align-items: center;
}

.comments-search__input {
  width: 220px;
}

.comments-search :deep(.el-button) {
  margin-left: 0;
}

.comments-hint {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 6px;
  align-items: center;
  margin-top: 9px;
  font-size: 11px;
  line-height: 1.6;
  color: var(--ai-text-4);
}

.comments-hint b {
  font-weight: 600;
  color: var(--ai-text-2);
}

.comments-hint .el-icon {
  color: var(--ai-blue);
}

.comments-hint__kw {
  padding-left: 6px;
  margin-left: 4px;
  border-left: 1px solid var(--ai-border);
}

.comments-hint__kw button {
  padding: 0 4px;
  margin-left: 3px;
  font: inherit;
  color: var(--ai-blue);
  cursor: pointer;
  background: transparent;
  border: 0;
}

/* ---------- 列表卡片 ---------- */
.comments-list {
  min-height: 180px;
}

.comment-card {
  position: relative;
  padding: 13px 15px 11px;
  margin-bottom: 11px;
  background: var(--ai-surface-solid);
  border: 1px solid var(--ai-border);
  border-left: 3px solid var(--ai-border-strong);
  border-radius: 13px;
  transition: all 0.16s ease;
}

html.dark .comment-card {
  background: rgb(14 21 30 / 55%);
}

.comment-card:last-child {
  margin-bottom: 0;
}

.comment-card:hover {
  border-color: var(--ai-border-strong);
  box-shadow: 0 6px 20px rgb(15 23 42 / 7%);
}

.comment-card.is-pending {
  border-left-color: #f59e0b;
  background: linear-gradient(90deg, rgb(245 158 11 / 5%), transparent 42%),
    var(--ai-surface-solid);
}

html.dark .comment-card.is-pending {
  background: linear-gradient(90deg, rgb(245 158 11 / 8%), transparent 42%),
    rgb(14 21 30 / 55%);
}

.comment-card.is-done {
  border-left-color: #10b981;
}

.cc-head {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: flex-start;
  justify-content: space-between;
}

.cc-student {
  display: flex;
  gap: 9px;
  align-items: center;
  min-width: 0;
}

.cc-avatar {
  display: inline-flex;
  flex: 0 0 36px;
  align-items: center;
  justify-content: center;
  width: 36px;
  height: 36px;
  font-size: 15px;
  font-weight: 700;
  color: var(--ai-blue);
  background: linear-gradient(
    135deg,
    rgb(59 158 255 / 16%),
    rgb(139 92 246 / 12%)
  );
  border-radius: 50%;
}

.comment-card.is-pending .cc-avatar {
  color: #d97706;
  background: rgb(245 158 11 / 12%);
}

.cc-who {
  min-width: 0;
}

.cc-name {
  display: flex;
  flex-wrap: wrap;
  gap: 3px 7px;
  align-items: center;
  font-size: 14px;
  font-weight: 700;
  color: var(--ai-text);
}

.cc-lesson {
  padding: 1px 6px;
  font-size: 9.5px;
  font-weight: 500;
  color: var(--ai-text-3);
  background: rgb(148 163 184 / 10%);
  border-radius: 999px;
}

.cc-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 3px 10px;
  align-items: center;
  margin-top: 2px;
  font-size: 11px;
  color: var(--ai-text-3);
}

.cc-meta__item {
  display: inline-flex;
  gap: 3px;
  align-items: center;
}

.cc-meta__item .el-icon {
  font-size: 11px;
  opacity: 0.75;
}

.cc-status {
  flex-shrink: 0;
}

.cc-comment {
  padding: 9px 11px;
  margin-top: 9px;
  background: rgb(148 163 184 / 5%);
  border: 1px solid var(--ai-border);
  border-radius: 10px;
}

.cc-comment__top {
  display: flex;
  flex-wrap: wrap;
  gap: 5px 10px;
  align-items: center;
  margin-bottom: 4px;
}

.cc-rating {
  display: inline-flex;
  gap: 1px;
  align-items: center;
}

.cc-rating__star {
  font-size: 13px;
  color: #cbd5e1;
}

html.dark .cc-rating__star {
  color: #475569;
}

.cc-rating__star.is-on {
  color: #f59e0b;
}

html.dark .cc-rating__star.is-on {
  color: #f59e0b;
}

.cc-rating__value {
  margin-left: 4px;
  font-size: 11px;
  font-weight: 700;
  color: #d97706;
  font-variant-numeric: tabular-nums;
}

.cc-rating__none {
  font-size: 11px;
  color: var(--ai-text-4);
}

.cc-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
}

.cc-tag {
  padding: 1px 7px;
  font-size: 10px;
  font-weight: 500;
  color: var(--ai-blue);
  background: rgb(59 158 255 / 9%);
  border: 1px solid rgb(59 158 255 / 18%);
  border-radius: 999px;
}

.cc-content {
  font-size: 12.5px;
  line-height: 1.8;
  color: var(--ai-text-2);
  white-space: pre-wrap;
  word-break: break-word;
}

.cc-updated {
  margin-top: 4px;
  font-size: 10px;
  color: var(--ai-text-4);
}

.cc-pending {
  display: flex;
  gap: 8px;
  align-items: flex-start;
  padding: 9px 11px;
  margin-top: 9px;
  border: 1px dashed rgb(245 158 11 / 35%);
  border-radius: 10px;
}

.cc-pending > .el-icon {
  flex-shrink: 0;
  margin-top: 2px;
  font-size: 14px;
  color: #d97706;
}

.cc-pending__title {
  font-size: 12px;
  font-weight: 600;
  color: var(--ai-text);
}

.cc-pending__sub {
  margin-top: 2px;
  font-size: 11px;
  line-height: 1.6;
  color: var(--ai-text-3);
}

.cc-foot {
  display: flex;
  flex-wrap: wrap;
  gap: 6px 10px;
  align-items: center;
  justify-content: space-between;
  margin-top: 9px;
}

.cc-foot__hint {
  font-size: 10.5px;
  color: var(--ai-text-4);
}

.cc-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 5px;
  align-items: center;
  margin-left: auto;
}

.cc-actions :deep(.el-button + .el-button) {
  margin-left: 0;
}

.cc-no-perm {
  font-size: 11px;
  color: var(--ai-text-4);
}

/* ---------- 响应式 ---------- */
@media (max-width: 900px) {
  .comments-hero__stats {
    flex-basis: 100%;
  }
}

@media (max-width: 768px) {
  .comments-hero {
    padding: 14px;
  }

  .comments-hero__title {
    font-size: 20px;
  }

  .comments-hero__stats {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .comments-panel :deep(.el-card__header) {
    padding: 10px 12px 8px;
  }

  .comments-panel :deep(.el-card__body) {
    padding: 10px 12px 14px;
  }

  .comments-tabs {
    width: 100%;
    justify-content: space-between;
  }

  .comments-tab {
    flex: 1;
    justify-content: center;
    padding: 6px 6px;
    font-size: 12px;
  }

  .comments-search {
    width: 100%;
  }

  .comments-search__input {
    flex: 1 1 140px;
    width: auto;
    min-width: 0;
  }

  .comment-card {
    padding: 11px 11px 10px;
  }

  .cc-foot {
    align-items: stretch;
  }

  .cc-foot__hint {
    width: 100%;
  }

  .cc-actions {
    width: 100%;
    margin-left: 0;
  }

  .cc-actions .el-button {
    flex: 1;
  }

  .cc-withdraw {
    flex: 0 0 auto !important;
  }
}
</style>
