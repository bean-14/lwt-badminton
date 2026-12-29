<script setup lang="ts">
import { useRouter } from "vue-router";
import { message } from "@/utils/message";
import { loginRules } from "./utils/rule";
import { useNav } from "@/layout/hooks/useNav";
import type { FormInstance } from "element-plus";
import { useLayout } from "@/layout/hooks/useLayout";
import { useUserStoreHook } from "@/store/modules/user";
import { useNotificationStoreHook } from "@/store/modules/notification";
import { initRouter } from "@/router/utils";
import { useRenderIcon } from "@/components/ReIcon/src/hooks";
import { ref, reactive, onMounted, onBeforeUnmount } from "vue";
import { ArrowRight } from "@element-plus/icons-vue";
import ThemeToggle from "@/components/ThemeToggle/index.vue";
import Lock from "@iconify-icons/ri/lock-fill";
import User from "@iconify-icons/ri/user-3-fill";

defineOptions({
  name: "Login"
});
const router = useRouter();
const loading = ref(false);
const ruleFormRef = ref<FormInstance>();

const { initStorage } = useLayout();
initStorage();

const { title } = useNav();

const ruleForm = reactive({
  username: "",
  password: ""
});

/** 根据角色跳转到对应首页 */
function getHomePath(userType: string): string {
  const map: Record<string, string> = {
    student: "/student/schedules",
    coach: "/coach/schedules",
    admin: "/admin/dashboard"
  };
  return map[userType] || "/welcome";
}

const onLogin = async (formEl: FormInstance | undefined) => {
  if (!formEl) return;
  await formEl.validate(async valid => {
    if (!valid) return;
    loading.value = true;
    try {
      const result = await useUserStoreHook().loginByUsername({
        username: ruleForm.username,
        password: ruleForm.password
      });
      // 获取用户详细信息（昵称等）
      await useUserStoreHook().getUserInfo();
      // 登录成功后建立通知 WebSocket 连接（订阅角色频道，并拉取通知列表）
      useNotificationStoreHook().connect();
      // 加载路由并跳转
      await initRouter();
      router.push(getHomePath(result.userType));
      message("登录成功", { type: "success" });
    } catch (err: any) {
      message(err?.message || "登录失败", { type: "error" });
    } finally {
      loading.value = false;
    }
  });
};

/** 使用公共函数，避免`removeEventListener`失效 */
function onkeypress({ code }: KeyboardEvent) {
  if (["Enter", "NumpadEnter"].includes(code)) {
    onLogin(ruleFormRef.value);
  }
}

onMounted(() => {
  window.document.addEventListener("keypress", onkeypress);
});

onBeforeUnmount(() => {
  window.document.removeEventListener("keypress", onkeypress);
});
</script>

<template>
  <div class="ai-auth">
    <div class="ai-auth__backdrop" />
    <div class="ai-auth__grid" />

    <header class="ai-auth__nav">
      <div class="ai-brand">
        <span class="ai-brand__mark">羽</span>
        <span>{{ title || "羽毛球课程预约" }}</span>
        <span class="ai-brand__sub">SMART COURT</span>
      </div>
      <nav class="ai-navlinks" aria-label="平台功能">
        <span>预约排课</span>
        <span>时段班课</span>
        <span>数据看板</span>
        <span>上课历史</span>
      </nav>
      <div class="ai-auth__nav-actions">
        <ThemeToggle />
        <el-button class="ai-nav-btn" round @click="router.push('/register')">
          注册账号
          <el-icon class="ml-1"><ArrowRight /></el-icon>
        </el-button>
      </div>
    </header>

    <main class="ai-auth__main">
      <section class="ai-hero">
        <div class="ai-hero__badge">
          <i />
          智能排课 · 数据驱动的羽球课堂
        </div>
        <h1>
          让每一场训练<br />
          <span class="grad">清晰可约，有迹可循</span>
        </h1>
        <p>
          统一连接学生、教练与管理员：在线预约排课、时段班课成班、课堂历史与趋势看板，
          把每一次挥拍都沉淀为清晰的数据资产。
        </p>
        <div class="ai-hero__chips">
          <span class="ai-chip"><i />实时通知推送</span>
          <span class="ai-chip"><i />时段班课成班</span>
          <span class="ai-chip"><i />趋势与环比</span>
          <span class="ai-chip"><i />多角色权限</span>
        </div>
        <div class="ai-hero__stats">
          <div>
            <div class="ai-stat__num">3<small>端</small></div>
            <div class="ai-stat__label">学生 · 教练 · 管理员统一入口</div>
          </div>
          <div>
            <div class="ai-stat__num">实时</div>
            <div class="ai-stat__label">预约 / 请假 / 班课状态推送</div>
          </div>
          <div>
            <div class="ai-stat__num">多维</div>
            <div class="ai-stat__label">按周 / 按月 / 按季趋势洞察</div>
          </div>
        </div>
      </section>

      <section class="ai-auth__panel">
        <div class="ai-panel__meta">
          <span class="tab">账号登录</span>
          <span class="status"><i />服务在线</span>
        </div>
        <h2>欢迎回来</h2>
        <p class="ai-panel__hint">
          使用管理员 / 教练 / 学生账号登录，进入专属工作台
        </p>

        <el-form
          ref="ruleFormRef"
          :model="ruleForm"
          :rules="loginRules"
          size="large"
          @submit.prevent
        >
          <el-form-item
            :rules="[
              {
                required: true,
                message: '请输入账号',
                trigger: 'blur'
              }
            ]"
            prop="username"
          >
            <el-input
              v-model="ruleForm.username"
              clearable
              placeholder="账号"
              :prefix-icon="useRenderIcon(User)"
            />
          </el-form-item>

          <el-form-item prop="password">
            <el-input
              v-model="ruleForm.password"
              clearable
              show-password
              placeholder="密码"
              :prefix-icon="useRenderIcon(Lock)"
              @keyup.enter="onLogin(ruleFormRef)"
            />
          </el-form-item>

          <el-button
            class="ai-login-btn"
            size="large"
            type="primary"
            :loading="loading"
            @click="onLogin(ruleFormRef)"
          >
            登录
          </el-button>

          <div class="ai-demo-hint">
            演示账号：<code>admin / admin123</code>
          </div>

          <div class="ai-switch">
            还没有账号？
            <el-button text type="primary" @click="router.push('/register')">
              去注册
            </el-button>
          </div>
        </el-form>

        <div class="ai-foot">
          <span>POST /auth/login</span>
          <span class="ok">● 200 READY</span>
        </div>
      </section>
    </main>

    <footer class="ai-auth__foot">
      Copyright © 2020-present {{ title || "羽毛球课程预约" }}
      <i />
      学生 / 教练 / 管理员 三端统一登录
    </footer>
  </div>
</template>
