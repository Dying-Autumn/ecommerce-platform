<script setup lang="ts">
import { nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { addToCart, notify, products } from '../data/mockStore'
import {
  QUICK_PROMPTS,
  askAssistant,
  clearAssistantMessages,
  createAssistantMessage,
  createUserMessage,
  fetchAssistantStatus,
  loadAssistantMessages,
  loadLiveCatalog,
  saveAssistantMessages,
  type AssistantMessage,
  type AssistantProduct,
} from '../features/assistant/aiAssistant'

const props = defineProps<{
  canAddToCart: boolean
}>()

const isOpen = ref(false)
const hasUnread = ref(true)
const isSending = ref(false)
const draft = ref('')
const messages = ref<AssistantMessage[]>(loadAssistantMessages())
const catalogSource = ref<'api' | 'mock'>('mock')
const aiMode = ref<'llm' | 'local'>('local')
const aiModel = ref('deepseek-v4-1-flash-economy-261214')
const liveCatalog = ref<AssistantProduct[]>([])
const bodyRef = ref<HTMLElement | null>(null)
const inputRef = ref<HTMLInputElement | null>(null)

async function refreshCatalog(): Promise<void> {
  const [result, status] = await Promise.all([
    loadLiveCatalog(products),
    fetchAssistantStatus(),
  ])
  liveCatalog.value = result.items
  catalogSource.value = result.source
  aiMode.value = status.mode
  aiModel.value = status.model
}

watch(
  messages,
  (val) => {
    saveAssistantMessages(val)
  },
  { deep: true },
)

async function scrollToBottom(): Promise<void> {
  await nextTick()
  if (bodyRef.value) {
    bodyRef.value.scrollTop = bodyRef.value.scrollHeight
  }
}

async function togglePanel(): Promise<void> {
  isOpen.value = !isOpen.value
  if (isOpen.value) {
    hasUnread.value = false
    if (liveCatalog.value.length === 0) {
      await refreshCatalog()
    }
    await scrollToBottom()
    inputRef.value?.focus()
  }
}

function handleClear(): void {
  messages.value = clearAssistantMessages()
  scrollToBottom()
}

async function sendText(text: string): Promise<void> {
  const cleaned = text.trim()
  if (!cleaned || isSending.value) return
  draft.value = ''
  messages.value.push(createUserMessage(cleaned))
  isSending.value = true
  await scrollToBottom()
  try {
    if (liveCatalog.value.length === 0) {
      await refreshCatalog()
    }
    const prior = messages.value.slice(0, -1)
    const { reply, mode } = await askAssistant(cleaned, liveCatalog.value, prior)
    aiMode.value = mode
    messages.value.push(createAssistantMessage(reply))
  } finally {
    isSending.value = false
    await scrollToBottom()
    inputRef.value?.focus()
  }
}

function handleAddToCart(product: AssistantProduct): void {
  if (product.source === 'api') {
    notify(`推荐商品「${product.name}」（${product.sku}），请前往「游客浏览商品 / 顾客登录」页面查看详情并加购`)
    return
  }
  if (!props.canAddToCart || !product.id) {
    notify('请先以「用户端（顾客）」身份登录后再加入购物车')
    return
  }
  addToCart(product.id)
}

function onKeydown(e: KeyboardEvent): void {
  if (e.key === 'Escape' && isOpen.value) {
    isOpen.value = false
  }
}

onMounted(() => window.addEventListener('keydown', onKeydown))
onBeforeUnmount(() => window.removeEventListener('keydown', onKeydown))
</script>

<template>
  <div class="ai-root">
    <Transition name="ai-panel">
      <section v-if="isOpen" class="ai-panel" aria-label="AI 导购助手对话框">
        <header class="ai-header">
          <div class="ai-header-left">
            <span class="ai-avatar" aria-hidden="true">
              <svg viewBox="0 0 24 24" width="18" height="18" fill="none">
                <path
                  d="M4 6.5A2.5 2.5 0 0 1 6.5 4h11A2.5 2.5 0 0 1 20 6.5v7A2.5 2.5 0 0 1 17.5 16H11l-4.2 3.4c-.5.4-1.3.05-1.3-.6V16A2.5 2.5 0 0 1 4 13.5v-7Z"
                  fill="#e1251b"
                />
                <circle cx="8.8" cy="10" r="1.25" fill="#ffffff" />
                <circle cx="12" cy="10" r="1.25" fill="#ffffff" />
                <circle cx="15.2" cy="10" r="1.25" fill="#ffffff" />
              </svg>
            </span>
            <div>
              <div class="ai-title">AI 导购助手</div>
              <div class="ai-sub">
                {{
                  aiMode === 'llm'
                    ? `${aiModel.split('/').pop()} · 实时商品库`
                    : catalogSource === 'api'
                      ? '本地智能推荐 · 已连接实时商品库'
                      : '本地智能推荐 · 演示商品库'
                }}
              </div>
            </div>
          </div>
          <div class="ai-header-actions">
            <button type="button" class="ai-icon-btn" title="清空并重置对话" @click="handleClear">
              清空
            </button>
            <button type="button" class="ai-icon-btn" aria-label="收起对话框" @click="togglePanel">
              ×
            </button>
          </div>
        </header>

        <div ref="bodyRef" class="ai-body">
          <div
            v-for="msg in messages"
            :key="msg.id"
            class="ai-msg-row"
            :class="msg.role === 'user' ? 'is-user' : 'is-bot'"
          >
            <div class="ai-bubble">
              <div class="ai-bubble-text">{{ msg.text }}</div>
              <div v-if="msg.recommendations?.length" class="ai-rec-list">
                <article v-for="p in msg.recommendations" :key="p.sku" class="ai-rec-card">
                  <div class="ai-rec-row">
                    <img v-if="p.image" :src="p.image" :alt="p.name" class="ai-rec-thumb" loading="lazy" />
                    <div class="ai-rec-info">
                      <div class="ai-rec-top">
                        <span class="ai-rec-name">{{ p.name }}</span>
                        <span class="ai-rec-price">¥{{ p.price.toFixed(0) }}</span>
                      </div>
                      <div class="ai-rec-meta">
                        <span>{{ p.category }}</span>
                        <span v-if="p.salesCount > 0">已售 {{ p.salesCount }}</span>
                        <span>余 {{ p.stock }}</span>
                      </div>
                      <div class="ai-rec-bottom">
                        <span class="ai-rec-desc">{{ p.description || p.sku }}</span>
                        <button
                          type="button"
                          class="btn btn-sm btn-primary ai-rec-btn"
                          :disabled="p.stock <= 0"
                          @click="handleAddToCart(p)"
                        >
                          {{ p.stock <= 0 ? '缺货' : p.source === 'api' ? '去选购' : '加购' }}
                        </button>
                      </div>
                    </div>
                  </div>
                </article>
              </div>
              <div class="ai-time">{{ msg.createdAt }}</div>
            </div>
          </div>

          <div v-if="isSending" class="ai-msg-row is-bot">
            <div class="ai-bubble ai-typing" aria-label="正在输入">
              <span></span>
              <span></span>
              <span></span>
            </div>
          </div>
        </div>

        <div class="ai-quick-row">
          <button
            v-for="prompt in QUICK_PROMPTS"
            :key="prompt"
            type="button"
            class="ai-chip"
            :disabled="isSending"
            @click="sendText(prompt)"
          >
            {{ prompt }}
          </button>
        </div>

        <form class="ai-footer" @submit.prevent="sendText(draft)">
          <input
            ref="inputRef"
            v-model="draft"
            class="input ai-input"
            type="text"
            placeholder="输入预算、品类或需求..."
            :disabled="isSending"
          />
          <button type="submit" class="btn btn-primary btn-sm ai-send" :disabled="!draft.trim() || isSending">
            发送
          </button>
        </form>
      </section>
    </Transition>

    <button
      type="button"
      class="ai-fab"
      :aria-expanded="isOpen"
      :aria-label="isOpen ? '收起 AI 导购助手' : '打开 AI 导购助手'"
      title="AI 导购助手"
      @click="togglePanel"
    >
      <span v-if="!isOpen && hasUnread" class="ai-unread" aria-hidden="true"></span>
      <svg v-if="!isOpen" viewBox="0 0 24 24" width="26" height="26" fill="none" aria-hidden="true">
        <path
          d="M4 6.5A2.5 2.5 0 0 1 6.5 4h11A2.5 2.5 0 0 1 20 6.5v7A2.5 2.5 0 0 1 17.5 16H11l-4.2 3.4c-.5.4-1.3.05-1.3-.6V16A2.5 2.5 0 0 1 4 13.5v-7Z"
          fill="#ffffff"
        />
        <circle cx="8.8" cy="10" r="1.3" fill="#e1251b" />
        <circle cx="12" cy="10" r="1.3" fill="#e1251b" />
        <circle cx="15.2" cy="10" r="1.3" fill="#e1251b" />
      </svg>
      <svg v-else viewBox="0 0 24 24" width="22" height="22" fill="none" aria-hidden="true">
        <path
          d="M6.5 6.5l11 11M17.5 6.5l-11 11"
          stroke="#ffffff"
          stroke-width="2.4"
          stroke-linecap="round"
        />
      </svg>
    </button>
  </div>
</template>

<style scoped>
.ai-root {
  position: fixed;
  right: 24px;
  bottom: 24px;
  z-index: 90;
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 12px;
}

.ai-fab {
  position: relative;
  width: 56px;
  height: 56px;
  border: none;
  border-radius: 50%;
  background: linear-gradient(135deg, #e1251b, #f97316);
  color: #fff;
  display: grid;
  place-items: center;
  cursor: pointer;
  box-shadow: 0 10px 24px rgba(225, 37, 27, 0.34), 0 2px 6px rgba(15, 23, 42, 0.14);
  transition: transform 0.18s ease, box-shadow 0.18s ease;
}

.ai-fab:hover {
  transform: translateY(-2px) scale(1.04);
  box-shadow: 0 14px 28px rgba(225, 37, 27, 0.4), 0 4px 10px rgba(15, 23, 42, 0.16);
}

.ai-fab:active {
  transform: scale(0.96);
}

.ai-unread {
  position: absolute;
  top: 2px;
  right: 2px;
  width: 12px;
  height: 12px;
  border-radius: 50%;
  background: #22c55e;
  border: 2px solid #fff;
}

.ai-panel {
  width: 372px;
  max-width: calc(100vw - 24px);
  height: 520px;
  max-height: calc(100vh - 116px);
  background: var(--surface);
  border: 1px solid var(--border);
  border-radius: 14px;
  box-shadow: 0 20px 44px rgba(15, 23, 42, 0.18), 0 4px 12px rgba(15, 23, 42, 0.08);
  display: flex;
  flex-direction: column;
  overflow: hidden;
  transform-origin: bottom right;
}

.ai-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 12px 14px;
  background: linear-gradient(135deg, #e1251b, #f97316);
  color: #fff;
  flex-shrink: 0;
}

.ai-header-left {
  display: flex;
  align-items: center;
  gap: 10px;
}

.ai-avatar {
  width: 34px;
  height: 34px;
  border-radius: 10px;
  background: #fff;
  color: #e1251b;
  display: grid;
  place-items: center;
  flex-shrink: 0;
  box-shadow: 0 2px 6px rgba(0, 0, 0, 0.12);
}

.ai-title {
  font-size: 14px;
  font-weight: 700;
  line-height: 1.25;
}

.ai-sub {
  font-size: 11.5px;
  opacity: 0.9;
}

.ai-header-actions {
  display: flex;
  align-items: center;
  gap: 6px;
}

.ai-icon-btn {
  border: 1px solid rgba(255, 255, 255, 0.35);
  background: rgba(255, 255, 255, 0.16);
  color: #fff;
  border-radius: 6px;
  height: 28px;
  padding: 0 9px;
  font-size: 12px;
  cursor: pointer;
  transition: background 0.15s ease;
}

.ai-icon-btn:hover {
  background: rgba(255, 255, 255, 0.28);
}

.ai-body {
  flex: 1;
  overflow-y: auto;
  padding: 14px;
  background: var(--surface-subtle);
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.ai-msg-row {
  display: flex;
}

.ai-msg-row.is-user {
  justify-content: flex-end;
}

.ai-msg-row.is-bot {
  justify-content: flex-start;
}

.ai-bubble {
  max-width: 88%;
  padding: 9px 12px;
  border-radius: 12px;
  font-size: 13px;
  line-height: 1.5;
  word-break: break-word;
}

.ai-msg-row.is-bot .ai-bubble {
  background: var(--surface);
  color: var(--text-primary);
  border: 1px solid var(--border);
  border-top-left-radius: 4px;
}

.ai-msg-row.is-user .ai-bubble {
  background: linear-gradient(135deg, #e1251b, #ea580c);
  color: #fff;
  border-top-right-radius: 4px;
}

.ai-time {
  margin-top: 4px;
  font-size: 10.5px;
  opacity: 0.65;
  text-align: right;
}

.ai-rec-list {
  margin-top: 8px;
  display: flex;
  flex-direction: column;
  gap: 7px;
}

.ai-rec-card {
  border: 1px solid var(--border);
  border-radius: 8px;
  padding: 8px 10px;
  background: #fffafa;
}

.ai-rec-row {
  display: flex;
  gap: 8px;
  align-items: center;
}

.ai-rec-thumb {
  width: 54px;
  height: 54px;
  border-radius: 6px;
  object-fit: cover;
  background: #f1f5f9;
  flex-shrink: 0;
}

.ai-rec-info {
  flex: 1;
  min-width: 0;
}

.ai-rec-top {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
}

.ai-rec-name {
  font-weight: 600;
  font-size: 12.5px;
  color: var(--text-primary);
}

.ai-rec-price {
  font-weight: 700;
  font-size: 13px;
  color: var(--primary);
  flex-shrink: 0;
}

.ai-rec-meta {
  display: flex;
  gap: 8px;
  margin-top: 3px;
  font-size: 11px;
  color: var(--text-muted);
}

.ai-rec-bottom {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-top: 5px;
}

.ai-rec-desc {
  font-size: 11.5px;
  color: var(--text-secondary);
  overflow: hidden;
  display: -webkit-box;
  -webkit-line-clamp: 1;
  -webkit-box-orient: vertical;
}

.ai-rec-btn {
  padding: 3px 9px;
  font-size: 11.5px;
  flex-shrink: 0;
}

.ai-typing {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 11px 14px;
}

.ai-typing span {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--primary);
  opacity: 0.45;
  animation: ai-bounce 1s infinite ease-in-out;
}

.ai-typing span:nth-child(2) {
  animation-delay: 0.15s;
}

.ai-typing span:nth-child(3) {
  animation-delay: 0.3s;
}

@keyframes ai-bounce {
  0%, 80%, 100% { transform: translateY(0); opacity: 0.35; }
  40% { transform: translateY(-4px); opacity: 1; }
}

.ai-quick-row {
  display: flex;
  gap: 6px;
  padding: 8px 12px 6px;
  overflow-x: auto;
  border-top: 1px solid var(--border);
  background: var(--surface);
  flex-shrink: 0;
}

.ai-chip {
  flex-shrink: 0;
  border: 1px solid #fecaca;
  background: var(--primary-soft);
  color: var(--primary);
  border-radius: 999px;
  padding: 3px 10px;
  font-size: 11.5px;
  cursor: pointer;
  transition: background 0.15s ease, border-color 0.15s ease;
}

.ai-chip:hover:not(:disabled) {
  background: #fee2e2;
  border-color: #fca5a5;
}

.ai-chip:disabled {
  opacity: 0.55;
  cursor: not-allowed;
}

.ai-footer {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 12px 12px;
  background: var(--surface);
  flex-shrink: 0;
}

.ai-input {
  flex: 1;
  min-width: 0;
  height: 36px;
  font-size: 13px;
}

.ai-send {
  height: 36px;
  padding: 0 14px;
  flex-shrink: 0;
}

.ai-panel-enter-active,
.ai-panel-leave-active {
  transition: opacity 0.18s ease, transform 0.18s ease;
}

.ai-panel-enter-from,
.ai-panel-leave-to {
  opacity: 0;
  transform: translateY(10px) scale(0.96);
}

@media (max-width: 720px) {
  .ai-root {
    right: 14px;
    bottom: 16px;
  }
  .ai-panel {
    width: calc(100vw - 28px);
    height: min(480px, calc(100vh - 104px));
  }
}
</style>
