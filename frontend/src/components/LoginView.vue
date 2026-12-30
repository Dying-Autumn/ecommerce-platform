<script setup lang="ts">
import { ref } from 'vue'
import type { LoginRole } from '../types/domain'
import CustomerWorkspace from './customer/CustomerWorkspace.vue'

const customerStart = ref<'catalog' | 'account' | null>(null)

const emit = defineEmits<{
  login: [payload: { role: LoginRole; username: string }]
  openBlueprint: []
}>()

interface RoleOption {
  role: LoginRole
  label: string
  desc: string
  defaultUsername: string
}

const roleOptions: RoleOption[] = [
  {
    role: 'customer',
    label: '用户端（顾客）',
    desc: '浏览查询货物、购物车、下单支付、历史记录',
    defaultUsername: 'zhangsan',
  },
  {
    role: 'store',
    label: '货物商店',
    desc: '订单消息处理、手工接拒单、邮件通知、销售统计',
    defaultUsername: 'store_admin',
  },
  {
    role: 'supplier',
    label: '供应商',
    desc: '接受订单、派送货物、Web 库存管理',
    defaultUsername: 'supplier_admin',
  },
]

const selectedRole = ref<LoginRole>('customer')
const username = ref(roleOptions[0].defaultUsername)
const password = ref('123456')
const errorMsg = ref('')

function pickRole(opt: RoleOption): void {
  selectedRole.value = opt.role
  username.value = opt.defaultUsername
  errorMsg.value = ''
}

function submitLogin(): void {
  if (selectedRole.value === 'customer') {
    customerStart.value = 'account'
    return
  }
  const name = username.value.trim()
  if (!name || !password.value.trim()) {
    errorMsg.value = '请输入账号和密码'
    return
  }
  errorMsg.value = ''
  emit('login', { role: selectedRole.value, username: name })
}
</script>

<template>
  <CustomerWorkspace v-if="customerStart" :start="customerStart" @leave="customerStart=null" />
  <div v-else class="login-page">
    <div class="login-card">
      <div class="login-brand">
        <div class="brand-mark" style="width: 42px; height: 42px; font-size: 16px;">EC</div>
        <div>
          <h1 style="margin: 0; font-size: 20px;">某东电子商务平台</h1>
          <p class="small muted" style="margin: 2px 0 0;">统一登录入口 · 按所选身份进入对应业务端</p>
        </div>
      </div>

      <form class="stack" style="gap: 16px; margin-top: 22px;" @submit.prevent="submitLogin">
        <div>
          <div class="small" style="font-weight: 600; color: var(--text-secondary); margin-bottom: 8px;">
            选择登录身份
          </div>
          <div class="login-roles">
            <button
              v-for="opt in roleOptions"
              :key="opt.role"
              type="button"
              class="login-role-card"
              :class="{ active: selectedRole === opt.role }"
              @click="pickRole(opt)"
            >
              <div class="flex-between" style="width: 100%; margin-bottom: 4px;">
                <strong style="font-size: 14px;">{{ opt.label }}</strong>
              </div>
              <span class="small muted" style="text-align: left;">{{ opt.desc }}</span>
            </button>
          </div>
        </div>

        <div v-if="selectedRole === 'customer'" class="stack">
          <button type="button" class="btn btn-primary" @click="customerStart='catalog'">游客浏览商品</button>
          <button type="submit" class="btn">顾客登录 / 注册 / 找回密码</button>
          <button type="button" class="btn btn-ghost" @click="emit('login', {role:'customer', username: roleOptions[0].defaultUsername})">进入原型演示（仅模拟数据）</button>
        </div>
        <div v-else class="form-grid">
          <div class="field">
            <label>账号</label>
            <input v-model="username" class="input" placeholder="请输入账号" />
          </div>
          <div class="field">
            <label>密码</label>
            <input v-model="password" class="input" type="password" placeholder="请输入密码" />
          </div>
        </div>

        <p v-if="errorMsg" class="small" style="color: var(--danger); margin: -6px 0 0;">
          {{ errorMsg }}
        </p>

        <button v-if="selectedRole !== 'customer'" type="submit" class="btn btn-primary" style="height: 40px; font-size: 14px;">
          以「{{ roleOptions.find((r) => r.role === selectedRole)?.label }}」身份登录
        </button>
      </form>

      <div class="divider" style="margin: 20px 0 14px;"></div>

      <div class="flex-between small muted" style="flex-wrap: wrap;">
        <span v-if="selectedRole==='customer'">顾客账户与原型演示数据相互独立</span>
        <span v-else>当前为简化演示登录（切换身份后保留订单与库存状态，方便端到端演示）</span>
        <button type="button" class="btn btn-sm btn-ghost" style="color: var(--primary);" @click="emit('openBlueprint')">
          查看设计蓝图（概要 / 详设） →
        </button>
      </div>
    </div>
  </div>
</template>
