<template>
  <div class="p-6">
    <!-- 头像卡片 -->
    <el-card shadow="never" class="mb-4">
      <div class="avatar-card-row flex items-center gap-4 py-4 sm:gap-6">
        <div
          v-loading="uploading"
          class="relative group"
          :class="canUploadAvatar ? 'cursor-pointer' : ''"
          @click="triggerUpload"
        >
          <el-avatar :size="80" :src="avatarUrl">
            <el-icon :size="36"><User /></el-icon>
          </el-avatar>
          <div
            v-if="canUploadAvatar"
            class="absolute inset-0 bg-black/40 rounded-full flex items-center justify-center opacity-0 group-hover:opacity-100 transition-opacity"
          >
            <el-icon color="#fff" :size="20"><Camera /></el-icon>
          </div>
        </div>
        <div class="min-w-0 flex-1">
          <div class="text-lg font-semibold">
            {{ userInfo.nickname || userInfo.username }}
          </div>
          <div class="text-gray-400 text-sm mt-1">学生</div>
          <div class="text-gray-400 text-xs mt-1">
            {{ AVATAR_UPLOAD_HINT }}
          </div>
          <div v-if="canUploadAvatar" class="mt-2 flex flex-wrap gap-2">
            <el-button
              size="small"
              :loading="uploading"
              @click.stop="triggerUpload"
            >
              更换头像
            </el-button>
            <el-button
              v-if="avatarUrl"
              size="small"
              :loading="removingAvatar"
              @click.stop="handleRemoveAvatar"
            >
              恢复默认头像
            </el-button>
          </div>
        </div>
      </div>
    </el-card>

    <!-- 剩余课时卡片 -->
    <el-card shadow="never" class="mb-4">
      <div class="flex items-center justify-center py-6">
        <div class="text-center">
          <div class="text-gray-400 text-sm mb-2">剩余课时</div>
          <div class="text-5xl font-bold text-primary">
            {{ userInfo.remainingHours ?? "--" }}
          </div>
          <div class="text-gray-400 text-xs mt-1">课时</div>
        </div>
      </div>
    </el-card>

    <!-- 我的快捷入口（仿小程序“我的”页） -->
    <el-card shadow="never" class="mb-4 profile-menu-card">
      <div class="profile-menu">
        <button
          type="button"
          class="profile-menu__item"
          @click="go('/notifications')"
        >
          <span class="profile-menu__icon"
            ><el-icon :size="18"><Bell /></el-icon
          ></span>
          <span class="profile-menu__text">通知中心</span>
          <el-icon class="profile-menu__arrow"><ArrowRight /></el-icon>
        </button>
        <button
          type="button"
          class="profile-menu__item"
          @click="go('/student/bookings')"
        >
          <span class="profile-menu__icon"
            ><el-icon :size="18"><List /></el-icon
          ></span>
          <span class="profile-menu__text">我的预约</span>
          <el-icon class="profile-menu__arrow"><ArrowRight /></el-icon>
        </button>
        <button
          type="button"
          class="profile-menu__item"
          @click="go('/student/slots')"
        >
          <span class="profile-menu__icon"
            ><el-icon :size="18"><Tickets /></el-icon
          ></span>
          <span class="profile-menu__text">时段班课</span>
          <el-icon class="profile-menu__arrow"><ArrowRight /></el-icon>
        </button>
        <button
          type="button"
          class="profile-menu__item"
          @click="go('/student/history')"
        >
          <span class="profile-menu__icon"
            ><el-icon :size="18"><Notebook /></el-icon
          ></span>
          <span class="profile-menu__text">上课历史</span>
          <el-icon class="profile-menu__arrow"><ArrowRight /></el-icon>
        </button>
        <button
          type="button"
          class="profile-menu__item"
          @click="handleEditNickname"
        >
          <span class="profile-menu__icon"
            ><el-icon :size="18"><EditPen /></el-icon
          ></span>
          <span class="profile-menu__text">修改昵称</span>
          <el-icon class="profile-menu__arrow"><ArrowRight /></el-icon>
        </button>
      </div>
    </el-card>

    <!-- 个人信息卡片 -->
    <el-card shadow="never">
      <template #header>
        <span class="font-semibold">个人信息</span>
      </template>

      <el-descriptions v-loading="loading" :column="1" border>
        <el-descriptions-item label="用户名">
          {{ userInfo.username || "--" }}
        </el-descriptions-item>
        <el-descriptions-item label="昵称">
          {{ userInfo.nickname || "--" }}
        </el-descriptions-item>
        <el-descriptions-item label="手机号">
          {{ userInfo.phone || "--" }}
        </el-descriptions-item>
        <el-descriptions-item label="账号类型">
          <el-tag type="primary" size="small">学生</el-tag>
        </el-descriptions-item>
      </el-descriptions>
    </el-card>

    <div class="mt-4 flex justify-center">
      <el-button type="danger" plain round size="large" @click="handleLogout">
        <template #icon><SwitchButton /></template>
        退出登录
      </el-button>
    </div>

    <!-- 隐藏的文件上传（JPG/PNG/WebP，≤2MB；上传到服务器，跨设备同步） -->
    <input
      ref="fileInputRef"
      type="file"
      accept="image/jpeg,image/png,image/webp"
      class="hidden"
      @change="handleFileChange"
    />
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, onMounted } from "vue";
import { useRouter } from "vue-router";
import { ElMessage, ElMessageBox } from "element-plus";
import {
  ArrowRight,
  Bell,
  Camera,
  EditPen,
  List,
  Notebook,
  SwitchButton,
  Tickets,
  User
} from "@element-plus/icons-vue";
import { getMyInfoApi } from "@/api/student";
import { deleteAvatarApi, updateProfileApi, uploadAvatarApi } from "@/api/user";
import { useUserStoreHook } from "@/store/modules/user";
import { hasPerms } from "@/utils/auth";
import { resolveAssetUrl } from "@/utils/apiBase";
import { AVATAR_UPLOAD_HINT, validateAvatarFile } from "@/utils/avatar";

defineOptions({ name: "StudentInfo" });

const loading = ref(false);
const uploading = ref(false);
const removingAvatar = ref(false);
const fileInputRef = ref<HTMLInputElement>();
const router = useRouter();
const userStore = useUserStoreHook();
const canUploadAvatar = hasPerms("avatar:upload");

const userInfo = reactive({
  username: "",
  nickname: "",
  phone: "",
  remainingHours: 0
});

/** 头像展示地址（服务端 avatarUrl 按 API origin 解析；不再读写 localStorage base64） */
const avatarUrl = ref(resolveAssetUrl(userStore.avatar));

async function fetchInfo() {
  loading.value = true;
  try {
    // 剩余课时/资料取 /student/info；头像、权限以 /auth/info 为准（同步 store 与 localStorage）
    const [data] = await Promise.all([getMyInfoApi(), userStore.getUserInfo()]);
    Object.assign(userInfo, data);
    avatarUrl.value = resolveAssetUrl(userStore.avatar);
  } catch (e: any) {
    ElMessage.error(e?.message || "获取个人信息失败");
  } finally {
    loading.value = false;
  }
}

function triggerUpload() {
  if (!canUploadAvatar || uploading.value) return;
  fileInputRef.value?.click();
}

async function handleFileChange(e: Event) {
  const input = e.target as HTMLInputElement;
  const file = input.files?.[0];
  // 允许重复选择同一文件
  input.value = "";
  if (!file || uploading.value) return;

  // 前置校验：仅 JPG/PNG/WebP 且 ≤2MB（服务端会再次校验）
  const invalid = validateAvatarFile(file);
  if (invalid) {
    ElMessage.warning(invalid);
    return;
  }

  uploading.value = true;
  try {
    const url = await uploadAvatarApi(file);
    if (!url) {
      ElMessage.error("头像上传失败：服务端未返回头像地址");
      return;
    }
    // 更新 store + localStorage(user-info.avatarUrl)，导航栏头像随之刷新
    userStore.SET_AVATAR(url);
    avatarUrl.value = resolveAssetUrl(url);
    ElMessage.success("头像已更新");
  } catch (e: any) {
    ElMessage.error(e?.message || "头像上传失败，请稍后重试");
  } finally {
    uploading.value = false;
  }
}

/** 恢复默认头像：删除服务端头像并清空本地 avatarUrl */
async function handleRemoveAvatar() {
  if (removingAvatar.value) return;
  try {
    await ElMessageBox.confirm(
      "确定恢复默认头像吗？当前头像将被删除。",
      "恢复默认头像",
      {
        type: "warning",
        confirmButtonText: "恢复默认",
        cancelButtonText: "取消"
      }
    );
  } catch {
    return;
  }
  removingAvatar.value = true;
  try {
    await deleteAvatarApi();
    userStore.SET_AVATAR("");
    avatarUrl.value = "";
    ElMessage.success("已恢复默认头像");
  } catch (e: any) {
    ElMessage.error(e?.message || "恢复默认头像失败");
  } finally {
    removingAvatar.value = false;
  }
}

function go(path: string) {
  void router.push(path);
}

/** 修改昵称：调用 /auth/profile，并同步页面与 store/localStorage */
async function handleEditNickname() {
  try {
    const result: any = await ElMessageBox.prompt(
      "请输入新的昵称（1-50 个字）",
      "修改昵称",
      {
        inputValue: userInfo.nickname || "",
        inputPlaceholder: "请输入昵称",
        confirmButtonText: "保存",
        cancelButtonText: "取消",
        inputValidator: (value: string) => {
          if (!value || !value.trim()) return "请输入昵称";
          if (value.trim().length > 50) return "昵称不能超过 50 个字";
          return true;
        }
      }
    );
    const nickname = String(result?.value || "").trim();
    await updateProfileApi({ nickname });
    userInfo.nickname = nickname;
    await userStore.getUserInfo();
    ElMessage.success("昵称已更新");
  } catch (e: any) {
    if (e === "cancel" || e === "close") return;
    ElMessage.error(e?.message || "修改昵称失败");
  }
}

async function handleLogout() {
  try {
    await ElMessageBox.confirm("确定退出登录吗？", "退出登录", {
      type: "warning",
      confirmButtonText: "退出登录",
      cancelButtonText: "取消"
    });
  } catch {
    return;
  }
  await userStore.logOut();
}

onMounted(() => {
  fetchInfo();
});
</script>

<style scoped>
.profile-menu-card :deep(.el-card__body) {
  padding: 4px 6px;
}

.profile-menu {
  display: flex;
  flex-direction: column;
}

.profile-menu__item {
  display: flex;
  gap: 10px;
  align-items: center;
  width: 100%;
  padding: 12px 10px;
  font: inherit;
  font-size: 14px;
  color: #303133;
  text-align: left;
  cursor: pointer;
  background: transparent;
  border: none;
  border-bottom: 1px solid #f2f3f5;
  border-radius: 6px;
  transition: background 0.15s ease;
}

.profile-menu__item:last-child {
  border-bottom: none;
}

.profile-menu__item:hover {
  background: #f5f9ff;
}

.profile-menu__icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 32px;
  height: 32px;
  color: #409eff;
  background: #ecf5ff;
  border-radius: 9px;
}

.profile-menu__text {
  flex: 1;
}

.profile-menu__arrow {
  color: #c0c4cc;
}
</style>
