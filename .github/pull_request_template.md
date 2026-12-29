## 变更说明
- 

## 关联模块
- [ ] `backend/common`（公共组件）
- [ ] `backend/app`（成员 A：架构 / 双数据源 / EIS / CI）
- [ ] `backend/user-service`（成员 B：用户端）
- [ ] `backend/order-service`（成员 C：订单与支付）
- [ ] `backend/store-service`（成员 D：货物商店）
- [ ] `backend/supplier-service`（成员 E：供应商与库存）
- [ ] `frontend`（前端页面）
- [ ] `.github`（CI/CD 与协作配置）

## 自查清单
- [ ] 本地已通过构建与单元测试（后端 `mvn verify` / 前端 `npm run type-check && npm run build`）
- [ ] 未提交敏感信息（真实密钥、数据库密码、真实信用卡号等）
- [ ] 代码符合模块边界与接口契约，不影响其他成员模块
