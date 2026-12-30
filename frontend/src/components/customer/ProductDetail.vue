<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { request, message, type Product } from '../../features/customer/api'
const props = defineProps<{ sku: string; busy: boolean }>()
defineEmits<{ back: []; add: [Product] }>()
interface Detail {
  product: Product; image: string | null; specification: string | null; description: string | null; supplier: string | null
  reviews: { rating: number; content: string; createdAt: string }[]; hasMore: boolean
}
const data = ref<Detail>()
const page = ref(0)
const loading = ref(false)
const broken = ref(false)
const error = ref('')
const src = computed(() => {
  if (!data.value?.image || broken.value) return ''
  try {
    const url = new URL(data.value.image, location.origin)
    return ['http:', 'https:'].includes(url.protocol) ? url.href : ''
  } catch { return '' }
})
async function load(index = 0) {
  loading.value = true
  error.value = ''
  try {
    data.value = await request<Detail>('/goods/' + encodeURIComponent(props.sku) + '?page=' + index)
    page.value = index
  } catch (e) { error.value = message(e) }
  finally { loading.value = false }
}
onMounted(() => load())
</script>

<template>
  <section class="stack">
    <div><button class="btn" @click="$emit('back')">← 返回查询结果</button></div>
    <div v-if="error" role="alert">{{ error }} <button class="btn" @click="load(page)">重试</button></div>
    <div v-if="loading" role="status">正在读取商品…</div>
    <template v-if="data">
      <article class="card product">
        <div class="photo">
          <img v-if="src" :src="src" :alt="data.product.name" referrerpolicy="no-referrer" @error="broken=true">
          <span v-else>{{ broken ? '图片加载失败' : '暂无商品图片' }}</span>
        </div>
        <div class="stack">
          <small>{{ data.product.category }}　·　{{ data.product.sku }}</small>
          <h2 class="card-title">{{ data.product.name }}</h2>
          <strong class="product-price">¥{{ data.product.price.toFixed(2) }}</strong>
          <div>规格　{{ data.specification || '暂未提供' }}</div>
          <div>供应商　{{ data.supplier || '暂未提供' }}</div>
          <p>{{ data.description || '暂无商品描述' }}</p>
          <button class="btn btn-primary" :disabled="busy||!data.product.available" @click="$emit('add',data.product)">
            {{ !data.product.onShelf ? '已下架' : data.product.stock ? '加入购物车 · 库存 '+data.product.stock : '已售罄' }}
          </button>
        </div>
      </article>
      <section class="card stack">
        <h3 class="card-title">用户评价</h3>
        <div v-if="!data.reviews.length" class="empty">暂无评价</div>
        <article v-for="(r,i) in data.reviews" :key="i">
          <strong :aria-label="r.rating+' 星'">{{ '★'.repeat(r.rating) }}{{ '☆'.repeat(5-r.rating) }}</strong>
          <small>　已购用户 · {{ r.createdAt.slice(0,10) }}</small>
          <p>{{ r.content }}</p>
        </article>
        <div v-if="page||data.hasMore" class="flex-row">
          <button class="btn" :disabled="loading||!page" @click="load(page-1)">上一页</button>
          第 {{ page+1 }} 页
          <button class="btn" :disabled="loading||!data.hasMore" @click="load(page+1)">下一页</button>
        </div>
      </section>
    </template>
  </section>
</template>
<style scoped>
.product { display:grid; grid-template-columns:repeat(auto-fit,minmax(min(100%,320px),1fr)); gap:24px }
.photo { min-height:220px; background:#f4f6fa; display:grid; place-items:center; color:#68778c }
img { width:100%; max-height:380px; object-fit:contain }
p { white-space:pre-wrap; overflow-wrap:anywhere }
</style>
