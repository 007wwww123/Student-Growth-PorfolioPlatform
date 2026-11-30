<script setup lang="ts">
/**
 * 板块五 职业规划。
 *
 * <p>表单与其余板块一致，由 {@code SectionShell} 按后端 fieldMeta 渲染。</p>
 *
 * <p>原先在标题上方挂了一段「口径说明」，现在已删除：它属于开发者/评审视角的解释，
 * 不该出现在学生和辅导员的页面上。真正需要读者知道的边界（学生自述、未经核实、
 * 毕业去向以就业系统为准）已并入板块说明，显示在标题下方、与其他板块同一样式。</p>
 */
import SectionShell from '@/views/SectionShell.vue'
</script>

<template>
  <SectionShell code="career" />
</template>
