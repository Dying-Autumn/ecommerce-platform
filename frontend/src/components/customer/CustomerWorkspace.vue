<script setup lang="ts">
import { onMounted, onUnmounted, ref, watch } from 'vue'
import { request, message, RequestError, expectCustomer, type Profile, type Product, type Cart, type Book } from '../../features/customer/api'
import { acknowledge, claim, fresh, readGuest, storeGuest } from '../../features/customer/guestCart'
import AccountPanel from './AccountPanel.vue'
import GoodsList from './GoodsList.vue'
import AddressBook from './AddressBook.vue'
import OrderHistory from './OrderHistory.vue'

const props = defineProps<{ start: 'catalog' | 'account' }>()
const emit = defineEmits<{ leave: [] }>()
type Tab = 'catalog' | 'account' | 'cart' | 'orders' | 'addresses'
const tab = ref<Tab>(props.start)
const resume = ref<Tab>('catalog')
const profile = ref<Profile | null>(null)
const cart = ref<Cart>()
const notice = ref('')
const busy = ref(false)
const failed = ref(false)
const ready = ref(false)
watch(profile, value => expectCustomer(value?.id), { flush: 'sync' })
function expired() {
  profile.value = null
  cart.value = undefined
  tab.value = 'account'
  resume.value = 'catalog'
  notice.value = '登录已失效或账户已切换，请重新登录。'
}
onUnmounted(() => {
  expectCustomer()
  window.removeEventListener('customer:expired', expired)
})

function navigate(next: Tab) {
  if (busy.value || !ready.value) return
  notice.value = ''
  if ((next === 'orders' || next === 'account') && !profile.value) {
    resume.value = next === 'orders' ? next : tab.value === 'account' ? 'catalog' : tab.value
    tab.value = 'account'
  } else tab.value = next
}

function guestLines() { return readGuest().items }

async function updateCart(task: () => Promise<Cart>) {
  if (busy.value) return
  busy.value = true
  notice.value = ''
  try {
    cart.value = await task()
    failed.value = false
    notice.value = [notice.value, ...cart.value.messages].filter(Boolean).join('。')
  } catch (e) {
    notice.value = message(e)
    failed.value = true
    if (e instanceof RequestError && e.status === 401) {
      profile.value = null
      cart.value = undefined
      tab.value = 'account'
    }
  } finally { busy.value = false }
}

function refresh() {
  return updateCart(async () => {
    if (!profile.value) {
      const lines = guestLines()
      if (!lines.length) return { version: 0, total: 0, messages: [], items: [] }
      return request<Cart>('/cart/preview', 'POST', lines)
    }
    const uid = profile.value.id
    const messages: string[] = []
    // 先恢复上一次未确认批次，再处理登录前新添加的商品。
    for (let attempt = 0; attempt < 2; attempt++) {
      const pending = claim(uid)
      if (!pending) break
      const result = await request<Cart>('/cart/merge','POST',pending)
      messages.push(...result.messages)
      acknowledge(uid,pending.mergeId)
    }
    notice.value = messages.join('。')
    return request<Cart>('/cart')
  })
}

function change(sku: string, quantity: number, limit: number) {
  if (failed.value || busy.value || !cart.value) return
  if (!Number.isSafeInteger(quantity) || quantity < 0) { notice.value = '请输入有效的整数数量'; return }
  const current = cart.value
  const target = Math.min(quantity, limit)
  return updateCart(async () => {
    if (quantity > limit) notice.value = '已调整至库存上限 ' + limit
    if (profile.value) {
      if (target) return request<Cart>('/cart/items', 'POST', { sku, quantity: target, version: current.version })
      const item = sku ? '/' + encodeURIComponent(sku) : ''
      return request<Cart>('/cart/items' + item + '?version=' + current.version, 'DELETE')
    }
    const lines = sku ? guestLines().filter(i => i.sku !== sku) : []
    if (target) lines.push({ sku, quantity: target })
    const edited = target ? '?changedSku=' + encodeURIComponent(sku) : ''
    const preview = await request<Cart>('/cart/preview' + edited, 'POST', lines)
    const confirmed = preview.items.map(({ sku, quantity }) => ({ sku, quantity }))
    if (!storeGuest(fresh(confirmed))) notice.value = '浏览器存储不可用，刷新后可能丢失商品'
    return preview
  })
}
async function add(product: Product) {
  const old = cart.value?.items.find(i => i.sku === product.sku)?.quantity ?? 0
  await change(product.sku,old+1,product.stock)
  if (!notice.value) notice.value = product.name + ' 已加入购物车'
}
function clearCart() {
  if (window.confirm('确定清空购物车中的全部商品吗？')) change('',0,0)
}
async function signed(p: Profile) {
  profile.value = p
  cart.value = undefined
  tab.value = resume.value
  await refresh()
}
async function reset() {
  profile.value = null
  cart.value = undefined
  tab.value = 'catalog'
  resume.value = 'catalog'
  await refresh()
}
async function leave() {
  busy.value = true
  if (profile.value) {
    try { await request('/auth/logout', 'POST') }
    catch (e) { notice.value = message(e); busy.value = false; return }
  }
  emit('leave')
}

function repurchased(result: Cart) {
  cart.value = result
  tab.value = 'cart'
  failed.value = false
  notice.value = result.messages.length ? result.messages.join('。') : '已按当前价格加入购物车，请核对数量和金额。'
}
async function checkout() {
  if (!profile.value) { resume.value = 'cart'; tab.value = 'account'; return }
  const old = cart.value
  await refresh()
  const latest = cart.value
  if (!latest || failed.value) return
  if (old?.version !== latest.version || JSON.stringify(old.items) !== JSON.stringify(latest.items)) {
    notice.value = '商品信息已变更，请核对后再结算'
    return
  }
  if (!latest.items.length || latest.items.some(i => i.issue)) return
  busy.value = true
  let addressId: number | undefined
  try {
    const book = await request<Book>('/me/addresses')
    addressId = book.items.find(a => a.primary && a.deliverable)?.id
    if (!addressId) {
      notice.value = '请先设置配送范围内的默认收货地址，再返回购物车结算。'
      tab.value = 'addresses'
      return
    }
  } catch (e) { notice.value = message(e); return }
  finally { busy.value = false }
  const event = new CustomEvent('customer:checkout', { cancelable: true,
    detail: { addressId, cartItemIds: latest.items.map(i => i.id), cartVersion: latest.version } })
  if (window.dispatchEvent(event)) notice.value = '订单服务尚未接入，购物车已保留。'
}

onMounted(async () => {
  window.addEventListener('customer:expired', expired)
  try { profile.value = await request<Profile>('/me') }
  catch (e) { if (!(e instanceof RequestError && e.status === 401)) notice.value = message(e) }
  await refresh()
  ready.value = true
})
</script>
<template>
  <main class="container stack">
    <header class="toolbar">
      <h1 class="card-title">某东商城 · {{ profile?.fullName || profile?.username || '游客浏览' }}</h1>
      <button class="btn" :disabled="busy || !ready" @click="leave">{{ profile?'退出登录':'返回统一入口' }}</button>
    </header>
    <nav class="subtabs">
      <button class="subtab" :class="{ active: tab==='catalog' }" @click="navigate('catalog')">商品查询</button>
      <button class="subtab" :class="{ active: tab==='cart' }" @click="navigate('cart')">购物车（{{ cart?.items.reduce((n,i)=>n+i.quantity,0) ?? 0 }}）</button>
      <button class="subtab" :class="{ active: tab==='orders' }" @click="navigate('orders')">我的订单</button>
      <button v-if="profile" class="subtab" :class="{ active: tab==='addresses' }" @click="navigate('addresses')">收货地址簿</button>
      <button class="subtab" :class="{ active: tab==='account' }" @click="navigate('account')">{{ profile?'个人中心':'登录 / 注册' }}</button>
    </nav>
    <div v-if="notice || failed" class="card" role="status">{{ notice || '购物车加载失败' }}
      <button v-if="failed" class="btn" @click="refresh">重新加载购物车</button>
    </div>
    <template v-if="ready">
      <GoodsList v-show="tab==='catalog'" :busy="busy || failed || !cart" @add="add" />
      <AccountPanel v-if="tab==='account' && !busy" :key="profile?.id" :profile="profile" @changed="profile=$event"
        @signed="signed" @logged-out="reset" @cancel="navigate('catalog')" />
      <AddressBook v-if="profile && tab==='addresses'" @changed="profile.address=$event" />
      <OrderHistory v-if="profile && tab==='orders'" @repurchased="repurchased" />
      <section v-if="tab==='cart' && cart" class="card stack">
        <div class="flex-between"><strong>{{ profile?'账户购物车':'游客购物车 · 登录后自动合并' }}</strong>
          <button class="btn btn-sm" :disabled="busy" @click="refresh">刷新库存</button>
        </div>
        <div v-if="!cart.items.length" class="empty">购物车还是空的，去挑选商品吧。</div>
        <div v-for="line in cart.items" :key="line.sku" class="toolbar">
          <div>{{ line.name }} · {{ line.sku }}<br><small>¥{{ line.price.toFixed(2) }} · 余 {{ line.stock }}　{{ line.issue }}</small></div>
          <div class="flex-row">
            <button class="btn" :disabled="busy||line.quantity<=1||!line.stock" @click="change(line.sku,line.quantity-1,line.stock)">−</button>
            {{ line.quantity }}
            <button class="btn" :disabled="busy||line.quantity>=line.stock" @click="change(line.sku,line.quantity+1,line.stock)">+</button>
            <span>¥{{ line.subtotal.toFixed(2) }}</span>
            <button class="btn" :disabled="busy" @click="change(line.sku,0,0)">删除</button>
          </div>
        </div>
        <div v-if="profile && cart.items.length" class="toolbar">
          <span>默认配送地址　{{ profile.address || '尚未设置' }}</span>
          <button class="btn" @click="navigate('addresses')">管理地址</button>
        </div>
        <div v-if="cart.items.length" class="toolbar">
          <button class="btn" :disabled="busy" @click="clearCart">清空购物车</button>
          <strong>有效商品合计 ¥{{ cart.total.toFixed(2) }}</strong>
          <button class="btn btn-primary" :disabled="busy || failed || cart.items.some(i=>i.issue)" @click="checkout">
            {{ profile?'去结算':'登录后结算' }}</button>
        </div>
      </section>
    </template>
  </main>
</template>
<style scoped>
.container { padding-block: 24px }
.toolbar, .subtabs, .flex-row { flex-wrap: wrap; gap: 10px }
</style>
