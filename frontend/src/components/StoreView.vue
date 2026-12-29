<script setup lang="ts">
import { computed, ref } from 'vue'
import {
  ORDER_STATUS_META,
  emailLogs,
  orders,
  products,
  storeAcceptOrder,
  storeRejectOrder,
  storeSendToSupplier,
} from '../data/mockStore'

const rejectOrderId = ref<string | null>(null)
const rejectReason = ref('商品批次需重新质检，预计 3 日内恢复')

const pendingMessages = computed(() => orders.filter((o) => o.status === 'PAID'))
const acceptedWaitingDispatch = computed(() => orders.filter((o) => o.status === 'STORE_ACCEPTED'))
const totalRevenue = computed(() =>
  orders
    .filter((o) => o.paymentStatus === 'SUCCESS' && o.status !== 'STORE_REJECTED')
    .reduce((sum, o) => sum + o.totalAmount, 0),
)
const completedCount = computed(() => orders.filter((o) => o.status === 'DELIVERED').length)

const categoryStats = computed(() => {
  const map = new Map<string, { category: string; units: number; revenue: number }>()
  for (const p of products) {
    const entry = map.get(p.category) ?? { category: p.category, units: 0, revenue: 0 }
    entry.units += p.salesCount
    entry.revenue += p.salesCount * p.price
    map.set(p.category, entry)
  }
  const rows = [...map.values()].sort((a, b) => b.revenue - a.revenue)
  const maxRevenue = Math.max(...rows.map((r) => r.revenue), 1)
  return rows.map((r) => ({
    ...r,
    pct: Math.round((r.revenue / maxRevenue) * 100),
  }))
})

function openReject(orderId: string): void {
  rejectOrderId.value = orderId
}

function confirmReject(): void {
  if (!rejectOrderId.value) return
  storeRejectOrder(rejectOrderId.value, rejectReason.value)
  rejectOrderId.value = null
}
</script>

<template>
  <section class="stack">
    <div class="grid-4">
      <div class="kpi-card">
        <div class="kpi-label">有效订单金额</div>
        <div class="kpi-value">¥{{ totalRevenue.toLocaleString('zh-CN', { minimumFractionDigits: 2 }) }}</div>
        <div class="kpi-foot">已排除支付失败与已拒绝订单</div>
      </div>
      <div class="kpi-card">
        <div class="kpi-label">待处理订单消息</div>
        <div class="kpi-value" style="color: var(--warning);">{{ pendingMessages.length }}</div>
        <div class="kpi-foot">来自支付回调 → 商店消息队列</div>
      </div>
      <div class="kpi-card">
        <div class="kpi-label">待发给供应商</div>
        <div class="kpi-value" style="color: var(--info);">{{ acceptedWaitingDispatch.length }}</div>
        <div class="kpi-foot">商店已接单，等待派发履约</div>
      </div>
      <div class="kpi-card">
        <div class="kpi-label">已派送完成</div>
        <div class="kpi-value" style="color: var(--success);">{{ completedCount }}</div>
        <div class="kpi-foot">共发送 E-mail 通知 {{ emailLogs.length }} 封</div>
      </div>
    </div>

    <!-- 订单消息处理与手工接拒单 -->
    <div class="card">
      <div class="card-header">
        <div>
          <h2 class="card-title">订单消息队列与手工审核台</h2>
          <p class="card-desc">接受/处理订单消息、手工接受或拒绝订单、自动发送 E-mail 通知客户、发订单给供应商</p>
        </div>
        <span class="badge badge-info">模拟 MQ 消费端 · store-service</span>
      </div>

      <div class="table-wrap">
        <table>
          <thead>
            <tr>
              <th>订单号 / 时间</th>
              <th>客户 / 邮箱</th>
              <th>商品摘要</th>
              <th>金额</th>
              <th>消息 / EIS</th>
              <th>状态</th>
              <th>人工操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="order in orders" :key="order.orderId">
              <td>
                <div class="mono" style="font-weight: 700;">{{ order.orderId }}</div>
                <div class="small muted">{{ order.createdAt }}</div>
              </td>
              <td>
                <div>{{ order.customerName }}</div>
                <div class="small muted mono">{{ order.customerEmail }}</div>
              </td>
              <td class="small">
                {{ order.items.map((i) => `${i.productName} ×${i.quantity}`).join('，') }}
              </td>
              <td><strong>¥{{ order.totalAmount.toFixed(2) }}</strong></td>
              <td>
                <div class="stack" style="gap: 4px;">
                  <span class="badge" :class="order.messageSent ? 'badge-success' : 'badge-neutral'">
                    MQ: {{ order.messageSent ? '已入队' : '未发送' }}
                  </span>
                  <span class="badge" :class="order.eisSynced ? 'badge-primary' : 'badge-neutral'">
                    EIS: {{ order.eisSynced ? '已同步' : '未同步' }}
                  </span>
                </div>
              </td>
              <td>
                <span class="badge" :class="`badge-${ORDER_STATUS_META[order.status].tone}`">
                  {{ ORDER_STATUS_META[order.status].label }}
                </span>
              </td>
              <td>
                <div class="flex-row" style="flex-wrap: wrap;">
                  <template v-if="order.status === 'PAID'">
                    <button class="btn btn-sm btn-success" @click="storeAcceptOrder(order.orderId)">接受订单</button>
                    <button class="btn btn-sm btn-danger" @click="openReject(order.orderId)">拒绝</button>
                  </template>
                  <button
                    v-else-if="order.status === 'STORE_ACCEPTED'"
                    class="btn btn-sm btn-primary"
                    @click="storeSendToSupplier(order.orderId)"
                  >
                    发给供应商
                  </button>
                  <span v-else class="small muted">无需操作</span>
                </div>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>

    <div class="grid-2">
      <!-- 销售统计 -->
      <div class="card">
        <div class="card-header">
          <div>
            <h2 class="card-title">销售统计（按品类汇总）</h2>
            <p class="card-desc">基于商品历史销量与价格实时聚合，供设计文档展示报表模型</p>
          </div>
          <span class="badge badge-neutral">Strategy 可扩展</span>
        </div>

        <div class="stack" style="gap: 14px;">
          <div v-for="row in categoryStats" :key="row.category">
            <div class="flex-between small" style="margin-bottom: 5px;">
              <strong>{{ row.category }}</strong>
              <span class="muted">销量 {{ row.units }} 件 · ¥{{ row.revenue.toLocaleString('zh-CN') }}</span>
            </div>
            <div style="height: 10px; border-radius: 999px; background: var(--bg); overflow: hidden;">
              <div
                style="height: 100%; border-radius: 999px; background: linear-gradient(90deg, #e1251b, #f97316); transition: width 0.25s ease;"
                :style="{ width: `${row.pct}%` }"
              ></div>
            </div>
          </div>
        </div>
      </div>

      <!-- E-mail 通知日志 -->
      <div class="card">
        <div class="card-header">
          <div>
            <h2 class="card-title">E-mail 客户通知日志</h2>
            <p class="card-desc">对应 Spring Boot Mail（SMTP / MailHog）异步发送留痕</p>
          </div>
        </div>

        <div class="stack" style="gap: 10px; max-height: 300px; overflow-y: auto;">
          <div
            v-for="mail in emailLogs"
            :key="mail.id"
            style="border: 1px solid var(--border); border-radius: 8px; padding: 12px; background: var(--surface-subtle);"
          >
            <div class="flex-between small" style="margin-bottom: 4px;">
              <strong>{{ mail.subject }}</strong>
              <span class="muted">{{ mail.sentAt }}</span>
            </div>
            <div class="small muted mono" style="margin-bottom: 4px;">To: {{ mail.to }}</div>
            <div class="small" style="color: var(--text-secondary);">{{ mail.body }}</div>
          </div>
        </div>
      </div>
    </div>

    <!-- 拒绝原因弹窗 -->
    <div v-if="rejectOrderId" class="modal-backdrop" @click.self="rejectOrderId = null">
      <div class="modal">
        <h3 style="margin: 0 0 6px;">拒绝订单 · {{ rejectOrderId }}</h3>
        <p class="small muted" style="margin: 0 0 14px;">系统将记录原因并自动生成客户 E-mail 通知。</p>
        <div class="field">
          <label>拒绝原因</label>
          <textarea v-model="rejectReason" class="textarea"></textarea>
        </div>
        <div class="modal-actions">
          <button class="btn" @click="rejectOrderId = null">取消</button>
          <button class="btn btn-danger" @click="confirmReject">确认拒绝并发送邮件</button>
        </div>
      </div>
    </div>
  </section>
</template>
