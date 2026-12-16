# FrontEnd · 前端工程

Vue 3 + Vite 商城与后台管理前端，主工程在 `web-app/`。`FrontEnd/` 已并入根仓库，`node_modules/`、`dist/`、`.env*` 由本目录 `.gitignore` 忽略。

- 接口契约：[web-app/API.md](web-app/API.md)
- 已知问题：[ISSUES.md](ISSUES.md)

## 启动

需要 Node.js 18+，并先启动后端（HTTP `8080`、Netty WebSocket `8888`）及相关中间件。

```powershell
cd FrontEnd\web-app
npm ci
npm run dev          # http://127.0.0.1:5173
```

本地演示账号（登录页不展示）：

- 商城：`zhangsan / 123456`
- 后台：`admin / 123456`（后台登录会校验 `ROLE_ADMIN`）

Vite 在 dev / preview 下把 `/api`、`/images` 代理到 `VITE_API_TARGET`。

### 构建与部署

```powershell
npm run build        # 产物在 web-app/dist
npm run preview      # http://127.0.0.1:4173
```

生产部署参考 [deploy/nginx.conf.example](web-app/deploy/nginx.conf.example)，注意：

1. history 路由回落到 `/index.html`。
2. `/api`、`/images` 反代到后端 HTTP `8080`。
3. `/ws/` 反代到 Netty WebSocket `8888`，或配置 `VITE_WS_BASE`。
4. `index.html` 不缓存，`/assets/` 长缓存。

### 环境变量

复制 `web-app/.env.example` 为 `.env.local` 后按需修改：

| 变量 | 默认 | 说明 |
|---|---|---|
| `VITE_API_TARGET` | `http://127.0.0.1:8080` | Vite dev / preview 代理目标 |
| `VITE_WS_BASE` | 自动推导 `ws(s)://<当前域名>:8888` | 生产同域 wss 时配置，如 `wss://你的域名` |
| `VITE_WS_PORT` | `8888` | 未配 `VITE_WS_BASE` 时的 WebSocket 端口 |
| `VITE_USE_REMOTE_IMAGES` | `true` | 是否使用后端商品图，`false` 时退回本地占位图 |
| `VITE_USE_REMOTE_BANNER` | `true` | 是否使用 `/api/banner/list` 的启用轮播，失败时回退占位图 |
| `VITE_ADMIN_ID` | `6` | 聊天页固定置顶的客服 ID |
| `VITE_ADMIN_NAME` | `超级管理员` | 上述客服的显示名 |

`VITE_*` 会编译进浏览器代码，不能放任何生产密钥。

## 页面

- 商城：`/` 首页、`/product/:id` 商品详情、`/category/:id?` 分类、`/search` 搜索、`/login` 登录注册、`/cart` 购物车、`/checkout` 结算、`/orders` 订单列表、`/order/:orderNo` 订单详情、`/coupons` 优惠券、`/account` 个人中心、`/chat` 客服。
- 后台：`/admin/login` 登录、`/admin` 概览、`/admin/orders` 全站订单、`/admin/products` 商品、`/admin/coupons` 优惠券、`/admin/banners` 轮播图。

## 鉴权与会话

- 商城 token 存在 `localStorage.ye_token`、refreshToken 在 `ye_refresh_token`；后台单独使用 `ye_admin_token`、`ye_admin_refresh_token`，并记录角色码。
- 请求统一走 `src/api/request.js`：`auth: true` 带商城 token，`auth: 'admin'` 带后台 token。
- 后台接口要求 JWT + `ROLE_ADMIN`，登录后先校验角色权限再进入后台。
- 商城和后台退出都会调用 `POST /api/user/logout`：先清本地会话，再用旧 token 通知后端；网络失败不阻塞本地退出。
- 401 会清理对应端会话并广播 `ye:unauthorized`，需要登录的页面跳转登录页。
- 会话 token 保存在浏览器 `localStorage`，部署时需注意 XSS 防护；生产密钥只能放在后端。

## 目录

```text
web-app/
├─ src/api/           请求封装、接口、聊天 WebSocket
├─ src/views/         商城页面
├─ src/admin/         后台页面
├─ src/components/    通用组件
├─ src/store/         登录态与全局未读
├─ src/utils/         存储、格式化、运费、校验
├─ src/router.js      路由与登录守卫
├─ src/config.js      图片开关、客服配置
├─ deploy/            nginx 配置示例
├─ API.md             接口契约
└─ package.json
```

## 运行说明

- 订单流程：下单 → 支付（当前为联调桩）→ 管理员发货 → 用户确认收货；后台订单页支持全站列表、取消和发货。
- 优惠券：领券按活动 `perUserQty` 整组领取；异步落库期间显示“领取中”，到账后刷新我的券。
- 图片：商品图使用后端相对路径（如 `/images/product/cat11-01.webp`）；接口失败时回退占位图。
- 客服：WebSocket 路径 `/ws/chat`，支持文本、图片、商品卡片和语音消息，断线退避重连并补拉最近消息。
