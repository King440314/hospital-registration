<template>
  <div class="app-shell">
    <header class="app-header">
      <div class="header-inner">
        <div class="brand" @click="router.push('/schedules')">
          <span class="brand-mark">＋</span>
          <span>互联网医院挂号平台</span>
        </div>
        <nav class="nav">
          <router-link to="/schedules" class="nav-link">号源列表</router-link>
          <router-link to="/my" class="nav-link">我的预约</router-link>
        </nav>
        <div class="user-area">
          <template v-if="token">
            <span class="user-name">{{ displayName }}</span>
            <el-button link type="primary" @click="handleLogout">退出登录</el-button>
          </template>
          <el-button v-else type="primary" plain @click="loginVisible = true">登录</el-button>
        </div>
      </div>
    </header>

    <main>
      <router-view />
    </main>

    <el-dialog v-model="loginVisible" title="患者登录" width="420px" :close-on-click-modal="false">
      <el-form :model="loginForm" label-width="64px" @submit.prevent="handleLogin">
        <el-form-item label="手机号">
          <el-input v-model.trim="loginForm.phone" placeholder="请输入手机号" maxlength="11" />
        </el-form-item>
        <el-form-item label="密码">
          <el-input v-model="loginForm.password" type="password" show-password placeholder="请输入密码"
                    @keyup.enter="handleLogin" />
        </el-form-item>
        <div class="login-tip">
          演示账号：13800138000 / 123456（密码会在前端做 MD5 后提交）
        </div>
        <el-form-item>
          <el-button type="primary" :loading="loggingIn" style="width: 100%" @click="handleLogin">
            登录
          </el-button>
        </el-form-item>
      </el-form>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import CryptoJS from 'crypto-js'
import { ElMessage } from 'element-plus'
import { getMe, login, logout } from './api'
import { clearToken, currentUser, setToken, token } from './utils/auth'

const router = useRouter()
const loginVisible = ref(false)
const loggingIn = ref(false)
const loginForm = reactive({ phone: '13800138000', password: '123456' })

const displayName = computed(() => {
  const u = currentUser.value
  return u?.realName || u?.phone || '已登录'
})

async function loadMe() {
  if (!token.value) return
  try {
    currentUser.value = await getMe()
  } catch {
    // 401 时响应拦截器会触发 auth-expired 清 token
  }
}

async function handleLogin() {
  if (!/^1[3-9]\d{9}$/.test(loginForm.phone)) {
    ElMessage.warning('请输入正确的手机号')
    return
  }
  if (!loginForm.password) {
    ElMessage.warning('请输入密码')
    return
  }
  loggingIn.value = true
  try {
    const res = await login({
      phone: loginForm.phone,
      password: CryptoJS.MD5(loginForm.password).toString()
    })
    setToken(res.token)
    await loadMe()
    loginVisible.value = false
    ElMessage.success(`登录成功${res.realNameVerified ? '' : '（该账号未实名，抢号会被拒绝）'}`)
  } catch {
    // 错误提示由 axios 拦截器统一处理
  } finally {
    loggingIn.value = false
  }
}

async function handleLogout() {
  try {
    await logout()
  } catch {
    // 登出接口失败不影响本地清理
  }
  clearToken()
  ElMessage.success('已退出登录')
  router.push('/schedules')
}

function onNeedLogin() {
  loginVisible.value = true
}
function onAuthExpired() {
  clearToken()
  loginVisible.value = true
}

onMounted(() => {
  loadMe()
  window.addEventListener('need-login', onNeedLogin)
  window.addEventListener('auth-expired', onAuthExpired)
})

onBeforeUnmount(() => {
  window.removeEventListener('need-login', onNeedLogin)
  window.removeEventListener('auth-expired', onAuthExpired)
})
</script>

<style scoped>
.app-shell {
  min-height: 100vh;
}
.app-header {
  background: #fff;
  border-bottom: 1px solid #e4e7ed;
  position: sticky;
  top: 0;
  z-index: 10;
}
.header-inner {
  max-width: 1180px;
  margin: 0 auto;
  height: 56px;
  padding: 0 16px;
  display: flex;
  align-items: center;
  gap: 28px;
}
.brand {
  display: flex;
  align-items: center;
  gap: 8px;
  font-weight: 700;
  font-size: 17px;
  color: #1f2d3d;
  cursor: pointer;
  white-space: nowrap;
}
.brand-mark {
  width: 26px;
  height: 26px;
  border-radius: 7px;
  background: #409eff;
  color: #fff;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-weight: 700;
}
.nav {
  display: flex;
  align-items: center;
  gap: 18px;
  flex: 1;
}
.nav-link {
  color: #606266;
  text-decoration: none;
  font-size: 14px;
  padding: 6px 2px;
  border-bottom: 2px solid transparent;
}
.nav-link.router-link-active {
  color: #409eff;
  border-bottom-color: #409eff;
  font-weight: 600;
}
.user-area {
  display: flex;
  align-items: center;
  gap: 8px;
}
.user-name {
  color: #606266;
  font-size: 13px;
  max-width: 140px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.login-tip {
  color: #909399;
  font-size: 12px;
  margin: -4px 0 14px 64px;
}
</style>
