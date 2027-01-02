# 任务分工与协作契约

本文档依据《附件1 电子商务网站需求规格说明书》及当前仓库进度整理，用于多模块并行开发分工与接口对齐。

当前已完成基础底座：Spring Boot 3.3.5 多模块工程、`/api/health` 健康检查、MySQL 8.0 + Flyway `V1` / `V2`（12 张 InnoDB 表）、Redis 非关系型数据库接入（临时凭证/验证码/锁定计数已迁至 Redis）、RabbitMQ 环境、Vue 3 前端交互原型、GitHub Actions CI 与自动部署。

---

## 一、已锁定的公共契约（`backend/common`）

各业务模块开发时统一复用以下类，**禁止在各模块中重复定义字符串常量或平行枚举**：

### 1. 状态枚举（`com.ecommerce.common.status`）
- `OrderStatus`：订单 12 态主状态机（`CREATED`、`PAYMENT_FAILED`、`PAYMENT_PENDING`、`PAID`、`CANCELLED`、`STORE_ACCEPTED`、`STORE_REJECTED`、`REFUNDED`、`SENT_TO_SUPPLIER`、`SUPPLIER_ACCEPTED`、`DELIVERED`、`COMPLETED`），内置 `canTransitionTo()` / `assertCanTransitionTo()` 校验。
- `PaymentStatus`：`UNPAID`、`PENDING`、`SUCCESS`、`FAILED`、`REFUNDED`。
- `PurchaseOrderStatus`：`PENDING`、`ACCEPTED`、`PARTIAL_ACCEPTED`、`REJECTED`、`SHIPPED`、`COMPLETED`，内置流转校验。
- `ProductShelfStatus`：`DRAFT`、`ON_SHELF`、`OFF_SHELF`。
- `EmailSendStatus`：`PENDING`、`SENT`、`RETRY`、`FAILED`。

### 2. 权限模型（`com.ecommerce.common.auth`）
- `UserRole`：`CUSTOMER`、`ORDER_PROCESSOR`、`SALES_ANALYST`、`STORE_ADMIN`、`SUPPLIER`。商店 3 类子角色严格按最小权限原则隔离菜单与接口。
- `Permission`：覆盖客户端、订单处理员、销售统计员、商店管理员、供应商的全部细粒度权限点。
- `AuthPrincipal`：统一登录主体记录，内置 `hasPermission()`、`requirePermission()`、`canAccessUserData()`、`canAccessSupplierData()`；当角色为 `SUPPLIER` 时强制要求 `supplierId > 0`。

### 3. 消息结构（`com.ecommerce.common.mq`）
- `MqConstants`：统一交换机（`ecommerce.events.topic` / `ecommerce.dlx.topic`）、队列名、路由键、契约版本 `SCHEMA_VERSION = 1` 与邮件默认重试次数 `EMAIL_DEFAULT_MAX_RETRY = 3`。
- `MessageEnvelope<T>`：统一消息信封（`eventId`、`eventType`、`schemaVersion`、`occurredAt`、`producer`、`traceId`、`payload`），支持消费端幂等去重。
- 载荷定义：`OrderLineItem`、`OrderCreatedMessage`、`OrderStatusChangedMessage`、`PurchaseOrderDispatchedMessage`、`EmailNotificationMessage`、`InventoryAdjustedMessage`。消息体严禁携带明文卡号、CVV 或密码。

### 4. Redis 非关系型数据库契约（`com.ecommerce.common.redis`）
- `RedisConstants`：统一 `ecommerce:` 前缀、验证码/邮箱码/重置令牌/登录失败与锁定/会话/商品缓存/MQ 去重键命名及 TTL，禁止在各模块硬编码散落 Key 或漏设过期时间。

---

## 二、模块分工清单

> 优先级说明：**`[必做]`** 为主业务闭环必需功能；**`[完善]`** 为增强体验与文档全覆盖项。

### 分工 1：底座、鉴权与外部集成（`backend/app`、`backend/common`）
- `[必做]` **统一基础设施**：全局异常处理、参数校验（Validation）、关键操作审计日志
- `[必做]` **认证鉴权与权限拦截**：Session / JWT 认证、基于 `UserRole` / `Permission` / `AuthPrincipal` 的接口鉴权与数据隔离
- `[必做]` **接入 RabbitMQ**：引入 `spring-boot-starter-amqp`，按 `MqConstants` 声明交换机/队列/死信队列，通过环境变量读取连接配置并实现失败重试
- `[必做]` **外部系统适配器**：SMTP 邮件发送适配器（支持失败重试 3 次）、模拟银行支付网关适配器、EIS 同步适配器
- `[必做]` **前端接口层对接**：封装统一 `/api/*` 请求客户端（Token、错误提示、加载态），逐步替换 `mockStore.ts`
- `[完善]` **双数据源拆分**：如需物理隔离库存库，可将 `t_inventory_*` 拆至独立 `inventory_db` 并配置双 Flyway Bean
- `[完善]` **使用与维护文档**：补充系统使用说明、维护说明及测试报告

### 分工 2：用户子系统（`backend/user-service` + `LoginView.vue` / `CustomerView.vue`）
- `[必做]` **账户功能**：注册（用户名/邮箱查重、BCrypt 加密、邮箱验证）、登录、登出、忘记密码（一次性重置令牌/链接）
- `[必做]` **个人信息管理**：查看/修改个人资料、修改登录密码（校验原密码）
- `[必做]` **游客免登录入口**：允许未登录用户直接浏览商品和加入购物车，仅在下单、支付、查询历史订单时要求登录
- `[必做]` **货物查询**：按关键字、分类、价格区间查询，支持按上架时间/价格/销量排序及售罄/下架标记
- `[必做]` **购物车管理**：未登录本地暂存、登录后合并至账户，增删改数量（上限校验可用库存）、清空二次确认、金额计算
- `[必做]` **历史购物记录**：按时间倒序列表、订单详情与状态轨迹
- `[完善]` **商品详情页**：图片、规格、描述、供应商、用户评价
- `[完善]` **收货地址簿**：多地址增删改、设默认地址、配送范围校验
- `[完善]` **安全增强**：验证码校验、登录连续失败 5 次锁定 15 分钟、会话超时自动退出
- `[完善]` **订单后操作**：按状态/时间筛选订单、确认收货、商品评价、再次购买

### 分工 3：订单与信用卡支付子系统（`backend/order-service` + 结算弹窗）
- `[必做]` **提交订单**：幂等键 `idempotency_key` 防重提交、库存校验与临时锁定库存、生成订单（状态 `CREATED`）
- `[必做]` **信用卡支付**：卡号/有效期/CVV 格式校验、调支付网关适配器完成模拟授权扣款、**卡号脱敏（仅留后 4 位）且严禁落库 CVV**、写入 `t_payment_record`
- `[必做]` **支付状态流转**：支付成功更新为 `PAID` → 发布 `OrderCreatedMessage` → 同步 EIS；支付失败更新为 `PAYMENT_FAILED` 并支持换卡重付
- `[必做]` **异常与取消**：网关超时置为 `PAYMENT_PENDING` 并支持查询状态；客户主动取消订单置为 `CANCELLED` 并释放锁定库存
- `[完善]` **超时自动取消**：定时任务或延迟队列处理 30 分钟未支付订单，自动取消并释放锁定库存
- `[完善]` **退款处理**：商店拒绝订单后调用支付网关模拟退款，记录退款流水并将状态置为 `REFUNDED`
- `[完善]` **发票选项**：结算时选择发票开具方式

### 分工 4：货物商店子系统（`backend/store-service` + `StoreView.vue`）
- `[必做]` **订单消息消费**：监听 `QUEUE_ORDER_CREATED`，展示待处理队列与订单详情（`PAYMENT_PENDING` 状态禁止接单）
- `[必做]` **手工接受/拒绝订单**：记录处理人/处理时间；拒绝必填原因、释放锁定库存、触发退款
- `[必做]` **客户 E-mail 通知**：订单接受/拒绝/发货等事件按模板发信并写入 `t_email_log`，失败重试 3 次，无邮箱给出提示
- `[必做]` **向供应商发单**：按商品所属供应商拆分为采购单并发布 `PurchaseOrderDispatchedMessage`，跟踪接单状态
- `[必做]` **货物信息维护**：在商店端补齐新增/修改/上架/下架货物（名称、类别、价格、规格、图片、描述、预警值、所属供应商；未关联供应商禁止上架）
- `[必做]` **销售统计**：订单数、销量、销售额、客单价统计接口及图表（按时间段、品类、商品、供应商）
- `[完善]` **商店子角色菜单隔离**：按 `ORDER_PROCESSOR`、`SALES_ANALYST`、`STORE_ADMIN` 动态展示菜单
- `[完善]` **报表增强**：按地区维度统计、导出 Excel / 打印、保存上次统计条件
- `[完善]` **邮件与规则增强**：发信前预览编辑正文、自动接单规则配置

### 分工 5：供应商子系统与自动化测试（`backend/supplier-service` + `SupplierView.vue`）
- `[必做]` **采购单接收**：仅查询本供应商的采购单，支持接单生成出库任务并回传结果给商店
- `[必做]` **派送货物**：登记物流公司、运单号、预计送达时间，状态流转至 `DELIVERED`，同步商店并通知客户
- `[必做]` **Web 库存查询与出入库**：库存列表与名称查询、入库登记（正整数校验）、发货自动扣减与手工出库确认、低库存预警、写 `t_inventory_log`
- `[必做]` **并发防超卖**：基于 `t_inventory_sku.version` 实现乐观锁更新（校验 `available_stock >= 0`）
- `[必做]` **库存数据库维护**：新增/编辑/删除 SKU（防重名、有未完成订单禁止删除、记录操作日志）
- `[必做]` **核心自动化测试**：覆盖订单状态机、乐观锁防超卖、信用卡脱敏、权限与数据隔离的单测/集成测试
- `[完善]` **接单异常分支**：支持库存不足时部分接单（`PARTIAL_ACCEPTED`）与拒单（`REJECTED`，退回商店改派）
- `[完善]` **库存精细字段**：区分实际库存、锁定量、可用量，并增加存放位置字段
- `[完善]` **物流增强**：分批发货、送达 7 天未确认自动流转至 `COMPLETED`

---

## 三、协作规范

### 1. Flyway 迁移版本号预留（避免冲突）
迁移脚本统一放在 `backend/app/src/main/resources/db/migration/`。**严禁修改已执行过的迁移脚本**；新增表或字段前先在团队内认领版本号：

| 版本号 | 预留用途 | 负责分工 |
| :--- | :--- | :--- |
| `V1__init_schema.sql` | 基础 7 张核心表（已合并） | 分工 1 |
| `V2__add_cart_and_address.sql` | 购物车表、多收货地址表、评价表（已合并） | 分工 2 |
| `V3__enhance_goods_catalog.sql` | `t_inventory_sku` 上下架状态、上架时间、主图、规格、描述、供应商名（已合并） | 分工 4 / 分工 5 |
| `V4__add_purchase_order.sql` | 采购单主表/明细表、退款记录、发票字段 | 分工 3 / 分工 4 |
| `V5__enhance_inventory_and_audit.sql` | 库存锁定量与存放位置、持久化操作审计日志表（临时凭证与 MQ 去重已迁至 Redis） | 分工 1 / 分工 5 |

### 2. 分支与提交流程
- 从 `main` 拉取特性分支（如 `feat/user-auth`、`feat/order-pay`、`feat/store-goods`、`feat/supplier-inventory`），通过 PR 合并回 `main`。
- 合并前确认 `Backend CI` 与 `Frontend CI` 均通过；合并至 `main` 后服务器会自动构建并部署更新。
- 涉及真实密码、邮箱授权码或第三方密钥的配置仅通过环境变量注入，禁止提交到仓库。
