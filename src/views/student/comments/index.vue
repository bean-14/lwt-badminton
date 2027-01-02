<template>
  <div class="p-6 student-comments">
    <!-- 头部：说明 + 统计 -->
    <div class="stu-comments-hero">
      <div class="stu-comments-hero__main">
        <div class="stu-comments-hero__eyebrow">
          <el-icon><ChatDotRound /></el-icon>
          STUDENT · 课后反馈
        </div>
        <div class="stu-comments-hero__title">课堂评语</div>
        <div class="stu-comments-hero__sub">
          教练在每节课后为你写下的课堂表现、进步点与练习建议。把每一次肯定与提醒都收好，下一次训练继续加油。
        </div>
      </div>
      <div class="stu-comments-hero__stats">
        <div class="stu-stat">
          <div class="stu-stat__num">{{ comments.length }}</div>
          <div class="stu-stat__label">收到评语</div>
        </div>
        <div class="stu-stat is-rating">
          <div class="stu-stat__num">
            {{ avgRating == null ? "—" : avgRating.toFixed(1) }}
            <small v-if="avgRating != null">/5</small>
          </div>
          <div class="stu-stat__label">平均评分</div>
        </div>
        <div class="stu-stat is-coach">
          <div class="stu-stat__num">{{ coachOptions.length - 1 }}</div>
          <div class="stu-stat__label">评语教练</div>
        </div>
        <div class="stu-stat is-latest">
          <div class="stu-stat__num stu-stat__num--date">{{ latestDate }}</div>
          <div class="stu-stat__label">最近评语日期</div>
        </div>
      </div>
    </div>

    <el-card shadow="never" class="stu-comments-panel">
      <template #header>
        <div class="stu-comments-toolbar">
          <div
            class="stu-coach-pills"
            role="tablist"
            aria-label="按教练筛选评语"
          >
            <button
              v-for="opt in coachOptions"
              :key="opt.name"
              type="button"
              role="tab"
              class="stu-coach-pill"
              :class="{ 'is-active': activeCoach === opt.name }"
              :aria-selected="activeCoach === opt.name"
              @click="selectCoach(opt.name)"
            >
              {{ opt.name }}
              <span class="stu-coach-pill__count">{{ opt.count }}</span>
            </button>
          </div>
          <div class="stu-comments-actions">
            <span class="stu-comments-count">
              共 <b>{{ filteredComments.length }}</b> 条评语
            </span>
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
      </template>

      <div v-loading="loading" class="stu-comments-list">
        <el-empty
          v-if="!loading && comments.length === 0"
          description="还没有收到课堂评语"
          :image-size="96"
        >
          <div class="text-xs text-gray-400">
            完成课程后，教练会在这里写下你的课堂表现与练习建议；也可以先到“上课历史”查看已完成课程。
          </div>
          <el-button round type="primary" class="mt-3" @click="goHistory">
            去上课历史
            <el-icon class="ml-1"><ArrowRight /></el-icon>
          </el-button>
        </el-empty>

        <el-empty
          v-else-if="!loading && filteredComments.length === 0"
          :description="`「${activeCoach}」暂时还没有给你写评语`"
          :image-size="80"
        >
          <el-button round class="mt-3" @click="selectCoach('全部教练')">
            查看全部评语
          </el-button>
        </el-empty>

        <template v-else>
          <div
            v-for="item in pagedComments"
            :key="item.id"
            class="stu-comment-card"
            :data-booking-id="item.bookingId"
          >
            <div class="sc-head">
              <div class="sc-coach">
                <span class="sc-avatar">{{ initialOf(item.coachName) }}</span>
                <div class="sc-who">
                  <div class="sc-name">
                    {{ item.coachName || "教练" }}
                    <span class="sc-role">教练评语</span>
                  </div>
                  <div class="sc-meta">
                    <span class="sc-meta__item">
                      <el-icon><Calendar /></el-icon>
                      {{ item.scheduleDate }} {{ weekdayOf(item.scheduleDate) }}
                    </span>
                    <span class="sc-meta__item">
                      <el-icon><Clock /></el-icon>
                      {{ shortTime(item.startTime) }}–{{
                        shortTime(item.endTime)
                      }}
                    </span>
                    <span class="sc-meta__item">
                      <el-icon><Location /></el-icon>
                      {{ item.venueName || "场地" }}
                    </span>
                  </div>
                </div>
              </div>
              <div class="sc-score">
                <template v-if="item.rating">
                  <el-icon
                    v-for="n in 5"
                    :key="n"
                    class="sc-star"
                    :class="{ 'is-on': n <= item.rating }"
                  >
                    <StarFilled v-if="n <= item.rating" />
                    <Star v-else />
                  </el-icon>
                  <span class="sc-score__value">{{ item.rating }}.0</span>
                </template>
                <span v-else class="sc-score__none">教练未评分</span>
              </div>
            </div>

            <div v-if="item.tags?.length" class="sc-tags">
              <span v-for="tag in item.tags" :key="tag" class="sc-tag">
                # {{ tag }}
              </span>
            </div>

            <div class="sc-quote">
              <span class="sc-quote__mark">“</span>
              <div class="sc-content">{{ item.content }}</div>
            </div>

            <div class="sc-foot">
              <span class="sc-foot__lesson">
                <el-icon><CircleCheck /></el-icon>
                已完成课程 · {{ item.scheduleDate }}
              </span>
              <span class="sc-foot__time">
                评语时间：{{
                  formatDateTime(item.updateTime || item.createTime)
                }}
              </span>
            </div>
          </div>
        </template>
      </div>

      <div v-if="filteredComments.length > 0" class="mt-4 flex justify-end">
        <el-pagination
          :current-page="pageNum"
          :page-size="pageSize"
          :total="filteredComments.length"
          :page-sizes="[5, 10, 20]"
          layout="total, sizes, prev, pager, next"
          background
          @current-change="handlePageChange"
          @size-change="handleSizeChange"
        />
      </div>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from "vue";
import { useRouter } from "vue-router";
import { ElMessage } from "element-plus";
import {
  ArrowRight,
  Calendar,
  ChatDotRound,
  CircleCheck,
  Clock,
  Location,
  Refresh,
  Star,
  StarFilled
} from "@element-plus/icons-vue";
import { getStudentCommentsApi } from "@/api/student";
import type { CourseComment } from "@/api/student";
import { formatDateTime } from "@/utils/date";
import { fetchAllPages } from "@/utils/pagination";

defineOptions({ name: "StudentComments" });

const router = useRouter();
const WEEKDAYS = ["周日", "周一", "周二", "周三", "周四", "周五", "周六"];
const ALL_COACHES = "全部教练";

const loading = ref(false);
const comments = ref<CourseComment[]>([]);
const activeCoach = ref(ALL_COACHES);
const pageNum = ref(1);
const pageSize = ref(10);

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

/** 按教练筛选（全部教练 + 有评语的教练，按出现顺序） */
const coachOptions = computed(() => {
  const map = new Map<string, number>();
  comments.value.forEach(c => {
    const name = c.coachName || "教练";
    map.set(name, (map.get(name) || 0) + 1);
  });
  return [
    { name: ALL_COACHES, count: comments.value.length },
    ...[...map.entries()].map(([name, count]) => ({ name, count }))
  ];
});

const filteredComments = computed(() => {
  if (activeCoach.value === ALL_COACHES) return comments.value;
  return comments.value.filter(
    c => (c.coachName || "教练") === activeCoach.value
  );
});

const pagedComments = computed(() => {
  const from = (pageNum.value - 1) * pageSize.value;
  return filteredComments.value.slice(from, from + pageSize.value);
});

const avgRating = computed(() => {
  const rated = comments.value.filter(
    c => typeof c.rating === "number" && c.rating > 0
  );
  if (!rated.length) return null;
  return rated.reduce((sum, c) => sum + Number(c.rating), 0) / rated.length;
});

const latestDate = computed(() => {
  const dates = comments.value
    .map(c => c.scheduleDate || "")
    .filter(Boolean)
    .sort();
  const last = dates[dates.length - 1];
  return last ? last.slice(5) : "—";
});

async function fetchAll() {
  loading.value = true;
  try {
    // 评语数量通常不大：一次拉全，便于计算平均分/教练筛选/统计
    const all = await fetchAllPages<CourseComment>(p =>
      getStudentCommentsApi({ pageNum: p.pageNum, pageSize: p.pageSize })
    );
    comments.value = Array.isArray(all) ? all : [];
    // 当前选中的教练如果没有评语了（如教练撤回），回退到全部
    if (
      activeCoach.value !== ALL_COACHES &&
      !coachOptions.value.some(o => o.name === activeCoach.value)
    ) {
      activeCoach.value = ALL_COACHES;
    }
    const pages = Math.max(
      1,
      Math.ceil(filteredComments.value.length / pageSize.value)
    );
    if (pageNum.value > pages) pageNum.value = pages;
  } catch (e: any) {
    ElMessage.error(e?.message || "获取课堂评语失败");
  } finally {
    loading.value = false;
  }
}

function selectCoach(name: string) {
  activeCoach.value = name;
  pageNum.value = 1;
}
function handlePageChange(p: number) {
  pageNum.value = p;
}
function handleSizeChange(s: number) {
  pageSize.value = s;
  pageNum.value = 1;
}
function goHistory() {
  router.push("/student/history");
}

onMounted(() => {
  fetchAll();
});
</script>

<style scoped>
.student-comments {
  max-width: 1240px;
}

/* ---------- 头部 ---------- */
.stu-comments-hero {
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
      rgb(59 158 255 / 18%),
      transparent 70%
    ),
    radial-gradient(
      420px 180px at 0% 100%,
      rgb(20 184 166 / 14%),
      transparent 70%
    ),
    linear-gradient(135deg, rgb(59 158 255 / 12%), rgb(20 184 166 / 8%));
  border: 1px solid var(--ai-border);
  border-radius: 16px;
}

.stu-comments-hero__main {
  flex: 1 1 330px;
  min-width: 0;
}

.stu-comments-hero__eyebrow {
  display: inline-flex;
  gap: 5px;
  align-items: center;
  font-size: 10.5px;
  font-weight: 700;
  color: var(--ai-blue);
  letter-spacing: 0.6px;
}

.stu-comments-hero__title {
  margin-top: 4px;
  font-size: 23px;
  font-weight: 800;
  color: var(--ai-text);
  letter-spacing: 0.2px;
}

.stu-comments-hero__sub {
  max-width: 620px;
  margin-top: 4px;
  font-size: 12px;
  line-height: 1.75;
  color: var(--ai-text-3);
}

.stu-comments-hero__stats {
  display: grid;
  flex: 0 1 500px;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 8px;
}

.stu-stat {
  padding: 9px 8px;
  text-align: center;
  background: rgb(255 255 255 / 58%);
  border: 1px solid var(--ai-border);
  border-radius: 11px;
  backdrop-filter: blur(6px);
}

html.dark .stu-stat {
  background: rgb(13 20 28 / 58%);
}

.stu-stat__num {
  font-size: 22px;
  font-weight: 800;
  line-height: 1.15;
  color: var(--ai-text);
  font-variant-numeric: tabular-nums;
}

.stu-stat__num small {
  margin-left: 1px;
  font-size: 10px;
  font-weight: 500;
  color: var(--ai-text-4);
}

.stu-stat__num--date {
  font-size: 19px;
  line-height: 1.3;
}

.stu-stat__label {
  margin-top: 2px;
  font-size: 10px;
  color: var(--ai-text-3);
  white-space: nowrap;
}

.stu-stat.is-rating .stu-stat__num {
  color: #f59e0b;
}

.stu-stat.is-coach .stu-stat__num {
  color: var(--ai-blue);
}

.stu-stat.is-latest .stu-stat__num {
  color: #0d9488;
}

html.dark .stu-stat.is-latest .stu-stat__num {
  color: #5eead4;
}

/* ---------- 面板 / 工具栏 ---------- */
.stu-comments-panel {
  border-radius: 16px;
}

.stu-comments-panel :deep(.el-card__header) {
  padding: 12px 16px;
  border-bottom: 1px solid var(--ai-border);
}

.stu-comments-panel :deep(.el-card__body) {
  padding: 14px 16px 18px;
}

.stu-comments-toolbar {
  display: flex;
  flex-wrap: wrap;
  gap: 8px 12px;
  align-items: center;
  justify-content: space-between;
}

.stu-coach-pills {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  align-items: center;
}

.stu-coach-pill {
  display: inline-flex;
  gap: 5px;
  align-items: center;
  padding: 5px 11px;
  font: inherit;
  font-size: 12px;
  font-weight: 500;
  color: var(--ai-text-2);
  cursor: pointer;
  background: rgb(148 163 184 / 7%);
  border: 1px solid var(--ai-border);
  border-radius: 999px;
  transition: all 0.16s ease;
}

.stu-coach-pill:hover {
  color: var(--ai-blue);
  border-color: rgb(59 158 255 / 36%);
}

.stu-coach-pill.is-active {
  font-weight: 700;
  color: var(--ai-blue);
  background: rgb(59 158 255 / 12%);
  border-color: rgb(59 158 255 / 52%);
  box-shadow: 0 3px 10px rgb(59 130 246 / 12%);
}

.stu-coach-pill__count {
  min-width: 16px;
  padding: 0 4px;
  font-size: 10px;
  font-weight: 700;
  line-height: 15px;
  color: var(--ai-text-3);
  text-align: center;
  background: rgb(148 163 184 / 14%);
  border-radius: 999px;
}

.stu-coach-pill.is-active .stu-coach-pill__count {
  color: #fff;
  background: var(--ai-blue);
}

.stu-comments-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
}

.stu-comments-actions :deep(.el-button) {
  margin-left: 0;
}

.stu-comments-count {
  font-size: 11.5px;
  color: var(--ai-text-3);
}

.stu-comments-count b {
  font-weight: 700;
  color: var(--ai-text);
}

/* ---------- 评语卡片 ---------- */
.stu-comments-list {
  min-height: 180px;
}

.stu-comment-card {
  position: relative;
  padding: 14px 15px 11px;
  margin-bottom: 11px;
  overflow: hidden;
  background: var(--ai-surface-solid);
  border: 1px solid var(--ai-border);
  border-radius: 14px;
  transition: all 0.16s ease;
}

html.dark .stu-comment-card {
  background: rgb(14 21 30 / 55%);
}

.stu-comment-card:last-child {
  margin-bottom: 0;
}

.stu-comment-card:hover {
  border-color: var(--ai-border-strong);
  box-shadow: 0 6px 20px rgb(15 23 42 / 7%);
}

.stu-comment-card::before {
  position: absolute;
  top: 0;
  bottom: 0;
  left: 0;
  width: 3px;
  content: "";
  background: linear-gradient(180deg, #3b9eff, #14b8a6);
  opacity: 0.75;
}

.sc-head {
  display: flex;
  flex-wrap: wrap;
  gap: 8px 12px;
  align-items: center;
  justify-content: space-between;
}

.sc-coach {
  display: flex;
  gap: 9px;
  align-items: center;
  min-width: 0;
}

.sc-avatar {
  display: inline-flex;
  flex: 0 0 38px;
  align-items: center;
  justify-content: center;
  width: 38px;
  height: 38px;
  font-size: 15px;
  font-weight: 700;
  color: var(--ai-blue);
  background: linear-gradient(
    135deg,
    rgb(59 158 255 / 16%),
    rgb(20 184 166 / 14%)
  );
  border-radius: 50%;
}

.sc-who {
  min-width: 0;
}

.sc-name {
  display: flex;
  flex-wrap: wrap;
  gap: 3px 7px;
  align-items: center;
  font-size: 14px;
  font-weight: 700;
  color: var(--ai-text);
}

.sc-role {
  padding: 1px 6px;
  font-size: 9.5px;
  font-weight: 500;
  color: var(--ai-blue);
  background: rgb(59 158 255 / 9%);
  border-radius: 999px;
}

.sc-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 3px 10px;
  align-items: center;
  margin-top: 2px;
  font-size: 11px;
  color: var(--ai-text-3);
}

.sc-meta__item {
  display: inline-flex;
  gap: 3px;
  align-items: center;
}

.sc-meta__item .el-icon {
  font-size: 11px;
  opacity: 0.75;
}

.sc-score {
  display: inline-flex;
  flex-wrap: wrap;
  gap: 1px;
  align-items: center;
}

.sc-star {
  font-size: 14px;
  color: #cbd5e1;
}

html.dark .sc-star {
  color: #475569;
}

.sc-star.is-on {
  color: #f59e0b;
}

html.dark .sc-star.is-on {
  color: #f59e0b;
}

.sc-score__value {
  margin-left: 4px;
  font-size: 12px;
  font-weight: 700;
  color: #d97706;
  font-variant-numeric: tabular-nums;
}

.sc-score__none {
  font-size: 11px;
  color: var(--ai-text-4);
}

.sc-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  margin-top: 9px;
}

.sc-tag {
  padding: 2px 8px;
  font-size: 10px;
  font-weight: 500;
  color: var(--ai-blue);
  background: rgb(59 158 255 / 8%);
  border: 1px solid rgb(59 158 255 / 16%);
  border-radius: 999px;
}

.sc-quote {
  position: relative;
  display: flex;
  gap: 7px;
  align-items: flex-start;
  padding: 9px 11px;
  margin-top: 9px;
  background: rgb(59 158 255 / 4%);
  border: 1px solid rgb(59 158 255 / 12%);
  border-radius: 10px;
}

html.dark .sc-quote {
  background: rgb(59 158 255 / 7%);
}

.sc-quote__mark {
  flex-shrink: 0;
  height: 20px;
  font-family: Georgia, "Times New Roman", serif;
  font-size: 30px;
  font-weight: 700;
  line-height: 28px;
  color: rgb(59 158 255 / 45%);
}

.sc-content {
  font-size: 13px;
  line-height: 1.85;
  color: var(--ai-text-2);
  white-space: pre-wrap;
  word-break: break-word;
}

.sc-foot {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 12px;
  align-items: center;
  justify-content: space-between;
  margin-top: 8px;
  font-size: 10.5px;
  color: var(--ai-text-4);
}

.sc-foot__lesson,
.sc-foot__time {
  display: inline-flex;
  gap: 4px;
  align-items: center;
}

.sc-foot__lesson {
  color: #0d9488;
}

html.dark .sc-foot__lesson {
  color: #5eead4;
}

/* ---------- 响应式 ---------- */
@media (max-width: 900px) {
  .stu-comments-hero__stats {
    flex-basis: 100%;
  }
}

@media (max-width: 768px) {
  .stu-comments-hero {
    padding: 14px;
  }

  .stu-comments-hero__title {
    font-size: 20px;
  }

  .stu-comments-hero__stats {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .stu-comments-panel :deep(.el-card__header) {
    padding: 10px 12px;
  }

  .stu-comments-panel :deep(.el-card__body) {
    padding: 10px 12px 14px;
  }

  .stu-comments-actions {
    width: 100%;
    justify-content: space-between;
  }

  .stu-comment-card {
    padding: 12px 11px 10px;
  }

  .sc-quote {
    padding: 8px 9px;
  }

  .sc-content {
    font-size: 12.5px;
  }
}
</style>
