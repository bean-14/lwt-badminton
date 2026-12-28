<template>
  <div class="p-6 space-y-4">
    <el-card shadow="never">
      <template #header>
        <div class="flex items-center justify-between flex-wrap gap-3">
          <div>
            <span class="font-semibold">成班分配</span>
            <span class="text-sm text-gray-500 ml-3">
              报名截止后系统按组结算成班；分配教练时生成正式排课与 confirmed
              预约并扣 1 课时。展开行可查看成员、补录或退报。
            </span>
          </div>
          <div class="flex items-center gap-3">
            <el-select
              v-model="statusFilter"
              style="width: 140px"
              @change="search"
            >
              <el-option label="全部状态" value="ALL" />
              <el-option label="待分配" value="FORMED" />
              <el-option label="已分配成课" value="ASSIGNED" />
              <el-option label="分配失败" value="BLOCKED" />
              <el-option label="已解散" value="DISMISSED" />
            </el-select>
            <el-button @click="loadClasses">刷新</el-button>
          </div>
        </div>
      </template>

      <el-alert
        class="mb-4"
        type="info"
        :closable="false"
        show-icon
        title="“分配失败”或“已分配”中的待处理成员通常是课时不足或时间冲突：充值/解除冲突后，已分配班级点成员行的“补录”，分配失败班级点“重新分配”。"
      />

      <el-table
        v-loading="loading"
        :data="classes"
        stripe
        row-key="id"
        empty-text="暂无成班记录。请先在“时段班课”创建时段并等报名截止后结算，或等待结算定时任务运行。"
      >
        <el-table-column type="expand">
          <template #default="{ row }">
            <div class="px-8 py-2">
              <el-table :data="row.members" size="small" empty-text="暂无成员">
                <el-table-column label="学员" min-width="110">
                  <template #default="{ row: m }">{{ m.studentName }}</template>
                </el-table-column>
                <el-table-column
                  prop="groupName"
                  label="报名分组"
                  min-width="100"
                />
                <el-table-column label="剩余课时" width="90">
                  <template #default="{ row: m }">{{
                    m.remainingHours ?? 0
                  }}</template>
                </el-table-column>
                <el-table-column label="报名状态" width="110">
                  <template #default="{ row: m }">
                    <el-tag :type="memberTagType(m.status)" size="small">
                      {{ memberStatusText(m.status) }}
                    </el-tag>
                  </template>
                </el-table-column>
                <el-table-column label="未入班原因" min-width="170">
                  <template #default="{ row: m }">{{
                    m.excludedReason || "-"
                  }}</template>
                </el-table-column>
                <el-table-column label="操作" width="160" fixed="right">
                  <template #default="{ row: m }">
                    <el-button
                      v-if="
                        m.status === 'EXCLUDED' && row.status === 'ASSIGNED'
                      "
                      type="primary"
                      size="small"
                      plain
                      @click="handleRetry(row, m)"
                    >
                      补录
                    </el-button>
                    <el-button
                      v-if="m.status === 'EXCLUDED'"
                      type="danger"
                      size="small"
                      plain
                      @click="handleWithdraw(row, m)"
                    >
                      退报
                    </el-button>
                    <span
                      v-if="m.status !== 'EXCLUDED'"
                      class="text-gray-400 text-sm"
                      >-</span
                    >
                  </template>
                </el-table-column>
              </el-table>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="时段" min-width="200">
          <template #default="{ row }">
            <div class="font-medium">{{ row.timeSlotTitle || "-" }}</div>
            <div class="text-sm text-gray-500">
              {{ row.scheduleDate }} {{ shortTime(row.startTime) }}-{{
                shortTime(row.endTime)
              }}
            </div>
          </template>
        </el-table-column>
        <el-table-column prop="groupName" label="学员分组" min-width="100" />
        <el-table-column prop="venueName" label="场地" min-width="100" />
        <el-table-column label="入班人数" width="90">
          <template #default="{ row }">{{ row.memberCount }}</template>
        </el-table-column>
        <el-table-column label="待处理" width="80">
          <template #default="{ row }">
            <el-tag v-if="pendingCount(row) > 0" type="danger" size="small">
              {{ pendingCount(row) }}
            </el-tag>
            <span v-else class="text-gray-400">0</span>
          </template>
        </el-table-column>
        <el-table-column label="教练" min-width="110">
          <template #default="{ row }">{{ row.coachName || "-" }}</template>
        </el-table-column>
        <el-table-column label="状态" width="110">
          <template #default="{ row }">
            <el-tag :type="classTagType(row.status)">{{
              classStatusText(row.status)
            }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="190" fixed="right">
          <template #default="{ row }">
            <template
              v-if="row.status === 'FORMED' || row.status === 'BLOCKED'"
            >
              <el-button type="primary" size="small" @click="openAssign(row)">
                {{ row.status === "BLOCKED" ? "重新分配" : "分配教练" }}
              </el-button>
              <el-button
                type="danger"
                plain
                size="small"
                @click="handleDismiss(row)"
              >
                解散
              </el-button>
            </template>
            <span v-else class="text-gray-400 text-sm">
              {{
                row.status === "ASSIGNED" ? "已成课，可在预约/排课中查看" : "-"
              }}
            </span>
          </template>
        </el-table-column>
      </el-table>

      <div class="flex justify-end mt-4">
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

    <el-dialog
      v-model="assignDialogVisible"
      title="分配教练并成课"
      width="480px"
    >
      <div v-if="assignTarget" class="space-y-3">
        <el-alert
          type="warning"
          :closable="false"
          show-icon
          title="提交后会为可入班学员生成 confirmed 预约并扣 1 课时；课时不足或时间冲突的学员进入待处理。"
        />
        <div class="text-sm leading-6">
          <div>
            <span class="text-gray-500">时段：</span
            >{{ assignTarget.timeSlotTitle }}
          </div>
          <div>
            <span class="text-gray-500">时间：</span>
            {{ assignTarget.scheduleDate }}
            {{ shortTime(assignTarget.startTime) }}-{{
              shortTime(assignTarget.endTime)
            }}
          </div>
          <div>
            <span class="text-gray-500">分组：</span
            >{{ assignTarget.groupName }}；场地：{{
              assignTarget.venueName
            }}；当前成员：{{ assignTarget.memberCount }}
          </div>
        </div>
        <el-form label-width="70px">
          <el-form-item label="教练" required>
            <el-select
              v-model="assignCoachId"
              placeholder="请选择教练"
              style="width: 260px"
            >
              <el-option
                v-for="c in coaches"
                :key="c.id"
                :label="c.nickname || c.username"
                :value="c.id"
                :disabled="c.status !== 1"
              />
            </el-select>
          </el-form-item>
        </el-form>
      </div>
      <template #footer>
        <el-button @click="assignDialogVisible = false">取消</el-button>
        <el-button
          type="primary"
          :loading="assignLoading"
          @click="submitAssign"
        >
          确认分配
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, onMounted } from "vue";
import { ElMessage, ElMessageBox } from "element-plus";
import {
  listSlotClassesApi,
  assignSlotClassCoachApi,
  dismissSlotClassApi,
  retrySlotSignupApi,
  withdrawSlotSignupApi
} from "@/api/slotclass";
import type { SlotClassItem, SlotClassMember } from "@/api/slotclass";
import { getCoachesApi } from "@/api/admin";
import type { UserInfo } from "@/api/admin";
import { getFallbackPageNum, normalizePageResult } from "@/utils/pagination";

defineOptions({ name: "AdminSlotClasses" });

const classes = ref<SlotClassItem[]>([]);
const loading = ref(false);
const total = ref(0);
const pageNum = ref(1);
const pageSize = ref(10);
const statusFilter = ref("ALL");

const coaches = ref<UserInfo[]>([]);
const assignDialogVisible = ref(false);
const assignTarget = ref<SlotClassItem | null>(null);
const assignCoachId = ref<number | undefined>(undefined);
const assignLoading = ref(false);

function shortTime(value?: string | null) {
  return value ? value.slice(0, 5) : "";
}

function classStatusText(status: string) {
  const map: Record<string, string> = {
    FORMED: "待分配",
    ASSIGNED: "已分配成课",
    BLOCKED: "分配失败",
    DISMISSED: "已解散"
  };
  return map[status] || status;
}

function classTagType(status: string) {
  if (status === "FORMED") return "primary";
  if (status === "ASSIGNED") return "success";
  if (status === "BLOCKED") return "danger";
  return "info";
}

function memberStatusText(status: string) {
  const map: Record<string, string> = {
    REGISTERED: "已报名",
    CONVERTED: "已成课",
    EXCLUDED: "待处理",
    VOIDED: "已作废",
    CANCELLED: "已取消"
  };
  return map[status] || status;
}

function memberTagType(status: string) {
  if (status === "CONVERTED") return "success";
  if (status === "EXCLUDED") return "danger";
  if (status === "REGISTERED") return "warning";
  return "info";
}

function pendingCount(row: SlotClassItem) {
  return (row.members || []).filter(m => m.status === "EXCLUDED").length;
}

async function loadClasses() {
  loading.value = true;
  try {
    const params: any = { pageNum: pageNum.value, pageSize: pageSize.value };
    if (statusFilter.value !== "ALL") params.status = statusFilter.value;
    const res = normalizePageResult(
      await listSlotClassesApi(params),
      pageNum.value,
      pageSize.value
    );
    total.value = res.total;
    const fallback = getFallbackPageNum(
      pageNum.value,
      res.list.length,
      res.total,
      pageSize.value
    );
    if (fallback !== null) {
      pageNum.value = fallback;
      return loadClasses();
    }
    classes.value = res.list;
  } catch (e: any) {
    ElMessage.error(e?.message || "获取成班列表失败");
  } finally {
    loading.value = false;
  }
}

function search() {
  pageNum.value = 1;
  loadClasses();
}

function handlePageChange(page: number) {
  pageNum.value = page;
  loadClasses();
}

function handleSizeChange(size: number) {
  pageSize.value = size;
  pageNum.value = 1;
  loadClasses();
}

async function loadCoaches() {
  try {
    const res = normalizePageResult(
      await getCoachesApi({ pageNum: 1, pageSize: 100 }),
      1,
      100
    );
    coaches.value = res.list;
  } catch (e: any) {
    ElMessage.error(e?.message || "获取教练列表失败");
  }
}

function openAssign(row: SlotClassItem) {
  assignTarget.value = row;
  assignCoachId.value = undefined;
  assignDialogVisible.value = true;
  if (coaches.value.length === 0) loadCoaches();
}

async function submitAssign() {
  if (!assignTarget.value) return;
  if (!assignCoachId.value) {
    ElMessage.warning("请选择教练");
    return;
  }
  assignLoading.value = true;
  try {
    const res = await assignSlotClassCoachApi(assignTarget.value.id, {
      coachId: assignCoachId.value,
      version: assignTarget.value.version
    });
    if (res.status === "BLOCKED") {
      ElMessage.warning(
        "没有可入班学员（课时不足/时间冲突），班级已标记为分配失败，请查看成员待处理原因"
      );
    } else {
      ElMessage.success(`分配成功：${res.memberCount} 名学员已入班并扣 1 课时`);
    }
    assignDialogVisible.value = false;
    await loadClasses();
  } catch (e: any) {
    ElMessage.error(e?.message || "分配失败");
  } finally {
    assignLoading.value = false;
  }
}

async function handleDismiss(row: SlotClassItem) {
  try {
    await ElMessageBox.confirm(
      `确定解散「${row.timeSlotTitle}」- ${row.groupName} 这个班级吗？尚未入班的报名会作废并通知学员。`,
      "解散班级",
      { type: "warning", confirmButtonText: "解散", cancelButtonText: "取消" }
    );
  } catch {
    return;
  }
  try {
    await dismissSlotClassApi(row.id, { reason: "", version: row.version });
    ElMessage.success("班级已解散");
    await loadClasses();
  } catch (e: any) {
    ElMessage.error(e?.message || "解散失败");
  }
}

async function handleRetry(row: SlotClassItem, member: SlotClassMember) {
  try {
    await ElMessageBox.confirm(
      `将为 ${member.studentName} 生成 confirmed 预约并扣 1 课时（需已充值、无时间冲突且课程未开始）。确定补录？`,
      "补录学员",
      { type: "info", confirmButtonText: "补录", cancelButtonText: "取消" }
    );
  } catch {
    return;
  }
  try {
    await retrySlotSignupApi(member.signupId, member.version);
    ElMessage.success("补录成功");
    await loadClasses();
  } catch (e: any) {
    ElMessage.error(e?.message || "补录失败");
  }
}

async function handleWithdraw(row: SlotClassItem, member: SlotClassMember) {
  try {
    await ElMessageBox.confirm(
      `确定让 ${member.studentName} 退出该班级的待处理名单吗？退报后报名作废，不扣课时。`,
      "退报",
      { type: "warning", confirmButtonText: "退报", cancelButtonText: "取消" }
    );
  } catch {
    return;
  }
  try {
    await withdrawSlotSignupApi(member.signupId);
    ElMessage.success("已退报");
    await loadClasses();
  } catch (e: any) {
    ElMessage.error(e?.message || "退报失败");
  }
}

onMounted(() => {
  loadClasses();
});
</script>
