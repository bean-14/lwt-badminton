<script setup lang="ts">
import { useRouter } from "vue-router";
import { message } from "@/utils/message";
import type { FormInstance } from "element-plus";
import { ref, reactive } from "vue";
import { registerApi } from "@/api/user";
import { useRenderIcon } from "@/components/ReIcon/src/hooks";
import { useNav } from "@/layout/hooks/useNav";
import { ArrowLeft } from "@element-plus/icons-vue";
import ThemeToggle from "@/components/ThemeToggle/index.vue";
import User from "@iconify-icons/ri/user-3-fill";
import Lock from "@iconify-icons/ri/lock-fill";
import Phone from "@iconify-icons/ri/phone-fill";
import UserSmile from "@iconify-icons/ri/user-smile-fill";

defineOptions({ name: "Register" });

const router = useRouter();
const { title } = useNav();
const loading = ref(false);
const formRef = ref<FormInstance>();

const form = reactive({
  username: "",
  password: "",
  confirmPassword: "",
  nickname: "",
  phone: "",
  userType: "student"
});

const validateConfirm = (
  rule: any,
  value: string,
  callback: (e?: Error) => void
) => {
  if (value !== form.password) {
    callback(new Error("两次输入的密码不一致"));
  } else {
    callback();
  }
};

const rules = {
  username: [
    { required: true, message: "请输入用户名", trigger: "blur" },
    { min: 2, max: 50, message: "用户名长度2-50个字符", trigger: "blur" }
  ],
  password: [
    { required: true, message: "请输入密码", trigger: "blur" },
    { min: 6, message: "密码至少6位", trigger: "blur" }
  ],
  confirmPassword: [
    { required: true, message: "请确认密码", trigger: "blur" },
    { validator: validateConfirm, trigger: "blur" }
  ],
  userType: [{ required: true, message: "请选择用户类型", trigger: "change" }]
};

async function handleRegister() {
  if (!formRef.value) return;
  await formRef.value.validate(async valid => {
    if (!valid) return;
    loading.value = true;
    try {
      await registerApi({
        username: form.username,
        password: form.password,
        nickname: form.nickname || undefined,
        phone: form.phone || undefined,
        userType: form.userType
      });
      message("注册成功，请登录", { type: "success" });
      router.push("/login");
    } catch (err: any) {
      message(err?.message || "注册失败", { type: "error" });
    } finally {
      loading.value = false;
    }
  });
}
</script>

<template>
  <div class="ai-auth ai-auth--register">
    <div class="ai-auth__backdrop" />
    <div class="ai-auth__grid" />

    <header class="ai-auth__nav">
      <div class="ai-brand">
        <span class="ai-brand__mark">羽</span>
        <span>{{ title || "羽毛球课程预约" }}</span>
        <span class="ai-brand__sub">SMART COURT</span>
      </div>
      <div class="ai-auth__nav-actions">
        <ThemeToggle />
        <el-button class="ai-nav-btn" round @click="router.push('/login')">
          <el-icon class="mr-1"><ArrowLeft /></el-icon>
          返回登录
        </el-button>
      </div>
    </header>

    <main class="ai-auth__main">
      <section class="ai-hero">
        <div class="ai-hero__badge">
          <i />
          加入 · 开启你的羽球课堂
        </div>
        <h1>
          创建账号<br />
          <span class="grad">开始你的训练计划</span>
        </h1>
        <p>
          学生注册后可预约时段、报名时段班课、查看上课历史；
          教练注册后可发布排课、处理学生预约与请假，实时接收通知。
        </p>
        <div class="ai-hero__chips">
          <span class="ai-chip"><i />学生 / 教练两种身份</span>
          <span class="ai-chip"><i />注册后即可登录</span>
          <span class="ai-chip"><i />管理员账号由系统初始化</span>
        </div>
        <div class="ai-hero__stats">
          <div>
            <div class="ai-stat__num">学生</div>
            <div class="ai-stat__label">预约 · 时段班课 · 上课历史</div>
          </div>
          <div>
            <div class="ai-stat__num">教练</div>
            <div class="ai-stat__label">排课 · 预约确认 · 请假审批</div>
          </div>
        </div>
      </section>

      <section class="ai-auth__panel ai-auth__panel--register">
        <div class="ai-panel__meta">
          <span class="tab">注册账号</span>
          <span class="status"><i />开放注册</span>
        </div>
        <h2>创建账号</h2>
        <p class="ai-panel__hint">
          填写账号信息，选择学生或教练身份；管理员账号由系统初始化
        </p>

        <el-form
          ref="formRef"
          :model="form"
          :rules="rules"
          size="large"
          @submit.prevent
        >
          <div class="ai-form-grid">
            <el-form-item prop="username">
              <el-input
                v-model="form.username"
                clearable
                placeholder="用户名"
                :prefix-icon="useRenderIcon(User)"
              />
            </el-form-item>

            <el-form-item prop="nickname">
              <el-input
                v-model="form.nickname"
                clearable
                placeholder="昵称（选填）"
                :prefix-icon="useRenderIcon(UserSmile)"
              />
            </el-form-item>

            <el-form-item prop="password">
              <el-input
                v-model="form.password"
                clearable
                show-password
                placeholder="密码（至少6位）"
                :prefix-icon="useRenderIcon(Lock)"
              />
            </el-form-item>

            <el-form-item prop="confirmPassword">
              <el-input
                v-model="form.confirmPassword"
                clearable
                show-password
                placeholder="确认密码"
                :prefix-icon="useRenderIcon(Lock)"
              />
            </el-form-item>
          </div>

          <el-form-item prop="phone">
            <el-input
              v-model="form.phone"
              clearable
              placeholder="手机号（选填）"
              :prefix-icon="useRenderIcon(Phone)"
            />
          </el-form-item>

          <el-form-item prop="userType">
            <el-radio-group v-model="form.userType">
              <el-radio value="student">学生</el-radio>
              <el-radio value="coach">教练</el-radio>
            </el-radio-group>
          </el-form-item>

          <el-button
            class="ai-login-btn"
            size="large"
            type="primary"
            :loading="loading"
            @click="handleRegister"
          >
            注册
          </el-button>

          <div class="ai-switch">
            已有账号？
            <el-button text type="primary" @click="router.push('/login')">
              去登录
            </el-button>
          </div>
        </el-form>

        <div class="ai-foot">
          <span>POST /auth/register</span>
          <span class="ok">● READY</span>
        </div>
      </section>
    </main>

    <footer class="ai-auth__foot">
      Copyright © 2020-present {{ title || "羽毛球课程预约" }}
      <i />
      注册即表示同意遵守平台使用规范
    </footer>
  </div>
</template>
