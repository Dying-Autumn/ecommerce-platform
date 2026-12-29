<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import CustomerView from './components/CustomerView.vue'
import StoreView from './components/StoreView.vue'
import SupplierView from './components/SupplierView.vue'
import DesignBlueprintView from './components/DesignBlueprintView.vue'
import { ROLE_DESIGN_HINTS } from './data/designBlueprint'
import { orders, toastMessage } from './data/mockStore'
import type { RoleTab } from './types/domain'

const activeRole = ref<RoleTab>('customer')
const showSpecStrip = ref(true)
const backendState = ref<'checking' | 'online' | 'demo'>('checking')

const pendingStoreCount = computed(() => orders.filter((o) => o.status === 'PAID').length)
const pendingSupplierCount = computed(() => orders.filter((o) => o.status === 'SENT_TO_SUPPLIER').length)
const currentHint = computed(() => ROLE_DESIGN_HINTS[activeRole.value])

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
  <div class="app-shell">
    <header class="topbar">
      <div class="topbar-inner">
        <div class="brand">
          <div class="brand-mark">EC</div>
          <div>
            <div class="brand-title">松耦合电子商务平台</div>
            <div class="brand-sub">初始前端原型与设计参考工作台</div>
          </div>
        </div>

        <nav class="role-tabs" aria-label="视图切换">
          <button
            class="role-tab"
            :class="{ active: activeRole === 'customer' }"
            @click="activeRole = 'customer'"
          >
            用户端
          </button>
          <button
            class="role-tab"
            :class="{ active: activeRole === 'store' }"
            @click="activeRole = 'store'"
          >
            货物商店
            <span v-if="pendingStoreCount > 0" class="role-count">{{ pendingStoreCount }}</span>
          </button>
          <button
            class="role-tab"
            :class="{ active: activeRole === 'supplier' }"
            @click="activeRole = 'supplier'"
          >
            供应商
            <span v-if="pendingSupplierCount > 0" class="role-count">{{ pendingSupplierCount }}</span>
          </button>
          <button
            class="role-tab"
            :class="{ active: activeRole === 'blueprint' }"
            @click="activeRole = 'blueprint'"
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
          <span>{{ currentHint.owner }}</span>
          <span class="muted">|</span>
          <span>{{ currentHint.dataSources }}</span>
        </div>
        <div class="small" style="color: #1e40af;">
          文档提示：{{ currentHint.docFocus }}
        </div>
      </div>
    </aside>

    <main class="container">
      <CustomerView v-if="activeRole === 'customer'" />
      <StoreView v-else-if="activeRole === 'store'" />
      <SupplierView v-else-if="activeRole === 'supplier'" />
      <DesignBlueprintView v-else />
    </main>

    <footer class="footer">
      <div class="footer-inner">
        <span>企业级软件应用课程设计 · Java 17 + Spring Boot 3（多模块） / Vue 3 + TypeScript</span>
        <span>当前三端共享前端响应式状态，可直接模拟下单 → 审核 → 派发 → 出库 → 派送闭环（截图前可隐藏顶部设计标注）</span>
      </div>
    </footer>

    <div v-if="toastMessage" class="toast">{{ toastMessage }}</div>
  </div>
</template>
