# ye_shop 前端联调 · 遗留问题清单

> 更新时间：2026-12-16
> 前端：`FrontEnd/web-app`（Vue3 + Vite）
> 后端：`http://127.0.0.1:8080`，profile `dev`
> 本地账号：商城 `zhangsan / 123456`，后台 `admin / 123456`（只写在文档里，登录页不再展示）
> **2026-12-15 订单补全同时改了后端；FrontEnd 仍被根仓库忽略，前端改动只在本地。** 此前轮次只改前端时留下的 `BACKEND-TODO` 仍汇总在第二节和第八节。

---

## 一、本轮已解决

### 1. 接口契约 / 页面流程

- 补上缺失的订单详情路由 `/order/:orderNo`（原先后台/商城的跳转都会落到首页）。
- 订单列表改用后端分页 + `GET /api/order/page/count`，tab 直接传 `pageName`（`allPage / pendingPayPage / packagingPage / pendingReceiptPage / pendingEvalPage`），不再一次拉 50 条前端过滤。
- 商品/分类/搜索全部按游标加载更多：分类与搜索补传 `sortId + sortValue`；首页「猜你喜欢」的「换一批」真正使用 `beginId` 游标。
- 收藏列表改为游标分页（`sortValue + sortId`），个人中心支持「加载更多」。
- 后台商品搜索修正了响应结构（`/api/product/search` 返回 `CursorCommonResult`，不是数组），并改为分页；无关键词走 scroll 游标。
- 后台登录后额外校验 `ROLE_ADMIN`，不再允许普通用户 token 进入后台页面；403 会明确提示权限不足。
- 商城 / 后台请求统一走 `api/request.js`，后台接口使用 `auth: 'admin'`；401 统一清登录态并按页面是否需要登录决定是否跳登录页。
- 商城和后台的退出登录都改为调用后端 `POST /api/user/logout`；前端保存 refreshToken 并在退出时传给后端，本地会话仍立即清理。
- 商品详情登录时带 token 并传 `isLogin=true`，收藏按钮可显示/切换收藏状态；token 过期时自动退回匿名详情。
- 修复商品详情重复加载、立即购买在加购失败后仍跳转、购物车库存为 0 仍可加数量、优惠券领完后仍可点击等问题。
- 结账地址新增后正确选中刚创建的地址；手机号做前后端一致校验。
- 登录页补了注册（后端 `/api/user/create/account`），并与登录共用安全回跳；登录页 / 后台登录页移除了测试账号提示。
- 后台优惠券状态兼容后端实际返回的枚举名（如 `ON_SHELF`）和数值码，不再显示「未知」。
- 后台轮播图补了编辑（`/api/admin/banner/update`）；后台概览改用分页接口，并明确标出当前统计口径。
- 订单详情补支付方式显示；订单列表 / 后台订单补支付方式中文和日期统一格式。
- 商品详情、相关推荐、个人中心等页面去除技术接口说明文案，页面更接近正常商城。

### 2. 配置 / 可维护性

- `vite.config.js` 抽出 `VITE_API_TARGET`（dev / preview 共用），新增 `.env.example`。
- `USE_REMOTE_IMAGES`、`USE_REMOTE_BANNER` 改为可由环境变量覆盖；`VITE_WS_PORT` 可覆盖 WebSocket 端口。
- `sortType`、`pageName`、`msgType`、支付方式、券类型/状态/范围、订单状态全部收口到 API 常量文件；运费规则收口到 `utils/freight.js`。
- 四个 `localStorage` key 统一到 `utils/storage.js`。
- 金额、日期、时间格式化收口到 `utils/format.js`。
- 搜索框 placeholder 和搜索空结果热词改读后端 `/api/product/user/keyword/list`，不再写死「手冲壶/香薰蜡烛」。
- 分类面板图标改为按分类名匹配，不再按数组下标乱套。
- 移除已经停用的「接口失败全量拉取兜底」死代码（`FALLBACK_ENABLED` / `loadAllProducts`），失败时直接提示 + 重试。
- 底部/顶部修正：顶部「收藏夹」可跳个人中心收藏、「会员中心」跳个人中心、「全部商品分类」可点；删除空的「商家入驻」。
- 页脚「后台管理」入口保留（作品集演示需要），如果上线要隐藏请在 `HomeView.vue` 删除。
- 更新了 `FrontEnd/README.md`、`web-app/API.md` 与本文件。

### 3. 聊天

- 历史消息支持「加载更早消息」（`page` 递增，保留滚动位置）。
- 图片消息（`msgType=1`）和语音消息（`msgType=3`）不再当文本渲染；脏地址退回占位图/文本。
- 顶部「客服中心」显示全局未读角标；会话列表未读会同步汇总。
- 断线重连改为 3s / 6s / 12s… 上限 30s 的退避；重连成功后补拉最近一页并刷新会话列表。
- 当前会话收到新消息时通过 `READ_REPORT` 清除未读；附件商品发完后清掉草稿状态，不再重复发送卡片。
- 默认管理员会话的占位文案改为「开始咨询」；聊天页不再显示写死的 `ws://127.0.0.1:8888`。

### 4. 轮播 / 下单后清购物车

- 首页轮播改用 `/api/banner/list`（默认 `USE_REMOTE_BANNER=true`），读取 active banner 的 `imageUrl` 做 5 秒自动轮播；整张图使用 `linkUrl` 跳转，后端当前的 `/product/detail?productId=...` 已兼容并映射成 `/product/:id`；接口失败/无数据时回退本地 3 张占位图。
- 结算成功后由逐项 `deleteBatch` 改为调用 `DELETE /api/cart/clear`；购物车页的「清空购物车」原本就走该接口。创建订单事务内清理购物车仍列在第二节 #8。

### 5. 优惠券

- 领券改为按活动 `perUserQty` 整组领取：后端 `validateReceivable` 要求 `quantity` 等于 `perUserQty`，原来固定传 `1` 会在每人限领大于 1 张的券上直接返回 5008；按钮文案同步显示「领取 N 张」。
- 把「领取成功」和「刷新我的券」拆开：领取成功后不再把 `myList` 刷新异常当成领取失败；领券接口在 MQ 落库前就会返回，页面先等 1 秒再轮询 `myList`（最多 6 次），避免立即刷新到旧列表并把它写进 30 分钟缓存。
- 领券中心改为使用后端 `activity` 返回的 `receiveState / canReceive`：已领取、领取中、未开始、已结束、已领完、等级不符直接由后端判定，不再用 `myList` 和用户等级在页面上推断。已用完的券也会显示「已领取」。
- 领取成功后先显示 `PROCESSING`，到账由 `myList` 轮询确认；5005 仅作为并发库存不足时的兜底。
- 结算页只有「全场券 + 达到满减门槛」才可选；模板已下架/不在 activity、指定范围券都置灰并显示原因，避免选了再被 6012 打回，或把满减券用在未达门槛的订单上抵扣 0 元。
- 后台优惠券状态同时兼容后端实际返回的枚举名 `ON_SHELF` 和数值码。

### 6. 订单补全（2026-12-15）

- 新增后台全站订单列表 `/api/admin/order/page/list`，支持分页、状态、订单号、用户ID筛选；后台订单页已接。
- 新增管理员取消接口 `/api/admin/order/cancel`：只允许取消待支付订单，可操作任意用户订单，复用库存/优惠券回滚。
- 新增管理员发货 `/api/admin/order/ship` 和用户确认收货 `/api/order/confirmReceipt`，状态链路为 `待支付 -> 待发货 -> 待收货 -> 已完成`。
- 前端「待评价」tab 保留，后端只统计 `completed`；评价/售后继续作为预留字段。
- 订单详情补优惠金额、取消原因/时间、发货/收货时间和明细优惠/实付；创建订单响应补齐状态和支付方式。
- 支付保持假调用，`pay/success` 补当前用户归属校验；后台移除了“标记支付”按钮。
- 运费继续前端计算、后端采信，按决定保留为优化点。

---

## 二、待后端决定（本轮 `BACKEND-TODO` 标记）

> 代码里直接 `grep BACKEND-TODO` 可看到位置；这里按事项汇总。

| # | 位置 | 需要后端提供 | 当前降级 / 影响 |
|---|---|---|---|
| 1 | （已修复）`web-app/src/api/admin.js`、`AdminOrders.vue` | 管理端全站订单列表 + 管理员取消、发货 | 已接 `/api/admin/order/page/list`、`/cancel`、`/ship`；后台概览的全站统计仍未接，概览数字仍只代表当前账号 |
| 2 | （已修复）`AdminCoupons.vue` | 管理端全量优惠券列表（含草稿/下架/过期） | 已接 `GET /api/admin/coupon/list`，支持下架、重新上架和按状态筛选 |
| 3 | `web-app/src/api/admin.js:66`、`AdminBanners.vue` | 后台全量轮播列表（含已停用） | `/api/banner/list` 只返回 active；停用后刷新消失，无法再启用 |
| 4 | （已修复）`myList` / `CheckoutView.vue` | `myList` 补 `useScope / maxDiscount`，或提供券适用范围接口 | 后端已返回 `useScope / maxDiscount / couponStatus / usable`，结算页直接使用；指定商品/分类的适用金额仍无法在前端自动计算，继续置灰 |
| 5 | （已修复）领券 MQ 落库后清 `coupon:user:list:{userId}` | 领券落库后再清用户券列表缓存；手动改库后也需手工清 | 已改为消费落库后清缓存，并移除 MQ 发送前清缓存；上架/下架/支付/取消/过期也会清 |
| 6 | `web-app/src/api/order.js`、`OrderDetailView.vue` | 真实微信支付预下单 + 回调改状态 | 支付仍是桩；`pay/success` 已补当前用户归属校验，仍由前端调完 `/api/pay/wxpay` 后调用；后台已移除“标记支付”按钮 |
| 7 | `web-app/src/utils/freight.js` | 后端按统一规则计算运费，并忽略客户端提交的 `freight` | **按决定暂保留**：前端按「满 99 包邮，否则 10 元」算好提交，后端直接采信 DTO 的 `freight`，作为优化点记录 |
| 8 | `web-app/src/views/CheckoutView.vue:369` | 创建订单事务里清掉本单购物车条目 | 前端下单成功后调用 `DELETE /api/cart/clear` 补偿；用户立即关闭页面时仍可能残留 |
| 9 | `web-app/src/admin/AdminOverview.vue:12` | 商品总数接口 | 概览只统计前 100 条商品；后台商品页也无总数，只能显示「已加载 N 条」 |
| 10 | `web-app/src/api/request.js:16` | 统一错误上报 / 埋点接口 | 页面只做 toast 提示，没有集中收集，线上排障只能看后端日志 |
| 11 | `web-app/src/views/HomeView.vue`、`web-app/src/api/home.js:10`、`BannerController` | banner 列表按 `linkUrl` 指向商品的状态过滤，或后台维护时校验 | 当前 banner #2 指向已下架商品 16710（`status=0`）；前端跳转到 `/product/16710` 正常，但详情接口返回 3001「商品不存在」 |
| 12 | （已修复）`activity` 领取计数 | 活动页「已领 X/Y」实时 | 模板缓存保留，计数每次从 Redis `receiveQty` 与数据库取大值；领券后无需清全局活动缓存 |
| 13 | （已修复）`activity` 当前用户状态 | 活动接口返回当前用户可领状态 | 已返回 `receiveState / canReceive`，含 `CLAIMED / PROCESSING / NOT_STARTED / ENDED / LEVEL_MISMATCH / SOLD_OUT` |
| 14 | （已修复）`OrderServiceImpl.calculateDiscount` | 折扣券是否也要校验 `conditionAmount` | 已确认折扣券同样受门槛约束：后端按适用商品金额校验并返回 `6017`，前端 `isCouponThresholdMet` 同步为满减/折扣均校验 |

另外，**登录 / 搜索 / 分类 / 订单 / 收藏 / 轮播 / 后台鉴权**的现有接口都已按当前后端源码对齐；优惠券剩余的是异步消费失败人工处理和领取数据库降级，按约定后续处理。

---

## 三、仍未做的前端事项（需要产品决策或超出本轮）

- **移动端**：`FrontEnd/uniapp/`、`FrontEnd/index.html` 仍是早期静态首页稿，没有跟进商城、结算、聊天、后台；本轮未动。
- **错误上报 / 埋点**：没有统一错误上报接口，接口失败目前只有页面 toast；见第二节 #10。
- **品牌文案与页脚**：首页「秋季特辑 / 周三会员日 / 服务承诺」、页脚四组文字链接仍是品牌占位；没有对应内容页，本轮没有强行造页面。
- **后台功能页**：商品新增/编辑、新建/发放优惠券、分类管理、搜索关键词管理、后台订单详情/售后目前没有前端页面；管理员订单发货和用户确认收货已接。部分后端接口已有（如商品新增、发券、分类、关键词），部分后端还缺（售后、评价）。
- **OSS 图片上传**：后台新增/编辑页面还没有接入 `/api/upload/image`；当前用图片地址输入。
- **登录页后台入口**：首页页脚保留，是否上线保留由产品决定。

---

## 四、后端安全现状

### 已修复（12/13 那轮）

- `/api/product/add|update|onShelf|offShelf` 已从 anon 移到 jwt，且补了 `@RequiresRoles(ROLE_ADMIN)`。
- `/api/admin/**` 已校验 `ROLE_ADMIN`。
- 后台接口用普通用户 token 会返回 403。

### 仍未修 / 本轮新发现

| 事项 | 位置 | 说明 |
|---|---|---|
| OSS 密钥明文 | `application-dev.yml` | 已提交过 git，建议轮换并改环境变量注入 |
| 上传接口 no auth | `ShiroConfig`：`/api/upload/image = anon` | 未登录也能上传到 OSS，有滥用/费用风险 |
| （已修复）支付成功接口缺少归属校验 | `OrderController.paySuccess` / `OrderServiceImpl.paySuccess` | 已校验订单属于当前登录用户；仍是联调假支付，正式回调来源校验尚未做 |
| 角色接口返回密码字段 | `/api/user/role/permission/get` | 返回的 `SysUser` 包含 `password` 哈希；前端只用了 `sysRoleList`，建议后端返回专用 VO |

---

## 五、联调时改过的数据（历史记录）

| 对象 | 改动 | 用途 |
|---|---|---|
| `coupon_user.id=9`（zhangsan 的 8 折券） | `expire_time` 从 2026-10-14 改成 2026-12-31 | 验证结算页券逻辑 |
| Redis `coupon:user:list:{2}` | 删过一次 | 让新有效期生效 |
| `coupon_user.id=62`（zhangsan 的满299减50，coupon 3） | 领券 `quantity=2`，`unused_count=2`；`coupon.receive_qty` 从 0 变 2 | 验证 quantity 必须等于 `perUserQty` |
| `coupon_user.id=63`（zhangsan 的无门槛5元券，coupon 12） | 领券 `quantity=2`，`unused_count=2`；`coupon.receive_qty` 从 0 变 2 | 浏览器验收领券流程 |
| 订单 | 新建过 3 笔测试订单（1 笔已支付、其余待支付/已取消） | 验证下单与支付链路 |
| 购物车 | 加购/删除过测试数据，已恢复；2026-12-15 又临时加过 1 件 ¥8 商品验收结算页门槛，结束后已 `/api/cart/clear` | 验证 deleteBatch / 优惠券门槛 |
| 聊天 | 给 admin 发过测试消息（文本 + 商品卡片） | 验证 WebSocket |
| 地址 | 改过 id=6 的详细地址为测试文本 | 验证地址编辑 |

> 这些都是历史操作；后续直接改库前请先记录。

---

## 六、仍存在的硬编码 / 占位

| 位置 | 内容 | 现状 |
|---|---|---|
| `HomeView.vue` | Banner 文案、新客礼、会员日、服务承诺、页脚四组链接、备案号 | 品牌占位；页脚 `<a>` 没有内容页 |
| `SiteHeader.vue` | 「杭州 · 西湖区」、会员日胶囊 | 品牌占位 |
| `HomeView.vue` | 页脚「后台管理」入口 | 演示保留；上线可删 |
| `config.js` | `COVER_COUNT = 8`、banner 3 张 | 和 `public/ph` 文件数绑定 |
| `DetailView.vue` / `HomeView.vue` | 「48 小时发货 / 正品保障 / 满 99 包邮 / 7 天无理由」 | 静态承诺文案 |
| `CheckoutView.vue` | 优惠券模板缺失、指定范围券统一置灰 | 后端缺 `myList` 范围字段时的降级，见第二节 #4 |

---

## 七、验证方式与结果

- 已用 `@vue/compiler-sfc` 对 `web-app/src` 下全部 24 个 `.vue` 做 parse + script setup + template 编译检查：0 失败。
- 全部 `.js` 用 `node --check` 检查：0 失败。
- 2026-12-15 轮播接口/跳转改动后复检，以上两项仍为 0 失败。
- 2026-12-15 优惠券改动后：`src` 下 23 个 `.js` 通过 `node --check`，0 失败；Vue SFC 由 `npm run build` 编译验证。
- `npm run build` 在普通终端 / 放开沙箱权限后通过（81 个模块）；默认 DSH 沙箱仍会因 esbuild `spawn EPERM` 被拦。
- 已用无头 Edge（CDP）验收：首页 5 个 active banner 自动切换；点击 dot 不跳转；点击第 1 个 banner 跳到 `/product/15272` 并加载出目标商品；第 2 个 banner 正常跳到 `/product/16710`，但目标商品已下架，详情接口返回 3001（见第二节 #11）。
- 2026-12-15 优惠券改动后用无头 Edge（CDP）验收：活动页按 `perUserQty` 一次领取 2 张（coupon 12），「我的优惠券」自动出现；已持有券显示「已领取」，已用完券点击返回 5006 后也会标记「已领取」；结算页「满299减50」在 ¥8 购物车下显示「未达门槛」且不可选，无门槛券仍可选；后台券状态显示「已上架」。验收时临时加购的商品已清空。
- 本轮未修改 `src/main/**`、`application-dev.yml`、`scripts/`、根目录 README，也未提交根仓库任何改动。

---

## 八、建议处理顺序

| 优先级 | 事项 | 归属 |
|---|---|---|
| P0 | 确定支付链路：真实回调（`pay/success` 归属校验已补）；`freight` 服务端计算按决定暂缓 | 后端 |
| P0 | 上传接口移出 anon；OSS 密钥轮换；角色接口去掉密码字段 | 后端 |
| P1 | 后台订单详情/全站统计、全量轮播列表 | 后端 |
| P1 | 商品总数接口；售后状态流转（订单发货/确认收货已补） | 后端 |
| P2 | 领券消费失败人工处理；领取数据库降级 | 后端 |
| P2 | 下单清购物车 | 后端 |
| P2 | 后台商品新增/编辑、发券、分类/关键词管理页面 | 前端 |
| P3 | 错误上报；品牌内容页；移动端 uniapp 补齐或废弃 | 前端 |
