# 分工 2 顾客功能联调

## 启动前

本模块由已有的 Spring Boot app 扫描。顾客代码在 user-service 和前端的 components/customer、features/customer 中。统一登录页选择“游客浏览商品”或“顾客登录 / 注册 / 找回密码”。“进入原型演示”使用原来的模拟数据，与真实顾客会话隔离。商店、供应商和原型支付沿用原入口。

1. 按项目 README 配置 MySQL 并确认 V1 已执行。测试库要有商品，商品应由商店或库存模块提供。本模块不插入样例商品。
2. 分工 2 的购物车、地址簿和商品评价共五张表已合入共享 Flyway 迁移目录 [V2__add_cart_and_address.sql](../app/src/main/resources/db/migration/V2__add_cart_and_address.sql)，应用启动时由 Flyway 自动从 V1 升级至 V2（共 12 张 InnoDB 表）。
3. 通过环境变量配置 SPRING_MAIL_HOST、SPRING_MAIL_PORT、SPRING_MAIL_USERNAME、SPRING_MAIL_PASSWORD 及服务商要求的 TLS 设置。CUSTOMER_MAIL_FROM 可指定发件人，默认使用邮件用户名。未配置发件服务时发码会明确报错，不能跳过邮箱验证。不要提交密钥。建议在测试环境使用测试邮箱或本地收件服务。
4. 按项目 README 启动后端与 Vite。顾客页的请求同源访问 /api，开发时沿用现有代理。登录后进入个人中心可修改姓名、手机号、电子邮箱和密码，在收货地址簿中管理默认配送地址。改邮箱先验证新地址。

## 与其他分工的接口

- 分工 1　当前顾客会话使用服务端 HttpSession，凭证绑定账户的当前密码哈希，改密后旧会话失效。图形验证码、邮箱验证码、密码重置令牌及登录连续失败锁定计数在 `app.redis.enabled=true`（生产默认）时统一存储在 **Redis**（复用 `RedisConstants` 命名空间与 TTL，支持重启保留与多实例共享）；单测或离线未启用 Redis 时退回单进程内存。统一鉴权与邮件适配器就绪后继续在 CustomerAccounts、CustomerProofs 及前端 api.ts 对接，避免重复注册相同路由。未配置跨域访问。
- 分工 3　顾客页结算前重读购物车，核对版本、数量、价格和库存。通过 window 上的 customer:checkout 事件交接 detail.cartItemIds、detail.cartVersion 和 detail.addressId。接收方调用 preventDefault() 表示已接管，仍须按当前身份复核订单行与地址归属、配送范围、库存和金额。没有监听器时只提示未接入，不创建订单或清空购物车。订单明细读取 V1 快照。可提供 OrderTimeline Bean 返回指定用户、订单的真实事件。缺少事件时展示创建时间与最近更新，不能将更新时间解释成完整轨迹。
- 分工 4、5　GoodsCatalog 对 V1 按可见 SKU 查询，销量按已支付且没有取消、拒绝或退款的订单明细数量汇总。暂约定 V4 使用 shelf_status 和 listed_at。接入后不展示草稿，下架商品仅展示，按上架时间降序可用。字段缺失时页面提示限制，不用创建时间替代上架时间。查询采用 SQL 条件、排序白名单、SKU 次排序及 LIMIT/OFFSET 分页。组合索引需要表负责人结合执行计划决定。

## 请求约定

除公开商品查询外，顾客客户端附带 X-Customer-Request 值 1。已登录页面附带 X-Customer-Id 防止旧标签页误改新账户，服务器只用会话判定身份。响应使用公共 ApiResponse。下面的路径均省略 /api。

- GET /goods 支持 keyword、category、minPrice、maxPrice、sort、page、size。页码从 0 开始，sort 可选 default、priceAsc、priceDesc、sales、new。后端根据公共 ProductShelfStatus 和库存计算 onShelf、available，顾客页面不再自行匹配状态字符串。
- POST /auth/email-code 传 email。POST /auth/register 传 username、email、phone、password、code。POST /auth/login 传 username、password、captchaId、captcha，用户名字段也可填邮箱。POST /auth/logout 退出。
- POST /auth/forgot-password 传 email、captchaId、captcha。POST /auth/reset-password 传邮件中的 token 和 newPassword。GET /me 查询，PATCH /me 提交 fullName、phone、email、address，更换邮箱时补 code。PUT /me/password 传 oldPassword、newPassword。
- POST /cart/preview 传游客行数组，每行含 sku、quantity。新增或改数量时用查询参数 changedSku 标出变更行，后端按最新库存调整数量或拒绝不可售商品。GET /cart 读取账户购物车。POST /cart/items 传 sku、quantity、version，数量表示目标数。DELETE /cart/items/{sku} 删除，DELETE /cart/items 清空，两者均用查询参数 version。版本冲突返回 409，刷新后再操作。
- POST /cart/merge 传 mergeId（UUID）、items。批次按账户去重，同一批次超时后必须用相同标识和内容重试。重复请求不累加，内容冲突返回 409。缺货或下架会返回未加入提示。购物车不锁定库存。
- GET /me/orders 和 GET /me/orders/{orderNo} 分别读取本人订单与详情。非本人订单返回 404。

## 完善功能与联调边界

- GET /auth/captcha 返回 id 和 PNG 数据地址 src。登录、找回密码需在同一会话提交最新图片中的字符，2 分钟内一次有效。验证码通过后按账户 ID 累计连续密码错误，成功重置，第 5 次错误返回 423 并锁定 15 分钟。计数为单进程内存数据，重启会清空，多实例需由分工 1 接入共享计数。顾客会话在 30 分钟无身份校验请求后失效，GET /auth/remaining 查询剩余毫秒且不续期，公开浏览商品不续期。
- GET /goods/{sku}?page=0 返回商品与每页 10 条匿名已购评价。暂按 image_url、specification（或 specs）、description、supplier_name（或 supplier_id）读取分工 4、5 的字段。V1 缺少这些字段时显示缺省提示。商品详情和订单明细的评价状态依赖 V2 评价表。
- GET /me/addresses 返回 items 和可配送的 regions。POST 新增、PUT /me/addresses/{id} 修改，提交 recipient、phone、region、detail、postcode（可空）、primary。PUT /me/addresses/{id}/default 设默认，DELETE /me/addresses/{id} 删除。首个地址自动设为默认，删除默认后顺延至可配送地址，同一事务同步 t_user.default_address。当前按省级行政区校验，默认覆盖内地 31 个省级行政区，环境变量 CUSTOMER_DELIVERY_REGIONS 可用逗号分隔的全称覆盖。结算需先设置范围内的默认地址。
- GET /me/orders/statuses 提供公共状态选项。GET /me/orders 支持 status、from、to（下单日期，yyyy-MM-dd，含首尾两日）。POST /me/orders/{orderNo}/confirm 只接收本人的已发货订单。需分工 3 提供 OrderReceipt Bean 并原子校验状态、写入订单与轨迹，缺失时返回 503。测试环境的替身只在测试库中模拟流转。
- POST /me/orders/{orderNo}/reviews 提交 itemId、rating（1 至 5 整数）、content（1 至 1000 字），每个本人已完成订单明细只允许评价一次。POST /cart/repurchase/{orderNo} 提交 mergeId（UUID），重试使用相同值，按当前价格和库存合并本人的已完成订单商品，不会自动下单或支付。

## 本地验证

在 backend 运行 mvn -B -pl user-service -am test，或运行 mvn -B verify 验证全项目。CustomerFlowTest 仅使用 H2 内存库和测试收件器，并读取当前 V1 与本模块的建表草案。测试不会向真实邮箱发送邮件。

在 frontend 按锁文件安装依赖，运行 npm run type-check 与 npm run build。使用 Node 24 可运行 node --test src/features/customer/guestCart.test.mjs 检查浏览器存储逻辑。

## 独立 MySQL 8.0 验证

在项目根目录运行 `python backend/user-service/src/test/mysql8.py`。需要 Python 3、JDK 17、Maven，以及 PATH 中可用的 MySQL 8.0 的 mysqld、mysqladmin。该套件独立于日常 H2 测试，默认的 Maven verify 不启动 MySQL。

脚本用新临时目录和随机本机端口启动 MySQL，生成一次性凭据，测试结束后关闭并清理。每个用例使用全新的数据库，Flyway 依次加载现有 V1 和本模块 V2 草案，检查原数据保留、12 张 InnoDB 表、SKU 排序规则及重复迁移。无需填写任何现有数据库的地址、用户名或密码。

测试复用顾客接口用例，另验证 6 个并发合并批次、同版本竞争及回执写入失败后的事务回滚。回滚用例在临时表上创建故障触发器，预期日志中会出现一次数据访问异常，接口应返回 503。以 Maven 最终测试结果和数据库断言为准。测试收件器、模拟上下架字段和轨迹事件只在测试中启用。

## 必做范围核对

- 账户、资料与改密使用公共登录主体。资料操作检查 PROFILE_MANAGE_OWN，账户购物车检查 CART_MANAGE，历史订单检查 ORDER_READ_OWN。更换身份或角色后，旧请求不能继续读写。
- 游客可查询、加购、刷新恢复。结算和历史记录需要登录，清空需二次确认。顾客页只交接结算请求，订单创建和支付仍由分工 3 实现。
- 查询支持分类、关键词、价格范围和三种排序维度。上架时间和上下架标记依赖分工 4、5 的字段。历史记录支持本人订单倒序、详情、脱敏支付信息和按时间排列的事件，完整轨迹依赖分工 3 的数据。
- 共享迁移、统一鉴权及真实邮件投递仍按团队接口联调。不要把临时测试库的迁移成功视为共享数据库已升级。
