<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import LoginView from './components/LoginView.vue'
import CustomerView from './components/CustomerView.vue'
import StoreView from './components/StoreView.vue'
import SupplierView from './components/SupplierView.vue'
import DesignBlueprintView from './components/DesignBlueprintView.vue'
import AiAssistantWidget from './components/AiAssistantWidget.vue'
import { ROLE_DESIGN_HINTS } from './data/designBlueprint'
import { notify, toastMessage, userProfile } from './data/mockStore'
import type { LoginRole, RoleTab } from './types/domain'

const ROLE_LABELS: Record<LoginRole, string> = {
  customer: '用户端',
  store: '货物商店',
  supplier: '供应商',
}

const isAuthenticated = ref(false)
const currentRole = ref<LoginRole>('customer')
const currentUsername = ref('')
const showBlueprint = ref(false)
const showSpecStrip = ref(true)
const backendState = ref<'checking' | 'online' | 'demo'>('checking')

const activeTab = computed<RoleTab>(() => (showBlueprint.value ? 'blueprint' : currentRole.value))
const currentHint = computed(() => ROLE_DESIGN_HINTS[activeTab.value])

function handleLogin(payload: { role: LoginRole; username: string }): void {
  currentRole.value = payload.role
  currentUsername.value = payload.username
  isAuthenticated.value = true
  showBlueprint.value = false
  if (payload.role === 'customer') {
    userProfile.username = payload.username
    userProfile.loggedIn = true
  }
  notify(`已以「${ROLE_LABELS[payload.role]}」身份登录（${payload.username}）`)
}

function handleLogout(): void {
  isAuthenticated.value = false
  showBlueprint.value = false
  notify('已退出当前身份，可重新选择角色登录')
}

onMounted(async () => {
  try {
    const controller = new AbortController()
    const timer = window.setTimeout(() => controller.abort(), 1800)
    const res = await fetch('/api/health', { signal: controller.signal })
    window.clearTimeout(timer)
    backendState.value = res.ok ? 'online' : 'demo'
  } catch {
    backendState.value = 'demo'
  }
})
</script>

<template>
  <LoginView
    v-if="!isAuthenticated && !showBlueprint"
    @login="handleLogin"
    @open-blueprint="showBlueprint = true"
  />

  <div v-else class="app-shell">
    <header class="topbar">
      <div class="topbar-inner">
        <div class="brand">
          <div class="brand-mark">EC</div>
          <div>
            <div class="brand-title">某东电子商务平台</div>
            <div class="brand-sub">
              {{
                isAuthenticated
                  ? `${ROLE_LABELS[currentRole]} · ${currentUsername}`
                  : '未登录 · 设计蓝图预览'
              }}
            </div>
          </div>
        </div>

        <nav class="role-tabs" aria-label="视图切换">
          <button
            v-if="isAuthenticated"
            class="role-tab"
            :class="{ active: !showBlueprint }"
            @click="showBlueprint = false"
          >
            {{ ROLE_LABELS[currentRole] }}工作台
          </button>
          <button
            class="role-tab"
            :class="{ active: showBlueprint }"
            @click="showBlueprint = true"
          >
            设计蓝图（概要 / 详设）
          </button>
        </nav>

        <div class="topbar-meta">
          <button class="btn btn-sm" @click="showSpecStrip = !showSpecStrip">
            {{ showSpecStrip ? '隐藏设计标注' : '显示设计标注' }}
          </button>
          <span
            class="badge"
            :class="backendState === 'online' ? 'badge-success' : 'badge-neutral'"
            title="探测后端 /api/health 接口状态"
          >
            <span class="dot"></span>
            {{
              backendState === 'online'
                ? '后端已连接'
                : backendState === 'checking'
                  ? '探测后端中'
                  : '原型演示模式'
            }}
          </span>
          <button v-if="isAuthenticated" class="btn btn-sm btn-danger" @click="handleLogout">
            退出 / 切换身份
          </button>
          <button v-else class="btn btn-sm btn-primary" @click="showBlueprint = false">
            返回登录
          </button>
        </div>
      </div>
    </header>

    <!-- 设计标注条（写文档时开启，截纯界面图时可一键隐藏） -->
    <aside v-if="showSpecStrip" class="spec-strip">
      <div class="spec-strip-inner">
        <div class="spec-chip-row">
          <span class="spec-tag">对应模块</span>
          <code class="mono">{{ currentHint.module }}</code>
          <span class="muted">|</span>
          <span>{{ currentHint.dataSources }}</span>
        </div>
        <div class="small" style="color: #991b1b;">
          文档提示：{{ currentHint.docFocus }}
        </div>
      </div>
    </aside>

    <main class="container">
      <DesignBlueprintView v-if="showBlueprint" />
      <CustomerView v-else-if="currentRole === 'customer'" />
      <StoreView v-else-if="currentRole === 'store'" />
      <SupplierView v-else />
    </main>

    <footer class="footer">
      <div class="footer-inner">
        <span>企业级软件应用课程设计 · Java 17 + Spring Boot 3（多模块） / Vue 3 + TypeScript</span>
        <span>统一登录按角色进入对应业务端；退出后切换身份仍保留演示数据，方便闭环测试与截图</span>
      </div>
    </footer>
  </div>

  <div v-if="toastMessage" class="toast">{{ toastMessage }}</div>
  <AiAssistantWidget :can-add-to-cart="isAuthenticated && currentRole === 'customer' && !showBlueprint" />
</template>
