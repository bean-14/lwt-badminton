<template>
  <el-config-provider :locale="currentLocale">
    <router-view />
    <ReDialog />
  </el-config-provider>
</template>

<script lang="ts">
import { defineComponent } from "vue";
import { ElConfigProvider } from "element-plus";
import { storageLocal } from "@pureadmin/utils";
import { ReDialog } from "@/components/ReDialog";
import { getToken, userKey, type DataInfo } from "@/utils/auth";
import { useNotificationStoreHook } from "@/store/modules/notification";
import zhCn from "element-plus/es/locale/lang/zh-cn";

export default defineComponent({
  name: "app",
  components: {
    [ElConfigProvider.name]: ElConfigProvider,
    ReDialog
  },
  computed: {
    currentLocale() {
      return zhCn;
    }
  },
  mounted() {
    // 刷新恢复登录态：确保 WebSocket 已连接。
    // 用户信息与角色已在路由守卫首次导航时通过 /auth/info 同步（以服务端为准）。
    const token = getToken();
    const user = storageLocal().getItem<DataInfo<number>>(userKey);
    if (
      token?.accessToken &&
      Number(token.expires) > Date.now() &&
      user?.userId
    ) {
      useNotificationStoreHook().connect();
    }
  }
});
</script>
