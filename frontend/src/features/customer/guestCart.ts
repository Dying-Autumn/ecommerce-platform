import type { Line } from './api'

const key = 'ecommerce.customer.guest.v1'
interface Snapshot { mergeId: string; items: Line[] }
let memory: Snapshot | undefined
const pendingMemory = new Map<number, Snapshot>()

export function readGuest(): Snapshot {
  if (memory) return memory
  let raw
  try { raw = localStorage.getItem(key) } catch { return fresh([]) }
  if (raw) {
    try {
      const saved = JSON.parse(raw)
      if (typeof saved.mergeId === 'string' && Array.isArray(saved.items)
        && saved.items.every((i: Line) => typeof i.sku === 'string' && Number.isSafeInteger(i.quantity) && i.quantity > 0))
        return saved
    } catch { /* 旧格式或损坏的浏览器缓存不能提交到服务端 */ }
  }
  return fresh([])
}

export function fresh(items: Line[]): Snapshot {
  return { mergeId: crypto.randomUUID(), items }
}

export function storeGuest(snapshot: Snapshot): boolean {
  try {
    localStorage.setItem(key, JSON.stringify(snapshot))
    memory = undefined
    return true
  } catch {
    memory = snapshot
    return false
  }
}

// 发送前把未确认批次绑定到当前顾客。身份切换时不能把它作为新游客的商品。
export function pendingKey(uid: number) { return 'ecommerce.customer.pending.' + uid }
export function claim(uid: number): Snapshot | undefined {
  if (pendingMemory.has(uid)) return pendingMemory.get(uid)
  const guest = readGuest()
  if (memory) {
    if (!guest.items.length) return
    pendingMemory.set(uid, guest)
    memory = undefined
    return guest
  }
  let prior
  try { prior = localStorage.getItem(pendingKey(uid)) } catch { return }
  if (prior) {
    const batch = JSON.parse(prior) as Snapshot
    if (batch.mergeId === guest.mergeId) localStorage.removeItem(key)
    return batch
  }
  if (!guest.items.length) return
  localStorage.setItem(pendingKey(uid), JSON.stringify(guest))
  localStorage.removeItem(key)
  return guest
}

export function acknowledge(uid: number, id: string) {
  if (pendingMemory.get(uid)?.mergeId === id) { pendingMemory.delete(uid); return }
  const key = pendingKey(uid)
  const prior = localStorage.getItem(key)
  if (prior && JSON.parse(prior).mergeId === id) localStorage.removeItem(key)
}
