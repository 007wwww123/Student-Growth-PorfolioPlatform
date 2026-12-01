<script setup lang="ts">
/**
 * 右侧内容页的统一页头。
 *
 * <p>左侧菜单进入的每一页都用它渲染标题：位置、字号、行高与「标题 + 一行说明」的
 * 固定高度都在这里定义一次，页面自己不再写 h1 样式。此前各页各写一遍
 * （19px / 22px、有无 24px 内边距），切换页面时标题会上下跳、字号也会变。</p>
 *
 * <p>{@code min-height} 用来兜住「有说明 / 没说明」的差异：没有说明的页面
 * 标题下方会留出同样的空白，下方第一块内容的起始位置因此保持一致。</p>
 *
 * <p>右侧动作区走 {@code aside} 插槽（例如「仅本班」范围标签、导出按钮），
 * 与标题顶端对齐；不给插槽时不占位。</p>
 */
withDefaults(
  defineProps<{
    title: string
    /** 一句话说明；也可用默认插槽传富文本 */
    desc?: string
  }>(),
  { desc: '' },
)
</script>

<template>
  <header class="page-head">
    <div class="page-head__main">
      <h1 class="page-head__title">{{ title }}</h1>
      <p v-if="desc || $slots.default" class="page-head__desc">
        <slot>{{ desc }}</slot>
      </p>
    </div>
    <div v-if="$slots.aside" class="page-head__aside">
      <slot name="aside" />
    </div>
  </header>
</template>

<style scoped>
.page-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  /* 固定页头高度：保证不同页面的标题在同一位置、下方内容从同一高度开始 */
  min-height: 52px;
  margin: 0;
}

.page-head__main {
  min-width: 0;
}

.page-head__title {
  margin: 0 0 4px;
  color: var(--color-text);
  font-size: 19px;
  font-weight: 600;
  line-height: 28px;
}

.page-head__desc {
  margin: 0;
  color: var(--color-text-muted);
  font-size: 13px;
  line-height: 20px;
}

.page-head__aside {
  display: flex;
  align-items: center;
  gap: 10px;
  flex: none;
}
</style>
