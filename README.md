# 电子商务网站建设（课程设计）

基于 **Java 17 + Spring Boot 3（Maven 多模块）** 与 **Vue 3 + TypeScript（Vite）** 构建的松耦合电子商务系统，支持多数据源、EIS（企业信息系统）交互及 GitHub Actions 自动化 CI。

## 目录与 5 人分工映射

| 目录 | 负责人 | 职责说明 |
| :--- | :--- | :--- |
| `backend/app`、`backend/common`、`.github/` | 成员 A（组长） | 整体松耦合架构、双数据源与 EIS 契约、启动聚合、GitHub Actions |
| `backend/user-service` | 成员 B | 注册/登录/忘记密码/个人信息、查询货物、购物车、历史购物记录 |
| `backend/order-service` | 成员 C | 提交订单、信用卡支付（模拟与脱敏）、订单消息发送 |
| `backend/store-service` | 成员 D | 接受/处理订单消息、手工接受/拒绝、E-mail 通知、发订单给供应商、销售统计 |
| `backend/supplier-service` | 成员 E | 接受订单、派送货物、Web 库存管理、维护库存数据库、自动化测试 |
| `frontend/` | 各成员按模块协作 | Vue 3 + TypeScript 前端工程 |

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

## GitHub Actions

仓库已配置两条独立 CI 工作流（仅在对应目录变更或手动触发时运行）：
- **Backend CI**（`.github/workflows/backend-ci.yml`）：JDK 17 + `mvn -B verify`
- **Frontend CI**（`.github/workflows/frontend-ci.yml`）：Node.js + `npm ci` + `npm run type-check` + `npm run build`

## 关联并推送到 GitHub 远程仓库

1. 在 GitHub 上新建一个空仓库（不要勾选 README / .gitignore）。
2. 在本目录执行：
   ```bash
   git remote add origin https://github.com/<你的用户名>/<仓库名>.git
   git push -u origin main
   ```
3. 推送后进入仓库的 **Actions** 页面即可查看自动运行的 Backend CI 和 Frontend CI。
