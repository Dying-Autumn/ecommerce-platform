// Node 22.6+，不使用真实浏览器或服务器数据
import { test } from 'node:test'
import assert from 'node:assert/strict'
import { fresh, storeGuest, readGuest, claim, acknowledge } from './guestCart.ts'

test('游客购物车刷新恢复，重试复用原批次，切换顾客不串单', () => {
  const cache = new Map()
  Object.defineProperty(globalThis, 'localStorage', { configurable: true, value: {
    setItem: (k, v) => cache.set(k, v), getItem: k => cache.get(k), removeItem: k => cache.delete(k),
  } })
  const snapshot = fresh([{ sku: 'A', quantity: 2 }])
  assert.equal(storeGuest(snapshot), true)
  assert.deepEqual(readGuest(), snapshot)
  assert.deepEqual(claim(1), snapshot)
  assert.deepEqual(readGuest().items, [])
  assert.equal(claim(2), undefined)
  assert.deepEqual(claim(1), snapshot)
  const next = fresh([{ sku: 'B', quantity: 3 }])
  storeGuest(next)
  acknowledge(1, snapshot.mergeId)
  assert.deepEqual(readGuest(), next)
  assert.deepEqual(claim(1), next)
  acknowledge(1, next.mergeId)
  assert.equal(claim(1), undefined)
})

test('浏览器禁止存储时保留内存批次，登录失败重试仍隔离账户', () => {
  Object.defineProperty(globalThis, 'localStorage', { configurable: true, get() { throw Error('disabled') } })
  const snapshot = fresh([{ sku: 'A', quantity: 1 }])
  assert.equal(storeGuest(snapshot), false)
  assert.deepEqual(claim(1), snapshot)
  assert.equal(claim(2), undefined)
  assert.deepEqual(claim(1), snapshot)
  acknowledge(1, snapshot.mergeId)
  assert.equal(claim(1), undefined)
})
