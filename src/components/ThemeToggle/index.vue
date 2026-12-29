<script setup lang="ts">
import { useDark } from "@pureadmin/utils";
import { useDataThemeChange } from "@/layout/hooks/useDataThemeChange";
import { Moon, Sunny } from "@element-plus/icons-vue";

defineOptions({ name: "ThemeToggle" });

const { dataTheme, dataThemeChange } = useDataThemeChange();
const { isDark } = useDark();

function toggleTheme() {
  const next = !isDark.value;
  dataTheme.value = next;
  dataThemeChange(next ? "dark" : "light");
}
</script>

<template>
  <button
    class="ai-theme-toggle"
    type="button"
    :title="isDark ? '切换到浅色模式' : '切换到深色模式'"
    :aria-label="isDark ? '切换到浅色模式' : '切换到深色模式'"
    @click="toggleTheme"
  >
    <el-icon :size="17">
      <Sunny v-if="isDark" />
      <Moon v-else />
    </el-icon>
  </button>
</template>
