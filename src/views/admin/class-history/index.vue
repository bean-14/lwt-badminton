<template>
  <div class="p-6">
    <!-- 筛选栏 -->
    <el-card shadow="never" class="mb-4">
      <el-form :inline="true" size="default" @submit.prevent="handleSearch">
        <el-form-item label="搜索">
          <el-input
            v-model="keyword"
            class="history-keyword"
            placeholder="学生或教练姓名 / 用户名"
            clearable
            maxlength="50"
            @keyup.enter="handleSearch"
            @clear="handleSearch"
          >
            <template #prefix>
              <el-icon><Search /></el-icon>
            </template>
          </el-input>
        </el-form-item>
        <el-form-item label="范围">
          <el-select v-model="searchType" class="history-scope">
            <el-option label="全部（学生或教练）" value="all" />
            <el-option label="仅学生" value="student" />
            <el-option label="仅教练" value="coach" />
          </el-select>
        </el-form-item>
        <el-form-item label="上课日期">
          <el-date-picker
            v-model="dateRange"
            class="history-date"
            type="daterange"
            range-separator="至"
            start-placeholder="开始日期"
            end-placeholder="结束日期"
            format="YYYY-MM-DD"
            value-format="YYYY-MM-DD"
            clearable
          />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :loading="loading" @click="handleSearch">
            <template #icon><Search /></template>
            查询
          </el-button>
          <el-button @click="handleReset">
            <template #icon><Refresh /></template>
            重置
          </el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <!-- 班课列表 -->
    <el-card shadow="never">
      <template #header>
        <div class="flex flex-wrap items-center justify-between gap-2">
          <div class="flex flex-wrap items-center gap-x-2 gap-y-1">
            <span class="font-semibold">上课历史</span>
            <span class="text-xs text-gray-400">
              按班课排列 · 仅已上课（completed）· 最新在前
            </span>
          </div>
          <span class="text-sm text-gray-500">
            共
            <b class="text-base text-gray-800">{{ total }}</b>
            个班课
          </span>
        </div>
      </template>

      <div
        v-if="appliedKeyword"
        class="mb-3 flex flex-wrap items-center gap-x-2 gap-y-1 text-xs text-gray-500"
      >
        <span>当前搜索：</span>
        <el-tag size="small" type="success" effect="light">
          按{{ scopeLabel }} · “{{ appliedKeyword }}”
        </el-tag>
        <span>命中 {{ total }} 个班课</span>
        <el-button link type="primary" size="small" @click="handleReset">
          清除筛选
        </el-button>
      </div>

      <div
        v-loading="loading"
        class="history-body"
        element-loading-text="加载上课历史…"
      >
        <template v-if="items.length">
          <div v-for="item in items" :key="item.classKey" class="history-card">
            <div class="history-card__head">
              <div class="flex flex-wrap items-center gap-x-3 gap-y-2">
                <div class="history-date">
                  <el-icon><Calendar /></el-icon>
                  <span class="font-semibold">{{ item.scheduleDate }}</span>
                  <span class="history-weekday">{{ item.weekday }}</span>
                </div>
                <div class="history-meta">
                  <el-icon><Clock /></el-icon>
                  <span>{{ item.timeRange }}</span>
                  <span class="text-gray-400">
                    （{{ item.durationMinutes }} 分钟）
                  </span>
                </div>
                <div class="history-meta">
                  <el-icon><Location /></el-icon>
                  <span>{{ item.venueName }}</span>
                  <span v-if="item.venueLocation" class="text-gray-400">
                    · {{ item.venueLocation }}
                  </span>
                </div>
              </div>
              <el-tag type="info" effect="plain" round>
                {{ item.studentCount }} 人班
              </el-tag>
            </div>

            <div class="history-card__body">
              <div class="history-row">
                <span class="history-row__label">教练</span>
                <div class="history-names">
                  <button
                    type="button"
                    class="history-coach"
                    :class="{ 'is-matched': item.coachMatched }"
                    :title="`点击按教练「${item.coachName}」搜索`"
                    @click="searchByCoach(item)"
                  >
                    <el-icon><User /></el-icon>
                    <span>{{ item.coachName }}</span>
                  </button>
                  <span v-if="item.coachUsername" class="history-username">
                    @{{ item.coachUsername }}
                  </span>
                  <el-tag
                    v-if="appliedKeyword && item.coachMatched"
                    size="small"
                    type="success"
                    effect="light"
                  >
                    匹配教练
                  </el-tag>
                </div>
              </div>

              <div class="history-row">
                <span class="history-row__label">学生</span>
                <div class="history-names">
                  <button
                    v-for="stu in item.students"
                    :key="stu.studentId"
                    type="button"
                    class="history-student"
                    :class="{ 'is-matched': stu.matched }"
                    :title="`点击按学生「${stu.studentName}」搜索`"
                    @click="searchByStudent(stu)"
                  >
                    <el-icon><User /></el-icon>
                    <span>{{ stu.studentName }}</span>
                    <span v-if="stu.username" class="history-username">
                      @{{ stu.username }}
                    </span>
                  </button>
                </div>
              </div>
            </div>
          </div>
        </template>

        <el-empty
          v-else-if="!loading"
          :description="emptyDescription"
          :image-size="90"
        />
      </div>

      <div v-if="total > 0" class="mt-4 flex justify-end">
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
import { computed, onMounted, ref } from "vue";
import { ElMessage } from "element-plus";
import {
  Search,
  Refresh,
  User,
  Location,
  Clock,
  Calendar
} from "@element-plus/icons-vue";
import { getClassHistoryApi } from "@/api/admin";
import type {
  ClassHistoryItem,
  ClassHistorySearchType,
  ClassHistoryStudent
} from "@/api/admin";
import { normalizePageResult } from "@/utils/pagination";

defineOptions({ name: "AdminClassHistory" });

const loading = ref(false);
const keyword = ref("");
const searchType = ref<ClassHistorySearchType>("all");
const dateRange = ref<[string, string] | null>(null);

const pageNum = ref(1);
const pageSize = ref(10);
const total = ref(0);
const items = ref<ClassHistoryItem[]>([]);

/** 当前已应用的搜索条件（用于结果摘要/高亮；输入框改动但未点查询时不立即变化） */
const appliedKeyword = ref("");
const appliedSearchType = ref<ClassHistorySearchType>("all");

const scopeLabel = computed(() => {
  if (appliedSearchType.value === "student") return "学生";
  if (appliedSearchType.value === "coach") return "教练";
  return "学生或教练";
});

const emptyDescription = computed(() => {
  if (appliedKeyword.value) {
    return `没有找到与“${appliedKeyword.value}”匹配的上课记录`;
  }
  if (dateRange.value && dateRange.value.length === 2) {
    return "所选日期范围内暂无已上课记录";
  }
  return "暂无已上课记录";
});

async function fetchHistory() {
  loading.value = true;
  try {
    const kw = keyword.value.trim();
    const res = normalizePageResult(
      await getClassHistoryApi({
        keyword: kw || undefined,
        searchType: searchType.value,
        startDate: dateRange.value?.[0] || undefined,
        endDate: dateRange.value?.[1] || undefined,
        pageNum: pageNum.value,
        pageSize: pageSize.value
      }),
      pageNum.value,
      pageSize.value
    );
    total.value = res.total;
    items.value = res.list;
    appliedKeyword.value = kw;
    appliedSearchType.value = searchType.value;
    // 当前页变空（筛选/数据变化）时回到最后一页
    if (res.list.length === 0 && pageNum.value > 1 && res.total > 0) {
      pageNum.value = Math.max(1, Math.ceil(res.total / pageSize.value));
      await fetchHistory();
    }
  } catch (e: any) {
    ElMessage.error(e?.message || "获取上课历史失败");
  } finally {
    loading.value = false;
  }
}

function handleSearch() {
  pageNum.value = 1;
  void fetchHistory();
}

function handleReset() {
  keyword.value = "";
  searchType.value = "all";
  dateRange.value = null;
  pageNum.value = 1;
  void fetchHistory();
}

function handlePageChange(page: number) {
  pageNum.value = page;
  void fetchHistory();
}

function handleSizeChange(size: number) {
  pageSize.value = size;
  pageNum.value = 1;
  void fetchHistory();
}

/** 点击教练/学生名字：快捷按该教练/学生搜索（仍展示整班名单） */
function searchByCoach(item: ClassHistoryItem) {
  keyword.value = item.coachName;
  searchType.value = "coach";
  pageNum.value = 1;
  void fetchHistory();
}

function searchByStudent(stu: ClassHistoryStudent) {
  keyword.value = stu.studentName;
  searchType.value = "student";
  pageNum.value = 1;
  void fetchHistory();
}

onMounted(() => {
  void fetchHistory();
});
</script>

<style scoped>
.history-body {
  min-height: 180px;
}

.history-card {
  margin-bottom: 12px;
  padding: 14px 16px;
  background: #fff;
  border: 1px solid #ebeef5;
  border-radius: 10px;
  transition: box-shadow 0.2s ease;
}

.history-card:last-child {
  margin-bottom: 0;
}

.history-card:hover {
  box-shadow: 0 2px 12px rgb(0 0 0 / 6%);
}

.history-card__head {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
  justify-content: space-between;
  padding-bottom: 10px;
  border-bottom: 1px dashed #ebeef5;
}

.history-date {
  display: inline-flex;
  gap: 6px;
  align-items: center;
  font-size: 15px;
  color: #303133;
}

.history-weekday {
  padding: 1px 6px;
  font-size: 12px;
  color: #409eff;
  background: #ecf5ff;
  border-radius: 4px;
}

.history-meta {
  display: inline-flex;
  gap: 4px;
  align-items: center;
  font-size: 13px;
  color: #606266;
}

.history-card__body {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding-top: 10px;
}

.history-row {
  display: flex;
  gap: 8px;
  align-items: flex-start;
}

.history-row__label {
  flex: 0 0 32px;
  padding-top: 5px;
  font-size: 12px;
  color: #909399;
}

.history-names {
  display: flex;
  flex: 1;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
  min-width: 0;
}

.history-coach,
.history-student {
  display: inline-flex;
  gap: 4px;
  align-items: center;
  max-width: 100%;
  padding: 4px 10px;
  font: inherit;
  color: #303133;
  cursor: pointer;
  background: transparent;
  border: 1px solid transparent;
  border-radius: 6px;
  transition: all 0.15s ease;
}

.history-coach {
  padding-left: 4px;
  font-size: 14px;
  font-weight: 600;
}

.history-coach:hover {
  color: #409eff;
  background: #ecf5ff;
}

.history-coach.is-matched {
  color: #529b2e;
  background: #f0f9eb;
  border-color: #c2e7b0;
}

.history-student {
  padding: 4px 10px;
  font-size: 13px;
  background: #f5f7fa;
  border-color: #e4e7ed;
  border-radius: 999px;
}

.history-student:hover {
  color: #409eff;
  background: #ecf5ff;
  border-color: #b3d8ff;
}

.history-student.is-matched {
  font-weight: 600;
  color: #529b2e;
  background: #f0f9eb;
  border-color: #67c23a;
}

.history-username {
  font-size: 11px;
  color: #a8abb2;
}

.history-student.is-matched .history-username {
  color: #7fbf52;
}

@media (min-width: 769px) {
  .history-keyword {
    width: 250px;
  }

  .history-scope {
    width: 190px;
  }

  .history-date {
    width: 280px !important;
  }
}

@media (max-width: 768px) {
  .history-card {
    padding: 12px;
  }

  .history-date {
    font-size: 14px;
  }

  .history-row__label {
    flex-basis: 28px;
    padding-top: 6px;
  }

  .history-coach {
    padding-left: 4px;
  }
}
</style>
