# 校服商城管理端

Vue 2.7 + Element UI + Vite，接口遵循 `../docs/API_CONTRACT.md`。本应用不在浏览器中生成交易、营业额或商品假数据，所有数据来自后端 API。

```powershell
npm install
npm run dev
```

访问 `http://127.0.0.1:5173/admin/`。开发服务将 `/api` 和 `/uploads` 代理到 `http://127.0.0.1:8088`。登录凭据由项目启动配置提供；页面不自动登录、不保存密码。

```powershell
npm run build
```

产物在 `dist/`，资源路径以 `/admin/` 开头；同源部署时将该目录映射为 `/admin/**`，并保留后端 `/api/**` 与 `/uploads/**`。

管理流程为学校列表 → 该校全部校服 → 编辑资料 / 尺码与库存。新增校服先保存草稿，再进入规格页；规格、价格及三种手工库存状态需要显式保存。经营统计从后端支付和退款事件读取；`MOCK` 始终明确显示为模拟模式。
