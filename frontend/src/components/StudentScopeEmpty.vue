<script setup lang="ts">
/**
 * 未选择学生时的占位。
 *
 * <p>辅导员 / 管理员 / 查阅员进入板块页但没有选定学生时，页面<b>不发起任何板块请求</b>：
 * 直接回落到某个默认学生（例如演示 ID 1001）是「串档」的根源。
 * 这里只说明下一步该做什么，并提供通往选择条的指引。</p>
 */
defineProps<{
  /** 板块中文名，用于把提示说具体 */
  sectionName: string
}>()
</script>

<template>
  <div class="gate">
    <h2 class="gate__title">请先选择学生档案</h2>
    <p class="gate__text">
      教师 / 查阅员端按学生查看档案：先在上方「学生档案」里选定一名学生，本页只会展示该学生的
      「{{ sectionName }}」内容；切换学生后内容会同步刷新。查阅员可先到
      「全院学生」按学院、班级、姓名、学号筛选。
    </p>
    <p class="gate__hint">
      不选择学生时不加载任何板块数据，避免把其他学生的内容显示在当前学生名下。
    </p>
  </div>
</template>

<style scoped>
.gate {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 32px 24px;
  border: 1px dashed var(--color-border);
  border-radius: var(--radius);
  background: var(--color-surface);
  text-align: center;
}

.gate__title {
  margin: 0;
  font-size: 16px;
  font-weight: 600;
}

.gate__text {
  max-width: 560px;
  margin: 0 auto;
  color: var(--color-text-muted);
  font-size: 13px;
  line-height: 1.8;
}

.gate__hint {
  margin: 0;
  color: var(--color-text-muted);
  font-size: 12px;
  opacity: 0.85;
}
</style>
