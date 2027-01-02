import type { Product } from '../../types/domain'

export interface AssistantMessage {
  id: string
  role: 'assistant' | 'user'
  text: string
  createdAt: string
  recommendations?: Product[]
}

export interface AssistantReply {
  text: string
  recommendations: Product[]
}

// 默认采用 sessionStorage：同一标签页刷新保留对话，关闭标签页后自动重置为欢迎语
const STORAGE_KEY = 'ecommerce.ai_assistant.messages.v1'

export const QUICK_PROMPTS = [
  '推荐热销商品',
  '500元以内好物',
  '办公硬件推荐',
  '适合写代码的装备',
]

function timeLabel(): string {
  const d = new Date()
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${pad(d.getHours())}:${pad(d.getMinutes())}`
}

function makeId(): string {
  return `msg-${Date.now()}-${Math.random().toString(36).slice(2, 7)}`
}

export function createWelcomeMessage(): AssistantMessage {
  return {
    id: makeId(),
    role: 'assistant',
    text: '你好！我是某东 AI 导购助手。告诉我你的预算、品类或使用场景（例如「500 元以内」「办公硬件」「热销推荐」），我来帮你从当前商品库里挑选合适的商品。',
    createdAt: timeLabel(),
  }
}

export function loadAssistantMessages(): AssistantMessage[] {
  try {
    const raw = window.sessionStorage.getItem(STORAGE_KEY)
    if (!raw) return [createWelcomeMessage()]
    const parsed = JSON.parse(raw)
    if (!Array.isArray(parsed) || parsed.length === 0) return [createWelcomeMessage()]
    return parsed
  } catch {
    return [createWelcomeMessage()]
  }
}

export function saveAssistantMessages(messages: AssistantMessage[]): void {
  try {
    // 只保留最近 50 条，避免存储膨胀
    window.sessionStorage.setItem(STORAGE_KEY, JSON.stringify(messages.slice(-50)))
  } catch {
    // 隐私模式或配额不足时静默降级为内存态
  }
}

export function clearAssistantMessages(): AssistantMessage[] {
  try {
    window.sessionStorage.removeItem(STORAGE_KEY)
  } catch {
    // ignore
  }
  return [createWelcomeMessage()]
}

export function createUserMessage(text: string): AssistantMessage {
  return {
    id: makeId(),
    role: 'user',
    text: text.trim(),
    createdAt: timeLabel(),
  }
}

export function createAssistantMessage(reply: AssistantReply): AssistantMessage {
  return {
    id: makeId(),
    role: 'assistant',
    text: reply.text,
    createdAt: timeLabel(),
    recommendations: reply.recommendations.length > 0 ? reply.recommendations : undefined,
  }
}

const SCENARIO_KEYWORDS: { terms: string[]; match: (p: Product) => boolean; label: string }[] = [
  {
    terms: ['写代码', '编程', '开发', '研发', '程序员', '软件'],
    match: (p) => /开发|键盘|显示器|扩展坞|架构|软件/.test(`${p.name} ${p.description} ${p.category}`),
    label: '开发编程场景',
  },
  {
    terms: ['办公', '上班', '电脑', '笔记本', '显示器', '屏幕', '硬件'],
    match: (p) => p.category === '办公硬件' || /笔记本|显示器|键盘|扩展坞/.test(p.name),
    label: '办公硬件',
  },
  {
    terms: ['外设', '配件', '键盘', '静音', '拓展坞', '扩展坞', '接口', 'usb'],
    match: (p) => p.category === '外设配件' || /键盘|扩展坞/.test(p.name),
    label: '外设配件',
  },
  {
    terms: ['网络', '路由', 'wifi', 'wi-fi', '组网', '网速', '宽带'],
    match: (p) => p.category === '网络设备' || /路由|wifi|网络/i.test(`${p.name} ${p.description}`),
    label: '网络设备',
  },
  {
    terms: ['图书', '看书', '书籍', '书', '学习', '架构', '教材', '阅读'],
    match: (p) => p.category === '技术图书' || /书|架构|实践/.test(p.name),
    label: '技术图书',
  },
]

function parseBudget(q: string): { min?: number; max?: number } {
  const range = q.match(/(\d+(?:\.\d+)?)\s*(?:元|块)?\s*(?:到|至|-|~)\s*(\d+(?:\.\d+)?)/)
  if (range) {
    const a = Number(range[1])
    const b = Number(range[2])
    if (!Number.isNaN(a) && !Number.isNaN(b)) {
      return { min: Math.min(a, b), max: Math.max(a, b) }
    }
  }
  const upper = q.match(/(\d+(?:\.\d+)?)\s*(?:元|块|rmb|¥)?\s*(?:以内|以下|之下|不超过|封顶)/)
  if (upper) return { max: Number(upper[1]) }

  const lower = q.match(/(?:大于|超过|高于|以上|不低于)\s*(\d+(?:\.\d+)?)/)
  if (lower) return { min: Number(lower[1]) }

  const prefixLower = q.match(/(\d+(?:\.\d+)?)\s*(?:元|块|rmb|¥)?\s*(?:以上|起)/)
  if (prefixLower) return { min: Number(prefixLower[1]) }

  const plainBudget = q.match(/预算\s*(\d+(?:\.\d+)?)/)
  if (plainBudget) return { max: Number(plainBudget[1]) }

  return {}
}

function buildLocalReply(rawQuery: string, catalog: Product[]): AssistantReply {
  const q = rawQuery.trim().toLowerCase()
  const available = catalog.filter((p) => p.stock > 0)

  if (/^(你好|您好|hi|hello|嗨|在吗|有人吗)[!！。？?~]*$/i.test(q)) {
    const top = [...available].sort((a, b) => b.salesCount - a.salesCount).slice(0, 2)
    return {
      text: '你好呀！你可以直接说预算（如「300 元以内」）、品类（如「外设配件」），或者点击下方快捷词。先给你看看目前最受欢迎的两款：',
      recommendations: top,
    }
  }

  if (/(谢谢|感谢|多谢|不错|很棒|给力)/.test(q)) {
    return {
      text: '不客气！如果还要对比价格、找特定场景装备或查看紧俏库存，随时再问我。',
      recommendations: [],
    }
  }

  if (/(你能干嘛|你会什么|怎么用|功能介绍|帮助)/.test(q)) {
    return {
      text: '我目前可以帮你：① 按预算筛选商品（如「500 元以内」「1000 到 2000」）；② 按品类或场景推荐（如「写代码」「办公」「网络」）；③ 查找热销、平价或低库存紧俏商品。后续也可以无缝接入真实大模型后端接口。',
      recommendations: [],
    }
  }

  if (available.length === 0) {
    return {
      text: '当前商品库暂时没有可售库存，请稍后再来看看。',
      recommendations: [],
    }
  }

  const reasons: string[] = []
  let pool = [...available]

  // 预算过滤
  const budget = parseBudget(q)
  if (budget.min !== undefined || budget.max !== undefined) {
    pool = pool.filter((p) => {
      if (budget.min !== undefined && p.price < budget.min) return false
      if (budget.max !== undefined && p.price > budget.max) return false
      return true
    })
    if (budget.min !== undefined && budget.max !== undefined) {
      reasons.push(`¥${budget.min}–¥${budget.max}`)
    } else if (budget.max !== undefined) {
      reasons.push(`¥${budget.max} 以内`)
    } else if (budget.min !== undefined) {
      reasons.push(`¥${budget.min} 以上`)
    }
  }

  // 低库存 / 紧俏 / 现货
  if (/(低库存|紧俏|快没货|库存少|预警)/.test(q)) {
    pool = pool.filter((p) => p.stock <= p.safetyStock)
    reasons.push('低库存紧俏')
  } else if (/(现货|库存充足|库存多)/.test(q)) {
    pool = pool.filter((p) => p.stock > p.safetyStock)
    reasons.push('库存充足')
  }

  // 场景/品类匹配
  const matchedScenarios = SCENARIO_KEYWORDS.filter((s) => s.terms.some((t) => q.includes(t)))
  if (matchedScenarios.length > 0) {
    const scenarioFiltered = pool.filter((p) => matchedScenarios.some((s) => s.match(p)))
    if (scenarioFiltered.length > 0) {
      pool = scenarioFiltered
      reasons.push(matchedScenarios.map((s) => s.label).join(' / '))
    } else if (reasons.length === 0) {
      reasons.push(matchedScenarios.map((s) => s.label).join(' / '))
      pool = []
    }
  } else {
    // 关键词直接匹配商品名/分类/描述/SKU/供应商
    const cleanTokens = q
      .replace(/推荐|买什么|想买|有没有|给我|帮我|一下|一些|什么|适合|最好|的|吗|呢|呀|啊|商品|好物|东西|货物/g, ' ')
      .split(/[\s,，。？?、!！]+/)
      .filter((t) => t.length >= 2 && !/^\d+(?:元|块)?$/.test(t) && !/以内|以下|以上|便宜|实惠|热销|热门|销量|最贵|高端|旗舰|平价|性价比|预算/.test(t))
    if (cleanTokens.length > 0) {
      const tokenMatches = pool.filter((p) => {
        const hay = `${p.name} ${p.category} ${p.description} ${p.sku} ${p.supplierName}`.toLowerCase()
        return cleanTokens.some((tok) => hay.includes(tok))
      })
      if (tokenMatches.length > 0) {
        pool = tokenMatches
        reasons.push(`关键词「${cleanTokens.join(' / ')}」`)
      }
    }
  }

  // 排序策略
  if (/(便宜|低价|实惠|平价|性价比|学生党|最划算)/.test(q)) {
    pool.sort((a, b) => a.price - b.price || b.salesCount - a.salesCount)
    reasons.push('按价格从低到高')
  } else if (/(高端|旗舰|贵一点|最好|顶配|高价)/.test(q)) {
    pool.sort((a, b) => b.price - a.price || b.salesCount - a.salesCount)
    reasons.push('按价格从高到低')
  } else {
    pool.sort((a, b) => b.salesCount - a.salesCount || a.price - b.price)
    if (/(热销|热门|销量|畅销|爆款|排行|受欢迎)/.test(q) || reasons.length === 0) {
      reasons.push('按销量优先')
    }
  }

  if (pool.length === 0) {
    const fallback = [...available].sort((a, b) => b.salesCount - a.salesCount).slice(0, 3)
    return {
      text: `暂时没有完全符合「${reasons.join('、') || rawQuery}」的商品，先给你推荐目前销量最高的 3 款参考：`,
      recommendations: fallback,
    }
  }

  const picked = pool.slice(0, 3)
  const label = reasons.length > 0 ? `根据「${reasons.join('、')}」` : '结合当前在售商品'
  return {
    text: `${label}，为你精选了 ${picked.length} 款商品：`,
    recommendations: picked,
  }
}

/**
 * 统一异步问答入口。当前为本地实时商品库智能推荐，
 * 后续接入后端大模型接口时，只需在此处切换为 fetch('/api/assistant/chat', ...)。
 */
export async function askAssistant(query: string, catalog: Product[]): Promise<AssistantReply> {
  await new Promise((resolve) => window.setTimeout(resolve, 260))
  return buildLocalReply(query, catalog)
}
