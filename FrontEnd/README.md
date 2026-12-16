# FrontEnd · 前端工程

> 遗留问题、接口缺口、联调改过的数据统一记在 [ISSUES.md](ISSUES.md)。
> 前端实际调用的接口契约见 [web-app/API.md](web-app/API.md)。
>
> **Git**：`FrontEnd/` 已并入根仓库管理；依赖、构建产物和本地环境文件仍由本目录的 `.gitignore` 忽略。

本目录只保留当前前端主工程和说明文档：

- **`web-app/`**：Vue3 + Vite 商城 + 后台，已经接真实后端。
- `README.md` / `ISSUES.md`：工程说明、接口契约索引与联调记录。

早期静态稿（`index.html`、`web.html`）、`uniapp/`、`preview-*.png` 和顶层 `assets/` 已移除；当前功能全部以 `web-app` 为准。

---

## 一、目录

```text
FrontEnd/
├─ web-app/                 ← Vue3 + Vite 主工程（商城 + 后台）
│  ├─ src/
│  │  ├─ api/               ← 请求层、接口封装、聊天 WebSocket
│  │  ├─ admin/             ← 后台页面（概览/订单/商品/券/轮播）
│  │  ├─ components/        ← 头部、商品卡、分类面板、地区选择
│  │  ├─ store/             ← 商城/后台登录态、全局未读
│  │  ├─ utils/             ← 存储、金额/时间格式、运费、校验、回跳
│  │  ├─ views/             ← 商城页面
│  │  ├─ config.js          ← 图片开关、管理员客服配置
│  │  └─ router.js          ← 路由 + 登录/管理员守卫
│  ├─ deploy/nginx.conf.example
│  ├─ .env.example
│  ├─ API.md
│  └─ package.json
├─ ISSUES.md
├─ README.md
└─ .gitignore
```

---

## 二、启动 web-app

需要 Node.js **18+**（推荐 20 LTS 或 24），并先启动后端（HTTP `8080`，Netty WebSocket `8888`），同时保证后端所需中间件可用。

```powershell
cd FrontEnd\web-app
npm ci               # 按 package-lock.json 安装依赖
npm run dev          # http://127.0.0.1:5173
```

如果后端不在本机 `8080`，先复制 `web-app/.env.example` 为 `.env.local` 再改 `VITE_API_TARGET`。

本地 dev 账号（只写在文档里，登录页不展示）：

- 商城：`zhangsan / 123456`
- 后台：`admin / 123456`（必须有 `ROLE_ADMIN`，后台登录时会校验）

### 生产构建 / 本地预览

```powershell
cd FrontEnd\web-app
npm run build        # 产物在 web-app/dist
npm run preview      # http://127.0.0.1:4173，同样带 /api、/images 代理
```

部署示例见 [web-app/deploy/nginx.conf.example](web-app/deploy/nginx.conf.example)，关键点：

1. history 路由回落：`try_files $uri $uri/ /index.html`
2. `/api` 反代到后端 8080，`/images` 反代到后端静态资源
3. 客服 WebSocket 走 `/ws/` 反代 8888（见 nginx 示例）
4. `index.html` 不缓存，`/assets/` 长缓存

### 环境变量

复制 `web-app/.env.example` 为 `.env.local` 后按需修改：

| 变量 | 默认 | 说明 |
|---|---|---|
| `VITE_API_TARGET` | `http://127.0.0.1:8080` | Vite dev / preview 代理目标 |
| `VITE_WS_BASE` | 自动推导 `ws(s)://<当前域名>:8888` | 生产同域 wss 时配成 `wss://你的域名` |
| `VITE_WS_PORT` | `8888` | 未配 `VITE_WS_BASE` 时使用的 Netty 端口 |
| `VITE_USE_REMOTE_IMAGES` | `true` | `false` 时全部退回本地占位图 |
| `VITE_USE_REMOTE_BANNER` | `true` | 首页轮播是否用 `/api/banner/list` 的启用轮播（含 `linkUrl`）；无数据/接口失败时回退本地占位图 |
| `VITE_ADMIN_ID` | `6` | 聊天页固定置顶的客服 id |
| `VITE_ADMIN_NAME` | `超级管理员` | 上面客服的显示名 |

> `VITE_API_TARGET` 只影响本地 dev / preview；生产环境以 nginx 配置为准。
>
> `VITE_*` 的值会编译进浏览器代码，不能放任何生产密钥；需要密钥的请求统一放到后端。

---

## 三、页面与接口

| 路由 | 页面 | 主要接口 |
|---|---|---|
| `/` | 首页 | `/api/banner/list`、`/api/category/tree`、`/api/product/hot`、`/api/product/scroll/query/list`、`/api/product/user/keyword/list` |
| `/product/:id` | 商品详情 | `/api/product/detail?productId=`、`/api/product/related`、收藏/加购 |
| `/category/:id?` | 分类页 | `/api/category/tree`、`/api/product/category/list` |
| `/search?keyword=` | 搜索结果 | `/api/product/search` |
| `/login` | 登录 / 注册 | `/api/user/login/account`、`/api/user/create/account` |
| `/cart` | 购物车 | `/api/cart/list`、`updateQuantity`、`deleteBatch`、`clear` |
| `/checkout` | 确认订单 | `/api/address/*`、`/api/order/create`、`/api/coupon/*` |
| `/orders` | 我的订单 | `/api/order/page/list`、`/api/order/page/count` |
| `/order/:orderNo` | 订单详情 | `/api/order/detail`、`/api/order/cancel`、`/api/order/pay/success`、`/api/order/confirmReceipt` |
| `/coupons` | 优惠券 | `/api/coupon/activity`、`/receive`、`/myList` |
| `/account` | 个人中心 | `/api/user/detail/*`、`/api/user/collect/*`、`/api/address/*` |
| `/chat` | 客服会话 | `/api/chat/*` + Netty WebSocket |
| `/admin/login` | 后台登录 | `/api/user/login/account` + `/api/user/role/permission/get` 校验角色 |
| `/admin` | 后台概览 | `/api/order/page/*`、`/api/product/scroll/query/list`、`/api/admin/product-sync/rebuild/es` |
| `/admin/orders` | 后台订单 | `/api/admin/order/page/list`、`/api/admin/order/cancel`、`/api/admin/order/ship`（全站订单） |
| `/admin/products` | 后台商品 | `/api/product/scroll/query/list`、`/api/product/search`、上下架 |
| `/admin/coupons` | 后台优惠券 | `/api/coupon/activity`、`/api/admin/coupon/offShelf` |
| `/admin/banners` | 后台轮播 | `/api/banner/list`、`/api/admin/banner/*` |

### 鉴权

- 商城 token 存 `localStorage.ye_token`，refreshToken 存 `ye_refresh_token`；后台 token 单独存 `ye_admin_token`，refreshToken 存 `ye_admin_refresh_token`，并记录角色码。
- `/api/admin/**`、商品写接口要求 jwt + `ROLE_ADMIN`；后台登录会先调角色接口确认，否则直接拒绝进入。
- 请求统一走 `src/api/request.js`：`auth: true` 带商城 token，`auth: 'admin'` 带后台 token。
- 退出登录会调用后端 `POST /api/user/logout`：先清本地会话，再带捕获的旧 token 和 refreshToken 通知后端；网络失败不阻塞本地退出。
- 401 会清掉对应端登录态并广播 `ye:unauthorized`；需要登录的页面跳 `/login`，后台跳 `/admin/login`。
- 后端源码与接口契约以根仓库为准；本轮退出登录同时改了后端 `POST /api/user/logout`。

### 说明

- 用户端订单列表、详情、取消、支付、确认收货按当前登录用户过滤；后台订单页已接全站列表、管理员取消和发货，后台概览仍使用当前账号口径的统计。
- 领券按 `activity.perUserQty` 整组领取（后端校验 `quantity` 必须等于它）；领券接口先返回、MQ 后落库，页面会等 1 秒再轮询 `myList`。领券中心的可领状态由 `activity` 的 `receiveState / canReceive` 直接给出，领取成功后先显示「领取中」，详见 [ISSUES.md](ISSUES.md) 第二节 #12–#13。
- 支付仍是联调桩：先 `/api/pay/wxpay`，再前端调 `/api/order/pay/success`；支付成功接口只能操作当前用户自己的订单。
- 其余历史接口缺口与联调记录见 [ISSUES.md](ISSUES.md)。

---

## 四、图片

- 开发 / 预览时 Vite 把 `/images` 反代到后端；生产由 nginx 反向代理。
- 后端商品图是相对路径，如 `/images/product/p109.jpg`。
- `src/config.js` 的 `USE_REMOTE_IMAGES` 默认 `true`；加载失败 / 脏数据会自动退回 `public/ph` 占位图。
- 首页轮播默认读取 `/api/banner/list` 的启用轮播，每 5 秒自动播放；悬停或标签页不可见时暂停，手动点 dot 后重新计时，组件卸载时清理定时器。接口失败或没有数据时回退本地 3 张占位图（`public/ph/banner-01..03.svg`）。
- 轮播整张图可点：`linkUrl` 为站内路径时走 `vue-router`（兼容后端当前的 `/product/detail?productId=...`，会转成 `/product/:id`），`http(s)` 外链在新窗口打开。
- 后台已补轮播图编辑，仍走图片地址输入，尚未接 `/api/upload/image`。

---

## 五、聊天

- HTTP：会话列表、历史分页、清未读。
- WebSocket：`/ws/chat?token=Bearer%20<accessToken>`，默认端口 8888。
- 支持文本 / 图片 / 商品卡片 / 语音消息渲染，历史向上翻页，全局未读角标，断线退避重连并补拉最近消息。
- 生产需要在 nginx 配 `/ws/` 并使用 `VITE_WS_BASE=wss://...`。

---

## 六、校验与已知限制

- 依赖用 `package-lock.json` 锁定；当前版本已通过 `npm run build`。
- 前端暂无自动化测试；接口契约与缺口见 [web-app/API.md](web-app/API.md) 和 [ISSUES.md](ISSUES.md)。
