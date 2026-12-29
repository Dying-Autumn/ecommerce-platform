# 电子商务网站建设（课程设计）

基于 **Java 17 + Spring Boot 3（Maven 多模块）** 与 **Vue 3 + TypeScript（Vite）** 构建的松耦合电子商务系统，支持多数据源、EIS（企业信息系统）交互及 GitHub Actions 自动化 CI。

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

后端当前已接入单数据源 **MySQL 8.0** 与 **Flyway**（应用启动时自动执行 SQL 迁移），默认数据库连接通过环境变量配置（勿将真实密码提交到 Git）：

| 环境变量 | 默认值 | 说明 |
| :--- | :--- | :--- |
| `DB_HOST` | `127.0.0.1` | MySQL 主机地址 |
| `DB_PORT` | `3306` | MySQL 端口 |
| `DB_NAME` | `ecommerce_biz_db` | 数据库名 |
| `DB_USER` | `ecommerce` | 数据库用户名 |
| `DB_PASS` | （空） | 数据库密码 |
| `FLYWAY_ENABLED` | `true` | 是否在启动时执行 Flyway 迁移 |

迁移脚本存放于 `backend/app/src/main/resources/db/migration/`（当前已包含 `V1__init_schema.sql`）。协作开发时请遵守以下规则：

1. **新增版本而非改动旧文件**：每次变更表结构（建表、加字段、改索引等），必须在上述目录新建递增版本的脚本，命名格式为 `V<版本号>__<英文描述>.sql`（注意版本号后是**双下划线** `__`），例如 `V2__add_user_avatar.sql`。
2. **严禁修改已执行过的迁移脚本**：如 `V1__init_schema.sql` 已经在线上或共享库执行过，不要再编辑或删除它，否则 Flyway 的 `checksum` 校验会失败并导致后端启动报错。
3. **自动部署与自动迁移**：代码推送到 `main` 分支后，服务器会每 2 分钟自动检测变更；若 `backend/` 有改动，会自动编译、重启服务并触发 Flyway 执行新增迁移（启动健康检查失败会自动回滚上一版本 JAR）。
4. **CI 测试兼容性**：GitHub Actions 环境默认不启动 MySQL；新增单元测试时请使用 Mock（如 `@WebMvcTest`）或独立测试配置关闭 Flyway，避免 CI 失败。

## GitHub Actions

仓库已配置两条独立 CI 工作流（仅在对应目录变更或手动触发时运行）：
- **Backend CI**（`.github/workflows/backend-ci.yml`）：JDK 17 + `mvn -B verify`
- **Frontend CI**（`.github/workflows/frontend-ci.yml`）：Node.js + `npm ci` + `npm run type-check` + `npm run build`
