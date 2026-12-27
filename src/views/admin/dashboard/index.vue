<template>
  <div class="p-6">
    <!-- 筛选栏 -->
    <el-card shadow="never" class="mb-4">
      <el-form :inline="true" size="default">
        <el-form-item label="统计范围">
          <el-date-picker
            v-model="dateRange"
            type="daterange"
            range-separator="至"
            start-placeholder="开始日期"
            end-placeholder="结束日期"
            value-format="YYYY-MM-DD"
            @change="fetchDashboard"
          />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :loading="loading" @click="fetchDashboard">
            刷新
          </el-button>
        </el-form-item>
      </el-form>
      <div class="text-xs text-gray-400">
        统计口径：以下“已上课/已完成”仅统计状态为 completed
        的预约；场地/教练/学生数为原始总数（不受日期与预约状态影响）。
      </div>
    </el-card>

    <!-- 概览卡片 -->
    <el-row :gutter="20" class="mb-4">
      <el-col :xs="12" :sm="12" :md="6" class="mb-4 md:mb-0">
        <el-card shadow="never">
          <div class="text-center py-5">
            <div class="text-gray-400 text-sm mb-2">已上课（已完成）</div>
            <div class="text-4xl font-bold text-primary">
              <ReNormalCountTo :endVal="dashboard.totalBookings" />
            </div>
            <div class="text-gray-400 text-xs mt-1">状态 completed</div>
          </div>
        </el-card>
      </el-col>
      <el-col :xs="12" :sm="12" :md="6" class="mb-4 md:mb-0">
        <el-card shadow="never">
          <div class="text-center py-5">
            <div class="text-gray-400 text-sm mb-2">场地总数</div>
            <div class="text-4xl font-bold text-success">
              <ReNormalCountTo :endVal="dashboard.totalVenues" />
            </div>
            <div class="text-gray-400 text-xs mt-1">原始总数</div>
          </div>
        </el-card>
      </el-col>
      <el-col :xs="12" :sm="12" :md="6" class="mb-4 md:mb-0">
        <el-card shadow="never">
          <div class="text-center py-5">
            <div class="text-gray-400 text-sm mb-2">教练总数</div>
            <div class="text-4xl font-bold text-primary">
              <ReNormalCountTo :endVal="dashboard.totalCoaches" />
            </div>
            <div class="text-gray-400 text-xs mt-1">原始总数</div>
          </div>
        </el-card>
      </el-col>
      <el-col :xs="12" :sm="12" :md="6">
        <el-card shadow="never">
          <div class="text-center py-5">
            <div class="text-gray-400 text-sm mb-2">学生总数</div>
            <div class="text-4xl font-bold text-warning">
              <ReNormalCountTo :endVal="dashboard.totalStudents" />
            </div>
            <div class="text-gray-400 text-xs mt-1">原始总数</div>
          </div>
        </el-card>
      </el-col>
    </el-row>

    <el-row :gutter="20">
      <!-- 场地统计 -->
      <el-col :xs="24" :md="12" class="mb-4 md:mb-0">
        <el-card shadow="never">
          <template #header>
            <div class="flex items-center justify-between">
              <span class="font-semibold">场地使用统计</span>
              <span class="text-xs text-gray-400"
                >仅统计已上课（completed）</span
              >
            </div>
          </template>
          <el-table :data="venueStatsList" stripe empty-text="暂无已上课程">
            <el-table-column prop="name" label="场地" min-width="120" />
            <el-table-column prop="count" label="已上课次数" min-width="90" />
            <el-table-column label="占已上课比例" min-width="150">
              <template #default="{ row }">
                <el-progress
                  :percentage="venuePercentage(row.count)"
                  :stroke-width="16"
                  striped
                  striped-flow
                />
              </template>
            </el-table-column>
          </el-table>
        </el-card>
      </el-col>

      <!-- 教练统计 -->
      <el-col :xs="24" :md="12">
        <el-card shadow="never">
          <template #header>
            <div class="flex items-center justify-between">
              <span class="font-semibold">教练授课统计</span>
              <span class="text-xs text-gray-400"
                >仅统计已上课（completed）</span
              >
            </div>
          </template>
          <el-table :data="coachStatsList" stripe empty-text="暂无已上课程">
            <el-table-column prop="name" label="教练" min-width="120" />
            <el-table-column prop="count" label="已上课次数" min-width="90" />
            <el-table-column label="占已上课比例" min-width="150">
              <template #default="{ row }">
                <el-progress
                  :percentage="coachPercentage(row.count)"
                  :stroke-width="16"
                  color="#67c23a"
                  striped
                  striped-flow
                />
              </template>
            </el-table-column>
          </el-table>
        </el-card>
      </el-col>
    </el-row>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, computed, onMounted } from "vue";
import { ElMessage } from "element-plus";
import { getDashboardApi } from "@/api/admin";
import { ReNormalCountTo } from "@/components/ReCountTo";

defineOptions({ name: "AdminDashboard" });

const loading = ref(false);
const dateRange = ref<[string, string] | null>(null);
const dashboard = reactive({
  totalBookings: 0,
  venueStats: {} as Record<string, number>,
  coachStats: {} as Record<string, number>,
  totalVenues: 0,
  totalCoaches: 0,
  totalStudents: 0
});

const venueStatsList = computed(() =>
  Object.entries(dashboard.venueStats)
    .map(([name, count]) => ({ name, count }))
    .sort((a, b) => b.count - a.count)
);

const coachStatsList = computed(() =>
  Object.entries(dashboard.coachStats)
    .map(([name, count]) => ({ name, count }))
    .sort((a, b) => b.count - a.count)
);

/** 占比分母统一为“已上课总量”（completed 的 totalBookings），而非当前列表最大值 */
function percentOfTotal(count: number) {
  const total = Number(dashboard.totalBookings) || 0;
  if (total <= 0) return 0;
  return Math.min(100, Math.round((Number(count) / total) * 100));
}

function venuePercentage(count: number) {
  return percentOfTotal(count);
}

function coachPercentage(count: number) {
  return percentOfTotal(count);
}

async function fetchDashboard() {
  loading.value = true;
  try {
    const params: any = {};
    if (dateRange.value?.[0]) params.startDate = dateRange.value[0];
    if (dateRange.value?.[1]) params.endDate = dateRange.value[1];
    const data = await getDashboardApi(params);
    dashboard.totalBookings = Number(data?.totalBookings ?? 0);
    dashboard.venueStats = data?.venueStats || {};
    dashboard.coachStats = data?.coachStats || {};
    dashboard.totalVenues = Number(data?.totalVenues ?? 0);
    dashboard.totalCoaches = Number(data?.totalCoaches ?? 0);
    dashboard.totalStudents = Number(data?.totalStudents ?? 0);
  } catch (e: any) {
    ElMessage.error(e?.message || "获取数据失败");
  } finally {
    loading.value = false;
  }
}

onMounted(() => {
  fetchDashboard();
});
</script>
