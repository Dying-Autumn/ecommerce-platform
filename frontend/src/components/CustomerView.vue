<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import {
  ORDER_STATUS_META,
  addToCart,
  cartDetails,
  cartTotalAmount,
  cartTotalCount,
  checkoutOrder,
  maskCardNumber,
  notify,
  orders,
  products,
  removeFromCart,
  updateCartQty,
  userProfile,
} from '../data/mockStore'

type CustomerTab = 'catalog' | 'cart' | 'orders' | 'account'
type AuthMode = 'profile' | 'login' | 'register' | 'forgot'

const activeTab = ref<CustomerTab>('catalog')
const keyword = ref('')
const selectedCategory = ref('全部')
const sortBy = ref<'default' | 'price-asc' | 'price-desc' | 'sales'>('default')

const showCheckout = ref(false)
const cardNumber = ref('4242 4242 4242 4242')
const cardExpiry = ref('12/29')
const cardCvv = ref('123')
const simulatePayFail = ref(false)

const expandedOrderId = ref<string>(orders[0]?.orderId ?? '')

const authMode = ref<AuthMode>('profile')
const loginForm = reactive({ username: userProfile.username, password: '' })
const registerForm = reactive({ username: '', fullName: '', email: '', phone: '', password: '' })
const forgotEmail = ref(userProfile.email)
const profileDraft = reactive({
  fullName: userProfile.fullName,
  email: userProfile.email,
  phone: userProfile.phone,
  address: userProfile.address,
})

const categories = computed(() => ['全部', ...new Set(products.map((p) => p.category))])

const filteredProducts = computed(() => {
  const kw = keyword.value.trim().toLowerCase()
  const list = products.filter((p) => {
    const matchCategory = selectedCategory.value === '全部' || p.category === selectedCategory.value
    const matchKw =
      !kw ||
      p.name.toLowerCase().includes(kw) ||
      p.sku.toLowerCase().includes(kw) ||
      p.description.toLowerCase().includes(kw)
    return matchCategory && matchKw
  })
  if (sortBy.value === 'price-asc') return [...list].sort((a, b) => a.price - b.price)
  if (sortBy.value === 'price-desc') return [...list].sort((a, b) => b.price - a.price)
  if (sortBy.value === 'sales') return [...list].sort((a, b) => b.salesCount - a.salesCount)
  return list
})

const customerOrders = computed(() => orders.filter((o) => o.userId === userProfile.userId))

function submitPayment(): void {
  const created = checkoutOrder(cardNumber.value, simulatePayFail.value)
  if (!created) return
  showCheckout.value = false
  simulatePayFail.value = false
  expandedOrderId.value = created.orderId
  activeTab.value = 'orders'
}

function handleSaveProfile(): void {
  userProfile.fullName = profileDraft.fullName.trim() || userProfile.fullName
  userProfile.email = profileDraft.email.trim() || userProfile.email
  userProfile.phone = profileDraft.phone.trim() || userProfile.phone
  userProfile.address = profileDraft.address.trim() || userProfile.address
  notify('个人信息已更新（原型演示态）')
}

function handleLogin(): void {
  if (!loginForm.username.trim() || !loginForm.password.trim()) {
    notify('请输入用户名和密码')
    return
  }
  userProfile.username = loginForm.username.trim()
  userProfile.loggedIn = true
  loginForm.password = ''
  authMode.value = 'profile'
  notify(`欢迎回来，${userProfile.fullName}`)
}

function handleRegister(): void {
  if (!registerForm.username.trim() || !registerForm.email.trim() || !registerForm.password.trim()) {
    notify('请填写用户名、邮箱和密码')
    return
  }
  userProfile.username = registerForm.username.trim()
  userProfile.fullName = registerForm.fullName.trim() || registerForm.username.trim()
  userProfile.email = registerForm.email.trim()
  userProfile.phone = registerForm.phone.trim() || userProfile.phone
  profileDraft.fullName = userProfile.fullName
  profileDraft.email = userProfile.email
  profileDraft.phone = userProfile.phone
  registerForm.password = ''
  userProfile.loggedIn = true
  authMode.value = 'profile'
  notify('注册成功并已登录（真实后端使用 BCrypt 哈希存储密码）')
}

function handleForgotPassword(): void {
  if (!forgotEmail.value.trim()) {
    notify('请输入注册邮箱')
    return
  }
  notify(`已模拟发送一次性重置验证码至 ${forgotEmail.value}`)
}
</script>

<template>
  <section class="stack">
    <div class="subtabs">
      <button class="subtab" :class="{ active: activeTab === 'catalog' }" @click="activeTab = 'catalog'">
        商品浏览与查询
      </button>
      <button class="subtab" :class="{ active: activeTab === 'cart' }" @click="activeTab = 'cart'">
        购物车管理
        <span v-if="cartTotalCount > 0" class="badge badge-primary">{{ cartTotalCount }}</span>
      </button>
      <button class="subtab" :class="{ active: activeTab === 'orders' }" @click="activeTab = 'orders'">
        历史购物记录
        <span class="badge badge-neutral">{{ customerOrders.length }}</span>
      </button>
      <button class="subtab" :class="{ active: activeTab === 'account' }" @click="activeTab = 'account'">
        账户与个人信息
      </button>
    </div>

    <!-- 商品浏览与查询 -->
    <div v-if="activeTab === 'catalog'" class="stack">
      <div class="card">
        <div class="toolbar" style="margin-bottom: 0;">
          <div class="toolbar-group">
            <input
              v-model="keyword"
              class="input"
              style="width: 260px;"
              type="text"
              placeholder="搜索商品名称 / SKU / 描述..."
            />
            <select v-model="selectedCategory" class="select">
              <option v-for="c in categories" :key="c" :value="c">{{ c }}</option>
            </select>
            <select v-model="sortBy" class="select">
              <option value="default">默认排序</option>
              <option value="price-asc">价格从低到高</option>
              <option value="price-desc">价格从高到低</option>
              <option value="sales">按销量优先</option>
            </select>
          </div>
          <span class="small muted">实时库存来源于独立库存库（DS2），共 {{ filteredProducts.length }} 件货物</span>
        </div>
      </div>

      <div v-if="filteredProducts.length === 0" class="card empty">
        未找到匹配的商品，请调整筛选条件。
      </div>
      <div v-else class="grid-3">
        <article v-for="p in filteredProducts" :key="p.id" class="product-card">
          <div>
            <div class="flex-between" style="margin-bottom: 8px;">
              <span class="badge badge-neutral">{{ p.category }}</span>
              <span class="mono muted">{{ p.sku }}</span>
            </div>
            <h3 style="margin: 0 0 6px; font-size: 15.5px;">{{ p.name }}</h3>
            <p class="small muted" style="margin: 0;">{{ p.description }}</p>
          </div>

          <div class="stack" style="gap: 10px;">
            <div class="product-meta">
              <span>供应商：{{ p.supplierName }}</span>
              <span>已售 {{ p.salesCount }}</span>
            </div>
            <div class="flex-between">
              <span class="product-price">¥{{ p.price.toFixed(2) }}</span>
              <span
                class="badge"
                :class="p.stock <= 0 ? 'badge-danger' : p.stock <= p.safetyStock ? 'badge-warning' : 'badge-success'"
              >
                {{ p.stock <= 0 ? '缺货' : p.stock <= p.safetyStock ? `紧缺 · 余 ${p.stock}` : `库存 ${p.stock}` }}
              </span>
            </div>
            <button class="btn btn-primary" :disabled="p.stock <= 0" @click="addToCart(p.id)">
              {{ p.stock <= 0 ? '暂时缺货' : '加入购物车' }}
            </button>
          </div>
        </article>
      </div>
    </div>

    <!-- 购物车 -->
    <div v-else-if="activeTab === 'cart'" class="card">
      <div class="card-header">
        <div>
          <h2 class="card-title">购物车管理</h2>
          <p class="card-desc">确认商品与数量后提交订单，并在弹窗中通过信用卡支付（演示脱敏存储）</p>
        </div>
        <button class="btn btn-sm" @click="activeTab = 'catalog'">继续浏览商品</button>
      </div>

      <div v-if="cartDetails.length === 0" class="empty">
        购物车为空，请前往「商品浏览与查询」添加货物。
      </div>
      <template v-else>
        <div class="table-wrap">
          <table>
            <thead>
              <tr>
                <th>商品</th>
                <th>SKU</th>
                <th>单价</th>
                <th>数量</th>
                <th>小计</th>
                <th>操作</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="item in cartDetails" :key="item.product.id">
                <td>
                  <strong>{{ item.product.name }}</strong>
                  <div class="small muted">当前库存 {{ item.product.stock }}</div>
                </td>
                <td class="mono">{{ item.product.sku }}</td>
                <td>¥{{ item.product.price.toFixed(2) }}</td>
                <td>
                  <div class="flex-row">
                    <button class="btn btn-sm" @click="updateCartQty(item.product.id, -1)">-</button>
                    <span style="min-width: 24px; text-align: center; font-weight: 600;">{{ item.quantity }}</span>
                    <button class="btn btn-sm" @click="updateCartQty(item.product.id, 1)">+</button>
                  </div>
                </td>
                <td><strong>¥{{ item.subtotal.toFixed(2) }}</strong></td>
                <td>
                  <button class="btn btn-sm btn-danger" @click="removeFromCart(item.product.id)">移除</button>
                </td>
              </tr>
            </tbody>
          </table>
        </div>

        <div class="divider"></div>
        <div class="flex-between" style="flex-wrap: wrap;">
          <div class="small muted">
            收货地址：{{ userProfile.address }}（收件人：{{ userProfile.fullName }}）
          </div>
          <div class="flex-row" style="gap: 14px;">
            <div>
              共 <strong>{{ cartTotalCount }}</strong> 件，合计
              <span style="font-size: 20px; font-weight: 700; color: var(--primary); margin-left: 6px;">
                ¥{{ cartTotalAmount.toFixed(2) }}
              </span>
            </div>
            <button class="btn btn-primary" @click="showCheckout = true">提交订单并支付</button>
          </div>
        </div>
      </template>
    </div>

    <!-- 历史购物记录 -->
    <div v-else-if="activeTab === 'orders'" class="stack">
      <div class="card">
        <div class="card-header">
          <div>
            <h2 class="card-title">我的订单与历史购物记录</h2>
            <p class="card-desc">退出后切换为「货物商店」或「供应商」身份登录处理订单，这里的状态与时间线将实时同步</p>
          </div>
        </div>

        <div v-if="customerOrders.length === 0" class="empty">暂无历史订单。</div>
        <div v-else class="stack">
          <div
            v-for="order in customerOrders"
            :key="order.orderId"
            style="border: 1px solid var(--border); border-radius: 8px; padding: 16px;"
          >
            <div class="flex-between" style="flex-wrap: wrap;">
              <div class="flex-row" style="flex-wrap: wrap;">
                <span class="mono" style="font-weight: 700;">{{ order.orderId }}</span>
                <span class="badge" :class="`badge-${ORDER_STATUS_META[order.status].tone}`">
                  <span class="dot"></span>
                  {{ ORDER_STATUS_META[order.status].label }}
                </span>
                <span class="small muted">{{ order.createdAt }}</span>
              </div>
              <div class="flex-row">
                <strong>¥{{ order.totalAmount.toFixed(2) }}</strong>
                <button
                  class="btn btn-sm"
                  @click="expandedOrderId = expandedOrderId === order.orderId ? '' : order.orderId"
                >
                  {{ expandedOrderId === order.orderId ? '收起轨迹' : '查看轨迹' }}
                </button>
              </div>
            </div>

            <div class="small muted" style="margin-top: 8px;">
              商品：
              {{ order.items.map((i) => `${i.productName} ×${i.quantity}`).join('，') }}
              · 支付卡号：<span class="mono">{{ order.paymentCardMasked }}</span>
              <span v-if="order.trackingNo"> · 运单号：<span class="mono">{{ order.trackingNo }}</span></span>
              <span v-if="order.rejectReason" style="color: var(--danger);"> · 拒绝原因：{{ order.rejectReason }}</span>
            </div>

            <div v-if="expandedOrderId === order.orderId" class="timeline">
              <div v-for="(ev, idx) in order.timeline" :key="idx" class="timeline-item">
                <div>
                  <strong>{{ ev.actor }}</strong>
                  <span class="muted"> · {{ ev.time }}</span>
                </div>
                <div class="muted">{{ ev.note }}</div>
              </div>
            </div>
          </div>
        </div>
      </div>
    </div>

    <!-- 账户与个人信息 -->
    <div v-else class="grid-2">
      <div class="card">
        <div class="card-header">
          <div>
            <h2 class="card-title">账户中心（注册 / 登录 / 找回密码）</h2>
            <p class="card-desc">展示用户模块全部入口；真实后端使用 BCrypt 加盐哈希存储密码</p>
          </div>
        </div>

        <div class="toolbar-group" style="margin-bottom: 16px;">
          <button class="btn btn-sm" :class="{ 'btn-primary': authMode === 'profile' }" @click="authMode = 'profile'">个人信息</button>
          <button class="btn btn-sm" :class="{ 'btn-primary': authMode === 'login' }" @click="authMode = 'login'">登录</button>
          <button class="btn btn-sm" :class="{ 'btn-primary': authMode === 'register' }" @click="authMode = 'register'">注册</button>
          <button class="btn btn-sm" :class="{ 'btn-primary': authMode === 'forgot' }" @click="authMode = 'forgot'">忘记密码</button>
        </div>

        <form v-if="authMode === 'profile'" class="form-grid" @submit.prevent="handleSaveProfile">
          <div class="field">
            <label>用户名</label>
            <input class="input" :value="userProfile.username" disabled />
          </div>
          <div class="field">
            <label>姓名</label>
            <input v-model="profileDraft.fullName" class="input" />
          </div>
          <div class="field">
            <label>电子邮箱（接收商店 E-mail 通知）</label>
            <input v-model="profileDraft.email" class="input" type="email" />
          </div>
          <div class="field">
            <label>联系电话</label>
            <input v-model="profileDraft.phone" class="input" />
          </div>
          <div class="field field-full">
            <label>默认派送地址</label>
            <input v-model="profileDraft.address" class="input" />
          </div>
          <div class="field field-full">
            <button type="submit" class="btn btn-primary" style="align-self: flex-start;">保存个人信息</button>
          </div>
        </form>

        <form v-else-if="authMode === 'login'" class="stack" @submit.prevent="handleLogin">
          <div class="field">
            <label>用户名</label>
            <input v-model="loginForm.username" class="input" placeholder="输入用户名" />
          </div>
          <div class="field">
            <label>密码</label>
            <input v-model="loginForm.password" class="input" type="password" placeholder="密码不明文存储或回显" />
          </div>
          <button type="submit" class="btn btn-primary" style="align-self: flex-start;">登录账户</button>
        </form>

        <form v-else-if="authMode === 'register'" class="form-grid" @submit.prevent="handleRegister">
          <div class="field">
            <label>用户名</label>
            <input v-model="registerForm.username" class="input" placeholder="例：wangwu" />
          </div>
          <div class="field">
            <label>真实姓名</label>
            <input v-model="registerForm.fullName" class="input" placeholder="例：王五" />
          </div>
          <div class="field">
            <label>电子邮箱</label>
            <input v-model="registerForm.email" class="input" type="email" placeholder="name@example.edu.cn" />
          </div>
          <div class="field">
            <label>手机号</label>
            <input v-model="registerForm.phone" class="input" placeholder="138-0000-0000" />
          </div>
          <div class="field field-full">
            <label>登录密码</label>
            <input v-model="registerForm.password" class="input" type="password" placeholder="至少 8 位，含字母与数字" />
          </div>
          <div class="field field-full">
            <button type="submit" class="btn btn-primary" style="align-self: flex-start;">创建账户</button>
          </div>
        </form>

        <form v-else class="stack" @submit.prevent="handleForgotPassword">
          <div class="field">
            <label>注册邮箱</label>
            <input v-model="forgotEmail" class="input" type="email" />
          </div>
          <p class="small muted" style="margin: 0;">
            后端将生成带过期时间的一次性令牌，并通过 Spring Boot Mail（SMTP）发送到绑定邮箱。
          </p>
          <button type="submit" class="btn btn-primary" style="align-self: flex-start;">发送重置邮件</button>
        </form>
      </div>

      <div class="card">
        <div class="card-header">
          <div>
            <h2 class="card-title">当前会话与安全说明</h2>
            <p class="card-desc">便于写入需求、概要与详细设计文档中的安全与非技术因素章节</p>
          </div>
        </div>
        <div class="stack" style="gap: 10px; font-size: 13.5px;">
          <div class="flex-between">
            <span class="muted">账户 ID</span>
            <span class="mono">{{ userProfile.userId }}</span>
          </div>
          <div class="flex-between">
            <span class="muted">登录状态</span>
            <span class="badge badge-success">已登录</span>
          </div>
          <div class="flex-between">
            <span class="muted">最近登录</span>
            <span>{{ userProfile.lastLoginAt }}</span>
          </div>
          <div class="divider"></div>
          <ul style="margin: 0; padding-left: 18px; color: var(--text-secondary); font-size: 13px;">
            <li>用户密码采用 <code>BCrypt</code> 单向哈希存储，接口响应永不返回密码字段。</li>
            <li>信用卡号提交后即刻脱敏（如 <code>**** **** **** 4242</code>），严禁保存 CVV 安全码。</li>
            <li>所有订单与收货地址访问均校验当前会话 <code>userId</code>，防止水平越权。</li>
          </ul>
        </div>
      </div>
    </div>

    <!-- 结算与信用卡支付弹窗 -->
    <div v-if="showCheckout" class="modal-backdrop" @click.self="showCheckout = false">
      <div class="modal">
        <h3 style="margin: 0 0 4px;">提交订单 · 信用卡支付（模拟）</h3>
        <p class="small muted" style="margin: 0 0 16px;">
          应付总额：<strong>¥{{ cartTotalAmount.toFixed(2) }}</strong> · 落库脱敏预览：
          <code class="mono">{{ maskCardNumber(cardNumber) }}</code>
        </p>

        <div class="stack" style="gap: 12px;">
          <div class="field">
            <label>信用卡卡号</label>
            <input v-model="cardNumber" class="input mono" placeholder="4242 4242 4242 4242" />
          </div>
          <div class="form-grid">
            <div class="field">
              <label>有效期（MM/YY）</label>
              <input v-model="cardExpiry" class="input mono" />
            </div>
            <div class="field">
              <label>安全码 CVV（不落库）</label>
              <input v-model="cardCvv" class="input mono" type="password" maxlength="4" />
            </div>
          </div>
          <label class="flex-row small" style="cursor: pointer;">
            <input v-model="simulatePayFail" type="checkbox" />
            模拟支付失败（用于测试/详设中的异常分支演示）
          </label>
        </div>

        <div class="modal-actions">
          <button class="btn" @click="showCheckout = false">取消</button>
          <button class="btn btn-primary" @click="submitPayment">确认支付并发送订单消息</button>
        </div>
      </div>
    </div>
  </section>
</template>
