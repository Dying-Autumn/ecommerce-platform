export interface Profile {
  id: number
  username: string
  email: string
  phone: string
  fullName: string
  address: string
}

export interface Address {
  id: number
  recipient: string
  phone: string
  region: string
  detail: string
  postcode: string
  primary: boolean
  deliverable: boolean
}
export interface Book { items: Address[]; regions: string[] }

export interface Product {
  sku: string
  name: string
  category: string
  price: number
  stock: number
  listedAt: string | null
  onShelf: boolean
  available: boolean
  sales: number
  image?: string | null
  description?: string | null
  specification?: string | null
}

export interface Results {
  items: Product[]
  categories: string[]
  hasMore: boolean
  hasListedAt: boolean
  hasShelf: boolean
  total?: number
}

export interface Line { sku: string; quantity: number }
export interface Cart {
  version: number
  items: (Line & {
    id: number | null; name: string; price: number; stock: number; issue: string; subtotal: number
  })[]
  total: number
  messages: string[]
}

export class RequestError extends Error {
  constructor(message: string, readonly status: number) { super(message) }
}

let activeId: number | undefined
let expiryTimer: number | undefined
function scheduleCheck(id: number, delay = 30 * 60 * 1000) {
  window.clearTimeout(expiryTimer)
  expiryTimer = window.setTimeout(async () => {
    if (id !== activeId) return
    try {
      const remaining = await request<number>('/auth/remaining')
      if (id === activeId) scheduleCheck(id, Math.max(100, remaining))
    } catch {
      if (id === activeId) window.dispatchEvent(new Event('customer:expired'))
    }
  }, delay)
}
export function expectCustomer(id?: number) {
  window.clearTimeout(expiryTimer)
  activeId = id
  if (id) scheduleCheck(id)
}

// 分工 1 的统一客户端接入后，顾客模块只需替换本函数。
export async function request<T>(path: string, method = 'GET', body?: unknown): Promise<T> {
  const expected = activeId
  const response = await fetch('/api' + path, {
    method, credentials: 'same-origin', cache: 'no-store',
    headers: { 'Content-Type': 'application/json', 'X-Customer-Request': '1',
      ...(activeId ? { 'X-Customer-Id': String(activeId) } : {}) },
    body: body === undefined ? undefined : JSON.stringify(body),
    signal: AbortSignal.timeout(10000),
  }).catch(() => { throw new RequestError('服务连接超时或失败，请稍后重试', 0) })
  const result = await response.json().catch(() => null)
  if (expected && expected !== activeId) throw new RequestError('登录信息已变更', 401)
  if (!response.ok || result?.code !== 200) {
    if (response.status === 401 && activeId) window.dispatchEvent(new Event('customer:expired'))
    throw new RequestError(result?.message || '用户接口暂不可用，请确认后端已启动', response.status)
  }
  return result.data as T
}

export const message = (e: unknown) => e instanceof Error ? e.message : '操作未完成，请重试'
