# 前端调用接口速查

> 对应后端：`http://127.0.0.1:8080`（profile `dev`）
> 更新时间：2026-12-16
> 只记录前端实际用到、或和前端行为直接相关的接口；以当前后端源码为准。

## 通用约定

- 统一前缀 `/api`
- 统一响应体：

```json
{ "success": true, "code": 200, "message": "操作成功", "data": {} }
```

- 失败大多也是 HTTP 200，看 `success` / `code`；参数错误是 400，未登录是 401，无权限是 403。
- 鉴权头：`Authorization: Bearer <accessToken>`。
- 商城端 token 存 `localStorage.ye_token`，后台端单独存 `ye_admin_token`，不要混用。
- 前端登录同时保存 refreshToken：`ye_refresh_token` / `ye_admin_refresh_token`，用于退出时让后端删除当前 refreshToken。
- 前端 `api/request.js` 统一解包；`auth: true` 用商城 token，`auth: 'admin'` 用后台 token；`token` 可显式指定 accessToken（退出登录时本地会话已清，仍需带旧 token 调后端）。

## 鉴权与用户

### 登录 / 注册 / 刷新

```http
POST /api/user/login/account
Content-Type: application/json

{ "username": "zhangsan", "password": "123456" }
```

返回：

```json
{
  "accessToken": "eyJhbGciOi...",
  "refreshToken": "6954d5e4-...",
  "userInfo": { "id": "2", "nickname": "zhangsan", "level": 2, "phone": "137...", "avatar": "/static/..." }
}
```

- `accessToken` 有效期 2h，`refreshToken` 15 天（存 Redis）。
- 刷新：`POST /api/user/refresh/token?refreshToken=xxx`（anon），返回新的 accessToken / refreshToken。
- 登出：`POST /api/user/logout?refreshToken=xxx`（jwt），`Authorization` 带当前 accessToken；后端拉黑当前 accessToken 直到过期，并删除当前用户对应的 refreshToken。商城端和后台端退出都调用此接口。
- 注册：`POST /api/user/create/account?username=&password=&phone=`（query 参数，anon）。
- 当前登录用户：`GET /api/user/info`（jwt）。
- 当前用户角色权限：`GET /api/user/role/permission/get`（jwt），返回 `SysUser`，其中 `sysRoleList[].roleCode` 用于后台登录时确认 `ROLE_ADMIN`。

### 用户资料 / 收藏

```http
GET  /api/user/detail/get
PUT  /api/user/detail/update       body: { nickname, avatar, phone }（phone 必须匹配 ^1[3-9]\d{9}$）
GET  /api/user/collect/list?querySize=20&sortValue=&sortId=
POST /api/user/collect/add?productId=17
DEL  /api/user/collect/delete?productIds=17,18
```

- 收藏返回 `SimpleCursorCommonResult`：`{ list, simpleCursorCommonEntity: { sortValue, sortId, querySize }, isEnd }`。
- 下一页必须同时带 `sortValue` 和 `sortId`，只带一个会被后端当成第一页。
- 收藏列表返回的是商品对象，可直接复用商品卡。

## 首页 / 商品

```http
GET  /api/banner/list                        首页轮播（只返回 status=active，含 linkUrl）
GET  /api/category/tree                      分类树（一级 + children）
GET  /api/product/hot?limit=8                热销
GET  /api/product/scroll/query/list?querySize=10&beginId=
GET  /api/product/detail?productId=17&isLogin=false
GET  /api/product/category/list?categoryId=8&isFirstCategoryId=true&sortType=default&querySize=20
GET  /api/product/search?keyword=手机&sortType=default&querySize=20
GET  /api/product/related?productName=xxx&limit=6
GET  /api/product/brief/list?productIds=17,18
GET  /api/product/user/keyword/list          热搜词（最多 5 个）
```

- `/api/banner/list` 当前每个元素包含 `id / title / imageUrl / linkUrl / linkType / sort / status`；首页默认用它做轮播，5 秒自动切换。
- 当前库里的 `linkUrl` 格式是 `/product/detail?productId=15272`，前端会映射成商品详情路由 `/product/15272`；普通站内路径原样走 `vue-router`，`http(s)` 外链新窗口打开。
- 接口失败或没有启用 banner 时，首页回退本地 3 张占位图。

### 游标分页

`/api/product/scroll/query/list`：

- `beginId` 不传时后端随机选起点；返回 `simpleCursorCommonEntity.sortId` 作为下一页 `beginId`，并返回 `isEnd`。
- 前端「猜你喜欢」用这个接口做「换一批」。

分类 / 搜索返回 `CursorCommonResult`：

```json
{
  "list": [],
  "isEnd": false,
  "cursorCommonEntity": { "sortType": "default", "querySize": 20, "sortId": 123, "sortValue": "88" }
}
```

- `sortType` 只接受 `default | priceAsc | priceDesc | newest`，传错返回 `code 1001`。
- 下一页必须同时带 `sortId` + `sortValue`；只带 `sortId` 时，价格 / 最新排序无法定位断点。
- `/api/product/category/list` 的 `isFirstCategoryId` 是必填 boolean：`true` 连子分类一起查。
- `/api/product/search` 走 ES；**空关键词不要调用**，ES 可能返回空列表。

### 商品详情

- 参数是 **`productId`**，不是 `id`。
- `isLogin=true` 时才返回 `isCollection`（0/1）；当前用户已登录时，前端带 token 并传 `true`，token 过期则退回匿名详情。
- `specList[]` 覆盖商品级价格/库存：`{ id, specText, price, enterprisePrice, stock }`。
- `imageUrls[]` 里可能有脏数据（如 `https:xxx`），用 `looksLikeUrl` 过滤。

## 购物车 / 订单

```http
GET  /api/cart/list                                 数组
POST /api/cart/add                                    JSON body { productId, specId, quantity }
PUT  /api/cart/updateQuantity?cartId=&quantity=       query 参数
DEL  /api/cart/deleteBatch?ids=47,48                  query 参数
DEL  /api/cart/clear                                  清空
```

```http
POST /api/order/create                               JSON body 见下方
GET  /api/order/page/list?pageName=allPage&pageNum=1&pageSize=10
GET  /api/order/page/count
GET  /api/order/detail?orderNo=
PUT  /api/order/cancel?orderNo=&cancelReason=
PUT  /api/order/pay/success?orderNo=
PUT  /api/order/confirmReceipt?orderNo=
```

- `pageName` 取值（`OrderPageEnum.pageKey`）：`allPage` / `pendingPayPage` / `packagingPage` / `pendingReceiptPage` / `pendingEvalPage`。
- `pageSize` 最大 50；返回 `PageResult`：`{ list, total, pageNum, pageSize, totalPages }`。
- `page/count` 一次返回各 pageName 的数量，键就是上面的 pageKey。
- **列表 / 详情 / 取消 / 支付 / 确认收货都按当前登录用户过滤**，admin 账号看到的是自己的订单。
- 用户端状态流转：`pendingPayment` 待支付 → 支付成功 → `pendingShipment` 待发货 → 管理员发货 → `pendingReceipt` 待收货 → 用户确认收货 → `completed` 已完成。
- `pendingEvalPage` 只统计 `completed`；前端 tab 仍显示「待评价」，「已完成」状态文案不变。`afterSale`、`evaluated`、`reviewed`、`pendingConfirm` 都是预留状态，当前不产生。
- `PUT /api/order/confirmReceipt?orderNo=` 只允许当前用户操作自己的待收货订单。
- `PUT /api/order/pay/success?orderNo=` 是联调假支付，前端调完 `/api/pay/wxpay` 后调用；现在会校验订单属于当前用户。真实支付回调尚未接入。
- 订单详情现在返回 `couponDiscountAmount`、`cancelReason`、`cancelTime`、`deliverTime`、`receiveTime`；明细返回 `discountAmount`、`payAmount`。`couponId` 对应优惠券模板ID，不再返回空的 `addressId`。
- 订单列表仍不返回商品项；详情返回 `orderItems`，后台全站订单列表也不返回商品项。
- 创建订单：

```json
{
  "addressId": 4,
  "couponUserId": 9,
  "remark": "工作日白天送",
  "freight": 0,
  "totalAmount": 1299.00,
  "orderItems": [
    {
      "productId": 49,
      "specId": 81,
      "quantity": 1,
      "price": 1299.00,
      "productName": "…",
      "productImage": "…",
      "specText": "木色"
    }
  ]
}
```

- 商品价格、库存、优惠券抵扣、最终应付金额都由后端重新计算；前端传的 `totalAmount` 不参与计算。
- **`freight` 目前由后端直接采信 DTO 值**（`OrderServiceImpl.calculateOrderAmount`），前端按「满 99 包邮」计算后提交。
- 下单成功后后端**不会**清购物车；前端目前调 `DELETE /api/cart/clear` 补偿（结算页提交购物车全部商品）。
- 支付是桩：`/api/pay/wxpay` 只打日志；前端随后调用 `PUT /api/order/pay/success` 把订单推到待发货。正式环境应由支付回调改状态。
- 订单金额字段在 `OrderWithItemVO` 里是字符串（`totalGoodsAmount / totalAmount / freight`），显示前转 `Number`。

### 收货地址

```http
GET    /api/address/list
POST   /api/address/add       body: { receiver, phone, province, city, district, detailAddress, isDefault }
PUT    /api/address/update    body: { id, ...同上 }
DELETE /api/address/delete?addressId=
```

- `isDefault` 是布尔枚举，必须传 `true` / `false`，传 `"YES"` 会 Jackson 反序列化失败。
- 手机号必须匹配 `^1[3-9]\d{9}$`。

## 优惠券

```http
GET  /api/coupon/activity                        当前用户视角的在架券状态
POST /api/coupon/receive?couponId=12&quantity=2  quantity 必须等于该券 perUserQty
GET  /api/coupon/myList                          我持有的券
```

`activity` 返回 `CouponActivityVO`，在模板字段外增加：

`receiveQty / remainingQty / receiveState / canReceive`

- `receiveState`：`AVAILABLE / CLAIMED / PROCESSING / NOT_STARTED / ENDED / LEVEL_MISMATCH / SOLD_OUT`
- `CLAIMED` 包含已经用完/过期的持有记录；`PROCESSING` 表示 Redis 已预扣、MQ 尚未落库
- `receiveQty` 和 `remainingQty` 使用数据库与 Redis 领取计数的较大值，领券后不需要等 30 分钟缓存过期
- 前端直接使用 `canReceive` 和 `receiveState`，不再用 `myList` 或用户等级自行推断

`myList` 返回 `CouponUserVO`：

`couponUserId / unusedCount / lockedCount / expireTime / couponId / couponName / type / conditionAmount / discountAmount / maxDiscount / useScope / couponStatus / usable / unusableReason`

- `usable` 由后端按未使用数量、`expireTime`、模板存在和模板状态计算。下架券只要用户券未过期且还有未使用数量，仍为 `usable=true`；前端结算页直接使用该字段，不再回查 `activity` 拼模板。
- 下单时传不匹配范围的券，后端会返回 `6012`。
- `receive` 的 `quantity` 必须等于活动里的 `perUserQty`：后端要求一次整组领取，传 `1` 而 `perUserQty=2` 会直接返回 `5008`。活动里的 `receiveQty / totalQty` 也是「张数」，不是领取人数。
- 同一用户同一模板只能领一次；重复领取返回 `5006`。
- `receive` 成功只代表 Redis 预扣成功、MQ 消息已发送，用户券落库是异步的；前端领取成功后先显示 `PROCESSING`，再等待 `myList` 到账，不能把立即查询结果当最终结果，也不要把刷新失败当领取失败。
- `activity` 的模板列表仍走 Redis 缓存 30 分钟；当前用户状态、`receiveQty` 和 `remainingQty` 每次请求动态计算，所以领券后不需要清全局活动缓存。
- `myList` 也走 Redis 缓存（`coupon:user:list:{userId}`，30 分钟）；领券 MQ 消费落库并提交后由消费端清理，上架/下架/订单支付取消/用户券过期也会清理。直接改库后仍需要手工删缓存。
- `myList` 只返回 `unusedCount > 0 || lockedCount > 0` 的记录；已用完/已过期券虽然不在 `myList`，但 `activity` 仍会通过 `CLAIMED` 告诉前端已领取。
- `activity` 的 `status` 当前按枚举名返回（如 `ON_SHELF`），不是文档早期写的数值码；前端兼容枚举名和数值码。
- 类型：`1` 满减 / `2` 折扣 / `3` 无门槛；`useScope`：`1` 全场 / `2` 指定商品 / `3` 指定分类。
- 满减券、折扣券都校验 `conditionAmount`，门槛按「适用商品金额」计算；未达门槛时后端返回 `6017`，前端 `isCouponThresholdMet` 同步拦截并在结算失败后取消选择。

## 客服聊天

```http
GET  /api/chat/sessions
GET  /api/chat/history/{contactId}?page=1&size=50
POST /api/chat/clearUnread/{contactId}
```

- 会话返回 `contactId / contactNickname / contactAvatar / lastMsgContent / lastMsgTime / unreadCount`。
- 历史返回 `PageResult<ChatMessage>`，`list` 按时间**倒序**，页面展示前要 `reverse()`。
- 发消息走 Netty WebSocket（不经过 HTTP）：

```text
ws://127.0.0.1:8888/ws/chat?token=Bearer%20<accessToken>
```

- token 必须带 `Bearer ` 前缀；端口由 `netty.port` 决定，默认 8888。
- JSON 文本帧：`SEND_MSG` / `MSG_ACK` / `PUSH_MSG` / `HEARTBEAT`↔`PONG` / `READ_REPORT`。
- `msgType`：`0` 文本 / `1` 图片 / `2` 商品卡片 / `3` 语音；商品卡片带 `productId`，`content` 存商品名。
- 服务端 90 秒全空闲断连，客户端每 45 秒发一次心跳。

## 后台接口

所有后台接口/商品写接口都要求 `ROLE_ADMIN`（`Authorization: Bearer <admin token>`）。
商城普通用户的 token 会返回 403。前端登录后台时会额外调 `/api/user/role/permission/get` 校验角色。

```http
GET  /api/admin/order/page/list?pageNum=1&pageSize=10&status=&orderNo=&userId=
PUT  /api/admin/order/cancel?orderNo=&cancelReason=
PUT  /api/admin/order/ship?orderNo=
GET  /api/order/page/list                 后台概览仍用这个当前账号口径接口
GET  /api/order/page/count
GET  /api/product/scroll/query/list       商品游标列表
GET  /api/product/search?keyword=&sortType=newest&querySize=20
PUT  /api/product/onShelf?productId=       /  offShelf
POST /api/product/add
PUT  /api/product/update
GET  /api/product/admin/keyword/list
PUT  /api/product/admin/keyword/update
GET  /api/banner/list                     只返回启用中的轮播
POST /api/admin/banner/add
PUT  /api/admin/banner/update?bannerId=
DEL  /api/admin/banner/delete?id=
PUT  /api/admin/banner/onShelf?id=         /  offShelf
GET  /api/admin/coupon/list              管理端全量券（草稿/上架/下架/过期）
PUT  /api/admin/coupon/onShelf?couponId=
PUT  /api/admin/coupon/offShelf?couponId=
POST /api/admin/coupon/release
POST /api/admin/category/add
DELETE /api/admin/category/{categoryId}
POST /api/admin/category/{categoryId}
POST /api/admin/product-sync/rebuild/es
POST /api/admin/sync-task/retry?bizType=
```

### 后端接口状态与缺口（前端已用 `BACKEND-TODO` 标记）

1. **后台全站订单（已补）**：`GET /api/admin/order/page/list` 支持分页、状态、订单号、用户ID筛选；管理员取消待支付订单、管理员发货也已补。后台概览的全站统计暂未接。
2. **后台全量轮播**：`/api/banner/list` 只返回 active，停用后刷新消失。
3. **下单清购物车**：创建订单事务未清购物车，前端目前用 `/api/cart/clear` 补偿。
4. **运费规则（按决定暂保留）**：后端直接使用前端提交的 `freight`，没有统一算运费；当前作为优化点保留。
5. **支付**：`/api/pay/wxpay` 是桩，`pay/success` 由前端调用，仍为联调假支付。
6. **商品总数**：没有 count，后台概览只能显示前 100 条。
7. **错误上报**：没有统一收集端点，前端只能 toast。
8. **后台订单详情/全站统计**：本轮未补，后台列表只展示订单摘要。

### 后端安全现状

- `/api/upload/image` 在 `ShiroConfig` 里是 `anon`，未登录也能上传。
- `PUT /api/order/pay/success` 已补归属校验：只能支付当前登录用户自己的订单；仍是联调假支付。
- `/api/user/role/permission/get` 返回的 `SysUser` 包含密码哈希字段。
- OSS 密钥在 `application-dev.yml` 明文且已进过 git。

## 错误码速查

| code | 含义 |
|---|---|
| 1001 | 参数错误（包括非法 sortType / pageName、缺请求体） |
| 1404 | 请求的接口不存在 |
| 2001 / HTTP 401 | 未登录 / token 失效 |
| 2007 | 用户名已存在 |
| 2010 / HTTP 403 | 权限不足（非 ROLE_ADMIN 调管理接口） |
| 3001 | 商品不存在 |
| 6012 | 订单商品不在优惠券使用范围 |
| 9001 | 服务器内部异常 |
| 9002 | 系统繁忙 / 外部依赖超时（ES 不可用时部分接口返回 503 + 9002） |
