<template>
  <div class="p-6">
    <el-card shadow="never">
      <template #header>
        <div class="flex items-center justify-between">
          <span class="font-semibold">用户管理</span>
          <el-button
            v-if="canManageUser"
            type="primary"
            size="default"
            @click="showAddDialog"
          >
            <template #icon><Plus /></template>
            新增用户
          </el-button>
        </div>
      </template>

      <el-tabs v-model="activeTab" @tab-change="handleTabChange">
        <el-tab-pane label="教练列表" name="coach">
          <el-table
            v-loading="loading"
            :data="userList"
            stripe
            empty-text="暂无教练"
          >
            <el-table-column prop="username" label="用户名" min-width="100" />
            <el-table-column prop="nickname" label="昵称" min-width="100" />
            <el-table-column prop="phone" label="手机号" min-width="130" />
            <el-table-column label="状态" min-width="80">
              <template #default="{ row }">
                <el-tag
                  :type="row.status === 1 ? 'success' : 'danger'"
                  size="small"
                >
                  {{ row.status === 1 ? "正常" : "禁用" }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column
              v-if="canManageUser"
              label="操作"
              min-width="250"
              fixed="right"
            >
              <template #default="{ row }">
                <el-button
                  size="small"
                  :type="row.status === 1 ? 'warning' : 'success'"
                  @click="handleToggleStatus(row)"
                >
                  {{ row.status === 1 ? "禁用" : "启用" }}
                </el-button>
                <el-button size="small" @click="handleResetPassword(row)">
                  重置密码
                </el-button>
                <el-button size="small" @click="handleSwitchRole(row)">
                  {{ row.userType === "coach" ? "转为学生" : "转为教练" }}
                </el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>
        <el-tab-pane label="学生列表" name="student">
          <el-table
            v-loading="loading"
            :data="userList"
            stripe
            empty-text="暂无学生"
          >
            <el-table-column prop="username" label="用户名" min-width="100" />
            <el-table-column prop="nickname" label="昵称" min-width="100" />
            <el-table-column prop="phone" label="手机号" min-width="130" />
            <el-table-column
              prop="remainingHours"
              label="剩余课时"
              min-width="90"
            >
              <template #default="{ row }">
                {{ row.remainingHours ?? 0 }}
              </template>
            </el-table-column>
            <el-table-column label="状态" min-width="80">
              <template #default="{ row }">
                <el-tag
                  :type="row.status === 1 ? 'success' : 'danger'"
                  size="small"
                >
                  {{ row.status === 1 ? "正常" : "禁用" }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column
              v-if="canManageUser"
              label="操作"
              min-width="250"
              fixed="right"
            >
              <template #default="{ row }">
                <el-button
                  size="small"
                  :type="row.status === 1 ? 'warning' : 'success'"
                  @click="handleToggleStatus(row)"
                >
                  {{ row.status === 1 ? "禁用" : "启用" }}
                </el-button>
                <el-button size="small" @click="handleResetPassword(row)">
                  重置密码
                </el-button>
                <el-button size="small" @click="handleSwitchRole(row)">
                  {{ row.userType === "coach" ? "转为学生" : "转为教练" }}
                </el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>
      </el-tabs>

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

    <!-- 新增用户对话框 -->
    <el-dialog
      v-model="dialogVisible"
      title="新增用户"
      width="450px"
      :close-on-click-modal="false"
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-width="90px">
        <el-form-item label="用户类型" prop="userType">
          <el-radio-group v-model="form.userType">
            <el-radio value="coach">教练</el-radio>
            <el-radio value="student">学生</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="用户名" prop="username">
          <el-input
            v-model="form.username"
            placeholder="登录用户名"
            maxlength="50"
          />
        </el-form-item>
        <el-form-item label="密码" prop="password">
          <el-input
            v-model="form.password"
            type="password"
            show-password
            placeholder="登录密码"
            maxlength="50"
          />
        </el-form-item>
        <el-form-item label="昵称" prop="nickname">
          <el-input
            v-model="form.nickname"
            placeholder="显示名称"
            maxlength="50"
          />
        </el-form-item>
        <el-form-item label="手机号" prop="phone">
          <el-input
            v-model="form.phone"
            placeholder="手机号码"
            maxlength="20"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button
          type="primary"
          :loading="submitLoading"
          @click="handleSubmit"
        >
          保存
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, onMounted } from "vue";
import { ElMessage, ElMessageBox } from "element-plus";
import { Plus } from "@element-plus/icons-vue";
import {
  getCoachesApi,
  getStudentsApi,
  addUserApi,
  updateUserStatusApi,
  updateUserRoleApi,
  resetUserPasswordApi
} from "@/api/admin";
import type { UserInfo } from "@/api/admin";
import type { FormInstance } from "element-plus";
import { getFallbackPageNum, normalizePageResult } from "@/utils/pagination";
import { hasPerms } from "@/utils/auth";

defineOptions({ name: "AdminUsers" });

/** 用户管理操作（新增/禁用启用/重置密码/改角色）需要 admin:user:manage */
const canManageUser = hasPerms("admin:user:manage");

const loading = ref(false);
const activeTab = ref("coach");
const userList = ref<UserInfo[]>([]);
const total = ref(0);
const pageNum = ref(1);
const pageSize = ref(10);
const dialogVisible = ref(false);
const submitLoading = ref(false);
const formRef = ref<FormInstance>();

const form = reactive({
  userType: "student" as "student" | "coach",
  username: "",
  password: "",
  nickname: "",
  phone: ""
});

const rules = {
  userType: [{ required: true, message: "请选择用户类型", trigger: "change" }],
  username: [{ required: true, message: "请输入用户名", trigger: "blur" }],
  password: [{ required: true, message: "请输入密码", trigger: "blur" }]
};

async function fetchUsers() {
  loading.value = true;
  try {
    const params = { pageNum: pageNum.value, pageSize: pageSize.value };
    const api = activeTab.value === "coach" ? getCoachesApi : getStudentsApi;
    const res = normalizePageResult(
      await api(params),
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
      return fetchUsers();
    }
    userList.value = res.list;
  } catch (e: any) {
    ElMessage.error(e?.message || "获取用户列表失败");
  } finally {
    loading.value = false;
  }
}

function handleTabChange(name: string | number) {
  activeTab.value = String(name);
  pageNum.value = 1;
  userList.value = [];
  total.value = 0;
  fetchUsers();
}

function handlePageChange(page: number) {
  pageNum.value = page;
  fetchUsers();
}

function handleSizeChange(size: number) {
  pageSize.value = size;
  pageNum.value = 1;
  fetchUsers();
}

function showAddDialog() {
  // 新增用户默认角色跟随当前 tab
  form.userType = activeTab.value === "coach" ? "coach" : "student";
  form.username = "";
  form.password = "";
  form.nickname = "";
  form.phone = "";
  dialogVisible.value = true;
}

async function handleSubmit() {
  if (!formRef.value) return;
  await formRef.value.validate(async valid => {
    if (!valid) return;
    submitLoading.value = true;
    try {
      await addUserApi({
        username: form.username,
        password: form.password,
        nickname: form.nickname || undefined,
        phone: form.phone || undefined,
        userType: form.userType
      });
      ElMessage.success("新增成功");
      dialogVisible.value = false;
      // 新增的用户属于当前 tab 时跳到最后一页，便于看到新账号
      if (form.userType === activeTab.value) {
        pageNum.value = Math.max(
          1,
          Math.ceil((total.value + 1) / pageSize.value)
        );
      }
      fetchUsers();
    } catch (e: any) {
      ElMessage.error(e?.message || "新增失败");
    } finally {
      submitLoading.value = false;
    }
  });
}

async function handleToggleStatus(row: UserInfo) {
  const enable = row.status !== 1;
  try {
    await ElMessageBox.confirm(
      enable
        ? `确定启用用户「${row.username}」？`
        : `确定禁用用户「${row.username}」？禁用后该用户旧 token 立即失效，无法继续访问系统。`,
      enable ? "启用用户" : "禁用用户",
      {
        type: "warning",
        confirmButtonText: enable ? "启用" : "禁用",
        cancelButtonText: "取消"
      }
    );
  } catch {
    return;
  }
  try {
    await updateUserStatusApi(row.id, enable);
    ElMessage.success(enable ? "已启用" : "已禁用");
    fetchUsers();
  } catch (e: any) {
    ElMessage.error(e?.message || "操作失败");
  }
}

async function handleResetPassword(row: UserInfo) {
  let value = "";
  try {
    const res: any = await ElMessageBox.prompt(
      `为用户「${row.username}」设置新密码（6-32 位）。重置后该用户需用新密码重新登录。`,
      "重置密码",
      {
        inputType: "password",
        inputPlaceholder: "请输入新密码",
        inputPattern: /^.{6,32}$/,
        inputErrorMessage: "密码长度需为 6-32 位",
        confirmButtonText: "重置",
        cancelButtonText: "取消"
      }
    );
    value = String(res?.value ?? "");
  } catch {
    return;
  }
  if (!value) return;
  try {
    await resetUserPasswordApi(row.id, value);
    ElMessage.success("密码已重置，旧会话已失效");
  } catch (e: any) {
    ElMessage.error(e?.message || "重置密码失败");
  }
}

async function handleSwitchRole(row: UserInfo) {
  const target = row.userType === "coach" ? "student" : "coach";
  const label = target === "coach" ? "教练" : "学生";
  try {
    await ElMessageBox.confirm(
      `确定将用户「${row.username}」的角色改为「${label}」？修改后该用户旧 token 立即失效，并会从当前列表移出。`,
      "修改角色",
      {
        type: "warning",
        confirmButtonText: "确认修改",
        cancelButtonText: "取消"
      }
    );
  } catch {
    return;
  }
  try {
    await updateUserRoleApi(row.id, target);
    ElMessage.success(`已改为${label}角色`);
    fetchUsers();
  } catch (e: any) {
    ElMessage.error(e?.message || "修改角色失败");
  }
}

onMounted(() => {
  fetchUsers();
});
</script>
