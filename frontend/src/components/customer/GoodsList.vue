<script setup lang="ts">
import { ref, reactive, onMounted } from 'vue'
import { request, message, type Product, type Results } from '../../features/customer/api'
import ProductDetail from './ProductDetail.vue'
const selected = ref('')
defineProps<{ busy: boolean }>()
defineEmits<{ add: [Product] }>()
const form = reactive({ keyword: '', category: '', minPrice: '', maxPrice: '', sort: 'default' })
const results = ref<Results>()
const error = ref('')
const loading = ref(false)
const page = ref(0)
let applied = ''
async function load(index = 0) {
  if (loading.value) return
  if (!index || !applied) {
    const params = new URLSearchParams()
    for (const [key,val] of Object.entries(form)) if (val !== '') params.set(key,String(val))
    applied = params.toString()
  }
  loading.value = true
  error.value = ''
  try {
    results.value = await request<Results>('/goods?' + applied + '&size=12&page=' + index)
    page.value = index
  } catch (e) { error.value = message(e) }
  finally { loading.value = false }
}
onMounted(() => load())
</script>
<template>
  <ProductDetail v-if="selected" :sku="selected" :busy="busy" @back="selected=''" @add="$emit('add',$event)" />
  <div v-else class="stack">
    <form class="card toolbar" @submit.prevent="load()">
      <input class="input" v-model.trim="form.keyword" placeholder="商品名称或 SKU" aria-label="搜索商品">
      <select class="select" v-model="form.category" aria-label="分类">
        <option value="">全部分类</option><option v-for="c in results?.categories" :key="c">{{ c }}</option>
      </select>
      <input class="input amount" type="number" v-model="form.minPrice" placeholder="最低价" aria-label="最低价" min="0" step="0.01">
      <input class="input amount" type="number" v-model="form.maxPrice" placeholder="最高价" aria-label="最高价" min="0" step="0.01">
      <select class="select" v-model="form.sort" aria-label="排序">
        <option value="default">默认排序</option><option value="priceAsc">价格从低到高</option>
        <option value="priceDesc">价格从高到低</option><option value="sales">销量优先</option>
        <option value="new" :disabled="!results?.hasListedAt">最新上架{{ results?.hasListedAt?'':'（未接入）' }}</option>
      </select>
      <button class="btn btn-primary" :disabled="loading">查询</button>
    </form>
    <div v-if="loading" class="empty">正在查询…</div>
    <div v-else-if="error" role="alert" class="card">{{ error }} <button class="btn" @click="load()">重试</button></div>
    <template v-else-if="results">
      <p v-if="!results.hasShelf" class="small muted">当前目录尚未提供上下架状态，仅显示库存信息。</p>
      <div v-if="!results.items.length" class="card empty">没有找到相关商品，请调整筛选条件。</div>
      <div class="grid-3">
        <article v-for="p in results.items" :key="p.sku" class="product-card stack">
          <div class="thumb-box">
            <img v-if="p.image" :src="p.image" :alt="p.name" loading="lazy">
            <span v-else class="small muted">暂无图片</span>
          </div>
          <div class="flex-between"><span class="badge badge-neutral">{{ p.category }}</span><span class="mono">{{ p.sku }}</span></div>
          <h3 class="card-title">{{ p.name }}</h3>
          <p v-if="p.description" class="small muted desc-line">{{ p.description }}</p>
          <div class="flex-between"><strong class="product-price">¥{{ p.price.toFixed(2) }}</strong><span>已售 {{ p.sales }}</span></div>
          <button class="btn" @click="selected=p.sku">查看详情与评价</button>
          <button class="btn btn-primary" :disabled="busy || !p.available" @click="$emit('add',p)">
            {{ !p.onShelf?'已下架':!p.available?'已售罄':'加入购物车 · 库存 '+p.stock }}
          </button>
        </article>
      </div>
      <div class="flex-row"><button class="btn" :disabled="!page" @click="load(page-1)">上一页</button>
        第 {{ page+1 }} 页 <button class="btn" :disabled="!results.hasMore" @click="load(page+1)">下一页</button>
      </div>
    </template>
  </div>
</template>
<style scoped>
.toolbar {gap: 10px; flex-wrap: wrap}
.toolbar .input { width: min(100%,220px) }
.toolbar .amount { width: 110px }
.toolbar .select { width: auto }
.thumb-box { width: 100%; height: 180px; border-radius: 8px; background: #f8fafc; overflow: hidden; display: grid; place-items: center }
.thumb-box img { width: 100%; height: 100%; object-fit: cover }
.desc-line { margin: 0; overflow: hidden; display: -webkit-box; -webkit-line-clamp: 2; -webkit-box-orient: vertical }
</style>
