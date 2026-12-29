<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import {
  ORDER_STATUS_META,
  addSupplierProduct,
  adjustProductStock,
  inventoryLogs,
  orders,
  products,
  supplierAcceptOrder,
  supplierDeliverOrder,
} from '../data/mockStore'

const showAddModal = ref(false)
const newSku = reactive({
  sku: '',
  name: '',
  category: '办公硬件',
  price: 299,
  stock: 20,
  safetyStock: 5,
  supplierName: '华东电子供应链',
  description: '',
})

const supplierOrders = computed(() =>
  orders.filter((o) =>
    ['SENT_TO_SUPPLIER', 'SUPPLIER_ACCEPTED', 'DELIVERED'].includes(o.status),
  ),
)

const lowStockCount = computed(() => products.filter((p) => p.stock <= p.safetyStock).length)
const totalStockUnits = computed(() => products.reduce((sum, p) => sum + p.stock, 0))

function submitNewProduct(): void {
  if (!newSku.sku.trim() || !newSku.name.trim()) return
  addSupplierProduct({ ...newSku })
  newSku.sku = ''
  newSku.name = ''
  newSku.description = ''
  showAddModal.value = false
}
</script>

<template>
  <section class="stack">
    <div class="grid-4">
      <div class="kpi-card">
        <div class="kpi-label">数据源归属</div>
        <div class="kpi-value mono" style="font-size: 18px; color: var(--info);">DS2: inventory_db</div>
        <div class="kpi-foot">与业务主库 DS1 解耦隔离</div>
      </div>
      <div class="kpi-card">
        <div class="kpi-label">在库 SKU 数</div>
        <div class="kpi-value">{{ products.length }}</div>
        <div class="kpi-foot">累计可用件数 {{ totalStockUnits }}</div>
      </div>
      <div class="kpi-card">
        <div class="kpi-label">低库存预警</div>
        <div class="kpi-value" :style="{ color: lowStockCount > 0 ? 'var(--danger)' : 'var(--success)' }">
          {{ lowStockCount }}
        </div>
        <div class="kpi-foot">低于安全库存阈值自动提醒</div>
      </div>
      <div class="kpi-card">
        <div class="kpi-label">供应商履约单</div>
        <div class="kpi-value">{{ supplierOrders.length }}</div>
        <div class="kpi-foot">来自商店派发</div>
      </div>
    </div>

    <!-- 供应商接单与派送 -->
    <div class="card">
      <div class="card-header">
        <div>
          <h2 class="card-title">供应商接单与派送工作台</h2>
          <p class="card-desc">接受订单后自动在独立库存库 DS2 执行出库扣减（设计采用乐观锁防超卖），随后派送货物给用户</p>
        </div>
      </div>

      <div v-if="supplierOrders.length === 0" class="empty">
        暂无待处理履约单。请先在「货物商店」接受订单并点击「发给供应商」。
      </div>
      <div v-else class="table-wrap">
        <table>
          <thead>
            <tr>
              <th>订单号</th>
              <th>收件人 / 地址</th>
              <th>出库明细</th>
              <th>当前状态</th>
              <th>运单号</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="order in supplierOrders" :key="order.orderId">
              <td class="mono" style="font-weight: 700;">{{ order.orderId }}</td>
              <td>
                <div>{{ order.customerName }}</div>
                <div class="small muted">{{ order.shippingAddress }}</div>
              </td>
              <td class="small">
                {{ order.items.map((i) => `${i.sku} ×${i.quantity}`).join('，') }}
              </td>
              <td>
                <span class="badge" :class="`badge-${ORDER_STATUS_META[order.status].tone}`">
                  {{ ORDER_STATUS_META[order.status].label }}
                </span>
              </td>
              <td class="mono small">{{ order.trackingNo || '-' }}</td>
              <td>
                <button
                  v-if="order.status === 'SENT_TO_SUPPLIER'"
                  class="btn btn-sm btn-primary"
                  @click="supplierAcceptOrder(order.orderId)"
                >
                  接受并扣库存
                </button>
                <button
                  v-else-if="order.status === 'SUPPLIER_ACCEPTED'"
                  class="btn btn-sm btn-success"
                  @click="supplierDeliverOrder(order.orderId)"
                >
                  派送货物
                </button>
                <span v-else class="small muted">已完成派送</span>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>

    <div class="grid-2">
      <!-- Web 库存管理 -->
      <div class="card">
        <div class="card-header">
          <div>
            <h2 class="card-title">基于 Web 的库存管理</h2>
            <p class="card-desc">维护独立库存数据库（DS2），变更实时同步至用户端商品浏览页</p>
          </div>
          <button class="btn btn-sm btn-primary" @click="showAddModal = true">+ 新增 SKU</button>
        </div>

        <div class="table-wrap">
          <table>
            <thead>
              <tr>
                <th>SKU / 商品</th>
                <th>库存 / 阈值</th>
                <th>状态</th>
                <th>快速调整</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="p in products" :key="p.id">
                <td>
                  <div style="font-weight: 600;">{{ p.name }}</div>
                  <div class="small muted mono">{{ p.sku }} · ¥{{ p.price }}</div>
                </td>
                <td>
                  <strong>{{ p.stock }}</strong>
                  <span class="small muted"> / 预警 {{ p.safetyStock }}</span>
                </td>
                <td>
                  <span
                    class="badge"
                    :class="p.stock <= 0 ? 'badge-danger' : p.stock <= p.safetyStock ? 'badge-warning' : 'badge-success'"
                  >
                    {{ p.stock <= 0 ? '缺货' : p.stock <= p.safetyStock ? '低库存' : '正常' }}
                  </span>
                </td>
                <td>
                  <div class="flex-row">
                    <button class="btn btn-sm" @click="adjustProductStock(p.id, -1, '人工盘亏调减')">-1</button>
                    <button class="btn btn-sm" @click="adjustProductStock(p.id, 10, '供应商补货入库')">+10</button>
                  </div>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </div>

      <!-- 库存审计流水 -->
      <div class="card">
        <div class="card-header">
          <div>
            <h2 class="card-title">库存变更审计流水（t_inventory_log）</h2>
            <p class="card-desc">记录每一次出库扣减、补货与盘点操作，确保可追溯</p>
          </div>
        </div>
        <div class="table-wrap" style="max-height: 360px; overflow-y: auto;">
          <table>
            <thead>
              <tr>
                <th>时间 / 操作人</th>
                <th>SKU</th>
                <th>变动</th>
                <th>余额</th>
                <th>原因</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="log in inventoryLogs" :key="log.id">
                <td>
                  <div class="small">{{ log.time }}</div>
                  <div class="small muted">{{ log.operator }}</div>
                </td>
                <td class="mono small">{{ log.sku }}</td>
                <td>
                  <span class="badge" :class="log.delta > 0 ? 'badge-success' : 'badge-danger'">
                    {{ log.delta > 0 ? `+${log.delta}` : log.delta }}
                  </span>
                </td>
                <td><strong>{{ log.afterStock }}</strong></td>
                <td class="small muted">{{ log.reason }}</td>
              </tr>
            </tbody>
          </table>
        </div>
      </div>
    </div>

    <!-- 新增 SKU 弹窗 -->
    <div v-if="showAddModal" class="modal-backdrop" @click.self="showAddModal = false">
      <div class="modal">
        <h3 style="margin: 0 0 12px;">新增库存商品（写入 DS2）</h3>
        <form class="form-grid" @submit.prevent="submitNewProduct">
          <div class="field">
            <label>SKU 编码</label>
            <input v-model="newSku.sku" class="input mono" placeholder="例：SKU-HD-1T" required />
          </div>
          <div class="field">
            <label>商品分类</label>
            <input v-model="newSku.category" class="input" />
          </div>
          <div class="field field-full">
            <label>商品名称</label>
            <input v-model="newSku.name" class="input" placeholder="例：移动固态硬盘 1TB" required />
          </div>
          <div class="field">
            <label>单价（元）</label>
            <input v-model.number="newSku.price" class="input" type="number" min="1" />
          </div>
          <div class="field">
            <label>初始库存</label>
            <input v-model.number="newSku.stock" class="input" type="number" min="0" />
          </div>
          <div class="field">
            <label>安全库存阈值</label>
            <input v-model.number="newSku.safetyStock" class="input" type="number" min="1" />
          </div>
          <div class="field">
            <label>供应商名称</label>
            <input v-model="newSku.supplierName" class="input" />
          </div>
          <div class="field field-full">
            <label>简要描述</label>
            <input v-model="newSku.description" class="input" placeholder="规格与用途说明" />
          </div>
          <div class="field-full modal-actions" style="margin-top: 8px;">
            <button type="button" class="btn" @click="showAddModal = false">取消</button>
            <button type="submit" class="btn btn-primary">确认入库</button>
          </div>
        </form>
      </div>
    </div>
  </section>
</template>
