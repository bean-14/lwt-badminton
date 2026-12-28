<template>
  <div class="p-6">
    <el-card shadow="never">
      <template #header>
        <div class="flex items-center justify-between">
          <span class="font-semibold">场地管理</span>
          <el-button
            v-if="canManageVenue"
            type="primary"
            size="default"
            @click="showAddDialog"
          >
            <template #icon><Plus /></template>
            新增场地
          </el-button>
        </div>
      </template>

      <el-table
        v-loading="loading"
        :data="venueList"
        stripe
        empty-text="暂无场地"
      >
        <el-table-column prop="name" label="场地名称" min-width="120" />
        <el-table-column prop="location" label="位置" min-width="160" />
        <el-table-column label="状态" min-width="100">
          <template #default="{ row }">
            <el-switch
              v-if="canManageVenue"
              :model-value="row.status === 1"
              :loading="row._switchLoading"
              @change="
                (val: boolean | string | number) => toggleStatus(row, val)
              "
            />
            <el-tag
              v-else
              :type="row.status === 1 ? 'success' : 'danger'"
              size="small"
            >
              {{ row.status === 1 ? "可用" : "不可用" }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column
          v-if="canManageVenue"
          label="操作"
          min-width="170"
          fixed="right"
        >
          <template #default="{ row }">
            <el-button size="small" @click="showEditDialog(row)"
              >编辑</el-button
            >
            <el-button
              type="danger"
              size="small"
              plain
              @click="handleDelete(row)"
            >
              删除
            </el-button>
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

    <!-- 新增/编辑对话框 -->
    <el-dialog
      v-model="dialogVisible"
      :title="isEdit ? '编辑场地' : '新增场地'"
      width="450px"
      :close-on-click-modal="false"
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-width="90px">
        <el-form-item label="场地名称" prop="name">
          <el-input
            v-model="form.name"
            placeholder="如：1号场"
            maxlength="50"
          />
        </el-form-item>
        <el-form-item label="位置描述" prop="location">
          <el-input
            v-model="form.location"
            placeholder="如：A栋1楼"
            maxlength="100"
          />
        </el-form-item>
        <el-form-item v-if="isEdit" label="状态" prop="status">
          <el-radio-group v-model="form.status">
            <el-radio :value="1">可用</el-radio>
            <el-radio :value="0">不可用</el-radio>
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
import { Plus } from "@element-plus/icons-vue";
import {
  getVenuesApi,
  addVenueApi,
  updateVenueApi,
  deleteVenueApi
} from "@/api/admin";
import type { Venue } from "@/api/admin";
import type { FormInstance } from "element-plus";
import { getFallbackPageNum, normalizePageResult } from "@/utils/pagination";
import { hasPerms } from "@/utils/auth";

defineOptions({ name: "AdminVenues" });

/** 场地新增/编辑/启停/删除需要 admin:venue:manage；无权限时仅展示只读状态 */
const canManageVenue = hasPerms("admin:venue:manage");

type VenueRow = Venue & { _switchLoading?: boolean };

const loading = ref(false);
const venueList = ref<VenueRow[]>([]);
const total = ref(0);
const pageNum = ref(1);
const pageSize = ref(10);
const dialogVisible = ref(false);
const submitLoading = ref(false);
const isEdit = ref(false);
const formRef = ref<FormInstance>();

const form = reactive({
  id: undefined as number | undefined,
  name: "",
  location: "",
  status: 1 as number | undefined
});

const rules = {
  name: [{ required: true, message: "请输入场地名称", trigger: "blur" }]
};

async function fetchVenues() {
  loading.value = true;
  try {
    const res = normalizePageResult(
      await getVenuesApi({ pageNum: pageNum.value, pageSize: pageSize.value }),
      pageNum.value,
      pageSize.value
    );
    total.value = res.total;
    // 删除后当前页为空自动回退到有效页
    const fallback = getFallbackPageNum(
      pageNum.value,
      res.list.length,
      res.total,
      pageSize.value
    );
    if (fallback !== null) {
      pageNum.value = fallback;
      return fetchVenues();
    }
    venueList.value = res.list.map(item => ({
      ...item,
      _switchLoading: false
    }));
  } catch (e: any) {
    ElMessage.error(e?.message || "获取场地列表失败");
  } finally {
    loading.value = false;
  }
}

function handlePageChange(page: number) {
  pageNum.value = page;
  fetchVenues();
}

function handleSizeChange(size: number) {
  pageSize.value = size;
  pageNum.value = 1;
  fetchVenues();
}

function showAddDialog() {
  isEdit.value = false;
  form.id = undefined;
  form.name = "";
  form.location = "";
  form.status = 1;
  dialogVisible.value = true;
}

function showEditDialog(row: Venue) {
  isEdit.value = true;
  form.id = row.id;
  form.name = row.name;
  form.location = row.location || "";
  form.status = row.status ?? 1;
  dialogVisible.value = true;
}

async function handleSubmit() {
  if (!formRef.value) return;
  await formRef.value.validate(async valid => {
    if (!valid) return;
    submitLoading.value = true;
    try {
      if (isEdit.value) {
        await updateVenueApi({
          id: form.id,
          name: form.name,
          location: form.location,
          status: form.status
        });
        ElMessage.success("更新成功");
        dialogVisible.value = false;
        fetchVenues();
      } else {
        await addVenueApi({ name: form.name, location: form.location });
        ElMessage.success("新增成功");
        dialogVisible.value = false;
        // 新增记录按 id 升序排在末尾：跳到最后一页以便看到新场地
        pageNum.value = Math.max(
          1,
          Math.ceil((total.value + 1) / pageSize.value)
        );
        fetchVenues();
      }
    } catch (e: any) {
      ElMessage.error(e?.message || "操作失败");
    } finally {
      submitLoading.value = false;
    }
  });
}

function toggleStatus(row: VenueRow, raw: boolean | string | number) {
  handleStatusChange(row, !!raw);
}

async function handleStatusChange(row: VenueRow, val: boolean) {
  row._switchLoading = true;
  try {
    await updateVenueApi({
      id: row.id,
      name: row.name,
      location: row.location || "",
      status: val ? 1 : 0
    });
    row.status = val ? 1 : 0;
    ElMessage.success(val ? "已启用" : "已禁用");
  } catch (e: any) {
    ElMessage.error(e?.message || "操作失败");
  } finally {
    row._switchLoading = false;
  }
}

/** 删除场地（后端 DELETE /admin/venue/{id}） */
async function handleDelete(row: Venue) {
  if (row.id === undefined || row.id === null) return;
  try {
    await ElMessageBox.confirm(
      `确定删除场地「${row.name}」吗？删除后不可恢复。`,
      "删除场地",
      {
        type: "warning",
        confirmButtonText: "删除",
        cancelButtonText: "取消"
      }
    );
  } catch {
    return;
  }
  try {
    await deleteVenueApi(row.id);
    ElMessage.success("已删除");
    fetchVenues();
  } catch (e: any) {
    ElMessage.error(e?.message || "删除失败");
  }
}

onMounted(() => {
  fetchVenues();
});
</script>
