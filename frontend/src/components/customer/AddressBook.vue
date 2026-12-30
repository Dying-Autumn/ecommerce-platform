<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { request, message, type Book, type Address } from '../../features/customer/api'

const emit = defineEmits<{ changed: [string] }>()
const book = ref<Book>()
const form = ref<Address>()
const busy = ref(false)
const error = ref('')
const path = '/me/addresses'
function edit(item?: Address) {
  error.value = ''
  form.value = item ? { ...item } : { id: 0, recipient: '', phone: '', region: '', detail: '', postcode: '',
    primary: !book.value?.items.length, deliverable: true }
}
async function update(suffix = '', method = 'GET', data?: Address) {
  if (busy.value) return
  busy.value = true
  error.value = ''
  try {
    book.value = await request<Book>(path + suffix, method, data)
    form.value = undefined
    if (method !== 'GET') {
      const a = book.value.items.find(i => i.primary)
      emit('changed', a ? [a.recipient,a.phone,a.region+a.detail,a.postcode].join(' ').trim() : '')
    }
  } catch (e) { error.value = message(e) }
  finally { busy.value = false }
}
function remove(item: Address) {
  if (window.confirm('确定删除 ' + item.recipient + ' 的收货地址吗？')) update('/'+item.id,'DELETE')
}
onMounted(() => update())
</script>

<template>
  <section class="card stack">
    <div class="toolbar">
      <h2 class="card-title">收货地址簿</h2>
      <button v-if="book && !form" class="btn btn-primary" :disabled="busy" @click="edit()">新增地址</button>
      <button v-if="!book && !busy" class="btn" @click="update()">重新加载</button>
    </div>
    <div v-if="error" role="alert">{{ error }}</div>
    <form v-if="form && book" class="stack" @submit.prevent="update(form.id?'/'+form.id:'',form.id?'PUT':'POST',form)">
      <div class="fields">
        <label class="field">收货人<input v-model.trim="form.recipient" class="input" required maxlength="40" autocomplete="shipping name"></label>
        <label class="field">手机号码<input v-model.trim="form.phone" type="tel" class="input" required pattern="1[3-9][0-9]{9}" autocomplete="shipping tel"></label>
        <label class="field">配送地区
          <select v-model="form.region" class="select" required>
            <option disabled value="">请选择可配送地区</option>
            <option v-for="r in book.regions" :key="r">{{ r }}</option>
          </select>
        </label>
        <label class="field">邮编（选填）<input v-model.trim="form.postcode" class="input" pattern="[0-9]{6}" autocomplete="shipping postal-code"></label>
      </div>
      <label class="field">详细地址<input v-model.trim="form.detail" class="input" required minlength="5" maxlength="160" placeholder="市、区县、街道和门牌号" autocomplete="shipping street-address"></label>
      <label><input v-model="form.primary" type="checkbox" :disabled="!book.items.length || book.items.some(a=>a.id===form?.id && a.primary)"> 设为默认地址</label>
      <div class="toolbar">
        <button class="btn btn-primary" :disabled="busy">保存地址</button>
        <button type="button" class="btn" :disabled="busy" @click="form=undefined;error=''">取消</button>
      </div>
    </form>
    <template v-else-if="book">
      <div v-if="!book.items.length" class="empty">还没有收货地址。首个地址将自动设为默认。</div>
      <article v-for="a in book.items" :key="a.id" class="toolbar">
        <div class="address">
          <strong>{{ a.recipient }}　{{ a.phone }}</strong>
          <span v-if="a.primary" class="badge badge-neutral">默认地址</span>
          <span v-if="!a.deliverable">当前地区暂不配送</span>
          <p>{{ a.region }}{{ a.detail }}　{{ a.postcode }}</p>
        </div>
        <button v-if="!a.primary && a.deliverable" class="btn" :disabled="busy" @click="update('/'+a.id+'/default','PUT')">设为默认</button>
        <button class="btn" :disabled="busy" @click="edit(a)">编辑</button>
        <button class="btn" :disabled="busy" @click="remove(a)">删除</button>
      </article>
    </template>
  </section>
</template>
<style scoped>
.fields { display:grid; grid-template-columns:repeat(auto-fit,minmax(min(100%,220px),1fr)); gap:12px }
.toolbar { flex-wrap:wrap; gap:10px }
.address { flex:1 1 280px; overflow-wrap:anywhere }
</style>
