# 电子商务网站建设（课程设计）

基于 **Java 17 + Spring Boot 3（Maven 多模块）** 与 **Vue 3 + TypeScript（Vite）** 构建的松耦合电子商务系统，结合 **MySQL 8.0（关系型）+ Redis（非关系型）** 存储、EIS（企业信息系统）交互及 GitHub Actions 自动化 CI。

## 项目目录结构

| 目录 | 职责说明 |
| :--- | :--- |
| `backend/app`、`backend/common` | 整体松耦合架构、双数据源与 EIS 契约、启动聚合、公共组件 |
| `backend/user-service` | 注册/登录/忘记密码/个人信息、查询货物、购物车、历史购物记录 |
| `backend/order-service` | 提交订单、信用卡支付（模拟与脱敏）、订单消息发送 |
| `backend/store-service` | 接受/处理订单消息、手工接受/拒绝、E-mail 通知、发订单给供应商、销售统计 |
| `backend/supplier-service` | 接受订单、派送货物、Web 库存管理、维护库存数据库 |
| `frontend/` | Vue 3 + TypeScript 前端工程 |
| `.github/` | GitHub Actions 工作流与 PR 模板 |

## 本地运行与构建

### 后端（JDK 17 + Maven 3.9+）
```bash
cd backend
mvn -B verify
mvn -pl app spring-boot:run
```
健康检查接口：`GET http://localhost:8080/api/health`

### 前端（Node.js LTS）
```bash
cd frontend
npm install
npm run dev
# 类型检查与打包
npm run type-check
npm run build
```
启动后默认进入**统一登录页面**，选择对应身份（用户端 / 货物商店 / 供应商）登录后进入该端业务视图（也可直接点击查看设计蓝图）：
- **统一登录**：选择身份后预填演示账号，退出后切换身份仍保留演示订单与库存状态，方便端到端闭环演示
- **用户端**：商品查询与排序、购物车、信用卡支付（脱敏 + 模拟失败分支）、历史订单轨迹、注册/登录/找回密码/个人信息
- **货物商店**：订单消息队列、手工接受/拒绝、E-mail 通知日志、发订单给供应商、按品类销售统计
- **供应商**：接受订单并扣减库存（DS2）、派送货物、基于 Web 的库存管理与审计流水
- **设计蓝图（概要 / 详设）**：松耦合架构图、可交互 8 态订单状态机、双数据源表结构草案、API 契约表、设计模式、算法比对与安全合规检查点（顶部支持一键「隐藏设计标注」方便截图）

## 数据库与 Flyway 迁移注意事项

后端当前采用 **MySQL 8.0（关系型主库）+ Redis（非关系型缓存与临时凭证库）** 双层存储，默认连接均通过环境变量配置（勿将真实密码提交到 Git）：

### 1. MySQL 8.0 与 Flyway 迁移

| 环境变量 | 默认值 | 说明 |
| :--- | :--- | :--- |
| `DB_HOST` | `127.0.0.1` | MySQL 主机地址 |
| `DB_PORT` | `3306` | MySQL 端口 |
| `DB_NAME` | `ecommerce_biz_db` | 数据库名 |
| `DB_USER` | `ecommerce` | 数据库用户名 |
| `DB_PASS` | （空） | 数据库密码 |
| `FLYWAY_ENABLED` | `true` | 是否在启动时执行 Flyway 迁移 |

迁移脚本统一存放于 `backend/app/src/main/resources/db/migration/`：
- `V1__init_schema.sql`：基础 7 张核心业务表（用户、SKU 库存、库存流水、订单、订单明细、支付流水、邮件日志）
- `V2__add_cart_and_address.sql`：购物车、购物车明细、合并幂等记录、多收货地址簿、商品评价共 5 张表（合计 **12 张 InnoDB 表**）
- `V3__enhance_goods_catalog.sql`：为 `t_inventory_sku` 扩展 `shelf_status`、`listed_at`、`image_url`、`specification`、`description`、`supplier_name` 展示与上下架字段

样例商品数据（39 条中文商品：24 条居家/日用来自 `linlinjava/litemall` + 15 条数码/家电来自 `macrozheng/mall`，图片均已本地化至 `frontend/public/product-images/`）：
```bash
mysql -h 127.0.0.1 -u ecommerce -p ecommerce_biz_db < backend/app/src/main/resources/db/seed/seed_chinese_products.sql
```

协作开发时请遵守以下规则：

1. **新增版本而非改动旧文件**：每次变更表结构（建表、加字段、改索引等），必须在上述目录新建递增版本的脚本，命名格式为 `V<版本号>__<英文描述>.sql`（注意版本号后是**双下划线** `__`），例如 `V3__add_purchase_order.sql`。
2. **严禁修改已执行过的迁移脚本**：如 `V1`、`V2` 已经在线上或共享库执行过，不要再编辑或删除它，否则 Flyway 的 `checksum` 校验会失败并导致后端启动报错。
3. **自动部署与自动迁移**：代码推送到 `main` 分支后，服务器会每 2 分钟自动检测变更；若 `backend/` 有改动，会自动编译、重启服务并触发 Flyway 执行新增迁移（启动健康检查失败会自动回滚上一版本 JAR）。
4. **CI 测试兼容性**：GitHub Actions 环境默认不启动 MySQL 或 Redis；新增单元测试时请使用 Mock（如 `@WebMvcTest`）、H2 内存库或独立测试配置关闭 Flyway 与 Redis（`FLYWAY_ENABLED=false` / `REDIS_ENABLED=false`），避免 CI 失败。

### 2. Redis 非关系型数据库与数据分层

| 环境变量 | 默认值 | 说明 |
| :--- | :--- | :--- |
| `REDIS_HOST` | `127.0.0.1` | Redis 主机地址 |
| `REDIS_PORT` | `6379` | Redis 端口 |
| `REDIS_PASSWORD` | （空） | Redis 访问密码 |
| `REDIS_DATABASE` | `0` | Redis 逻辑库编号 |
| `REDIS_TIMEOUT` | `3s` | 连接/读写超时 |
| `REDIS_ENABLED` | `true` | 是否启用 Redis（关闭时临时凭证退回单进程内存，仅供单测/离线开发） |

统一键命名空间与 TTL 契约定义在 `backend/common` 的 `RedisConstants`（统一前缀 `ecommerce:`）：

| 数据类型 | 存储介质 | Redis Key 前缀 / TTL | 说明 |
| :--- | :--- | :--- | :--- |
| 图形验证码 | **Redis** | `ecommerce:auth:captcha:` / `2m` | 一次性 `GETDEL` 核销，不存 Session |
| 邮箱验证码 / 频控 / 错误计数 | **Redis** | `ecommerce:auth:email-code:*` / `10m`（频控 `60s`） | 最多错 5 次失效，重启不丢失 |
| 密码重置令牌 / 频控 | **Redis** | `ecommerce:auth:password-reset:*` / `10m`（频控 `60s`） | 一次性 `GETDEL` 核销 |
| 登录失败计数与账户锁定 | **Redis** | `ecommerce:auth:login-fail:`、`login-lock:` / `15m` | 连续失败 5 次锁定 15 分钟 |
| 热点商品缓存 / MQ 幂等去重 / 会话（预留） | **Redis** | `ecommerce:goods:detail:`（`5m`）、`mq:dedup:`（`7d`）、`auth:session:`（`30m`） | 供各模块后续接入复用 |
| 用户、地址、购物车、订单、支付、评价、库存、邮件日志 | **MySQL 8.0** | — | 持久化事务数据，由 Flyway 版本化管理 |

> **迁移说明**：原 `user-service` 中暂存于单进程内存的图形验证码、邮箱验证码、密码重置令牌及登录失败锁定计数，已迁移至 **Redis** 托管（支持多实例共享与重启保留）；原计划在 MySQL `V5` 中新建的「验证码/重置令牌表、消息幂等去重表」亦统一改由 Redis（带 TTL）承担。

## GitHub Actions

仓库已配置两条独立 CI 工作流（仅在对应目录变更或手动触发时运行）：
- **Backend CI**（`.github/workflows/backend-ci.yml`）：JDK 17 + `mvn -B verify`
- **Frontend CI**（`.github/workflows/frontend-ci.yml`）：Node.js + `npm ci` + `npm run type-check` + `npm run build`

## AI 导购助手（Responses / Chat Completions 兼容接口）

右下角 AI 导购助手通过后端 `POST /api/assistant/chat` 代理调用大模型接口（自动兼容火山方舟 `/api/v3/responses` 与 OpenAI 兼容 `/chat/completions`；API Key 仅保存在服务端环境变量，不暴露给前端）：

| 环境变量 | 默认值 | 说明 |
| :--- | :--- | :--- |
| `AI_API_KEY` | （空） | 接口 API Key；未配置时自动降级为本地商品库推荐 |
| `AI_BASE_URL` | `https://ark.cn-beijing.volces.com/api/v3/responses` | 接口地址（以 `/responses` 结尾时走 Responses API，否则走 `/chat/completions`） |
| `AI_MODEL` | `deepseek-v4-1-flash-economy-261214` | 模型名称 |
| `AI_ENABLE_THINKING` | `false` | Chat Completions 模式下是否开启思考模式 |
| `AI_MAX_TOKENS` | `1024` | 单次最大输出 Token |
| `AI_TEMPERATURE` | `0.5` | 生成温度 |
| `AI_TIMEOUT_SECONDS` | `30` | 请求超时秒数 |
