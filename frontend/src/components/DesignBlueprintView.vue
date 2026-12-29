<script setup lang="ts">
import { computed, ref } from 'vue'
import {
  ALGORITHM_COMPARISONS,
  API_CONTRACTS,
  DESIGN_PATTERNS,
  SECURITY_CHECKPOINTS,
  STATE_TRANSITIONS,
  TABLE_SCHEMAS,
} from '../data/designBlueprint'
import type { OrderStatus } from '../types/domain'

const selectedStatus = ref<OrderStatus>('PAID')
const apiModuleFilter = ref<string>('all')

const activeTransition = computed(
  () => STATE_TRANSITIONS.find((s) => s.status === selectedStatus.value) ?? STATE_TRANSITIONS[0],
)

const filteredApis = computed(() =>
  apiModuleFilter.value === 'all'
    ? API_CONTRACTS
    : API_CONTRACTS.filter((a) => a.module === apiModuleFilter.value),
)

const methodTone: Record<string, string> = {
  GET: 'badge-info',
  POST: 'badge-success',
  PUT: 'badge-warning',
  PATCH: 'badge-warning',
  DELETE: 'badge-danger',
}
</script>

<template>
  <section class="stack">
    <!-- 顶部说明 -->
    <div class="card" style="background: linear-gradient(135deg, #fff7f6, #ffffff);">
      <div class="flex-between" style="flex-wrap: wrap;">
        <div>
          <h2 class="card-title" style="font-size: 18px;">
            系统设计蓝图（供撰写附件2 概要设计说明书 &amp; 附件3 系统详细设计）
          </h2>
          <p class="card-desc">
            以下结构与仓库中的 Maven 多模块、双数据源方案及前三端交互原型一一对应，可直接作为文档章节框架与截图来源。
          </p>
        </div>
        <div class="flex-row" style="flex-wrap: wrap;">
          <span class="badge badge-primary">附件2 · 成员 A</span>
          <span class="badge badge-info">附件3 · 成员 C</span>
        </div>
      </div>
    </div>

    <!-- 1. 松耦合多模块架构图 -->
    <div class="card">
      <div class="card-header">
        <div>
          <h2 class="card-title">1. 松耦合总体架构图（概要设计）</h2>
          <p class="card-desc">浏览器 → Spring Boot 多模块聚合（app）→ 四大业务模块 + 异步消息 / 邮件 / EIS / 双数据源</p>
        </div>
      </div>

      <div class="table-wrap">
        <svg viewBox="0 0 980 310" width="100%" style="min-width: 720px; display: block;">
          <defs>
            <marker id="arrow" markerWidth="8" markerHeight="8" refX="7" refY="4" orient="auto">
              <path d="M0,0 L8,4 L0,8 Z" fill="#64748b" />
            </marker>
          </defs>

          <!-- 表现层 -->
          <rect x="20" y="20" width="190" height="270" rx="10" fill="#f8fafc" stroke="#cbd5e1" />
          <text x="115" y="46" text-anchor="middle" font-size="13" font-weight="700" fill="#334155">表现层（Vue 3 + TS）</text>
          <rect x="38" y="68" width="154" height="48" rx="8" fill="#fff1f0" stroke="#fca5a5" />
          <text x="115" y="96" text-anchor="middle" font-size="12.5" font-weight="600" fill="#c81e16">用户端（顾客）</text>
          <rect x="38" y="132" width="154" height="48" rx="8" fill="#fffbeb" stroke="#fcd34d" />
          <text x="115" y="160" text-anchor="middle" font-size="12.5" font-weight="600" fill="#b45309">货物商店后台</text>
          <rect x="38" y="196" width="154" height="48" rx="8" fill="#ecfdf5" stroke="#6ee7b7" />
          <text x="115" y="224" text-anchor="middle" font-size="12.5" font-weight="600" fill="#047857">供应商库存端</text>

          <!-- 接入/聚合层 -->
          <rect x="260" y="68" width="150" height="176" rx="10" fill="#ffffff" stroke="#e1251b" stroke-width="1.5" />
          <text x="335" y="102" text-anchor="middle" font-size="13" font-weight="700" fill="#e1251b">backend/app</text>
          <text x="335" y="124" text-anchor="middle" font-size="11.5" fill="#475569">REST 入口 / 鉴权</text>
          <text x="335" y="144" text-anchor="middle" font-size="11.5" fill="#475569">双数据源配置</text>
          <text x="335" y="164" text-anchor="middle" font-size="11.5" fill="#475569">全局异常 / 健康检查</text>
          <rect x="278" y="186" width="114" height="36" rx="6" fill="#f1f5f9" stroke="#cbd5e1" />
          <text x="335" y="209" text-anchor="middle" font-size="11.5" font-weight="600" fill="#334155">common 公共模块</text>

          <!-- 业务模块层 -->
          <rect x="460" y="20" width="230" height="270" rx="10" fill="#f8fafc" stroke="#cbd5e1" />
          <text x="575" y="46" text-anchor="middle" font-size="13" font-weight="700" fill="#334155">松耦合业务模块</text>
          <rect x="480" y="64" width="190" height="44" rx="8" fill="#ffffff" stroke="#fca5a5" />
          <text x="575" y="90" text-anchor="middle" font-size="12" font-weight="600" fill="#0f172a">user-service（成员 B）</text>
          <rect x="480" y="120" width="190" height="44" rx="8" fill="#ffffff" stroke="#fca5a5" />
          <text x="575" y="146" text-anchor="middle" font-size="12" font-weight="600" fill="#0f172a">order-service（成员 C）</text>
          <rect x="480" y="176" width="190" height="44" rx="8" fill="#ffffff" stroke="#fcd34d" />
          <text x="575" y="202" text-anchor="middle" font-size="12" font-weight="600" fill="#0f172a">store-service（成员 D）</text>
          <rect x="480" y="232" width="190" height="44" rx="8" fill="#ffffff" stroke="#6ee7b7" />
          <text x="575" y="258" text-anchor="middle" font-size="12" font-weight="600" fill="#0f172a">supplier-service（成员 E）</text>

          <!-- 基础设施与外部系统 -->
          <rect x="740" y="20" width="220" height="270" rx="10" fill="#f8fafc" stroke="#cbd5e1" />
          <text x="850" y="46" text-anchor="middle" font-size="13" font-weight="700" fill="#334155">数据源与外部集成</text>
          <rect x="760" y="64" width="180" height="44" rx="8" fill="#fff1f0" stroke="#f87171" />
          <text x="850" y="90" text-anchor="middle" font-size="12" font-weight="600" fill="#b91c1c">DS1: ecommerce_biz_db</text>
          <rect x="760" y="120" width="180" height="44" rx="8" fill="#ecfdf5" stroke="#34d399" />
          <text x="850" y="146" text-anchor="middle" font-size="12" font-weight="600" fill="#047857">DS2: inventory_db</text>
          <rect x="760" y="176" width="180" height="44" rx="8" fill="#fffbeb" stroke="#fbbf24" />
          <text x="850" y="202" text-anchor="middle" font-size="12" font-weight="600" fill="#92400e">RabbitMQ / SMTP Mail</text>
          <rect x="760" y="232" width="180" height="44" rx="8" fill="#f1f5f9" stroke="#94a3b8" />
          <text x="850" y="258" text-anchor="middle" font-size="12" font-weight="600" fill="#334155">EIS 与信用卡支付模拟</text>

          <!-- 连接线 -->
          <line x1="210" y1="156" x2="258" y2="156" stroke="#64748b" stroke-width="1.6" marker-end="url(#arrow)" />
          <line x1="410" y1="156" x2="458" y2="156" stroke="#64748b" stroke-width="1.6" marker-end="url(#arrow)" />
          <line x1="690" y1="86" x2="758" y2="86" stroke="#64748b" stroke-width="1.4" marker-end="url(#arrow)" />
          <line x1="690" y1="198" x2="758" y2="198" stroke="#64748b" stroke-width="1.4" marker-end="url(#arrow)" />
          <line x1="690" y1="254" x2="758" y2="142" stroke="#059669" stroke-width="1.4" stroke-dasharray="4,3" marker-end="url(#arrow)" />
          <line x1="690" y1="142" x2="758" y2="254" stroke="#64748b" stroke-width="1.4" stroke-dasharray="4,3" marker-end="url(#arrow)" />
        </svg>
      </div>
    </div>

    <!-- 2. 订单状态机 -->
    <div class="card">
      <div class="card-header">
        <div>
          <h2 class="card-title">2. 订单生命周期状态机（可点击节点查看详设要点）</h2>
          <p class="card-desc">覆盖正常履约、支付失败与商店拒绝两条异常分支，直接映射 UML 状态图</p>
        </div>
      </div>

      <div class="state-flow">
        <button
          v-for="st in STATE_TRANSITIONS"
          :key="st.status"
          class="state-node"
          :class="{ active: selectedStatus === st.status }"
          @click="selectedStatus = st.status"
        >
          <div class="mono small muted">{{ st.status }}</div>
          <div style="font-weight: 700; margin: 4px 0;">{{ st.label }}</div>
          <div class="small muted">{{ st.owner }}</div>
        </button>
      </div>

      <div
        class="card"
        style="margin-top: 14px; background: var(--surface-subtle); border-color: #fecaca; box-shadow: none;"
      >
        <div class="grid-3">
          <div>
            <div class="small muted">触发动作与所属模块</div>
            <div style="font-weight: 600; margin-top: 3px;">{{ activeTransition.trigger }}</div>
            <div class="mono small" style="color: var(--primary); margin-top: 2px;">{{ activeTransition.module }}</div>
          </div>
          <div>
            <div class="small muted">允许的下一状态</div>
            <div class="flex-row" style="flex-wrap: wrap; margin-top: 6px;">
              <span v-if="activeTransition.nextStatuses.length === 0" class="badge badge-neutral">终态</span>
              <span
                v-for="nx in activeTransition.nextStatuses"
                :key="nx"
                class="badge badge-primary mono"
              >
                {{ nx }}
              </span>
            </div>
          </div>
          <div>
            <div class="small muted">副作用 / 异步消息 / 审计</div>
            <div class="small" style="margin-top: 3px;">{{ activeTransition.sideEffect }}</div>
          </div>
        </div>
      </div>
    </div>

    <!-- 3. 双数据源与表结构草案 -->
    <div class="card">
      <div class="card-header">
        <div>
          <h2 class="card-title">3. 双数据源核心表结构草案（数据库设计）</h2>
          <p class="card-desc">满足题目“多个数据源”与“维护库存数据库”要求，已标注加密、脱敏及防超卖字段</p>
        </div>
      </div>

      <div class="grid-2">
        <div
          v-for="tbl in TABLE_SCHEMAS"
          :key="tbl.tableName"
          style="border: 1px solid var(--border); border-radius: 8px; padding: 14px;"
        >
          <div class="flex-between" style="margin-bottom: 6px; flex-wrap: wrap;">
            <strong class="mono" style="font-size: 13.5px;">{{ tbl.tableName }}</strong>
            <span
              class="badge"
              :class="tbl.dataSource.startsWith('DS2') ? 'badge-success' : 'badge-info'"
            >
              {{ tbl.dataSource }}
            </span>
          </div>
          <div class="small muted" style="margin-bottom: 10px;">
            {{ tbl.description }} · 归属：<code>{{ tbl.ownerModule }}</code>
          </div>
          <div class="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>字段</th>
                  <th>类型</th>
                  <th>约束</th>
                  <th>说明</th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="col in tbl.columns" :key="col.name">
                  <td class="mono small">{{ col.name }}</td>
                  <td class="mono small muted">{{ col.type }}</td>
                  <td class="small">{{ col.constraint }}</td>
                  <td class="small muted">{{ col.note }}</td>
                </tr>
              </tbody>
            </table>
          </div>
        </div>
      </div>
    </div>

    <!-- 4. API 接口契约表 -->
    <div class="card">
      <div class="card-header">
        <div>
          <h2 class="card-title">4. 前后端 API 接口契约表（可按模块筛选）</h2>
          <p class="card-desc">统一使用 <code>ApiResponse&lt;T&gt;</code> 包装响应，标注对应数据源与外部集成</p>
        </div>
        <select v-model="apiModuleFilter" class="select">
          <option value="all">全部模块（{{ API_CONTRACTS.length }}）</option>
          <option value="user-service">user-service</option>
          <option value="order-service">order-service</option>
          <option value="store-service">store-service</option>
          <option value="supplier-service">supplier-service</option>
          <option value="app">app</option>
        </select>
      </div>

      <div class="table-wrap">
        <table>
          <thead>
            <tr>
              <th>编号</th>
              <th>模块 / 负责人</th>
              <th>方法</th>
              <th>路径</th>
              <th>职责说明</th>
              <th>数据源 / 集成</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="api in filteredApis" :key="api.id">
              <td class="mono small">{{ api.id }}</td>
              <td>
                <div class="mono small">{{ api.module }}</div>
                <div class="small muted">{{ api.owner }}</div>
              </td>
              <td><span class="badge mono" :class="methodTone[api.method]">{{ api.method }}</span></td>
              <td class="mono small">{{ api.path }}</td>
              <td class="small">{{ api.summary }}</td>
              <td class="small muted">{{ api.dataSource }} / {{ api.integration }}</td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>

    <!-- 5. 设计模式与算法比对 -->
    <div class="grid-2">
      <div class="card">
        <div class="card-header">
          <div>
            <h2 class="card-title">5. 系统设计模式应用清单</h2>
            <p class="card-desc">对应考核要求“运用系统设计模式进行架构设计”</p>
          </div>
        </div>
        <div class="stack" style="gap: 10px;">
          <div
            v-for="item in DESIGN_PATTERNS"
            :key="item.pattern"
            style="border: 1px solid var(--border); border-radius: 8px; padding: 12px;"
          >
            <div style="font-weight: 700; font-size: 13.5px;">{{ item.pattern }}</div>
            <div class="small" style="color: var(--primary); margin: 2px 0;">落点：{{ item.location }}</div>
            <div class="small muted">{{ item.purpose }}</div>
          </div>
        </div>
      </div>

      <div class="card">
        <div class="card-header">
          <div>
            <h2 class="card-title">6. 核心算法/策略研究与比对</h2>
            <p class="card-desc">对应附件3要求“对将要采用的算法进行研究和比对并说明选型”</p>
          </div>
        </div>
        <div class="stack" style="gap: 10px;">
          <div
            v-for="alg in ALGORITHM_COMPARISONS"
            :key="alg.problem"
            style="border: 1px solid var(--border); border-radius: 8px; padding: 12px;"
          >
            <div style="font-weight: 700; font-size: 13.5px;">{{ alg.problem }}</div>
            <div class="small muted" style="margin: 3px 0;">候选：{{ alg.candidates }}</div>
            <div class="small" style="color: var(--success); font-weight: 600;">选定：{{ alg.chosen }}</div>
            <div class="small muted" style="margin-top: 2px;">依据：{{ alg.reason }}</div>
          </div>
        </div>
      </div>
    </div>

    <!-- 7. 安全、合规与非技术因素 -->
    <div class="card">
      <div class="card-header">
        <div>
          <h2 class="card-title">7. 安全、法律合规与非技术因素检查点</h2>
          <p class="card-desc">便于概要设计、详细设计及附件8 实验报告统一引用</p>
        </div>
      </div>
      <div class="grid-3">
        <div
          v-for="cp in SECURITY_CHECKPOINTS"
          :key="cp.category"
          style="background: var(--surface-subtle); border: 1px solid var(--border); border-radius: 8px; padding: 12px;"
        >
          <span class="badge badge-neutral" style="margin-bottom: 6px;">{{ cp.category }}</span>
          <div class="small" style="color: var(--text-secondary);">{{ cp.item }}</div>
        </div>
      </div>
    </div>
  </section>
</template>
