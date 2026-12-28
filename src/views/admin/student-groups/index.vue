<template>
  <div class="p-6 space-y-4">
    <el-card shadow="never">
      <template #header>
        <div class="flex items-center justify-between">
          <span class="font-semibold">学员分组</span>
          <el-button type="primary" @click="showCreateDialog">
            <template #icon><Plus /></template>
            新增分组
          </el-button>
        </div>
      </template>

      <el-alert
        class="mb-4"
        type="info"
        :closable="false"
        show-icon
        title="分组是时段班课的成班依据：一个学员只属于一个组；未分组的学员不能报名时段班课。停用分组不影响历史报名与班课。"
      />

      <el-table
        v-loading="groupsLoading"
        :data="groups"
        stripe
        empty-text="暂无分组，先新增一个分组"
      >
        <el-table-column prop="name" label="分组名称" min-width="130" />
        <el-table-column prop="description" label="说明" min-width="200">
          <template #default="{ row }">
            <span>{{ row.description || "-" }}</span>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag :type="row.status === 'ACTIVE' ? 'success' : 'info'">
              {{ row.status === "ACTIVE" ? "启用" : "已停用" }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="180" fixed="right">
          <template #default="{ row }">
            <el-button size="small" @click="showEditDialog(row)"
              >编辑</el-button
            >
            <el-button
              type="danger"
              plain
              size="small"
              @click="handleDelete(row)"
            >
              删除
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-card shadow="never">
      <template #header>
        <div class="flex items-center justify-between">
          <div>
            <span class="font-semibold">学员分组分配</span>
            <span class="text-sm text-gray-500 ml-3">
              未分组学员无法报名时段班课；修改后立即生效（已报名学员仍按报名时分组结算）
            </span>
          </div>
          <el-button @click="loadStudents">刷新</el-button>
        </div>
      </template>

      <div class="flex flex-wrap items-center gap-3 mb-4">
        <el-input
          v-model="keyword"
          placeholder="昵称 / 用户名 / 手机号"
          clearable
          style="width: 220px"
          @keyup.enter="searchStudents"
          @clear="searchStudents"
        />
        <el-select
          v-model="groupFilter"
          style="width: 180px"
          @change="searchStudents"
        >
          <el-option label="全部分组" value="all" />
          <el-option label="未分组" value="ungrouped" />
          <el-option
            v-for="g in groups"
            :key="g.id"
            :label="g.name"
            :value="String(g.id)"
          />
        </el-select>
        <el-button type="primary" @click="searchStudents">查询</el-button>
      </div>

      <el-table
        v-loading="studentsLoading"
        :data="students"
        stripe
        empty-text="没有符合条件的学员"
      >
        <el-table-column label="学员" min-width="130">
          <template #default="{ row }">
            <span>{{ row.nickname || "-" }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="username" label="用户名" min-width="110" />
        <el-table-column prop="phone" label="手机号" min-width="130" />
        <el-table-column label="剩余课时" width="100">
          <template #default="{ row }">{{ row.remainingHours ?? 0 }}</template>
        </el-table-column>
        <el-table-column label="账号状态" width="100">
          <template #default="{ row }">
            <el-tag :type="row.status === 1 ? 'success' : 'danger'">
              {{ row.status === 1 ? "正常" : "已禁用" }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="当前分组" min-width="210">
          <template #default="{ row }">
            <el-select
              :model-value="row.groupId ?? 0"
              :disabled="row._assigning === true"
              style="width: 170px"
              @change="(val: number) => changeGroup(row, val)"
            >
              <el-option label="未分组" :value="0" />
              <el-option
                v-for="g in groups"
                :key="g.id"
                :label="
                  g.status === 'DISABLED' ? `${g.name}（已停用）` : g.name
                "
                :value="g.id"
                :disabled="g.status === 'DISABLED' && g.id !== row.groupId"
              />
            </el-select>
          </template>
        </el-table-column>
      </el-table>

      <div class="flex justify-end mt-4">
        <el-pagination
          :current-page="pageNum"
          :page-size="pageSize"
          :total="total"
          :page-sizes="[10, 20, 50, 100]"
          layout="total, sizes, prev, pager, next, jumper"
          background
          @current-change="handlePageChange"
          @size-change="handleSizeChange"
        />
      </div>
    </el-card>

    <el-dialog
      v-model="dialogVisible"
      :title="isEdit ? '编辑分组' : '新增分组'"
      width="460px"
      :close-on-click-modal="false"
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-width="90px">
        <el-form-item label="分组名称" prop="name">
          <el-input
            v-model="form.name"
            maxlength="40"
            show-word-limit
            placeholder="如：基础班 A 组"
          />
        </el-form-item>
        <el-form-item label="分组说明" prop="description">
          <el-input
            v-model="form.description"
            type="textarea"
            :rows="3"
            maxlength="200"
            show-word-limit
            placeholder="可选"
          />
        </el-form-item>
        <el-form-item label="状态" prop="status">
          <el-radio-group v-model="form.status">
            <el-radio value="ACTIVE">启用</el-radio>
            <el-radio value="DISABLED">停用</el-radio>
          </el-radio-group>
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
import type { FormInstance } from "element-plus";
import { Plus } from "@element-plus/icons-vue";
import {
  listStudentGroupsApi,
  createStudentGroupApi,
  updateStudentGroupApi,
  deleteStudentGroupApi,
  listSlotStudentsApi,
  assignStudentGroupApi
} from "@/api/slotclass";
import type { StudentGroup, StudentWithGroup } from "@/api/slotclass";
import { getFallbackPageNum, normalizePageResult } from "@/utils/pagination";

defineOptions({ name: "AdminStudentGroups" });

type StudentRow = StudentWithGroup & { _assigning?: boolean };

const groups = ref<StudentGroup[]>([]);
const groupsLoading = ref(false);

const students = ref<StudentRow[]>([]);
const studentsLoading = ref(false);
const total = ref(0);
const pageNum = ref(1);
const pageSize = ref(10);
const keyword = ref("");
const groupFilter = ref<string>("all");

const dialogVisible = ref(false);
const isEdit = ref(false);
const editingId = ref<number | null>(null);
const submitLoading = ref(false);
const formRef = ref<FormInstance>();
const form = reactive({
  name: "",
  description: "",
  status: "ACTIVE" as "ACTIVE" | "DISABLED",
  version: 0
});
const rules: Record<string, any> = {
  name: [{ required: true, message: "请输入分组名称", trigger: "blur" }]
};

async function loadGroups() {
  groupsLoading.value = true;
  try {
    const res = await listStudentGroupsApi({ pageNum: 1, pageSize: 100 });
    groups.value = normalizePageResult(res, 1, 100).list;
  } catch (e: any) {
    ElMessage.error(e?.message || "获取分组失败");
  } finally {
    groupsLoading.value = false;
  }
}

async function loadStudents() {
  studentsLoading.value = true;
  try {
    const params: any = {
      pageNum: pageNum.value,
      pageSize: pageSize.value
    };
    const kw = keyword.value.trim();
    if (kw) params.keyword = kw;
    if (groupFilter.value === "ungrouped") {
      params.ungrouped = true;
    } else if (groupFilter.value !== "all") {
      params.groupId = Number(groupFilter.value);
    }
    const res = normalizePageResult(
      await listSlotStudentsApi(params),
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
      return loadStudents();
    }
    students.value = res.list.map(item => ({ ...item, _assigning: false }));
  } catch (e: any) {
    ElMessage.error(e?.message || "获取学员列表失败");
  } finally {
    studentsLoading.value = false;
  }
}

function searchStudents() {
  pageNum.value = 1;
  loadStudents();
}

function handlePageChange(page: number) {
  pageNum.value = page;
  loadStudents();
}

function handleSizeChange(size: number) {
  pageSize.value = size;
  pageNum.value = 1;
  loadStudents();
}

function showCreateDialog() {
  isEdit.value = false;
  editingId.value = null;
  form.name = "";
  form.description = "";
  form.status = "ACTIVE";
  form.version = 0;
  dialogVisible.value = true;
}

function showEditDialog(row: StudentGroup) {
  isEdit.value = true;
  editingId.value = row.id;
  form.name = row.name;
  form.description = row.description || "";
  form.status = row.status;
  form.version = row.version;
  dialogVisible.value = true;
  formRef.value?.clearValidate();
}

async function handleSubmit() {
  if (!formRef.value) return;
  await formRef.value.validate(async valid => {
    if (!valid) return;
    submitLoading.value = true;
    try {
      if (isEdit.value && editingId.value !== null) {
        await updateStudentGroupApi(editingId.value, {
          name: form.name.trim(),
          description: form.description.trim(),
          status: form.status,
          version: form.version
        });
        ElMessage.success("分组已更新");
      } else {
        await createStudentGroupApi({
          name: form.name.trim(),
          description: form.description.trim(),
          status: form.status
        });
        ElMessage.success("分组已创建");
      }
      dialogVisible.value = false;
      await Promise.all([loadGroups(), loadStudents()]);
    } catch (e: any) {
      ElMessage.error(e?.message || "保存失败");
    } finally {
      submitLoading.value = false;
    }
  });
}

async function handleDelete(row: StudentGroup) {
  try {
    await ElMessageBox.confirm(
      `确定删除分组「${row.name}」吗？有学员或历史报名/班课记录的分组不能删除，请改为停用。`,
      "删除分组",
      { type: "warning", confirmButtonText: "删除", cancelButtonText: "取消" }
    );
  } catch {
    return;
  }
  try {
    await deleteStudentGroupApi(row.id);
    ElMessage.success("分组已删除");
    await Promise.all([loadGroups(), loadStudents()]);
  } catch (e: any) {
    ElMessage.error(e?.message || "删除失败");
  }
}

async function changeGroup(row: StudentRow, rawValue: number) {
  const groupId = rawValue === 0 ? null : rawValue;
  if ((row.groupId ?? 0) === (groupId ?? 0)) return;
  row._assigning = true;
  try {
    await assignStudentGroupApi(row.id, groupId);
    ElMessage.success("学员分组已更新");
    await Promise.all([loadGroups(), loadStudents()]);
  } catch (e: any) {
    ElMessage.error(e?.message || "修改分组失败");
  } finally {
    row._assigning = false;
  }
}

onMounted(() => {
  loadGroups();
  loadStudents();
});
</script>
