<script setup lang="ts">
/**
 * 教练端“撰写 / 修改课堂评语”对话框（2027-01-02）
 * - 仅已完成课程可写；每节课每位学生一条评语，可反复修改；
 * - 课堂表现：1~5 星（可点“不评分”）；课堂标签：最多 5 个；评语正文 1~500 字（含快捷句，可继续编辑）；
 * - 保存调用 PUT /coach/comments（按 bookingId upsert）；成功 emit saved + 关闭。
 */
import { computed, nextTick, ref, watch } from "vue";
import { ElMessage } from "element-plus";
import {
  ChatLineSquare,
  EditPen,
  Star,
  StarFilled,
  User
} from "@element-plus/icons-vue";
import { saveCourseCommentApi } from "@/api/coach";
import type { CourseComment } from "@/api/coach";

defineOptions({ name: "CoachCommentEditorDialog" });

export type CommentEditorTarget = {
  bookingId: number;
  studentName: string;
  scheduleDate: string;
  startTime?: string | null;
  endTime?: string | null;
  venueName?: string | null;
  comment?: CourseComment | null;
};

const props = defineProps<{
  modelValue: boolean;
  target: CommentEditorTarget | null;
}>();

const emit = defineEmits<{
  (e: "update:modelValue", value: boolean): void;
  (e: "saved", comment: CourseComment): void;
}>();

const MAX_CONTENT = 500;
const MAX_TAGS = 5;

/** 固定课堂标签（与种子/文档一致，前端只展示这些可选项） */
const COMMENT_TAGS = [
  "技术动作",
  "课堂态度",
  "课堂专注",
  "体能耐力",
  "进步明显",
  "需加强"
];

const RATING_LABELS: Record<number, string> = {
  5: "非常棒",
  4: "不错",
  3: "稳定",
  2: "需努力",
  1: "需关注"
};

/** 快捷句：点击追加到评语正文，教练可继续修改 */
const QUICK_PHRASES = [
  {
    label: "鼓励进步",
    text: "今天课堂专注度很高，动作完成质量比上次有明显进步，继续保持！"
  },
  {
    label: "技术要点",
    text: "技术动作要点：握拍放松、击球点提前、随挥完整，多球练习时注意保持动作一致性。"
  },
  {
    label: "课后建议",
    text: "课后建议：每周保持 2–3 次练习，重点巩固步法与体能；训练前充分热身，避免运动损伤。"
  }
];

const content = ref("");
const rating = ref(5);
const tags = ref<string[]>([]);
const error = ref("");
const saving = ref(false);
const textareaRef = ref();

const isEdit = computed(() => !!props.target?.comment);
const title = computed(() => (isEdit.value ? "修改课堂评语" : "撰写课堂评语"));
const initialOf = computed(() => {
  const n = props.target?.studentName || "";
  return n.trim().charAt(0) || "?";
});
const shortTime = (v?: string | null) => (v ? String(v).slice(0, 5) : "--:--");
const timeRange = computed(
  () =>
    `${shortTime(props.target?.startTime)}–${shortTime(props.target?.endTime)}`
);
const ratingLabel = computed(() =>
  rating.value > 0 ? RATING_LABELS[rating.value] : "暂不评分"
);

function init() {
  const c = props.target?.comment;
  content.value = c?.content || "";
  rating.value = c?.rating ?? 5;
  tags.value = Array.isArray(c?.tags) ? [...c!.tags] : [];
  error.value = "";
  nextTick(() => textareaRef.value?.focus?.());
}

watch(
  () => props.modelValue,
  open => {
    if (open) init();
  }
);

function toggleTag(tag: string) {
  const i = tags.value.indexOf(tag);
  if (i >= 0) {
    tags.value.splice(i, 1);
    return;
  }
  if (tags.value.length >= MAX_TAGS) {
    ElMessage.warning(`最多选择 ${MAX_TAGS} 个标签`);
    return;
  }
  tags.value.push(tag);
}

function setRating(n: number) {
  rating.value = n;
}

function appendPhrase(text: string) {
  const cur = content.value.trim();
  if (!cur) {
    content.value = text;
  } else if (cur.includes(text)) {
    ElMessage.info("这句评语已经在正文里了");
    return;
  } else {
    const next = `${cur}\n${text}`;
    if (next.length > MAX_CONTENT) {
      ElMessage.warning("评语最多 500 字，请先精简正文再添加快捷句");
      return;
    }
    content.value = next;
  }
  error.value = "";
  nextTick(() => textareaRef.value?.focus?.());
}

function onInput() {
  if (error.value && content.value.trim()) error.value = "";
}

function close() {
  if (saving.value) return;
  emit("update:modelValue", false);
}
function onVisibleChange(value: boolean) {
  if (!value && saving.value) return;
  emit("update:modelValue", value);
}

async function submit() {
  if (saving.value || !props.target) return;
  const text = content.value.trim();
  if (!text) {
    error.value = "请填写评语内容后再保存（1~500 字）";
    textareaRef.value?.focus?.();
    return;
  }
  if (text.length > MAX_CONTENT) {
    error.value = "评语内容不能超过 500 字";
    return;
  }
  saving.value = true;
  try {
    const res = await saveCourseCommentApi({
      bookingId: props.target.bookingId,
      content: text,
      rating: rating.value > 0 ? rating.value : null,
      tags: [...tags.value]
    });
    ElMessage.success(
      isEdit.value
        ? "评语已更新，学生可在「课堂评语」中查看"
        : "评语已保存，学生可在「课堂评语」中查看"
    );
    emit("saved", res);
    emit("update:modelValue", false);
  } catch (e: any) {
    ElMessage.error(e?.message || "保存评语失败，请稍后重试");
  } finally {
    saving.value = false;
  }
}
</script>

<template>
  <el-dialog
    :model-value="modelValue"
    class="comment-dialog"
    width="620px"
    append-to-body
    :show-close="!saving"
    :close-on-click-modal="false"
    :close-on-press-escape="!saving"
    @update:model-value="onVisibleChange"
  >
    <template #header>
      <div class="comment-head">
        <span class="comment-head__icon">
          <el-icon><EditPen /></el-icon>
        </span>
        <div class="comment-head__text">
          <div class="comment-head__title">{{ title }}</div>
          <div class="comment-head__sub">
            每节课后给学生写一句评语 · 每节课每位学生一条，可随时修改
          </div>
        </div>
      </div>
    </template>

    <div v-if="target" class="comment-editor">
      <!-- 学生 / 课程信息 -->
      <div class="comment-target">
        <span class="comment-target__avatar">{{ initialOf }}</span>
        <div class="comment-target__main">
          <div class="comment-target__name">
            {{ target.studentName }}
            <span
              class="comment-target__state"
              :class="isEdit ? 'is-done' : 'is-pending'"
            >
              {{ isEdit ? "已写评语 · 可修改" : "待写评语" }}
            </span>
          </div>
          <div class="comment-target__meta">
            <span>{{ target.scheduleDate }}</span>
            <span class="dot">·</span>
            <span>{{ timeRange }}</span>
            <span class="dot">·</span>
            <span>{{ target.venueName || "场地" }}</span>
          </div>
        </div>
        <span class="comment-target__tag">已完成课程</span>
      </div>

      <!-- 课堂表现 -->
      <div class="comment-field">
        <div class="comment-field__head">
          <span class="comment-field__label">
            <el-icon><StarFilled /></el-icon>
            课堂表现
            <span class="comment-field__optional">可选</span>
          </span>
          <span
            class="comment-field__value"
            :class="{ 'is-empty': rating <= 0 }"
          >
            {{ ratingLabel }}
          </span>
        </div>
        <div class="comment-stars" role="radiogroup" aria-label="课堂表现评分">
          <button
            v-for="n in 5"
            :key="n"
            type="button"
            role="radio"
            class="comment-star"
            :class="{ 'is-active': n <= rating }"
            :aria-checked="n === rating"
            :aria-label="`${n} 星`"
            :disabled="saving"
            @click="setRating(n)"
          >
            <el-icon>
              <StarFilled v-if="n <= rating" />
              <Star v-else />
            </el-icon>
          </button>
          <button
            v-if="rating > 0"
            type="button"
            class="comment-star__clear"
            :disabled="saving"
            @click="setRating(0)"
          >
            不评分
          </button>
        </div>
      </div>

      <!-- 课堂标签 -->
      <div class="comment-field">
        <div class="comment-field__head">
          <span class="comment-field__label">
            <el-icon><ChatLineSquare /></el-icon>
            课堂标签
            <span class="comment-field__optional"
              >可选 · 最多 {{ MAX_TAGS }} 个</span
            >
          </span>
          <span class="comment-field__count"
            >{{ tags.length }}/{{ MAX_TAGS }}</span
          >
        </div>
        <div class="comment-tags">
          <button
            v-for="tag in COMMENT_TAGS"
            :key="tag"
            type="button"
            class="comment-tag"
            :class="{ 'is-active': tags.includes(tag) }"
            :aria-pressed="tags.includes(tag)"
            :disabled="saving"
            @click="toggleTag(tag)"
          >
            {{ tag }}
          </button>
        </div>
      </div>

      <!-- 评语正文 -->
      <div class="comment-field">
        <div class="comment-field__head">
          <span class="comment-field__label">
            <el-icon><EditPen /></el-icon>
            评语正文
            <span class="comment-field__required">必填 · 1~500 字</span>
          </span>
        </div>
        <el-input
          ref="textareaRef"
          v-model="content"
          class="comment-textarea"
          type="textarea"
          :rows="6"
          :maxlength="MAX_CONTENT"
          show-word-limit
          resize="none"
          placeholder="写下这节课的课堂表现、进步点与下一次练习建议，例如：今天反手高远球发力更顺了，网前搓球注意拍面稳定…"
          :disabled="saving"
          @input="onInput"
        />
        <div v-if="error" class="comment-error" role="alert">
          {{ error }}
        </div>
        <div class="comment-phrases">
          <span class="comment-phrases__label"
            >快捷句（点击追加，可继续修改）：</span
          >
          <button
            v-for="p in QUICK_PHRASES"
            :key="p.label"
            type="button"
            class="comment-phrase"
            :disabled="saving"
            @click="appendPhrase(p.text)"
          >
            + {{ p.label }}
          </button>
        </div>
      </div>

      <div class="comment-note">
        <el-icon><User /></el-icon>
        评语会展示给学生（学生端「课堂评语」/「上课历史」）；保存后可随时修改或撤回。
      </div>
    </div>

    <template #footer>
      <div class="comment-footer">
        <span class="comment-footer__hint">
          {{ isEdit ? "保存后会更新学生看到的评语" : "保存后学生即可看到评语" }}
        </span>
        <div class="comment-footer__btns">
          <el-button round :disabled="saving" @click="close">取消</el-button>
          <el-button
            type="primary"
            round
            class="comment-save"
            :loading="saving"
            @click="submit"
          >
            <template #icon><EditPen /></template>
            {{ isEdit ? "保存修改" : "保存评语" }}
          </el-button>
        </div>
      </div>
    </template>
  </el-dialog>
</template>

<style scoped>
.comment-head {
  display: flex;
  gap: 10px;
  align-items: center;
}

.comment-head__icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 36px;
  height: 36px;
  font-size: 18px;
  color: #fff;
  background: linear-gradient(135deg, #3b9eff, #6d6afc);
  border-radius: 11px;
  box-shadow: 0 6px 16px rgb(59 130 246 / 28%);
}

.comment-head__title {
  font-size: 17px;
  font-weight: 700;
  color: var(--ai-text);
}

.comment-head__sub {
  margin-top: 2px;
  font-size: 11.5px;
  color: var(--ai-text-3);
}

.comment-editor {
  font-size: 13px;
  color: var(--ai-text-2);
}

.comment-target {
  display: flex;
  flex-wrap: wrap;
  gap: 8px 10px;
  align-items: center;
  padding: 10px 12px;
  margin-bottom: 14px;
  background: rgb(59 158 255 / 6%);
  border: 1px solid rgb(59 158 255 / 20%);
  border-radius: 12px;
}

.comment-target__avatar {
  display: inline-flex;
  flex: 0 0 38px;
  align-items: center;
  justify-content: center;
  width: 38px;
  height: 38px;
  font-size: 16px;
  font-weight: 700;
  color: #3b9eff;
  background: rgb(59 158 255 / 14%);
  border-radius: 50%;
}

.comment-target__main {
  flex: 1;
  min-width: 0;
}

.comment-target__name {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 8px;
  align-items: center;
  font-size: 14.5px;
  font-weight: 700;
  color: var(--ai-text);
}

.comment-target__state {
  padding: 1px 8px;
  font-size: 10.5px;
  font-weight: 600;
  border-radius: 999px;
}

.comment-target__state.is-pending {
  color: #b45309;
  background: rgb(245 158 11 / 14%);
}

.comment-target__state.is-done {
  color: #059669;
  background: rgb(16 185 129 / 13%);
}

html.dark .comment-target__state.is-pending {
  color: #fcd34d;
}

html.dark .comment-target__state.is-done {
  color: #6ee7b7;
}

.comment-target__meta {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  align-items: center;
  margin-top: 2px;
  font-size: 11.5px;
  color: var(--ai-text-3);
}

.comment-target__meta .dot {
  opacity: 0.45;
}

.comment-target__tag {
  padding: 2px 8px;
  font-size: 10.5px;
  color: var(--ai-text-3);
  background: rgb(148 163 184 / 10%);
  border: 1px solid var(--ai-border);
  border-radius: 999px;
}

.comment-field {
  margin-bottom: 13px;
}

.comment-field__head {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 8px;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 6px;
}

.comment-field__label {
  display: inline-flex;
  gap: 4px;
  align-items: center;
  font-size: 12.5px;
  font-weight: 600;
  color: var(--ai-text);
}

.comment-field__label .el-icon {
  color: var(--ai-blue);
}

.comment-field__optional {
  margin-left: 2px;
  font-size: 10.5px;
  font-weight: 400;
  color: var(--ai-text-4);
}

.comment-field__required {
  margin-left: 2px;
  font-size: 10.5px;
  font-weight: 400;
  color: #e6a23c;
}

.comment-field__value {
  font-size: 12px;
  font-weight: 600;
  color: #f59e0b;
}

.comment-field__value.is-empty {
  font-weight: 400;
  color: var(--ai-text-4);
}

.comment-field__count {
  font-size: 10.5px;
  color: var(--ai-text-4);
  font-variant-numeric: tabular-nums;
}

.comment-stars {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  align-items: center;
}

.comment-star {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 30px;
  height: 30px;
  padding: 0;
  font-size: 21px;
  color: #cbd5e1;
  cursor: pointer;
  background: transparent;
  border: 0;
  border-radius: 8px;
  transition: all 0.14s ease;
}

html.dark .comment-star {
  color: #475569;
}

.comment-star:hover {
  background: rgb(245 158 11 / 10%);
  transform: translateY(-1px);
}

.comment-star.is-active {
  color: #f59e0b;
}

html.dark .comment-star.is-active {
  color: #f59e0b;
}

.comment-star__clear {
  padding: 2px 7px;
  margin-left: 4px;
  font: inherit;
  font-size: 11px;
  color: var(--ai-text-4);
  cursor: pointer;
  background: transparent;
  border: 0;
  border-radius: 6px;
}

.comment-star__clear:hover {
  color: var(--ai-text-2);
  background: rgb(148 163 184 / 10%);
}

.comment-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.comment-tag {
  padding: 5px 11px;
  font: inherit;
  font-size: 12px;
  color: var(--ai-text-2);
  cursor: pointer;
  background: rgb(148 163 184 / 7%);
  border: 1px solid var(--ai-border);
  border-radius: 999px;
  transition: all 0.15s ease;
}

.comment-tag:hover {
  color: var(--ai-blue);
  border-color: rgb(59 158 255 / 40%);
}

.comment-tag.is-active {
  font-weight: 600;
  color: var(--ai-blue);
  background: rgb(59 158 255 / 12%);
  border-color: rgb(59 158 255 / 55%);
  box-shadow: 0 3px 10px rgb(59 130 246 / 12%);
}

.comment-textarea :deep(.el-textarea__inner) {
  min-height: 132px !important;
  padding: 10px 12px;
  font-size: 13.5px;
  line-height: 1.8;
  color: var(--ai-text);
  background: rgb(148 163 184 / 5%);
  border-radius: 11px;
  box-shadow: 0 0 0 1px var(--ai-border) inset;
}

.comment-textarea :deep(.el-textarea__inner:focus) {
  box-shadow: 0 0 0 1px var(--ai-blue) inset;
}

.comment-textarea :deep(.el-input__count) {
  right: 10px;
  bottom: 6px;
  font-size: 10px;
  color: var(--ai-text-4);
  background: transparent;
}

.comment-error {
  margin-top: 4px;
  font-size: 11.5px;
  color: #f56c6c;
}

.comment-phrases {
  display: flex;
  flex-wrap: wrap;
  gap: 5px;
  align-items: center;
  margin-top: 7px;
}

.comment-phrases__label {
  font-size: 10.5px;
  color: var(--ai-text-4);
}

.comment-phrase {
  padding: 2px 8px;
  font: inherit;
  font-size: 11px;
  color: var(--ai-blue);
  cursor: pointer;
  background: rgb(59 158 255 / 7%);
  border: 1px dashed rgb(59 158 255 / 32%);
  border-radius: 999px;
  transition: all 0.15s ease;
}

.comment-phrase:hover {
  background: rgb(59 158 255 / 14%);
  border-style: solid;
}

.comment-note {
  display: flex;
  gap: 5px;
  align-items: flex-start;
  padding: 7px 10px;
  margin-top: 4px;
  font-size: 10.5px;
  line-height: 1.6;
  color: var(--ai-text-4);
  background: rgb(148 163 184 / 6%);
  border-radius: 9px;
}

.comment-note .el-icon {
  flex-shrink: 0;
  margin-top: 2px;
}

.comment-footer {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
  justify-content: space-between;
}

.comment-footer__hint {
  font-size: 11px;
  color: var(--ai-text-4);
}

.comment-footer__btns {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
  justify-content: flex-end;
  margin-left: auto;
}

@media (max-width: 600px) {
  .comment-head__sub {
    font-size: 10.5px;
  }

  .comment-target__tag {
    display: none;
  }

  .comment-footer {
    align-items: stretch;
  }

  .comment-footer__hint {
    width: 100%;
    text-align: left;
  }

  .comment-footer__btns {
    width: 100%;
  }

  .comment-footer__btns .el-button {
    flex: 1;
    margin-left: 0;
  }
}
</style>
