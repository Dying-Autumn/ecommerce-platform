export type LoginRole = 'customer' | 'store' | 'supplier'

export type RoleTab = LoginRole | 'blueprint'

export type OrderStatus =
  | 'CREATED'
  | 'PAID'
  | 'PAYMENT_FAILED'
  | 'STORE_ACCEPTED'
  | 'STORE_REJECTED'
  | 'SENT_TO_SUPPLIER'
  | 'SUPPLIER_ACCEPTED'
  | 'DELIVERED'

export interface UserProfile {
  userId: string
  username: string
  fullName: string
  email: string
  phone: string
  address: string
  loggedIn: boolean
  lastLoginAt: string
}

export interface Product {
  id: string
  sku: string
  name: string
  category: string
  price: number
  stock: number
  safetyStock: number
  supplierName: string
  salesCount: number
  description: string
  updatedAt: string
}

export interface CartItem {
  productId: string
  quantity: number
}

export interface OrderItem {
  productId: string
  sku: string
  productName: string
  unitPrice: number
  quantity: number
}

export interface OrderTimelineEvent {
  time: string
  actor: string
  status: OrderStatus
  note: string
}

export interface Order {
  orderId: string
  userId: string
  customerName: string
  customerEmail: string
  shippingAddress: string
  items: OrderItem[]
  totalAmount: number
  paymentCardMasked: string
  paymentStatus: 'UNPAID' | 'SUCCESS' | 'FAILED'
  status: OrderStatus
  rejectReason?: string
  trackingNo?: string
  createdAt: string
  messageSent: boolean
  eisSynced: boolean
  timeline: OrderTimelineEvent[]
}

export interface EmailNotification {
  id: string
  orderId: string
  to: string
  subject: string
  body: string
  type: 'ACCEPTED' | 'REJECTED' | 'DISPATCHED' | 'DELIVERED' | 'PAYMENT'
  sentAt: string
}

export interface InventoryLog {
  id: string
  productId: string
  sku: string
  productName: string
  delta: number
  afterStock: number
  reason: string
  operator: string
  time: string
}

export interface ApiContract {
  id: string
  module: 'user-service' | 'order-service' | 'store-service' | 'supplier-service' | 'app'
  owner: string
  method: 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE'
  path: string
  summary: string
  requestSample: string
  responseSample: string
  dataSource: string
  integration: string
}

export interface TableSchemaDraft {
  dataSource: 'DS1: ecommerce_biz_db' | 'DS2: inventory_db'
  tableName: string
  ownerModule: string
  description: string
  columns: {
    name: string
    type: string
    constraint: string
    note: string
  }[]
}

export interface StateTransitionMeta {
  status: OrderStatus
  label: string
  owner: string
  module: string
  trigger: string
  nextStatuses: OrderStatus[]
  sideEffect: string
}
