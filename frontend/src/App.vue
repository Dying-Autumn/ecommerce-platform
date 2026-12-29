<script setup lang="ts">
const title = '电子商务网站建设'
const modules = [
  { name: '用户端', desc: '注册/登录、商品查询、购物车、历史记录' },
  { name: '订单与支付', desc: '提交订单、信用卡支付、订单消息' },
  { name: '货物商店', desc: '消息处理、手工接拒单、Email 通知、销售统计' },
  { name: '供应商', desc: '接受订单、派送货物、Web 库存管理' },
]
</script>

<template>
  <main style="max-width: 840px; margin: 48px auto; font-family: system-ui, sans-serif; padding: 0 16px;">
    <h1>{{ title }}</h1>
    <p>Vue 3 + TypeScript 前端骨架已就绪，后端健康检查入口：<code>/api/health</code></p>
    <ul>
      <li v-for="mod in modules" :key="mod.name">
        <strong>{{ mod.name }}</strong>：{{ mod.desc }}
      </li>
    </ul>
  </main>
</template>
