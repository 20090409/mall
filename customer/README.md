# 校服商城用户端

Vue 3 + uni-app，同一源码构建 H5 与微信小程序。页面沿用已确认的蓝白样式：首页宣传图；选择学校后进入左分类、右商品列表；四个底栏入口为首页、校服、购物车、我的。正常手机视口内部滚动，不缩放整页。

实际客户端是微信小程序。请按 [三端运行说明](../docs/START_HERE.md) 将 `dist/build/mp-weixin` 导入微信开发者工具。推荐从商城根目录执行 `powershell -File scripts/build-weixin.ps1`，它同时生成本机开发配置；H5网址用于电脑预览。

```powershell
npm ci
npm run dev:h5
npm run build:h5
npm run build:mp-weixin
```

H5 开发地址 `http://localhost:5174/shop/`，代理 `/api` 和 `/uploads` 到后端 8088。H5 产物为 `dist/build/h5`，部署时复制其内容到后端 `static/shop/`。微信产物为 `dist/build/mp-weixin`，可导入微信开发者工具。本机通过忽略的 `config/weixin.local.json` 复用原苍穹项目现有AppID，已通过微信模拟器真实Java/MySQL业务联调；`src/manifest.json` 不写入本机账号配置。没有接入真实微信身份、商户收付款，**未完成微信真机授权或真实支付验收**。

微信开发者工具/真机请求不能依赖 H5 代理。复制 `.env.example` 为 `.env.local`，设置 `VITE_API_BASE_URL` 为可达的后端域名后重新编译；本地工具默认 `http://127.0.0.1:8088`，真机需可达的局域网地址，正式环境使用 HTTPS 与微信合法 request 域名。图片与 API 使用同一后端地址。H5 开发服务默认只绑定 `127.0.0.1`；需要局域网真机查看 H5 时显式运行 `npm run dev:h5 -- --host 0.0.0.0`，并按需设置后端监听和防火墙。

账号登录、注册与开发一键登录调用后端；开发登录是否允许由后端开关控制。所有订单在服务端核价、校验学校与规格，前端不传金额；MOCK 付款会写入服务端支付事件但不真实扣款。购物车、地址、订单、售后均保存在数据库；本机仅保存登录凭证、选校与开发设备标识。初始商品为草稿，商家核对尺码及库存状态并上架前，公开商品列表显示“商家正在准备校服”，不会把未确认商品当作可售。

源码分层：`src/api.js` 统一请求/鉴权/失败处理，`src/store.js` 会话与导航，`src/components/` 依业务拆分首页目录、购物车结算、地址、认证、订单售后，`src/styles.css` 维护设计样式。接口以 `../docs/API_CONTRACT.md` 为准。
