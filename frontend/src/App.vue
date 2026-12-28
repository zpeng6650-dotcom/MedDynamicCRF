<template>
  <div class="app-root">
    <!-- 顶层白底医疗抬头 -->
    <header class="sys-topbar">
      <div class="brand-box" @click="router.push('/')">
        <span class="brand-logo" aria-hidden="true">+</span>
        <span class="brand-cn">MedDynamicCRF 临床动态表单</span>
      </div>

      <button type="button" class="engine-chip" @click="openAiSettings">
        <span class="engine-dot" :class="hasOnlineKey ? 'is-online' : 'is-offline'" aria-hidden="true" />
        <span>{{ hasOnlineKey ? '在线模型' : '离线引擎' }}</span>
      </button>
    </header>

    <!-- 第二层：深医疗青色主导航条 -->
    <nav class="sys-navbar" aria-label="主导航">
      <router-link to="/" class="nav-item" :class="{ active: route.path === '/' }">
        临床病例
      </router-link>
      <router-link to="/designer" class="nav-item" :class="{ active: route.path === '/designer' }">
        模板与规则
      </router-link>
      <router-link to="/analytics" class="nav-item" :class="{ active: route.path === '/analytics' }">
        科研统计
      </router-link>
    </nav>

    <main>
      <router-view />
    </main>

    <el-dialog v-model="aiDialogVisible" title="AI 引擎设置" width="440px">
      <el-form :model="aiForm" label-width="82px" size="small">
        <el-form-item label="接口地址">
          <el-input v-model="aiForm.baseUrl" placeholder="https://api.deepseek.com/v1" />
        </el-form-item>
        <el-form-item label="模型名称">
          <el-input v-model="aiForm.model" placeholder="deepseek-chat" />
        </el-form-item>
        <el-form-item label="API Key">
          <el-input
            v-model="aiForm.apiKey"
            type="password"
            show-password
            placeholder="留空则使用离线引擎"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button size="small" @click="clearAiKey">切回离线</el-button>
        <el-button size="small" type="primary" @click="saveAiSettings">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { getAiConfig, saveAiConfig } from './api/http'

const route = useRoute()
const router = useRouter()

const aiDialogVisible = ref(false)
const aiForm = ref(getAiConfig())
const hasOnlineKey = computed(() => Boolean(aiForm.value.apiKey && aiForm.value.apiKey.trim()))

function openAiSettings() {
  aiForm.value = getAiConfig()
  aiDialogVisible.value = true
}

function saveAiSettings() {
  saveAiConfig(aiForm.value)
  aiDialogVisible.value = false
  ElMessage.success(hasOnlineKey.value ? '已启用在线模型' : '已切换为离线引擎')
}

function clearAiKey() {
  aiForm.value.apiKey = ''
  saveAiConfig(aiForm.value)
  aiDialogVisible.value = false
  ElMessage.success('已切换为离线引擎')
}
</script>

<style scoped>
.sys-topbar {
  background: #ffffff;
  height: 46px;
  padding: 0 20px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  border-bottom: 1px solid #e2e9f0;
}

.brand-box {
  display: inline-flex;
  align-items: center;
  gap: 9px;
  cursor: pointer;
}

.brand-logo {
  width: 28px;
  height: 28px;
  border-radius: 50%;
  background: radial-gradient(circle at 35% 35%, #24b4a8, #0b7278);
  color: #ffffff;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-weight: 700;
  font-size: 16px;
  box-shadow: inset 0 0 0 2.5px rgba(255, 255, 255, 0.28);
}

.brand-cn {
  font-size: 16px;
  font-weight: 700;
  color: #0b6b71;
  letter-spacing: 0.3px;
}

.engine-chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 3px 10px;
  border-radius: 3px;
  border: 1px solid var(--teal-border);
  background: var(--teal-soft);
  color: var(--teal-dark);
  font-family: var(--font);
  font-size: 12px;
  cursor: pointer;
}

.engine-chip:hover {
  background: #d8eeef;
}

.engine-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
}

.engine-dot.is-offline {
  background: #16a34a;
}

.engine-dot.is-online {
  background: #0b7278;
}

.sys-navbar {
  height: 38px;
  background:
    linear-gradient(
      125deg,
      rgba(255, 255, 255, 0.06) 0%,
      rgba(255, 255, 255, 0.06) 24%,
      transparent 24%,
      transparent 50%,
      rgba(0, 0, 0, 0.06) 50%,
      rgba(0, 0, 0, 0.06) 74%,
      transparent 74%
    ),
    linear-gradient(90deg, #096268 0%, #0b7379 50%, #085c62 100%);
  padding: 0 20px;
  display: flex;
  align-items: center;
  gap: 4px;
  box-shadow: 0 2px 4px rgba(9, 60, 65, 0.14);
}

.nav-item {
  display: inline-flex;
  align-items: center;
  height: 38px;
  padding: 0 18px;
  color: rgba(255, 255, 255, 0.88);
  text-decoration: none;
  font-size: 13.5px;
  font-weight: 500;
  position: relative;
  transition: background 0.15s;
}

.nav-item:hover {
  background: rgba(255, 255, 255, 0.1);
  color: #ffffff;
}

.nav-item.active {
  background: rgba(0, 0, 0, 0.22);
  color: #ffffff;
  font-weight: 600;
}

.nav-item.active::after {
  content: "";
  position: absolute;
  left: 0;
  right: 0;
  bottom: 0;
  height: 3px;
  background: #5eead4;
}
</style>
