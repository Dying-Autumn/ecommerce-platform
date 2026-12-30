<script setup lang="ts">
import { ref, onMounted } from 'vue'
import { request, message, type Cart } from '../../features/customer/api'
interface Summary { completed: boolean; confirmable: boolean; orderNo: string; createdAt: string; total: number; label: string }
interface Detail {
  address: string; tracking: string; reason: string; paid: number | null; card: string
  partial: boolean; events: { at: string; label: string }[]
  items: { id: number; reviewed: boolean; name: string; sku: string; quantity: number; price: number; subtotal: number }[]
}
const emit = defineEmits<{ repurchased: [Cart] }>()
const statuses = ref<{value:string;label:string}[]>([])
const filters = ref({status:'',from:'',to:''})
const review = ref({itemId:0,rating:5,content:''})
const batches = new Map<string,string>()
const success = ref('')
const orders = ref<Summary[]>([])
const selected = ref('')
const detail = ref<Detail>()
const busy = ref(false)
const error = ref('')
async function load(id = '') {
  review.value = {itemId:0,rating:5,content:''}
  success.value = ''
  selected.value = id
  detail.value = undefined
  busy.value = true
  error.value = ''
  try {
    if (id) detail.value = await request<Detail>('/me/orders/' + encodeURIComponent(id))
    else {
      if (!statuses.value.length) statuses.value = await request('/me/orders/statuses')
      const params = new URLSearchParams()
      for (const [key,value] of Object.entries(filters.value)) if (value) params.set(key,value)
      orders.value = await request<Summary[]>('/me/orders?' + params)
    }
  } catch (e) { error.value = message(e) }
  finally { busy.value = false }
}
async function act(no: string, action: 'confirm'|'reviews'|'buy') {
  if (busy.value || (action==='confirm' && !window.confirm('确认已收到该订单的全部商品？'))) return
  busy.value = true
  error.value = success.value = ''
  try {
    const key = encodeURIComponent(no)
    if (action==='buy') {
      const mergeId = batches.get(no) ?? crypto.randomUUID()
      batches.set(no,mergeId)
      const cart = await request<Cart>('/cart/repurchase/'+key,'POST',{mergeId})
      batches.delete(no)
      emit('repurchased',cart)
    } else if (action==='confirm') {
      await request('/me/orders/'+key+'/confirm','POST')
      await load()
      success.value = '已确认收货，可在已完成的订单中评价商品。'
    } else {
      await request('/me/orders/'+key+'/reviews','POST',review.value)
      const line = detail.value?.items.find(i=>i.id===review.value.itemId)
      if (line) line.reviewed = true
      review.value.itemId = 0
      success.value = '评价已发布。'
    }
  } catch (e) { error.value = message(e) }
  finally { busy.value = false }
}
onMounted(() => load())
</script>
<template>
  <div class="card stack">
    <div class="flex-between"><h2 class="card-title">我的订单</h2><button class="btn" :disabled="busy" @click="load()">刷新</button></div>
    <form class="toolbar" @submit.prevent="load()">
      <label class="field">订单状态
        <select class="select" v-model="filters.status">
          <option value="">全部状态</option>
          <option v-for="s in statuses" :value="s.value" :key="s.value">{{ s.label }}</option>
        </select>
      </label>
      <label class="field">下单日期从<input type="date" class="input" v-model="filters.from" :max="filters.to"></label>
      <label class="field">至（含当天）<input type="date" class="input" v-model="filters.to" :min="filters.from"></label>
      <button class="btn btn-primary" :disabled="busy">筛选</button>
      <button type="button" class="btn" :disabled="busy" @click="filters={status:'',from:'',to:''};load()">重置</button>
    </form>
    <div v-if="success" role="status">{{ success }}</div>
    <div v-if="busy" role="status">处理中…</div>
    <div v-else-if="error" role="alert">{{ error }}</div>
    <div v-else-if="!orders.length" class="empty">没有符合条件的订单。</div>
    <article v-for="o in orders" :key="o.orderNo" class="stack">
      <div class="toolbar">
        <strong>{{ o.orderNo }}</strong><span>{{ o.createdAt.replace('T',' ') }}</span>
        <span>¥{{ o.total.toFixed(2) }} · {{ o.label }}</span>
        <button class="btn" :disabled="busy" @click="selected===o.orderNo ? selected='' : load(o.orderNo)">
          {{ selected===o.orderNo?'收起':o.completed?'详情与评价':'详情与轨迹' }}
        </button>
        <button v-if="o.confirmable" class="btn btn-primary" :disabled="busy" @click="act(o.orderNo,'confirm')">确认收货</button>
        <button v-if="o.completed" class="btn" :disabled="busy" @click="act(o.orderNo,'buy')">再次购买</button>
      </div>
      <div v-if="detail && selected===o.orderNo" class="stack">
        <div v-for="line in detail.items" :key="line.id" class="stack">{{ line.name }}（{{ line.sku }}） ¥{{ line.price.toFixed(2) }} × {{ line.quantity }} = ¥{{ line.subtotal.toFixed(2) }}
          <small v-if="line.reviewed">已评价</small>
          <template v-else-if="o.completed">
            <form v-if="review.itemId===line.id" class="stack" @submit.prevent="act(o.orderNo,'reviews')">
              <label class="field">商品评分
                <select v-model="review.rating" class="select">
                  <option v-for="n in [5,4,3,2,1]" :key="n" :value="n">{{ n }} 星</option>
                </select>
              </label>
              <label class="field">公开评价（请勿填写个人信息）
                <textarea class="input" v-model.trim="review.content" rows="3" required maxlength="1000"></textarea>
              </label>
              <div class="toolbar">
                <button class="btn btn-primary" :disabled="busy||!review.content">发布评价</button>
                <button type="button" class="btn" :disabled="busy" @click="review.itemId=0">取消</button>
              </div>
            </form>
            <div v-else><button class="btn" :disabled="busy" @click="review={itemId:line.id,rating:5,content:''}">评价商品</button></div>
          </template>
        </div>
        <div>配送地址：{{ detail.address }}</div>
        <div v-if="detail.paid!=null">信用卡 {{ detail.card }} · 支付金额 ¥{{ detail.paid.toFixed(2) }}</div>
        <div v-if="detail.tracking">运单号：{{ detail.tracking }}</div>
        <div v-if="detail.reason">拒绝原因：{{ detail.reason }}</div>
        <div class="timeline">
          <div v-for="(event,i) in detail.events" :key="i" class="timeline-item">{{ event.at.replace('T',' ') }}　{{ event.label }}</div>
        </div>
        <small v-if="detail.partial">暂无完整流转记录，仅展示订单创建与最近更新。</small>
      </div>
    </article>
  </div>
</template>
<style scoped>
.toolbar { flex-wrap:wrap; gap:12px; align-items:end }
textarea.input { height:auto; resize:vertical }
article { border-top:1px solid #e4e9f0; padding-block:16px }
</style>
