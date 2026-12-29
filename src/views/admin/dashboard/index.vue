<template>
  <div class="p-6">
    <!-- 概览卡片 -->
    <el-row :gutter="16" class="mb-4">
      <el-col :xs="12" :sm="12" :lg="6">
        <el-card shadow="never">
          <div class="text-center py-3">
            <div class="text-gray-400 text-xs">已上课（已完成）</div>
            <div class="text-2xl font-bold mt-1">
              <ReNormalCountTo :endVal="dashboard.totalBookings" />
            </div>
            <div class="text-gray-400 text-xs mt-1">状态 completed</div>
          </div>
        </el-card>
      </el-col>
      <el-col :xs="12" :sm="12" :lg="6">
        <el-card shadow="never">
          <div class="text-center py-3">
            <div class="text-gray-400 text-xs">场地总数</div>
            <div class="text-2xl font-bold mt-1">
              <ReNormalCountTo :endVal="dashboard.totalVenues ?? 0" />
            </div>
            <div class="text-gray-400 text-xs mt-1">原始总数</div>
          </div>
        </el-card>
      </el-col>
      <el-col :xs="12" :sm="12" :lg="6">
        <el-card shadow="never">
          <div class="text-center py-3">
            <div class="text-gray-400 text-xs">教练总数</div>
            <div class="text-2xl font-bold mt-1">
              <ReNormalCountTo :endVal="dashboard.totalCoaches ?? 0" />
            </div>
            <div class="text-gray-400 text-xs mt-1">原始总数</div>
          </div>
        </el-card>
      </el-col>
      <el-col :xs="12" :sm="12" :lg="6">
        <el-card shadow="never">
          <div class="text-center py-3">
            <div class="text-gray-400 text-xs">学生总数</div>
            <div class="text-2xl font-bold mt-1">
              <ReNormalCountTo :endVal="dashboard.totalStudents ?? 0" />
            </div>
            <div class="text-gray-400 text-xs mt-1">原始总数</div>
          </div>
        </el-card>
      </el-col>
    </el-row>

    <!-- 筛选栏 -->
    <el-card shadow="never" class="mb-4">
      <div class="flex flex-wrap items-center gap-3">
        <el-radio-group
          v-model="quickRange"
          size="default"
          @change="onQuickRangeChange"
        >
          <el-radio-button value="today">当日</el-radio-button>
          <el-radio-button value="week">本周</el-radio-button>
          <el-radio-button value="month">本月</el-radio-button>
          <el-radio-button value="quarter">本季</el-radio-button>
          <el-radio-button value="">全部</el-radio-button>
        </el-radio-group>

        <el-date-picker
          v-model="dateRange"
          type="daterange"
          format="YYYY-MM-DD"
          value-format="YYYY-MM-DD"
          range-separator="至"
          start-placeholder="开始日期"
          end-placeholder="结束日期"
          clearable
          :disabled="quickRange !== ''"
          @change="onDatePickerChange"
        />

        <el-button type="primary" :loading="loading" @click="fetchAll">
          刷新
        </el-button>

        <el-button
          v-if="canExportReport"
          type="success"
          plain
          :loading="exportingType === 'detail'"
          :disabled="loading || exportingType !== ''"
          title="每节课明细：日期、场地、上课时间、学生、教练（仅已上课）"
          @click="handleExport('detail')"
        >
          <el-icon class="mr-1"><Download /></el-icon>
          导出上课明细
        </el-button>

        <el-button
          v-if="canExportReport"
          type="primary"
          plain
          :loading="exportingType === 'summary'"
          :disabled="loading || exportingType !== ''"
          title="趋势汇总：按周/按月/按季/按日统计上课次数、学生数、教练数、场地数、时长与环比"
          @click="handleExport('summary')"
        >
          <el-icon class="mr-1"><Download /></el-icon>
          导出趋势汇总
        </el-button>

        <span class="w-full text-[13px] leading-6 text-gray-400">
          统计口径：图表与明细仅统计状态为
          completed（已上课）的预约；场地/教练/学生总数为原始总数，不受日期筛选影响；导出
          与当前日期筛选一致：<b>上课明细</b>为每节课一行（日期/场地/上课时间/学生/教练），<b>趋势汇总</b>按周/按月/按季/按日统计（含累计与环比）。
        </span>
      </div>
    </el-card>

    <!-- 上课趋势汇总：按周 / 按月 / 按季（Web 直接查看；与趋势汇总 Excel 共用后端计算） -->
    <el-card shadow="never" class="mb-4">
      <template #header>
        <div class="flex flex-wrap items-center justify-between gap-2">
          <div class="flex flex-wrap items-center gap-x-2 gap-y-1">
            <span class="font-semibold text-sm">上课趋势汇总</span>
            <span class="text-xs text-gray-400">
              仅已上课（completed）· 自然周（周一~周日）/ 自然月 / 自然季 ·
              空档周期补 0
            </span>
          </div>
          <el-radio-group
            v-model="trendGranularity"
            size="default"
            @change="onTrendGranularityChange"
          >
            <el-radio-button value="week">按周</el-radio-button>
            <el-radio-button value="month">按月</el-radio-button>
            <el-radio-button value="quarter">按季</el-radio-button>
          </el-radio-group>
        </div>
      </template>

      <div
        class="mb-2 flex flex-wrap items-center gap-x-4 gap-y-1 text-xs text-gray-500"
      >
        <span>
          已上课
          <b class="text-gray-800">{{ trendSummary?.totalClasses ?? 0 }}</b>
          次
        </span>
        <span>
          学生
          <b class="text-gray-800">{{ trendSummary?.totalStudents ?? 0 }}</b>
          人
        </span>
        <span>
          教练
          <b class="text-gray-800">{{ trendSummary?.totalCoaches ?? 0 }}</b>
          人
        </span>
        <span>
          场地
          <b class="text-gray-800">{{ trendSummary?.totalVenues ?? 0 }}</b>
          个
        </span>
        <span>
          总时长
          <b class="text-gray-800">{{ trendSummary?.totalMinutes ?? 0 }}</b>
          分钟
        </span>
        <span>
          有课周期
          <b class="text-gray-800">{{ trendSummary?.activeBuckets ?? 0 }}</b>
          / {{ trendBuckets.length }}
        </span>
        <span v-if="trendSummary?.peakBucket">
          峰值：{{ trendSummary.peakBucket.period }}（{{
            trendSummary.peakBucket.classCount
          }}
          次）
        </span>
        <span v-if="trendSummary?.note" class="text-orange-500">
          {{ trendSummary.note }}
        </span>
      </div>

      <div ref="trendChartRef" v-loading="trendLoading" style="height: 340px" />

      <el-table
        v-loading="trendLoading"
        :data="trendBuckets"
        stripe
        :max-height="420"
        empty-text="筛选范围内暂无已上课记录"
        class="mt-3"
      >
        <el-table-column
          prop="period"
          :label="trendPeriodLabel"
          min-width="110"
        />
        <el-table-column label="起止日期" min-width="190">
          <template #default="{ row }">
            {{ row.startDate }} ~ {{ row.endDate }}
          </template>
        </el-table-column>
        <el-table-column prop="classCount" label="已上课次数" min-width="100" />
        <el-table-column
          prop="studentCount"
          label="上课学生数"
          min-width="100"
        />
        <el-table-column prop="coachCount" label="上课教练数" min-width="100" />
        <el-table-column prop="venueCount" label="使用场地数" min-width="100" />
        <el-table-column
          prop="totalMinutes"
          label="总上课时长（分钟）"
          min-width="150"
        />
        <el-table-column
          prop="cumulativeCount"
          label="累计已上课次数"
          min-width="130"
        />
        <el-table-column label="环比变化" min-width="100">
          <template #default="{ row }">
            <span :class="trendChangeClass(row.change)">{{ row.change }}</span>
          </template>
        </el-table-column>
      </el-table>

      <div
        class="mt-3 w-full rounded-md border border-gray-100 bg-gray-50 px-3 py-2 text-[13px] leading-6 text-gray-500"
      >
        <span class="font-medium text-gray-600">说明：</span>
        周期按自然周（周一~周日）/ 自然月 / 自然季（Q1 1-3 月、Q2 4-6 月、Q3 7-9
        月、Q4 10-12
        月）归属；首尾周期可能覆盖筛选范围之外的日期（仅统计范围内的已上课记录）。环比为相对上一周期已上课次数（首期
        —、上期 0 → 新增、由有到无 →
        -100.0%）。导出趋势汇总包含按周/按月/按季/按日明细表。
      </div>
    </el-card>

    <!-- 图表区域 -->
    <el-row :gutter="16">
      <el-col :xs="24" :lg="12" class="mb-4">
        <el-card shadow="never">
          <template #header>
            <span class="font-semibold text-sm">场地使用统计</span>
          </template>
          <div ref="venueChartRef" v-loading="loading" style="height: 320px" />
        </el-card>
      </el-col>
      <el-col :xs="24" :lg="12" class="mb-4">
        <el-card shadow="never">
          <template #header>
            <span class="font-semibold text-sm">教练上课统计</span>
          </template>
          <div ref="coachChartRef" v-loading="loading" style="height: 320px" />
        </el-card>
      </el-col>
      <el-col :span="24" class="mb-4">
        <el-card shadow="never">
          <template #header>
            <span class="font-semibold text-sm">学生上课统计</span>
          </template>
          <div
            ref="studentChartRef"
            v-loading="loading"
            style="height: 360px"
          />
        </el-card>
      </el-col>
    </el-row>

    <!-- 数据明细 -->
    <el-row :gutter="16">
      <el-col :xs="24" :lg="12" class="mb-4">
        <el-card shadow="never">
          <template #header>
            <span class="font-semibold text-sm">场地使用明细</span>
          </template>
          <el-table :data="venueStats" stripe empty-text="暂无已上课数据">
            <el-table-column prop="venueName" label="场地" min-width="110" />
            <el-table-column prop="location" label="位置" min-width="120" />
            <el-table-column
              prop="usageCount"
              label="已上课次数"
              min-width="90"
            />
            <el-table-column label="占已上课比例" min-width="140">
              <template #default="{ row }">
                <el-progress
                  :percentage="percentOfTotal(row.usageCount)"
                  :stroke-width="14"
                  striped
                  striped-flow
                />
              </template>
            </el-table-column>
          </el-table>
        </el-card>
      </el-col>
      <el-col :xs="24" :lg="12" class="mb-4">
        <el-card shadow="never">
          <template #header>
            <span class="font-semibold text-sm">教练上课明细</span>
          </template>
          <el-table :data="coachStats" stripe empty-text="暂无已上课数据">
            <el-table-column prop="coachName" label="教练" min-width="110" />
            <el-table-column
              prop="classCount"
              label="已上课次数"
              min-width="90"
            />
            <el-table-column label="占已上课比例" min-width="140">
              <template #default="{ row }">
                <el-progress
                  :percentage="percentOfTotal(row.classCount)"
                  :stroke-width="14"
                  color="#67c23a"
                  striped
                  striped-flow
                />
              </template>
            </el-table-column>
          </el-table>
        </el-card>
      </el-col>
      <el-col :span="24" class="mb-4">
        <el-card shadow="never">
          <template #header>
            <span class="font-semibold text-sm">学生上课明细</span>
          </template>
          <el-table :data="studentStats" stripe empty-text="暂无已上课数据">
            <el-table-column prop="studentName" label="学生" min-width="120" />
            <el-table-column
              prop="classCount"
              label="已上课次数"
              min-width="90"
            />
            <el-table-column label="占已上课比例" min-width="160">
              <template #default="{ row }">
                <el-progress
                  :percentage="percentOfTotal(row.classCount)"
                  :stroke-width="14"
                  color="#e6a23c"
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
import {
  ref,
  reactive,
  computed,
  onMounted,
  onBeforeUnmount,
  nextTick,
  watch
} from "vue";
import { ElMessage } from "element-plus";
import { Download } from "@element-plus/icons-vue";
import * as echarts from "echarts";
import {
  getDashboardApi,
  getVenueStatsApi,
  getCoachStatsApi,
  getStudentStatsApi,
  exportClassReportApi,
  getTrendSummaryApi
} from "@/api/admin";
import type {
  ClassReportExportType,
  DashboardData,
  VenueStatsItem,
  CoachStatsItem,
  StudentStatsItem,
  TrendGranularity,
  TrendBucket,
  TrendSummary
} from "@/api/admin";
import { ReNormalCountTo } from "@/components/ReCountTo";
import { useDark } from "@pureadmin/utils";
import { formatLocalDate } from "@/utils/date";
import { hasPerms } from "@/utils/auth";

defineOptions({ name: "AdminDashboard" });

const loading = ref(false);
const exportingType = ref<"" | "detail" | "summary">("");
const canExportReport = hasPerms("admin:report:export");
const dateRange = ref<[string, string] | null>(null);
const quickRange = ref("");

/** 快捷日期范围（统一使用本地时区，避免 toISOString 的 UTC 偏移） */
function getQuickDateRange(range: string): [string, string] | null {
  const now = new Date();
  const y = now.getFullYear();
  const m = now.getMonth();
  const d = now.getDate();

  switch (range) {
    case "today": {
      const today = formatLocalDate(now);
      return [today, today];
    }
    case "week": {
      const dayOfWeek = now.getDay();
      const diff = dayOfWeek === 0 ? 6 : dayOfWeek - 1;
      return [
        formatLocalDate(new Date(y, m, d - diff)),
        formatLocalDate(new Date(y, m, d - diff + 6))
      ];
    }
    case "month": {
      return [
        formatLocalDate(new Date(y, m, 1)),
        formatLocalDate(new Date(y, m + 1, 0))
      ];
    }
    case "quarter": {
      const q = Math.floor(m / 3);
      return [
        formatLocalDate(new Date(y, q * 3, 1)),
        formatLocalDate(new Date(y, (q + 1) * 3, 0))
      ];
    }
    default:
      return null;
  }
}

function onQuickRangeChange() {
  dateRange.value = getQuickDateRange(quickRange.value);
  void fetchAll();
}

function onDatePickerChange(val: [string, string] | null) {
  if (val) quickRange.value = "";
  void fetchAll();
}

const dashboard = reactive<DashboardData>({
  totalBookings: 0,
  venueStats: {},
  coachStats: {},
  totalVenues: 0,
  totalCoaches: 0,
  totalStudents: 0
});

const venueStats = ref<VenueStatsItem[]>([]);
const coachStats = ref<CoachStatsItem[]>([]);
const studentStats = ref<StudentStatsItem[]>([]);

const trendGranularity = ref<TrendGranularity>("month");
const trendLoading = ref(false);
const trendBuckets = ref<TrendBucket[]>([]);
const trendSummary = ref<TrendSummary | null>(null);
const trendPeriodLabel = computed(() =>
  trendGranularity.value === "week"
    ? "周次"
    : trendGranularity.value === "quarter"
      ? "季度"
      : "月份"
);

const venueChartRef = ref<HTMLElement>();
const coachChartRef = ref<HTMLElement>();
const studentChartRef = ref<HTMLElement>();
const trendChartRef = ref<HTMLElement>();

let venueChart: echarts.ECharts | null = null;
let coachChart: echarts.ECharts | null = null;
let studentChart: echarts.ECharts | null = null;
let trendChart: echarts.ECharts | null = null;

function getParams() {
  const params: { startDate?: string; endDate?: string } = {};
  if (dateRange.value) {
    params.startDate = dateRange.value[0];
    params.endDate = dateRange.value[1];
  }
  return params;
}

/** 占比分母统一为“已上课总量”（completed 的 totalBookings） */
function percentOfTotal(count: number) {
  const total = Number(dashboard.totalBookings) || 0;
  if (total <= 0) return 0;
  return Math.min(100, Math.round((Number(count) / total) * 100));
}

/** ECharts 画板：随浅色（默认）/ 深色主题切换，保持与 AI 平台 UI 同一套蓝/青/紫色板 */
const { isDark } = useDark();
const chartTheme = computed(() =>
  isDark.value
    ? {
        text: "#94a3b8",
        dim: "#7f90a6",
        line: "rgba(148,163,184,.16)",
        split: "rgba(148,163,184,.08)",
        legend: "#c6d2e1",
        empty: "#7f90a6",
        tooltipBg: "rgba(10,16,24,.95)",
        tooltipBorder: "rgba(148,163,184,.22)",
        tooltipColor: "#e6edf7",
        tooltipShadow: "0 12px 32px rgba(0,0,0,.45)",
        venue: ["#5bb6ff", "#2f7df6"],
        coach: ["#5eead4", "#0d9488"],
        student: ["#c4b5fd", "#7c5cf6"],
        trendBar: ["#7cc4ff", "#3b6df6"],
        trendLine: "#5eead4",
        area: "rgba(94,234,212,.20)"
      }
    : {
        text: "#64748b",
        dim: "#94a3b8",
        line: "#cbd5e1",
        split: "#eef2f7",
        legend: "#475569",
        empty: "#94a3b8",
        tooltipBg: "#ffffff",
        tooltipBorder: "#e2e8f0",
        tooltipColor: "#0f172a",
        tooltipShadow: "0 12px 32px rgba(15,23,42,.14)",
        venue: ["#60a5fa", "#2563eb"],
        coach: ["#34d399", "#0d9488"],
        student: ["#a78bfa", "#7c3aed"],
        trendBar: ["#60a5fa", "#2563eb"],
        trendLine: "#0d9488",
        area: "rgba(13,148,136,.16)"
      }
);
function chartTooltipStyle() {
  const t = chartTheme.value;
  return {
    backgroundColor: t.tooltipBg,
    borderColor: t.tooltipBorder,
    borderWidth: 1,
    textStyle: { color: t.tooltipColor, fontSize: 12 },
    extraCssText: `box-shadow:${t.tooltipShadow};border-radius:10px;padding:10px 12px;`
  };
}
function barGradient(from: string, to: string) {
  return new echarts.graphic.LinearGradient(0, 0, 0, 1, [
    { offset: 0, color: from },
    { offset: 1, color: to }
  ]);
}
function chartXAxis(data: string[], extra: Record<string, any> = {}) {
  const t = chartTheme.value;
  return {
    type: "category",
    data,
    axisTick: { show: false },
    axisLine: { lineStyle: { color: t.line } },
    axisLabel: { color: t.text, fontSize: 12, ...extra }
  };
}
function chartYAxis(extra: Record<string, any> = {}) {
  const t = chartTheme.value;
  return {
    type: "value",
    minInterval: 1,
    axisTick: { show: false },
    axisLine: { show: false },
    axisLabel: { color: t.dim, fontSize: 11 },
    splitLine: { lineStyle: { color: t.split } },
    nameTextStyle: { color: t.dim, fontSize: 11 },
    ...extra
  };
}

function emptyGraphic(length: number) {
  return length
    ? []
    : [
        {
          type: "text",
          left: "center",
          top: "middle",
          style: {
            text: "暂无已上课数据",
            fill: chartTheme.value.empty,
            fontSize: 14
          }
        }
      ];
}

function renderVenueChart() {
  if (!venueChartRef.value) return;
  if (!venueChart) venueChart = echarts.init(venueChartRef.value);
  const option: any = {
    tooltip: { ...chartTooltipStyle(), trigger: "axis" },
    graphic: emptyGraphic(venueStats.value.length),
    grid: { left: "3%", right: "4%", bottom: "10%", containLabel: true },
    xAxis: chartXAxis(venueStats.value.map(v => v.venueName)),
    yAxis: chartYAxis(),
    series: [
      {
        type: "bar",
        data: venueStats.value.map(v => v.usageCount),
        itemStyle: {
          borderRadius: [6, 6, 0, 0],
          color: barGradient(
            chartTheme.value.venue[0],
            chartTheme.value.venue[1]
          )
        },
        barWidth: "46%"
      }
    ]
  };
  venueChart.setOption(option);
  venueChart.resize();
}

function renderCoachChart() {
  if (!coachChartRef.value) return;
  if (!coachChart) coachChart = echarts.init(coachChartRef.value);
  const option: any = {
    tooltip: { ...chartTooltipStyle(), trigger: "axis" },
    graphic: emptyGraphic(coachStats.value.length),
    grid: { left: "3%", right: "4%", bottom: "10%", containLabel: true },
    xAxis: chartXAxis(coachStats.value.map(v => v.coachName)),
    yAxis: chartYAxis(),
    series: [
      {
        type: "bar",
        data: coachStats.value.map(v => v.classCount),
        itemStyle: {
          borderRadius: [6, 6, 0, 0],
          color: barGradient(
            chartTheme.value.coach[0],
            chartTheme.value.coach[1]
          )
        },
        barWidth: "46%"
      }
    ]
  };
  coachChart.setOption(option);
  coachChart.resize();
}

function renderStudentChart() {
  if (!studentChartRef.value) return;
  if (!studentChart) studentChart = echarts.init(studentChartRef.value);
  const option: any = {
    tooltip: { ...chartTooltipStyle(), trigger: "axis" },
    graphic: emptyGraphic(studentStats.value.length),
    grid: { left: "3%", right: "4%", bottom: "15%", containLabel: true },
    xAxis: chartXAxis(
      studentStats.value.map(v => v.studentName),
      {
        fontSize: 12,
        rotate: studentStats.value.length > 8 ? 30 : 0
      }
    ),
    yAxis: chartYAxis(),
    series: [
      {
        type: "bar",
        data: studentStats.value.map(v => v.classCount),
        itemStyle: {
          borderRadius: [6, 6, 0, 0],
          color: barGradient(
            chartTheme.value.student[0],
            chartTheme.value.student[1]
          )
        },
        barWidth: "38%"
      }
    ]
  };
  studentChart.setOption(option);
  studentChart.resize();
}

function trendChangeClass(change: string) {
  if (!change || change === "—") return "text-gray-400";
  if (change === "新增") return "text-orange-500";
  if (change.startsWith("-")) return "text-red-500";
  if (change.startsWith("+")) return "text-green-600";
  return "text-gray-600";
}

function renderTrendChart() {
  if (!trendChartRef.value) return;
  if (!trendChart) trendChart = echarts.init(trendChartRef.value);
  const buckets = trendBuckets.value;
  const labels = buckets.map(b => b.period);
  const option: any = {
    tooltip: {
      ...chartTooltipStyle(),
      trigger: "axis",
      axisPointer: { type: "shadow" },
      formatter: (params: any) => {
        const idx =
          Array.isArray(params) && params.length ? params[0].dataIndex : -1;
        const b = buckets[idx];
        if (!b) return "";
        return [
          `<b>${b.period}</b>（${b.startDate} ~ ${b.endDate}）`,
          `已上课次数：<b>${b.classCount}</b> 次`,
          `上课学生数：${b.studentCount} 人 ｜ 教练 ${b.coachCount} 人 ｜ 场地 ${b.venueCount} 个`,
          `总上课时长：${b.totalMinutes} 分钟 ｜ 累计 ${b.cumulativeCount} 次`,
          `环比变化：${b.change}`
        ].join("<br/>");
      }
    },
    legend: {
      top: 0,
      data: ["已上课次数", "上课学生数"],
      textStyle: { color: chartTheme.value.legend },
      icon: "roundRect",
      itemWidth: 12,
      itemHeight: 8
    },
    grid: {
      left: "3%",
      right: "4%",
      top: 42,
      bottom: labels.length > 8 ? 48 : 24,
      containLabel: true
    },
    xAxis: chartXAxis(labels, {
      fontSize: 11,
      rotate: labels.length > 8 ? 30 : 0,
      interval: "auto"
    }),
    yAxis: chartYAxis({ name: "次数 / 人数" }),
    series: [
      {
        name: "已上课次数",
        type: "bar",
        data: buckets.map(b => b.classCount),
        barMaxWidth: 34,
        itemStyle: {
          color: barGradient(
            chartTheme.value.trendBar[0],
            chartTheme.value.trendBar[1]
          ),
          borderRadius: [6, 6, 0, 0]
        }
      },
      {
        name: "上课学生数",
        type: "line",
        smooth: true,
        symbolSize: 6,
        data: buckets.map(b => b.studentCount),
        itemStyle: { color: chartTheme.value.trendLine },
        lineStyle: { width: 2.5, color: chartTheme.value.trendLine },
        areaStyle: {
          color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
            { offset: 0, color: chartTheme.value.area },
            { offset: 1, color: "rgba(255,255,255,0)" }
          ])
        }
      }
    ],
    graphic: buckets.length
      ? []
      : [
          {
            type: "text",
            left: "center",
            top: "middle",
            style: {
              text: "暂无已上课数据",
              fill: chartTheme.value.empty,
              fontSize: 14
            }
          }
        ]
  };
  trendChart.setOption(option, true);
  trendChart.resize();
}

/** 切换浅色 / 深色时重绘画板（坐标、图例、tooltip、渐变柱同步换色） */
watch(isDark, async () => {
  await nextTick();
  renderVenueChart();
  renderCoachChart();
  renderStudentChart();
  renderTrendChart();
  handleResize();
});

async function fetchTrend() {
  trendLoading.value = true;
  try {
    const res = await getTrendSummaryApi({
      ...getParams(),
      granularity: trendGranularity.value
    });
    trendBuckets.value = Array.isArray(res?.buckets) ? res.buckets : [];
    trendSummary.value = res || null;
  } catch (e: any) {
    trendBuckets.value = [];
    trendSummary.value = null;
    ElMessage.error(e?.message || "获取趋势汇总失败");
  } finally {
    trendLoading.value = false;
    await nextTick();
    renderTrendChart();
  }
}

function onTrendGranularityChange() {
  void fetchTrend();
}

function handleResize() {
  venueChart?.resize();
  coachChart?.resize();
  studentChart?.resize();
  trendChart?.resize();
}

function disposeCharts() {
  venueChart?.dispose();
  coachChart?.dispose();
  studentChart?.dispose();
  trendChart?.dispose();
  venueChart = null;
  coachChart = null;
  studentChart = null;
  trendChart = null;
}

async function fetchAll() {
  loading.value = true;
  try {
    const params = getParams();
    const [dash, venue, coach, student] = await Promise.all([
      getDashboardApi(params),
      getVenueStatsApi(params),
      getCoachStatsApi(params),
      getStudentStatsApi(params)
    ]);
    dashboard.totalBookings = Number(dash?.totalBookings ?? 0);
    dashboard.venueStats = dash?.venueStats || {};
    dashboard.coachStats = dash?.coachStats || {};
    dashboard.totalVenues = Number(dash?.totalVenues ?? 0);
    dashboard.totalCoaches = Number(dash?.totalCoaches ?? 0);
    dashboard.totalStudents = Number(dash?.totalStudents ?? 0);
    venueStats.value = Array.isArray(venue) ? venue : [];
    coachStats.value = Array.isArray(coach) ? coach : [];
    studentStats.value = Array.isArray(student) ? student : [];
    await nextTick();
    renderVenueChart();
    renderCoachChart();
    renderStudentChart();
    handleResize();
    await fetchTrend();
  } catch (e: any) {
    ElMessage.error(e?.message || "获取看板数据失败");
  } finally {
    loading.value = false;
  }
}

function pad2(n: number) {
  return String(n).padStart(2, "0");
}

/** 前端生成下载文件名，与后端 Content-Disposition 的命名风格保持一致（不依赖跨域读取响应头） */
function buildExportFilename(type: ClassReportExportType) {
  const now = new Date();
  const ts = `${now.getFullYear()}${pad2(now.getMonth() + 1)}${pad2(now.getDate())}-${pad2(now.getHours())}${pad2(now.getMinutes())}${pad2(now.getSeconds())}`;
  const range =
    dateRange.value && dateRange.value.length === 2
      ? `${dateRange.value[0]}至${dateRange.value[1]}`
      : "全部";
  const prefix =
    type === "detail"
      ? "LWT-上课明细"
      : type === "summary"
        ? "LWT-上课趋势汇总"
        : "LWT-上课统计报表";
  return `${prefix}-${range}-${ts}.xlsx`;
}

async function handleExport(type: "detail" | "summary") {
  if (exportingType.value) return;
  exportingType.value = type;
  try {
    const blob = await exportClassReportApi(getParams(), type);
    const url = URL.createObjectURL(blob);
    const link = document.createElement("a");
    link.href = url;
    link.download = buildExportFilename(type);
    link.style.display = "none";
    document.body.appendChild(link);
    link.click();
    link.remove();
    window.setTimeout(() => URL.revokeObjectURL(url), 1500);
    ElMessage.success(
      type === "detail" ? "上课明细已开始下载" : "趋势汇总已开始下载"
    );
  } catch (e: any) {
    ElMessage.error(e?.message || "导出 Excel 失败，请稍后重试");
  } finally {
    exportingType.value = "";
  }
}

onMounted(() => {
  window.addEventListener("resize", handleResize);
  void fetchAll();
});

onBeforeUnmount(() => {
  window.removeEventListener("resize", handleResize);
  disposeCharts();
});
</script>
