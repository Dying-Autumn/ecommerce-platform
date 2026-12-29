import { computed, reactive, ref } from 'vue'
import type {
  CartItem,
  EmailNotification,
  InventoryLog,
  Order,
  OrderStatus,
  Product,
  UserProfile,
} from '../types/domain'

function nowLabel(): string {
  const d = new Date()
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}`
}

export function maskCardNumber(raw: string): string {
  const digits = raw.replace(/\D/g, '')
  const tail = digits.slice(-4) || '0000'
  return `**** **** **** ${tail}`
}

export const ORDER_STATUS_META: Record<
  OrderStatus,
  { label: string; tone: 'neutral' | 'info' | 'warning' | 'success' | 'danger' }
> = {
  CREATED: { label: '待支付', tone: 'neutral' },
  PAID: { label: '已支付 · 待商店处理', tone: 'warning' },
  PAYMENT_FAILED: { label: '支付失败', tone: 'danger' },
  STORE_ACCEPTED: { label: '商店已接单', tone: 'info' },
  STORE_REJECTED: { label: '商店已拒绝', tone: 'danger' },
  SENT_TO_SUPPLIER: { label: '已发供应商', tone: 'info' },
  SUPPLIER_ACCEPTED: { label: '供应商已接单', tone: 'info' },
  DELIVERED: { label: '已派送用户', tone: 'success' },
}

export const userProfile = reactive<UserProfile>({
  userId: 'U-1001',
  username: 'zhangsan',
  fullName: '张三',
  email: 'zhangsan@example.edu.cn',
  phone: '138-0000-2301',
  address: '软件园学院路 23 号 A 栋 402',
  loggedIn: true,
  lastLoginAt: '2026-12-29 09:40',
})

export const products = reactive<Product[]>([
  {
    id: 'P-101',
    sku: 'SKU-NB-14',
    name: '企业级开发笔记本 14"',
    category: '办公硬件',
    price: 5699,
    stock: 18,
    safetyStock: 5,
    supplierName: '华东电子供应链',
    salesCount: 42,
    description: '16GB 内存 / 512GB SSD，适合软件研发与课程实验。',
    updatedAt: '2026-12-29 08:30',
  },
  {
    id: 'P-102',
    sku: 'SKU-KB-87',
    name: '机械键盘 87 键静音版',
    category: '外设配件',
    price: 399,
    stock: 46,
    safetyStock: 10,
    supplierName: '华东电子供应链',
    salesCount: 89,
    description: '双模无线连接，低噪线性轴，支持多设备切换。',
    updatedAt: '2026-12-29 08:45',
  },
  {
    id: 'P-103',
    sku: 'SKU-MN-27',
    name: '27 英寸 2K 护眼显示器',
    category: '办公硬件',
    price: 1299,
    stock: 4,
    safetyStock: 6,
    supplierName: '星辰显示器材厂',
    salesCount: 31,
    description: 'IPS 广视角面板，支持 Type-C 反向供电与升降旋转。',
    updatedAt: '2026-12-29 09:00',
  },
  {
    id: 'P-104',
    sku: 'SKU-RT-AX',
    name: '千兆企业级无线路由器',
    category: '网络设备',
    price: 529,
    stock: 25,
    safetyStock: 8,
    supplierName: '云网通信供应',
    salesCount: 27,
    description: '支持 Wi-Fi 6 与双 WAN 负载均衡，适合实验室组网。',
    updatedAt: '2026-12-29 09:10',
  },
  {
    id: 'P-105',
    sku: 'SKU-DK-T4',
    name: '全功能 USB-C 扩展坞',
    category: '外设配件',
    price: 269,
    stock: 60,
    safetyStock: 12,
    supplierName: '华东电子供应链',
    salesCount: 64,
    description: '双 4K 视频输出 + 千兆网口 + PD 100W 供电。',
    updatedAt: '2026-12-29 09:15',
  },
  {
    id: 'P-106',
    sku: 'SKU-BK-SE',
    name: '《企业级软件架构实践》',
    category: '技术图书',
    price: 98,
    stock: 3,
    safetyStock: 10,
    supplierName: '智汇图书仓储中心',
    salesCount: 112,
    description: '涵盖松耦合设计模式、多数据源架构与 CI/CD 实战。',
    updatedAt: '2026-12-29 09:20',
  },
])

export const cart = reactive<CartItem[]>([
  { productId: 'P-102', quantity: 1 },
  { productId: 'P-106', quantity: 1 },
])

export const orders = reactive<Order[]>([
  {
    orderId: 'ORD-20261229-001',
    userId: 'U-1001',
    customerName: '张三',
    customerEmail: 'zhangsan@example.edu.cn',
    shippingAddress: '软件园学院路 23 号 A 栋 402',
    items: [
      {
        productId: 'P-101',
        sku: 'SKU-NB-14',
        productName: '企业级开发笔记本 14"',
        unitPrice: 5699,
        quantity: 1,
      },
    ],
    totalAmount: 5699,
    paymentCardMasked: '**** **** **** 4242',
    paymentStatus: 'SUCCESS',
    status: 'PAID',
    createdAt: '2026-12-29 09:42',
    messageSent: true,
    eisSynced: true,
    timeline: [
      { time: '2026-12-29 09:41', actor: '用户端', status: 'CREATED', note: '提交订单' },
      { time: '2026-12-29 09:42', actor: '支付网关(模拟)', status: 'PAID', note: '信用卡支付成功并发送订单消息至商店队列' },
    ],
  },
  {
    orderId: 'ORD-20261228-019',
    userId: 'U-1001',
    customerName: '张三',
    customerEmail: 'zhangsan@example.edu.cn',
    shippingAddress: '软件园学院路 23 号 A 栋 402',
    items: [
      {
        productId: 'P-103',
        sku: 'SKU-MN-27',
        productName: '27 英寸 2K 护眼显示器',
        unitPrice: 1299,
        quantity: 1,
      },
      {
        productId: 'P-105',
        sku: 'SKU-DK-T4',
        productName: '全功能 USB-C 扩展坞',
        unitPrice: 269,
        quantity: 1,
      },
    ],
    totalAmount: 1568,
    paymentCardMasked: '**** **** **** 8810',
    paymentStatus: 'SUCCESS',
    status: 'SENT_TO_SUPPLIER',
    createdAt: '2026-12-28 16:15',
    messageSent: true,
    eisSynced: true,
    timeline: [
      { time: '2026-12-28 16:14', actor: '用户端', status: 'CREATED', note: '提交订单' },
      { time: '2026-12-28 16:15', actor: '支付网关(模拟)', status: 'PAID', note: '信用卡支付成功' },
      { time: '2026-12-28 16:28', actor: '货物商店', status: 'STORE_ACCEPTED', note: '人工审核通过并发送确认 E-mail' },
      { time: '2026-12-28 16:35', actor: '货物商店', status: 'SENT_TO_SUPPLIER', note: '已派发采购/出库单给供应商' },
    ],
  },
  {
    orderId: 'ORD-20261227-008',
    userId: 'U-1002',
    customerName: '李四',
    customerEmail: 'lisi@example.edu.cn',
    shippingAddress: '软件园学院路 23 号 B 栋 108',
    items: [
      {
        productId: 'P-102',
        sku: 'SKU-KB-87',
        productName: '机械键盘 87 键静音版',
        unitPrice: 399,
        quantity: 2,
      },
    ],
    totalAmount: 798,
    paymentCardMasked: '**** **** **** 1024',
    paymentStatus: 'SUCCESS',
    status: 'DELIVERED',
    trackingNo: 'SF-20261227-8841',
    createdAt: '2026-12-27 11:05',
    messageSent: true,
    eisSynced: true,
    timeline: [
      { time: '2026-12-27 11:04', actor: '用户端', status: 'CREATED', note: '提交订单' },
      { time: '2026-12-27 11:05', actor: '支付网关(模拟)', status: 'PAID', note: '支付成功' },
      { time: '2026-12-27 11:20', actor: '货物商店', status: 'STORE_ACCEPTED', note: '接受订单并邮件通知' },
      { time: '2026-12-27 11:26', actor: '货物商店', status: 'SENT_TO_SUPPLIER', note: '发订单给供应商' },
      { time: '2026-12-27 14:10', actor: '供应商', status: 'SUPPLIER_ACCEPTED', note: '仓库接单并锁定库存' },
      { time: '2026-12-27 16:40', actor: '供应商', status: 'DELIVERED', note: '已派送货物（运单 SF-20261227-8841）' },
    ],
  },
])

export const emailLogs = reactive<EmailNotification[]>([
  {
    id: 'EM-301',
    orderId: 'ORD-20261228-019',
    to: 'zhangsan@example.edu.cn',
    subject: '【商店通知】订单 ORD-20261228-019 已被接受',
    body: '您好 张三，您的订单（金额 ¥1,568.00）已通过商店人工审核，即将交由供应商安排出库与派送。',
    type: 'ACCEPTED',
    sentAt: '2026-12-28 16:28',
  },
  {
    id: 'EM-300',
    orderId: 'ORD-20261227-008',
    to: 'lisi@example.edu.cn',
    subject: '【派送通知】订单 ORD-20261227-008 已发出',
    body: '您好 李四，供应商已完成打包发货，运单号：SF-20261227-8841，请注意查收。',
    type: 'DELIVERED',
    sentAt: '2026-12-27 16:40',
  },
])

export const inventoryLogs = reactive<InventoryLog[]>([
  {
    id: 'INV-501',
    productId: 'P-102',
    sku: 'SKU-KB-87',
    productName: '机械键盘 87 键静音版',
    delta: -2,
    afterStock: 46,
    reason: '订单 ORD-20261227-008 出库扣减',
    operator: '供应商自动扣减',
    time: '2026-12-27 14:10',
  },
  {
    id: 'INV-500',
    productId: 'P-101',
    sku: 'SKU-NB-14',
    productName: '企业级开发笔记本 14"',
    delta: 10,
    afterStock: 18,
    reason: '季度补货入库',
    operator: '库存管理员',
    time: '2026-12-26 10:05',
  },
])

export const toastMessage = ref('')
let toastTimer: number | undefined

export function notify(message: string): void {
  toastMessage.value = message
  if (toastTimer !== undefined) {
    window.clearTimeout(toastTimer)
  }
  toastTimer = window.setTimeout(() => {
    toastMessage.value = ''
  }, 3200)
}

export const cartDetails = computed(() =>
  cart
    .map((item) => {
      const product = products.find((p) => p.id === item.productId)
      if (!product) return null
      return {
        product,
        quantity: item.quantity,
        subtotal: product.price * item.quantity,
      }
    })
    .filter((x): x is { product: Product; quantity: number; subtotal: number } => x !== null),
)

export const cartTotalCount = computed(() => cart.reduce((sum, i) => sum + i.quantity, 0))
export const cartTotalAmount = computed(() => cartDetails.value.reduce((sum, i) => sum + i.subtotal, 0))

let orderSeq = 2
let emailSeq = 302
let invSeq = 502

export function addToCart(productId: string): void {
  const product = products.find((p) => p.id === productId)
  if (!product) return
  if (product.stock <= 0) {
    notify(`「${product.name}」库存不足，无法加入购物车`)
    return
  }
  const existing = cart.find((i) => i.productId === productId)
  if (existing) {
    if (existing.quantity >= product.stock) {
      notify(`已达当前库存上限（${product.stock} 件）`)
      return
    }
    existing.quantity += 1
  } else {
    cart.push({ productId, quantity: 1 })
  }
  notify(`已将「${product.name}」加入购物车`)
}

export function updateCartQty(productId: string, delta: number): void {
  const idx = cart.findIndex((i) => i.productId === productId)
  if (idx === -1) return
  const product = products.find((p) => p.id === productId)
  const next = cart[idx].quantity + delta
  if (next <= 0) {
    cart.splice(idx, 1)
    return
  }
  if (product && next > product.stock) {
    notify(`超过可用库存（${product.stock} 件）`)
    return
  }
  cart[idx].quantity = next
}

export function removeFromCart(productId: string): void {
  const idx = cart.findIndex((i) => i.productId === productId)
  if (idx !== -1) cart.splice(idx, 1)
}

export function checkoutOrder(cardNumber: string, simulateFail: boolean): Order | null {
  if (cartDetails.value.length === 0) return null
  const t = nowLabel()
  const orderId = `ORD-20261229-${String(orderSeq++).padStart(3, '0')}`
  const items = cartDetails.value.map((d) => ({
    productId: d.product.id,
    sku: d.product.sku,
    productName: d.product.name,
    unitPrice: d.product.price,
    quantity: d.quantity,
  }))
  const masked = maskCardNumber(cardNumber)
  const totalAmount = cartTotalAmount.value

  const newOrder: Order = {
    orderId,
    userId: userProfile.userId,
    customerName: userProfile.fullName,
    customerEmail: userProfile.email,
    shippingAddress: userProfile.address,
    items,
    totalAmount,
    paymentCardMasked: masked,
    paymentStatus: simulateFail ? 'FAILED' : 'SUCCESS',
    status: simulateFail ? 'PAYMENT_FAILED' : 'PAID',
    createdAt: t,
    messageSent: !simulateFail,
    eisSynced: !simulateFail,
    timeline: [
      { time: t, actor: '用户端', status: 'CREATED', note: '从购物车提交订单' },
      simulateFail
        ? { time: t, actor: '支付网关(模拟)', status: 'PAYMENT_FAILED', note: `信用卡 ${masked} 授权被拒，未发商店消息` }
        : { time: t, actor: '支付网关(模拟)', status: 'PAID', note: `信用卡 ${masked} 支付成功，已投递订单消息至商店队列` },
    ],
  }

  orders.unshift(newOrder)

  if (!simulateFail) {
    emailLogs.unshift({
      id: `EM-${emailSeq++}`,
      orderId,
      to: userProfile.email,
      subject: `【支付回执】订单 ${orderId} 支付成功`,
      body: `您好 ${userProfile.fullName}，系统已收到您的付款 ¥${totalAmount.toFixed(2)}（卡号 ${masked}），订单正在等待商店人工确认。`,
      type: 'PAYMENT',
      sentAt: t,
    })
    cart.splice(0, cart.length)
    notify(`订单 ${orderId} 支付成功，消息已进入货物商店队列`)
  } else {
    notify(`订单 ${orderId} 支付失败（模拟异常分支），购物车已保留`)
  }
  return newOrder
}

export function storeAcceptOrder(orderId: string): void {
  const order = orders.find((o) => o.orderId === orderId)
  if (!order || order.status !== 'PAID') return
  const t = nowLabel()
  order.status = 'STORE_ACCEPTED'
  order.timeline.push({
    time: t,
    actor: '货物商店',
    status: 'STORE_ACCEPTED',
    note: '商店手工接受订单，已发送 E-mail 通知客户',
  })
  emailLogs.unshift({
    id: `EM-${emailSeq++}`,
    orderId: order.orderId,
    to: order.customerEmail,
    subject: `【商店通知】订单 ${order.orderId} 已被接受`,
    body: `您好 ${order.customerName}，您的订单（金额 ¥${order.totalAmount.toFixed(2)}）已被货物商店接受，即将发往供应商处理。`,
    type: 'ACCEPTED',
    sentAt: t,
  })
  notify(`已接受 ${orderId}，并向客户发送确认 E-mail`)
}

export function storeRejectOrder(orderId: string, reason: string): void {
  const order = orders.find((o) => o.orderId === orderId)
  if (!order || order.status !== 'PAID') return
  const cleanReason = reason.trim() || '库存临时核验未通过'
  const t = nowLabel()
  order.status = 'STORE_REJECTED'
  order.rejectReason = cleanReason
  order.timeline.push({
    time: t,
    actor: '货物商店',
    status: 'STORE_REJECTED',
    note: `商店手工拒绝订单：${cleanReason}（已发 E-mail 通知）`,
  })
  emailLogs.unshift({
    id: `EM-${emailSeq++}`,
    orderId: order.orderId,
    to: order.customerEmail,
    subject: `【商店通知】订单 ${order.orderId} 未被接受`,
    body: `您好 ${order.customerName}，很抱歉通知您，订单 ${order.orderId} 已被拒绝。原因：${cleanReason}。系统将为您发起退款流程。`,
    type: 'REJECTED',
    sentAt: t,
  })
  notify(`已拒绝 ${orderId}，并发送原因说明 E-mail`)
}

export function storeSendToSupplier(orderId: string): void {
  const order = orders.find((o) => o.orderId === orderId)
  if (!order || order.status !== 'STORE_ACCEPTED') return
  const t = nowLabel()
  order.status = 'SENT_TO_SUPPLIER'
  order.timeline.push({
    time: t,
    actor: '货物商店',
    status: 'SENT_TO_SUPPLIER',
    note: '已将订单发送至供应商系统并同步 EIS',
  })
  notify(`订单 ${orderId} 已派发给供应商`)
}

export function supplierAcceptOrder(orderId: string): void {
  const order = orders.find((o) => o.orderId === orderId)
  if (!order || order.status !== 'SENT_TO_SUPPLIER') return

  for (const item of order.items) {
    const p = products.find((prod) => prod.id === item.productId)
    if (!p || p.stock < item.quantity) {
      notify(`库存不足：${item.productName} 无法完成出库锁定`)
      return
    }
  }

  const t = nowLabel()
  for (const item of order.items) {
    const p = products.find((prod) => prod.id === item.productId)!
    p.stock -= item.quantity
    p.salesCount += item.quantity
    p.updatedAt = t
    inventoryLogs.unshift({
      id: `INV-${invSeq++}`,
      productId: p.id,
      sku: p.sku,
      productName: p.name,
      delta: -item.quantity,
      afterStock: p.stock,
      reason: `订单 ${order.orderId} 出库扣减`,
      operator: '供应商接单',
      time: t,
    })
  }

  order.status = 'SUPPLIER_ACCEPTED'
  order.timeline.push({
    time: t,
    actor: '供应商',
    status: 'SUPPLIER_ACCEPTED',
    note: '已接受订单并在独立库存库（DS2）完成扣减',
  })
  notify(`供应商已接受 ${orderId} 并同步扣减库存`)
}

export function supplierDeliverOrder(orderId: string): void {
  const order = orders.find((o) => o.orderId === orderId)
  if (!order || order.status !== 'SUPPLIER_ACCEPTED') return
  const t = nowLabel()
  const trackingNo = `SF-20261229-${String(1000 + Math.floor(Math.random() * 8999))}`
  order.trackingNo = trackingNo
  order.status = 'DELIVERED'
  order.timeline.push({
    time: t,
    actor: '供应商',
    status: 'DELIVERED',
    note: `货物已派送给用户，运单号：${trackingNo}`,
  })
  emailLogs.unshift({
    id: `EM-${emailSeq++}`,
    orderId: order.orderId,
    to: order.customerEmail,
    subject: `【派送通知】订单 ${order.orderId} 已发出`,
    body: `您好 ${order.customerName}，供应商已为您派送货物，运单号：${trackingNo}。`,
    type: 'DELIVERED',
    sentAt: t,
  })
  notify(`订单 ${orderId} 已完成派送（${trackingNo}）`)
}

export function adjustProductStock(productId: string, delta: number, reason: string): void {
  const product = products.find((p) => p.id === productId)
  if (!product || delta === 0) return
  const next = Math.max(0, product.stock + delta)
  const actualDelta = next - product.stock
  if (actualDelta === 0) return
  const t = nowLabel()
  product.stock = next
  product.updatedAt = t
  inventoryLogs.unshift({
    id: `INV-${invSeq++}`,
    productId: product.id,
    sku: product.sku,
    productName: product.name,
    delta: actualDelta,
    afterStock: next,
    reason: reason.trim() || (actualDelta > 0 ? '手动补货' : '手动盘亏调整'),
    operator: '供应商管理员',
    time: t,
  })
  notify(`已更新 ${product.sku} 库存：${actualDelta > 0 ? '+' : ''}${actualDelta}（当前 ${next}）`)
}

export function addSupplierProduct(input: {
  sku: string
  name: string
  category: string
  price: number
  stock: number
  safetyStock: number
  supplierName: string
  description: string
}): void {
  const t = nowLabel()
  const id = `P-${101 + products.length}`
  const p: Product = {
    id,
    sku: input.sku.trim(),
    name: input.name.trim(),
    category: input.category.trim() || '办公硬件',
    price: Number(input.price) || 0,
    stock: Math.max(0, Number(input.stock) || 0),
    safetyStock: Math.max(1, Number(input.safetyStock) || 5),
    supplierName: input.supplierName.trim() || '默认供应商',
    salesCount: 0,
    description: input.description.trim() || '供应商新增 SKU',
    updatedAt: t,
  }
  products.push(p)
  inventoryLogs.unshift({
    id: `INV-${invSeq++}`,
    productId: p.id,
    sku: p.sku,
    productName: p.name,
    delta: p.stock,
    afterStock: p.stock,
    reason: '新增商品初始化入库',
    operator: '供应商管理员',
    time: t,
  })
  notify(`已新增库存商品「${p.name}」（${p.sku}）`)
}
