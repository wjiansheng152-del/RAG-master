<template>
  <el-container class="main-layout">
    <el-aside width="220px" class="aside">
      <div class="brand">
        <span class="brand-name">{{ APP_BRAND_LINE }}</span>
        <span class="brand-sub">{{ APP_BRAND_SUBLINE }}</span>
      </div>
      <el-menu :default-active="activeMenu" router>
        <el-menu-item index="/chat">
          <el-icon><ChatDotRound /></el-icon>
          <span>对话</span>
        </el-menu-item>
        <el-menu-item index="/documents">
          <el-icon><Folder /></el-icon>
          <span>文档管理</span>
        </el-menu-item>
      </el-menu>
    </el-aside>
    <el-container>
      <el-header class="header">
        <span class="page-title">{{ pageTitle }}</span>
        <el-button type="danger" link @click="onLogout">退出登录</el-button>
      </el-header>
      <el-main class="main">
        <router-view />
      </el-main>
    </el-container>
  </el-container>
</template>

<script setup>
/**
 * 主布局：侧栏导航 + 顶栏标题 + 内容区。
 */
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ChatDotRound, Folder } from '@element-plus/icons-vue'
import { clearToken } from '@/stores/auth'
import { APP_BRAND_LINE, APP_BRAND_SUBLINE, APP_NAME } from '@/config/brand'

const route = useRoute()
const router = useRouter()

const activeMenu = computed(() => route.path)
const pageTitle = computed(() => {
    const t = route.meta.title
    return t ? `${t} · ${APP_NAME}` : APP_NAME
})

function onLogout() {
    clearToken()
    router.push('/login')
}
</script>

<style scoped>
.main-layout {
  min-height: 100vh;
}
.aside {
  background: #fff;
  border-right: 1px solid #ebeef5;
}
.brand {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 20px 16px 12px;
}
.brand-name {
  font-size: 15px;
  font-weight: 600;
  color: #303133;
  line-height: 1.3;
  word-break: break-all;
}
.brand-sub {
  font-size: 12px;
  font-weight: 400;
  color: #909399;
  line-height: 1.4;
}
.header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  background: #fff;
  border-bottom: 1px solid #ebeef5;
}
.page-title {
  font-size: 16px;
  font-weight: 500;
}
.main {
  padding: 20px;
}
</style>
