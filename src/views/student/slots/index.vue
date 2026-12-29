<template>
  <div class="p-6 slots-page">
    <!-- Hero：标题 + 分组提示 -->
    <div class="slots-hero">
      <div class="slots-hero__top">
        <div>
          <div class="slots-hero__title">时段班课</div>
          <div class="slots-hero__sub">
            先选时段登记意向，截止后按学员分组自动成班，管理员分配教练后才扣课时
          </div>
        </div>
        <el-button
          class="slots-refresh"
          round
          :loading="loading"
          @click="loadAll"
        >
          <template #icon><Refresh /></template>
          刷新
        </el-button>
      </div>
      <div class="slots-group-banner" :class="{ 'is-warn': !profile.grouped }">
        <el-icon><User /></el-icon>
        <span v-if="profile.grouped">
          我的分组：<b>{{ profile.groupName || "已分组" }}</b>
        </span>
        <span v-else>
          尚未分组，暂时无法报名；请联系管理员在「学员分组」中设置组别
        </span>
      </div>
    </div>

    <!-- 页签：可报名时段 / 我的报名 -->
    <div class="slots-tabs" role="tablist">
      <button
        type="button"
        role="tab"
        class="slots-tab"
        :class="{ 'is-active': activeTab === 'open' }"
        :aria-selected="activeTab === 'open'"
        @click="activeTab = 'open'"
      >
        可报名时段
        <span v-if="slots.length" class="slots-tab__count">
          {{ slots.length }}
        </span>
      </button>
      <button
        type="button"
        role="tab"
        class="slots-tab"
        :class="{ 'is-active': activeTab === 'mine' }"
        :aria-selected="activeTab === 'mine'"
        @click="activeTab = 'mine'"
      >
        我的报名
        <span v-if="activeSignupCount > 0" class="slots-tab__count">
          {{ activeSignupCount }}
        </span>
      </button>
    </div>

    <!-- 可报名时段 -->
    <div v-if="activeTab === 'open'" v-loading="loading" class="slots-panel">
      <el-empty
        v-if="!loading && slots.length === 0"
        description="暂无正在报名的时段，请稍后再来看看"
        :image-size="96"
      />
      <div
        v-for="item in openSlots"
        :key="item.id"
        class="slot-card"
        :class="{ 'is-signed': item.signed }"
      >
        <div class="slot-card__head">
          <div class="slot-card__title">{{ item.title }}</div>
          <el-tag
            :type="item.signed ? 'success' : 'primary'"
            effect="light"
            round
            size="small"
          >
            {{ item.signed ? "已报名" : "可报名" }}
          </el-tag>
        </div>

        <div class="slot-meta">
          <span class="slot-meta__item">
            <el-icon><Calendar /></el-icon>
            {{ item.scheduleDate }} {{ item.weekday }}
          </span>
          <span class="slot-meta__item">
            <el-icon><Clock /></el-icon>
            {{ item.timeText }}
          </span>
          <span class="slot-meta__item">
            <el-icon><Location /></el-icon>
            {{ item.venueName }}
          </span>
        </div>
        <div class="slot-meta slot-meta--soft">
          <span class="slot-meta__item">
            <el-icon><Timer /></el-icon>
            报名截止 {{ item.deadlineText }}
            <span class="slot-remain" :class="{ 'is-urgent': item.urgent }">
              （{{ item.remainText }}）
            </span>
          </span>
        </div>

        <div class="slot-chips">
          <span class="slot-chip">已报名 {{ item.signupCount }} 人</span>
          <span class="slot-chip">本组 {{ item.groupSignupCount }} 人</span>
          <span class="slot-chip">最低开班 {{ item.minGroupSize }} 人</span>
        </div>

        <div class="slot-card__foot">
          <span class="slot-hint">
            <template v-if="item.signed"
              >你已报名该时段，可在“我的报名”查看</template
            >
            <template v-else-if="!profile.grouped">
              尚未分组，暂不能报名
            </template>
            <template v-else> 报名不扣课时，分配成课时才扣 1 课时 </template>
          </span>
          <el-button
            :type="item.signed ? 'success' : 'primary'"
            :plain="item.signed"
            :loading="submittingId === item.id"
            :disabled="item.signed || !profile.grouped || submittingId !== 0"
            round
            @click="handleSignup(item)"
          >
            {{ item.signed ? "已报名" : "报名" }}
          </el-button>
        </div>
      </div>
    </div>

    <!-- 我的报名 -->
    <div v-else v-loading="loading" class="slots-panel">
      <el-empty
        v-if="!loading && signupRows.length === 0"
        description="还没有报名记录，去「可报名时段」看看吧"
        :image-size="96"
      />
      <div v-for="item in signupRows" :key="item.id" class="slot-card">
        <div class="slot-card__head">
          <div class="slot-card__title">
            {{ item.timeSlotTitle || "时段班课" }}
          </div>
          <el-tag :type="item.statusTag" effect="light" round size="small">
            {{ item.statusLabel }}
          </el-tag>
        </div>

        <div class="slot-meta">
          <span class="slot-meta__item">
            <el-icon><Calendar /></el-icon>
            {{ item.scheduleDate }}
          </span>
          <span class="slot-meta__item">
            <el-icon><Clock /></el-icon>
            {{ item.timeText }}
          </span>
          <span class="slot-meta__item">
            <el-icon><Location /></el-icon>
            {{ item.venueName }}
          </span>
        </div>
        <div v-if="item.excludedReason" class="slot-reason">
          未入班原因：{{ item.excludedReason }}
        </div>
        <div class="slot-hint slot-hint--block">{{ item.hint }}</div>

        <div
          v-if="item.canViewBooking || item.cancellable"
          class="slot-card__foot"
        >
          <span class="slot-hint">
            {{ item.groupName ? `分组：${item.groupName}` : "" }}
          </span>
          <div class="slot-actions">
            <el-button v-if="item.canViewBooking" round @click="goMyBookings">
              查看我的预约
            </el-button>
            <el-button
              v-if="item.cancellable"
              type="danger"
              plain
              round
              :loading="cancellingId === item.id"
              @click="handleCancel(item)"
            >
              取消报名
            </el-button>
          </div>
        </div>
      </div>
    </div>

    <div class="slots-footnote">
      <p>报名说明：</p>
      <ul>
        <li>报名只是对时段的意向登记，不占名额、不扣课时；</li>
        <li>
          报名截止后系统按学员分组自动成班，管理员分配教练并成课时才扣 1 课时；
        </li>
        <li>
          分配前可在“我的报名”取消；成课后请到“我的预约”按预约/请假规则处理；
        </li>
        <li>
          未达到最低开班人数、课时不足或时间冲突时，报名可能作废或进入待补录，详见报名记录提示。
        </li>
      </ul>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from "vue";
import { useRouter } from "vue-router";
import { ElMessage, ElMessageBox } from "element-plus";
import {
  Calendar,
  Clock,
  Location,
  Refresh,
  Timer,
  User
} from "@element-plus/icons-vue";
import {
  cancelSlotSignupApi,
  getMySlotSignupsApi,
  getOpenTimeSlotsApi,
  getStudentSlotProfileApi,
  signupTimeSlotApi
} from "@/api/studentSlot";
import type {
  StudentSignup,
  StudentSignupStatus,
  StudentSlotProfile,
  StudentTimeSlot
} from "@/api/studentSlot";
import { fetchAllPages } from "@/utils/pagination";
import { emitter } from "@/utils/mitt";

defineOptions({ name: "StudentSlots" });

const router = useRouter();

const loading = ref(false);
const activeTab = ref<"open" | "mine">("open");
const profile = ref<StudentSlotProfile>({
  grouped: false,
  groupId: null,
  groupName: ""
});
const slots = ref<StudentTimeSlot[]>([]);
const signups = ref<StudentSignup[]>([]);
const submittingId = ref(0);
const cancellingId = ref(0);

const WEEKDAYS = ["周日", "周一", "周二", "周三", "周四", "周五", "周六"];

function shortTime(v?: string | null) {
  return v ? String(v).slice(0, 5) : "--:--";
}

function weekdayOf(date?: string | null) {
  if (!date) return "";
  return WEEKDAYS[new Date(`${date}T00:00:00`).getDay()] || "";
}

function deadlineText(v?: string | null) {
  if (!v) return "--";
  return String(v).replace("T", " ").slice(5, 16);
}

function deadlineRemain(v?: string | null) {
  if (!v) return "";
  const d = new Date(String(v).replace("T", " ").replace(/-/g, "/"));
  if (Number.isNaN(d.getTime())) return "";
  const remain = d.getTime() - Date.now();
  if (remain <= 0) return "已截止";
  const hours = Math.floor(remain / 3600000);
  if (hours >= 48) return `${Math.floor(hours / 24)} 天后截止`;
  if (hours >= 1) return `${hours} 小时后截止`;
  return "不足 1 小时截止";
}

function isUrgent(v?: string | null) {
  if (!v) return false;
  const d = new Date(String(v).replace("T", " ").replace(/-/g, "/"));
  if (Number.isNaN(d.getTime())) return false;
  const remain = d.getTime() - Date.now();
  return remain > 0 && remain < 24 * 3600 * 1000;
}

const signedSlotIds = computed(() => {
  const set = new Set<number>();
  signups.value.forEach(s => {
    if (s.status === "REGISTERED") set.add(s.timeSlotId);
  });
  return set;
});

const openSlots = computed(() =>
  slots.value.map(s => ({
    ...s,
    weekday: weekdayOf(s.scheduleDate),
    timeText: `${shortTime(s.startTime)} - ${shortTime(s.endTime)}`,
    venueName: s.venueName || "场地待定",
    deadlineText: deadlineText(s.signupDeadline),
    remainText: deadlineRemain(s.signupDeadline),
    urgent: isUrgent(s.signupDeadline),
    signupCount: Number(s.signupCount ?? 0),
    groupSignupCount: Number(s.groupSignupCount ?? 0),
    minGroupSize: Number(s.minGroupSize ?? 1),
    signed: signedSlotIds.value.has(s.id)
  }))
);

const activeSignupCount = computed(
  () =>
    signups.value.filter(s =>
      ["REGISTERED", "CONVERTED", "EXCLUDED"].includes(s.status)
    ).length
);

function signupStatusLabel(item: StudentSignup): string {
  switch (item.status) {
    case "REGISTERED":
      return item.classId ? "已成班，待分配教练" : "已报名，待结算";
    case "CONVERTED":
      return "已成课";
    case "EXCLUDED":
      return "待补录";
    case "VOIDED":
      return "未成班 / 已作废";
    case "CANCELLED":
      return "已取消";
    default:
      return item.status || "-";
  }
}

function signupStatusTag(status: StudentSignupStatus) {
  const map: Record<
    StudentSignupStatus,
    "primary" | "success" | "warning" | "info" | "danger"
  > = {
    REGISTERED: "primary",
    CONVERTED: "success",
    EXCLUDED: "warning",
    VOIDED: "info",
    CANCELLED: "info"
  };
  return map[status] || "info";
}

function signupHint(item: StudentSignup): string {
  switch (item.status) {
    case "REGISTERED":
      return item.classId
        ? "已按组别成班，等待管理员分配教练；分配前可取消报名，分配时才会扣课时"
        : "报名成功；截止后系统按组别自动成班，管理员分配教练后才扣 1 课时";
    case "CONVERTED":
      return "已生成正式预约并扣除 1 课时，可到“我的预约”中查看";
    case "EXCLUDED":
      return `暂未入班：${item.excludedReason || "课时不足或时间冲突"}。请充值/处理后联系管理员补录或重新分配`;
    case "VOIDED":
      return "未达到最低开班人数或班级已解散，报名已作废，不扣课时";
    case "CANCELLED":
      return "已取消报名";
    default:
      return "";
  }
}

const signupRows = computed(() =>
  signups.value.map(s => ({
    ...s,
    timeSlotTitle: s.timeSlotTitle || "时段班课",
    scheduleDate: s.scheduleDate || "",
    timeText: `${shortTime(s.startTime)} - ${shortTime(s.endTime)}`,
    venueName: s.venueName || "场地待定",
    statusLabel: signupStatusLabel(s),
    statusTag: signupStatusTag(s.status),
    hint: signupHint(s),
    excludedReason: s.excludedReason || "",
    cancellable: s.status === "REGISTERED",
    canViewBooking: !!s.coachScheduleId,
    groupName: s.groupName || ""
  }))
);

async function loadAll() {
  loading.value = true;
  try {
    // 三个请求互不阻塞：某一项失败时其它内容仍可展示（与小程序一致）
    const [profileRes, slotsRes, signupsRes] = await Promise.all([
      getStudentSlotProfileApi().catch(() => null),
      getOpenTimeSlotsApi().catch(() => []),
      fetchAllPages(
        (params: { pageNum: number; pageSize: number }) =>
          getMySlotSignupsApi(params),
        100
      ).catch(() => [] as StudentSignup[])
    ]);
    profile.value = profileRes || {
      grouped: false,
      groupId: null,
      groupName: ""
    };
    slots.value = Array.isArray(slotsRes) ? slotsRes : [];
    signups.value = Array.isArray(signupsRes) ? signupsRes : [];
  } catch (e: any) {
    ElMessage.error(e?.message || "加载时段班课失败");
  } finally {
    loading.value = false;
  }
}

async function handleSignup(item: StudentTimeSlot & { signed?: boolean }) {
  if (!profile.value.grouped) {
    await ElMessageBox.alert(
      "您尚未分组，请联系管理员在「学员分组」中设置组别后再报名。",
      "暂无法报名",
      { confirmButtonText: "知道了" }
    ).catch(() => undefined);
    return;
  }
  if (submittingId.value) return;
  try {
    await ElMessageBox.confirm(
      `报名是对“${item.title}”这个时段的意向登记，不占名额、不扣课时。报名截止后系统按你的组别成班，管理员分配教练并成课时才扣 1 课时。`,
      "确认报名",
      {
        confirmButtonText: "报名",
        cancelButtonText: "再想想",
        type: "info"
      }
    );
  } catch {
    return;
  }
  submittingId.value = item.id;
  try {
    await signupTimeSlotApi(item.id);
    ElMessage.success("报名成功");
    activeTab.value = "mine";
    await loadAll();
  } catch (e: any) {
    ElMessage.error(e?.message || "报名失败");
    await loadAll();
  } finally {
    submittingId.value = 0;
  }
}

async function handleCancel(item: StudentSignup) {
  if (cancellingId.value) return;
  try {
    await ElMessageBox.confirm(
      "取消后名额释放；若已成班，班级人数会同步减少，人数归零时班级自动解散。分配教练成课后不能在这里取消，请到“我的预约”按预约规则处理。",
      "取消报名",
      {
        confirmButtonText: "取消报名",
        cancelButtonText: "再想想",
        type: "warning"
      }
    );
  } catch {
    return;
  }
  cancellingId.value = item.id;
  try {
    await cancelSlotSignupApi(item.id, item.version);
    ElMessage.success("已取消报名");
    await loadAll();
  } catch (e: any) {
    ElMessage.error(e?.message || "取消报名失败");
    await loadAll();
  } finally {
    cancellingId.value = 0;
  }
}

function goMyBookings() {
  void router.push("/student/bookings");
}

function handleNotification() {
  void loadAll();
}

onMounted(() => {
  void loadAll();
  emitter.on("notification", handleNotification);
});

onBeforeUnmount(() => {
  emitter.off("notification", handleNotification);
});
</script>

<style scoped>
.slots-page {
  max-width: 1100px;
}

.slots-hero {
  padding: 20px 22px;
  margin-bottom: 16px;
  color: #fff;
  background: linear-gradient(135deg, #409eff 0%, #2b7cff 60%, #1f66e5 100%);
  border-radius: 12px;
  box-shadow: 0 6px 18px rgb(64 158 255 / 22%);
}

.slots-hero__top {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  align-items: flex-start;
  justify-content: space-between;
}

.slots-hero__title {
  font-size: 22px;
  font-weight: 700;
  letter-spacing: 0.5px;
}

.slots-hero__sub {
  max-width: 720px;
  margin-top: 6px;
  font-size: 13px;
  line-height: 1.7;
  color: rgb(255 255 255 / 88%);
}

.slots-refresh {
  color: #2b7cff;
  background: #fff;
  border: none;
}

.slots-group-banner {
  display: flex;
  gap: 6px;
  align-items: center;
  width: fit-content;
  max-width: 100%;
  padding: 6px 12px;
  margin-top: 14px;
  font-size: 13px;
  line-height: 1.5;
  background: rgb(255 255 255 / 18%);
  border-radius: 8px;
}

.slots-group-banner.is-warn {
  color: #7a4b00;
  background: #fdf6ec;
}

.slots-tabs {
  display: flex;
  gap: 4px;
  padding: 4px;
  margin-bottom: 14px;
  background: #fff;
  border: 1px solid #ebeef5;
  border-radius: 10px;
}

.slots-tab {
  flex: 1;
  padding: 10px 12px;
  font: inherit;
  font-size: 14px;
  color: #606266;
  cursor: pointer;
  background: transparent;
  border: none;
  border-radius: 8px;
  transition: all 0.15s ease;
}

.slots-tab.is-active {
  font-weight: 600;
  color: #fff;
  background: #409eff;
}

.slots-tab__count {
  display: inline-block;
  min-width: 18px;
  padding: 0 5px;
  margin-left: 4px;
  font-size: 12px;
  line-height: 18px;
  color: inherit;
  background: rgb(255 255 255 / 25%);
  border-radius: 9px;
}

.slots-tab:not(.is-active) .slots-tab__count {
  background: #ecf5ff;
  color: #409eff;
}

.slots-panel {
  min-height: 160px;
}

.slot-card {
  padding: 16px 18px;
  margin-bottom: 12px;
  background: #fff;
  border: 1px solid #ebeef5;
  border-radius: 12px;
  transition: box-shadow 0.2s ease;
}

.slot-card:hover {
  box-shadow: 0 3px 14px rgb(0 0 0 / 6%);
}

.slot-card.is-signed {
  border-color: #b3e19d;
  background: #fbfff8;
}

.slot-card__head {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 8px;
}

.slot-card__title {
  min-width: 0;
  font-size: 16px;
  font-weight: 700;
  color: #303133;
  word-break: break-word;
}

.slot-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 6px 18px;
  margin-top: 6px;
  font-size: 13px;
  color: #606266;
}

.slot-meta--soft {
  color: #909399;
}

.slot-meta__item {
  display: inline-flex;
  gap: 4px;
  align-items: center;
  line-height: 1.6;
}

.slot-remain {
  color: #409eff;
}

.slot-remain.is-urgent {
  font-weight: 600;
  color: #e6a23c;
}

.slot-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 10px;
}

.slot-chip {
  padding: 2px 9px;
  font-size: 12px;
  line-height: 1.7;
  color: #606266;
  background: #f4f7fa;
  border-radius: 5px;
}

.slot-card__foot {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
  justify-content: space-between;
  padding-top: 10px;
  margin-top: 12px;
  border-top: 1px dashed #ebeef5;
}

.slot-hint {
  flex: 1;
  min-width: 180px;
  font-size: 12px;
  line-height: 1.6;
  color: #909399;
}

.slot-hint--block {
  display: block;
  margin-top: 8px;
}

.slot-reason {
  padding: 6px 10px;
  margin-top: 10px;
  font-size: 13px;
  line-height: 1.6;
  color: #b88230;
  background: #fdf6ec;
  border-radius: 6px;
}

.slot-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.slots-footnote {
  padding: 12px 16px;
  margin-top: 14px;
  font-size: 12px;
  line-height: 1.8;
  color: #909399;
  background: #f8fafc;
  border: 1px solid #f0f2f5;
  border-radius: 10px;
}

.slots-footnote p {
  margin: 0 0 4px;
  font-weight: 600;
  color: #606266;
}

.slots-footnote ul {
  padding-left: 18px;
  margin: 0;
}

@media (max-width: 768px) {
  .slots-hero {
    padding: 14px;
  }

  .slots-hero__title {
    font-size: 19px;
  }

  .slots-hero__top {
    align-items: flex-start;
  }

  .slot-card {
    padding: 12px;
  }

  .slot-card__foot {
    align-items: stretch;
  }

  .slot-card__foot > .el-button {
    width: 100%;
  }
}
</style>
