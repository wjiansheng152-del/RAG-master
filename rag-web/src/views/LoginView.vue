<template>
  <div class="login-page">
    <el-card class="login-card" shadow="hover">
      <template #header>
        <div class="card-title">登录 · rag-knowledge-base</div>
        <div class="card-subtitle">通用RAG知识库问答系统</div>
      </template>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="80px" @submit.prevent>
        <el-form-item label="租户" prop="tenantCode">
          <el-input v-model="form.tenantCode" placeholder="默认 default，可留空" clearable />
        </el-form-item>
        <el-form-item label="用户名" prop="username">
          <el-input v-model="form.username" autocomplete="username" />
        </el-form-item>
        <el-form-item label="密码" prop="password">
          <el-input
            v-model="form.password"
            type="password"
            show-password
            autocomplete="current-password"
            @keyup.enter="onSubmit"
          />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :loading="loading" style="width: 100%" @click="onSubmit">
            登录
          </el-button>
        </el-form-item>
      </el-form>
      <el-alert
        type="info"
        :closable="false"
        show-icon
        title="演示账号：租户 default，用户 demo，密码 demo123"
      />
    </el-card>
  </div>
</template>

<script setup>
/**
 * 登录页：调用 /api/v1/auth/login，保存 JWT 后跳转问答页。
 */
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { login } from '@/api/auth'
import { setToken } from '@/stores/auth'

const router = useRouter()
const route = useRoute()
const formRef = ref()
const loading = ref(false)

const form = reactive({
    tenantCode: 'default',
    username: 'demo',
    password: 'demo123',
})

const rules = {
    username: [{ required: true, message: '请输入用户名', trigger: 'blur' }],
    password: [{ required: true, message: '请输入密码', trigger: 'blur' }],
}

async function onSubmit() {
    await formRef.value?.validate()
    loading.value = true
    try {
        const payload = {
            username: form.username,
            password: form.password,
        }
        if (form.tenantCode?.trim()) {
            payload.tenantCode = form.tenantCode.trim()
        }
        const data = await login(payload)
        setToken(data.accessToken)
        ElMessage.success('登录成功')
        const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : '/chat'
        router.replace(redirect)
    } finally {
        loading.value = false
    }
}
</script>

<style scoped>
.login-page {
  min-height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 24px;
  background: linear-gradient(135deg, #e8f4ff 0%, #f5f7fa 50%, #eef2ff 100%);
}
.login-card {
  width: 100%;
  max-width: 420px;
}
.card-title {
  font-size: 18px;
  font-weight: 600;
  text-align: center;
}
.card-subtitle {
  margin-top: 6px;
  font-size: 13px;
  font-weight: 400;
  color: #909399;
  text-align: center;
}
</style>
