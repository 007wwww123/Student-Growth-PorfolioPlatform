<script setup lang="ts">
import { computed } from 'vue'
import { RouterView, useRoute } from 'vue-router'
import AppSideMenu from '@/components/layout/AppSideMenu.vue'
import AppTopBar from '@/components/layout/AppTopBar.vue'

/**
 * 公共框架：顶部固定栏 + 左侧固定菜单 + 右侧内容区。
 *
 * <p>三者是并列结构，只有 RouterView 随路由变化，顶部栏与菜单不重新挂载，
 * 因此切换页面时导航始终在位、内容不变。登录页没有可点的导航，
 * 也用不上账号下拉，直接不套框架。</p>
 */
const route = useRoute()

const showChrome = computed(() => route.name !== 'login')
const studentBasic = computed(() => route.name === 'section-basic')
</script>

<template>
  <div class="app" :class="{ 'app--bare': !showChrome, 'app--workspace': showChrome, 'app--student-basic': studentBasic }">
    <AppTopBar v-if="showChrome" />
    <AppSideMenu v-if="showChrome" />

    <main class="app__main">
      <div class="app__content">
        <RouterView />
      </div>
    </main>
  </div>
</template>

<style scoped>
.app {
  min-height: 100%;
}

.app--workspace {
  --color-bg: #f3f6fa;
  --color-surface: #fcfdff;
  --color-border: #e1e8f0;
  --color-text: #1d3047;
  --color-text-muted: #536b80;
  --color-primary: #163f76;
  --color-primary-dark: #102f5b;
  --radius: 10px;
  --shadow: none;
  background: var(--color-bg);
}

.app--workspace :deep(.page-head__title) {
  font-size: 28px;
  line-height: 1.3;
  overflow-wrap: break-word;
}

.app--workspace :deep(.page-head__desc) {
  margin-top: 8px;
}

/* 内容区让出固定栏的宽度与高度：左侧留菜单宽、上方留顶部栏高，再叠常规内边距 */
.app__main {
  min-height: 100vh;
  margin-left: var(--layout-sidebar-width);
  padding: calc(var(--layout-topbar-height) + 24px) 28px 24px;
}

.app__content {
  /* 与看板的六卡片一排对齐：内容区放宽后六列各约 190px，窄屏自动退回两排三列 */
  max-width: 1200px;
  margin: 0 auto;
}

.app--student-basic .app__main {
  padding-top: calc(var(--layout-topbar-height) + 28px);
}

.app--student-basic .app__content {
  max-width: 1500px;
}

.app--bare .app__main {
  margin-left: 0;
  padding: 0;
}

.app--bare .app__content {
  max-width: none;
}

@media (max-width: 1180px) {
  .app__main {
    padding-right: 20px;
    padding-left: 20px;
  }
}

@media (max-width: 700px) {
  .app--workspace { padding-top: var(--layout-topbar-height); }
  .app--workspace .app__main {
    margin-left: 0;
    padding: 20px 16px 24px;
    overflow-x: auto;
  }

  .app--workspace :deep(.page-head) { flex-wrap: wrap; }
  .app--workspace :deep(.page-head__main) { flex: 1 1 100%; }
  .app--workspace :deep(.page-head__aside) { flex-wrap: wrap; }

  .app--workspace :deep(.side) {
    position: sticky;
    top: var(--layout-topbar-height);
    width: auto;
    padding: 6px 12px;
    overflow-x: auto;
    border-right: 0;
    border-bottom: 1px solid var(--color-border);
  }

  .app--workspace :deep(.side__nav),
  .app--workspace :deep(.side__group) {
    display: flex;
    align-items: center;
    gap: 4px;
    margin: 0;
  }

  .app--workspace :deep(.side__title) { display: none; }
  .app--workspace :deep(.side__item) { flex: none; margin: 0; }
  .app--workspace :deep(.side__item.is-active::before) { display: none; }
}
</style>
