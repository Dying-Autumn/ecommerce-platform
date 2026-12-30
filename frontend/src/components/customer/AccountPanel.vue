<script setup lang="ts">
import { reactive, ref, watch } from 'vue'
import { request, message, type Profile } from '../../features/customer/api'

const props = defineProps<{ profile: Profile | null }>()
const emit = defineEmits<{ signed: [Profile]; changed: [Profile]; loggedOut: []; cancel: [] }>()
const mode = ref<'login' | 'register' | 'forgot' | 'reset' | 'edit' | 'password'>(props.profile ? 'edit' : 'login')
const form = reactive({ username: '', password: '', confirm: '', email: '', code: '', fullName: '',
  phone: '', address: '', oldPassword: '', token: '' })
const image = ref<{ id: string; src: string }>()
const captcha = ref('')
const loading = ref(false)
const busy = ref(false)
const notice = ref('')
watch(() => props.profile, p => {
  if (p) Object.assign(form, { fullName: p.fullName || '', email: p.email, phone: p.phone || '', address: p.address || '' })
}, { immediate: true })
watch(mode, () => {
  form.password = form.confirm = form.oldPassword = form.token = form.code = ''
  notice.value = ''
}, { flush: 'sync' })

async function refreshCaptcha() {
  captcha.value = ''
  image.value = undefined
  if (!['login','forgot'].includes(mode.value)) return
  loading.value = true
  try { image.value = await request('/auth/captcha') }
  catch (e) { notice.value = message(e) }
  finally { loading.value = false }
}
watch(mode, refreshCaptcha, { immediate: true })

async function submit(sendCode = false) {
  if (busy.value) return
  busy.value = true
  notice.value = ''
  try {
    const { username, email, phone, code, fullName, address, password, oldPassword, token } = form
    if (sendCode) {
      await request('/auth/email-code', 'POST', { email })
      notice.value = '验证码已发送，10 分钟内有效。'
      return
    }
    if (['register', 'password', 'reset'].includes(mode.value) && form.confirm !== password)
      throw new Error('两次输入的密码不一致')
    const proof = { captchaId: image.value?.id, captcha: captcha.value }
    switch (mode.value) {
      case 'login':
        emit('signed', await request<Profile>('/auth/login', 'POST', { username, password, ...proof }))
        break
      case 'register':
        await request('/auth/register', 'POST', { username, email, phone, code, password })
        mode.value = 'login'
        notice.value = '注册成功，请登录。'
        break
      case 'forgot':
        await request('/auth/forgot-password', 'POST', { email, ...proof })
        mode.value = 'reset'
        notice.value = '如邮箱已注册，将收到一次性令牌，请在 10 分钟内使用。'
        break
      case 'reset':
        await request('/auth/reset-password', 'POST', { token, newPassword: password })
        mode.value = 'login'
        notice.value = '密码已重置，请使用新密码登录。'
        break
      case 'password':
        await request('/me/password', 'PUT', { oldPassword, newPassword: password })
        emit('loggedOut')
        break
      case 'edit':
        emit('changed', await request<Profile>('/me', 'PATCH', { fullName, email, phone, address, code }))
        form.code = ''
        notice.value = '资料已更新。'
    }
  } catch (e) {
    notice.value = message(e)
    await refreshCaptcha()
  } finally { busy.value = false }
}
const titles = { login: '登录', register: '注册', forgot: '发送重置邮件', reset: '重置密码', edit: '保存资料', password: '修改密码' }
</script>

<template>
  <form class="card account stack" @submit.prevent="submit()">
    <h2 class="card-title">{{ profile ? profile.username : '顾客账户' }}</h2>
    <div class="toolbar-group">
      <template v-if="profile">
        <button type="button" class="btn" :disabled="busy||loading" @click="mode='edit'">个人资料</button>
        <button type="button" class="btn" :disabled="busy||loading" @click="mode='password'">修改密码</button>
      </template>
      <template v-else>
        <button type="button" class="btn" :disabled="busy||loading" @click="mode='login'">登录</button>
        <button type="button" class="btn" :disabled="busy||loading" @click="mode='register'">注册</button>
        <button type="button" class="btn" :disabled="busy||loading" @click="mode='forgot'">忘记密码</button>
        <button type="button" class="btn" :disabled="busy||loading" @click="mode='reset'">已有令牌</button>
      </template>
    </div>
    <label v-if="mode==='login'||mode==='register'" class="field">{{ mode==='login'?'用户名或邮箱':'用户名' }}
      <input v-model.trim="form.username" class="input" required autocomplete="username" maxlength="128">
    </label>
    <template v-if="mode==='edit'">
      <label class="field">姓名<input v-model.trim="form.fullName" class="input" required maxlength="64"></label>
      <div>默认配送地址　{{ form.address || '请在地址簿中添加' }}</div>
    </template>
    <label v-if="mode==='edit'||mode==='register'" class="field">手机号码
      <input v-model.trim="form.phone" type="tel" required class="input" pattern="1[3-9][0-9]{9}">
    </label>
    <label v-if="['edit','register','forgot'].includes(mode)" class="field">电子邮箱
      <input v-model.trim="form.email" type="email" required class="input" maxlength="128">
    </label>
    <div v-if="mode==='register'||(mode==='edit' && form.email!==profile?.email)" class="flex-row">
      <input v-model.trim="form.code" class="input" placeholder="邮箱验证码" aria-label="邮箱验证码" required maxlength="6">
      <button type="button" class="btn" :disabled="busy||!form.email" @click="submit(true)">发送验证码</button>
    </div>
    <label v-if="mode==='reset'" class="field">邮件中的一次性令牌<input v-model.trim="form.token" required class="input"></label>
    <label v-if="mode==='password'" class="field">原密码<input v-model="form.oldPassword" type="password" required class="input"></label>
    <template v-if="!['edit','forgot'].includes(mode)">
      <label class="field">{{ mode==='login'?'密码':'新密码（至少 8 位，含字母与数字）' }}
        <input v-model="form.password" type="password" class="input" required :autocomplete="mode==='login'?'current-password':'new-password'">
      </label>
      <label v-if="mode!=='login'" class="field">确认密码<input v-model="form.confirm" type="password" class="input" required autocomplete="new-password"></label>
    </template>
    <div v-if="mode==='login'||mode==='forgot'" class="toolbar-group">
      <label class="field">图形验证码
        <input class="input" v-model.trim="captcha" required minlength="5" maxlength="5" autocomplete="off" placeholder="不区分大小写">
      </label>
      <button type="button" class="btn" style="height:auto" :disabled="busy||loading" @click="refreshCaptcha">
        <img v-if="image" :src="image.src" alt="五位验证码，点击换一张" width="155" height="52">
        {{ loading ? '加载中' : '换一张' }}
      </button>
    </div>
    <div v-if="notice" role="status">{{ notice }}</div>
    <button class="btn btn-primary" :disabled="busy||loading||(['login','forgot'].includes(mode)&&!image)">{{ busy?'处理中…':titles[mode] }}</button>
    <button v-if="!profile" type="button" class="btn" :disabled="busy" @click="emit('cancel')">返回浏览</button>
  </form>
</template>
<style scoped>
.account { width: min(540px,100%); margin: 18px auto; }
.toolbar-group { flex-wrap: wrap }
</style>
