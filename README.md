# ye_shop · 后端

从零手写的 B2C 电商后端单体项目：Spring Boot 3 + MyBatis-Plus + MySQL + Redis/Redisson + Elasticsearch + RocketMQ + Netty + Shiro。

定位是**学习 / 作品项目**：重点在缓存、搜索、消息最终一致性、订单库存、优惠券并发这几条后端主线上把坑踩一遍。项目不是生产级系统，已知限制集中在第 9 节。

> **当前状态（2026-12-16）**
>
> - 订单和优惠券是当前体量最大的两个模块，后端能力已补齐并提交。
> - 全量单测：45 个用例，44 通过，1 个容器集成冒烟默认跳过。
> - 前后端本地联调已验证：后端可启动，前端可构建，Vite 代理可访问后端接口。
> - 前端工程在 `FrontEnd/`，已随根仓库一起管理；依赖、构建产物和 `.env` 由 `FrontEnd/.gitignore` 忽略；其文档见 `FrontEnd/README.md`。
> - 建库 / 建表 / CTE 造数脚本与图片导入脚本已完成；当前默认低数据版本为 24 张表、5 用户、70 分类、**1,200 商品、3,000 订单、120 张 400×400 WebP 商品图**。商品图源文件在 `image/products/`，按文件名导入，静态 URL 使用 `cat{分类ID}-01/02.webp`。`backup/20261216_before_rebuild/` 是更早的旧 34 表备份，不是当前 24 表数据版本。

---

## 目录

- [1. 项目概览](#1-项目概览)
- [2. 技术栈](#2-技术栈)
- [3. 目录结构](#3-目录结构)
- [4. 核心设计](#4-核心设计)
- [5. 数据模型](#5-数据模型)
- [6. 快速开始](#6-快速开始)
- [7. 接口与文档](#7-接口与文档)
- [8. 后台任务](#8-后台任务)
- [9. 已知限制与待办](#9-已知限制与待办)
- [10. 开发约定](#10-开发约定)
- [11. 最近的主线改动](#11-最近的主线改动)

---

## 1. 项目概览

**是什么**

前后端分离的单体后端，提供：

| 模块 | 内容 |
|---|---|
| 用户 | 注册 / 登录 / 刷新令牌 / 登出 / 个人信息 / 角色权限 / 收藏商品 |
| 商品 | 列表（游标 + 排序）、搜索、详情、上下架、规格价格、热门榜、相关推荐 |
| 分类 | 分类树（Caffeine + Redis）、后台增删改 |
| 购物车 | 增删改查 / 清空，Redisson 锁防并发覆盖 |
| 优惠券 | 领券（Lua 原子预扣 + MQ 异步落库）、我的券、固定时间券 / 领券后 N 天券、后台全量列表与上下架、过期状态流转 |
| 订单 | 下单、取消、支付成功、确认收货、详情、分页列表、各 tab 数量；后台全站列表 / 取消 / 发货 |
| 地址 | 增删改查 |
| 轮播图 | 前台列表 / 后台增删改与上下架 |
| 在线客服 | Netty WebSocket 长连接、会话列表、历史消息、未读数 |
| 图片 | 阿里云 OSS 上传 |
| 支付 | 占位实现：`/api/pay/wxpay` 只打日志，支付进度由 `/api/order/pay/success` 驱动 |
| 运维 | 商品索引全量重建、同步任务失败重投 |

**不是什么**

- 不是微服务：单体 + 外部中间件（Redis / ES / RocketMQ）。
- 不做物流：`order_tracking` 表暂不使用，后台发货只推进状态。
- 不做支付渠道和退款：没有微信 / 支付宝回调，也没有售后退款。
- 不做评论 / 点赞：`product_comment`、`product_comment_append` 是已从建表脚本排除的历史表，订单评价状态和前端“待评价” tab 是遗留逻辑。
- 不追求高可用集群：Redisson 锁与定时任务按多实例部署写过，但没有做压测与故障演练。
- 前端在本仓库：`FrontEnd/` 与后端一起管理，但 `node_modules`、构建产物和本地 `.env` 仍不提交。

**当前进度**

已完成并有验证记录的主线：商品缓存分层、ES 搜索与索引治理、本地消息表替代“先写库再发 MQ”、订单列表分页与 tab 计数、订单状态流转与后台订单管理、领券 Lua 原子预扣 / MQ 异步落库 / 领取状态展示、优惠券服务拆分、统一日志（traceId + Controller 访问日志）、接口异常收敛与 45 个单元测试。

---

## 2. 技术栈

| 分类 | 选型 |
|---|---|
| 语言 / 运行时 | Java 17 |
| 框架 | Spring Boot 3.3.0、Spring AOP、Bean Validation |
| 持久层 | MyBatis 3.5.16、MyBatis-Plus 3.5.6（分页插件、枚举 TypeHandler、自动填充） |
| 数据库 | MySQL 8（`ye_shop`） |
| 缓存 | Redis + Redisson（分布式锁、延迟队列、布隆过滤器、RBucket）、Caffeine（本地缓存） |
| 搜索 | Elasticsearch 9.3（`elasticsearch-java` + `rest-client`），ik 分词 |
| 消息 | RocketMQ 5（`rocketmq-spring-boot-starter` 2.3.2） |
| 认证授权 | Shiro 2.0.6（jakarta 模块）、JWT、Redis 存 refresh token |
| 实时通信 | Netty 4（WebSocket，路径 `/ws/chat`） |
| 转换 / 工具 | MapStruct 1.5.5、Lombok 1.18.32、Jackson |
| 文档 | Knife4j 4.5.0（OpenAPI 3） |
| 对象存储 | 阿里云 OSS SDK 3.17.4 |
| 日志 | SLF4J + Logback（MDC traceId，控制台 + 滚动文件） |
| 测试 | JUnit 5 + Mockito + AssertJ（`spring-boot-starter-test`） |

---

## 3. 目录结构

```text
ye_shop/
├── src/main/java/com/itxindeshang
│   ├── common/          # Result、ResultCode、PageResult、异常、常量、MapStruct Mapper、日志
│   ├── config/          # Caffeine、CORS、Jackson 等基础配置
│   ├── context/         # BaseContext：从请求线程取当前登录用户
│   ├── controller/      # admin / user；优惠券、订单、分类等按权限分包
│   ├── handler/         # GlobalExceptionHandler、ShiroExceptionHandler、JWT 认证处理器
│   ├── infrastructure/  # es / mq / netty / redis / mp / thread，第三方客户端封装
│   ├── job/             # init / delay / schedule / sync 后台任务
│   ├── mapper/          # MyBatis-Plus Mapper 接口
│   ├── pojo/            # entity / dto / vo / enums
│   ├── properties/      # 配置属性类
│   ├── security/        # ShiroConfig、JWTFilter、OptionalJWTFilter、CustomRealm
│   ├── service/         # 接口 + impl
│   └── util/            # JWTUtils、BloomFilterUtils、OSS 工具
├── src/main/resources
│   ├── application.yml  # 公共配置
│   ├── application-dev.yml  # 本地敏感配置（ignored，不入库）
│   ├── redisCache.yml   # 缓存 TTL 等
│   ├── lua/coupon.lua   # 领券 Lua
│   └── mapper/          # Mapper XML
├── src/test/java        # 纯单测 + 默认跳过的容器冒烟
├── docs/
│   ├── coupon-module.md # 优惠券最终业务口径、状态机、DDL、缓存和异步处理
│   └── HANDOVER.md      # 本地会话交接记录
├── sql/
│   ├── README.md                     # 脚本执行顺序与造数说明
│   ├── 01_create_database.sql        # 建库
│   ├── 02_create_tables.sql          # 建表（24 张）
│   ├── 03_seed_data.sql              # CTE 递归造数（主路径）
│   └── 99_drop_legacy_tables.sql     # 旧库历史表清理（默认不执行）
├── scripts/             # 本地图片导入、Python 备选造数脚本
├── image/products/      # 本地商品图源（按 一级分类/二级分类主图|细节图.webp，120 张）
├── backup/              # 更早的旧库 / 旧图备份（ignored，不入库）
├── FrontEnd/            # 前端工程（Vue 3 + Vite，已纳入根仓库）
├── pom.xml
└── README.md
```

`infrastructure` 下每个第三方依赖一个子包，业务层只依赖这里的封装，不直接碰客户端对象（ES client、Redisson、RocketMQTemplate 都在这一层）。

---

## 4. 核心设计

### 4.1 认证与授权：Shiro 双 Token

- `ShiroConfig` 维护过滤器链：登录 / 注册 / 刷新为 `anon`，商品 / 分类公共查询为 `anon`，商品详情为 `optionalJwt`（登录与否都能看，登录了才带收藏状态），其余 `/**` 走 `jwt`。
- 登录返回 `accessToken`（JWT，默认 2h）+ `refreshToken`（UUID，存 Redis 15 天）。刷新时**换发新的 refreshToken 并删除旧的**，实现一次性刷新与重放防护。每次签发 JWT 都带唯一 `jti`，避免同一秒重新登录复用已登出 token。
- 登出：`POST /api/user/logout`（jwt），请求头带当前 accessToken，`refreshToken` 可选。当前 refreshToken（仅当归属当前用户）会从 Redis 删除，当前 accessToken 写入 `login:blacklist:{sha256}` 黑名单直到其自然过期；JWTFilter 和 Netty WebSocket 握手都会校验黑名单。登出只失效当前会话，其他端已签发的 token 不受影响。
- 鉴权：`CustomRealm` 从库加载「用户 → 角色 → 权限」，放进 `SimpleAuthorizationInfo` 的是 `role_code` / `perm_code`（不是中文名——`@RequiresRoles` 只做字符串相等比较）。后台接口用 `@RequiresRoles(RoleConstant.ADMIN)` 限制角色；细粒度的 `@RequiresPermissions` 还没用起来，见第 9 节。
- 后台订单接口 `AdminOrderController` 是类级 `@RequiresRoles(ROLE_ADMIN)`；优惠券后台接口在 `CouponController` 的发布 / 上下架 / 全量列表方法上单独校验角色。
- 密码 BCrypt 加盐存储。
- 前端商城和后台登录都会保存 `refreshToken`（`ye_refresh_token` / `ye_admin_refresh_token`）；退出时先清本地会话，再带旧 accessToken 调登出接口，网络失败也不阻塞本地退出。

相关：`security/`、`LoginServiceImpl`、`LoginTokenBlacklist`、`JWTUtils`、`handler/JwtAuthenticationHandler`。

### 4.2 商品缓存分层

| 缓存 | key | TTL | 说明 |
|---|---|---|---|
| 商品静态 | `product:detail:{id}` | 24h | 名称、主图、价格、描述、规格结构 |
| 商品动态 | `product:dynamic:{id}` | 60s | 库存、销量、规格库存 |
| 分类树 | Caffeine + Redis | — | 本地一层挡热点，改动时刷新 |
| 热门榜 | Redis Hash（`product:hot`） | — | 由 ES 结果同步，见 4.3 |

要点：

- **下单不再删商品缓存**：订单只改库存 / 销量，属于动态部分，等它 60s 自然过期即可（早期版本删整条商品缓存，会把静态数据一起打穿）。
- **布隆过滤器**挡不存在的商品 ID：Redisson `RBloomFilter`，容量按配置、误判率 1%，启动时从库回填。
- **浏览量**：`SETNX product:view:{id}:{userId}`（7 天）做 UV 去重，命中才累加 Redis 计数并回写 DB。

相关：`ProductServiceImpl`、`BloomFilterUtils`、`RedisKeyGenerator`。

### 4.3 搜索与索引治理

- 索引 `product_index`，mapping 的**唯一出处**是 `EsIndexInitializerServiceImpl#initProductIndex()`：`name` 用 ik_max_word（搜索侧 ik_smart）、`price` 用 scaled_float、`status` 用 keyword、`image` 不索引。
- 启动时幂等初始化（存在则跳过，并清掉历史遗留的 `product_index_update_time` pipeline，避免 `updateTime` 被覆盖成写入时间）。
- 支持关键词检索、分类 / 价格区间过滤、按价格 / 销量 / 浏览排序、游标翻页（`search_after`）。
- `POST /api/admin/product-sync/rebuild/es`：全量重建（先确保索引存在，再批量回填）。
- 热门榜：ES 聚合结果同步到 Redis，**双缓冲**——先写 `copy` key（pipeline 批量），再单 key `RENAME` 原子切换；读侧只 `HGETALL` 主 key，永远读到完整快照，不会读到半份。

相关：`infrastructure/es/`、`job/sync/product/`、`ProductEsRepositoryImpl`。

### 4.4 数据一致性：本地消息表

商品变更不再“先写库再发 MQ”（消息一丢就永久不一致），改为：

```text
写商品 + 写 sync_task（同一事务）
        ↓
SyncTaskWorker（每 5s，Redisson 锁保证多实例只有一个在跑）
        ↓ 投递 MQ（product / sync-save）
ProductSyncSaveESConsumer → bulk 写 ES
```

- 失败按 `5s → 30s → 2min → 5min → 10min → 30min → 1h` 退避，累计 8 次转失败态（约 1.8h）。
- `POST /api/admin/sync-task/retry?bizType=`：把失败任务重新入队，不用手工写 SQL。
- 幂等：`sync_task` 上 `(biz_type, biz_id)` 唯一键。

相关：`job/sync/SyncTaskWorker`、`service/impl/ProductEsSyncServiceImpl`、`mapper/SyncTaskMapper`。

### 4.5 订单

**状态链路**

```text
pendingPayment 待支付
    │ 用户支付（当前为假支付）
    ▼
pendingShipment 待发货
    │ 管理员发货（PUT /api/admin/order/ship）
    ▼
pendingReceipt 待收货
    │ 用户确认收货（PUT /api/order/confirmReceipt，只允许本人）
    ▼
completed 已完成
```

- 数据库状态码：待支付 `1`、待发货 `3`、待收货 `4`、已完成 `5`、已取消 `6`；`pendingConfirm`、`afterSale`、`evaluated`、`reviewed` 是预留状态，不参与当前主链路。
- 前端「待评价」tab 保留，但 `pendingEvalPage` 只统计 `completed` 订单；当前不做评价 / 售后。
- **支付**：保留前端调用 `/api/pay/wxpay`（只打日志），随后调用 `/api/order/pay/success`。`paySuccess` 按订单号 + 当前用户查询，只允许待支付订单推进到待发货；重复调用返回“订单已处理”，不重复累计。支付成功后的优惠券核销、销量累加、商品同步任务在同一事务内完成，`markSalesSynced` 用影响行数做幂等闸门。
- **取消**：Redisson 延迟队列 15 分钟未支付自动取消；用户主动取消与管理员取消复用 `OrderCancelServiceImpl.cancelAndRestore` 同一个事务：状态 CAS + `stock_restored` 幂等 + 库存回补 + 优惠券回滚 + 商品同步任务。只允许取消待支付订单，已支付订单不退款。
- **后台订单**：全站分页列表支持 `status / orderNo / userId` 筛选；管理员取消也只允许待支付；管理员发货把 `pendingShipment → pendingReceipt` 并写 `deliverTime`。`AdminOrderServiceImpl` 不按当前管理员过滤。
- **用户订单**：创建、取消、支付成功、确认收货、详情、分页列表、各 tab 数量都在 `/api/order/**`，除创建时地址等校验外均按当前登录用户过滤。
- **列表**：`GET /api/order/page/list?pageName=&pageNum=&pageSize=`，状态条件、排序、`LIMIT` 全部下推数据库，`pageSize` 上限 50；不做整包缓存。列表接口的 `orderItems` 仍为空，只有详情接口回填商品明细。
- **角标**：`GET /api/order/page/count`，一条 `GROUP BY status` + 内存按页面枚举汇总。
- **运费**：由前端提交、后端直接采信（只校验非负），服务端统一计算留作优化点；不做物流字段 / 轨迹。
- 订单详情已补优惠金额、优惠券模板 ID、取消原因 / 时间、发货时间、收货时间；订单明细已补优惠分摊金额与实付金额。

相关：`OrderServiceImpl`、`OrderCancelServiceImpl`、`AdminOrderServiceImpl`、`CancelUnpaidOrderDelayJob`、`OrderMapper`。

### 4.6 优惠券

优惠券已按职责拆分，`CouponServiceImpl` 收薄为对外门面，外部接口和调用方保持不变：

| 组件 | 职责 |
|---|---|
| `CouponServiceImpl` | 门面，委托给下面各组件 |
| `CouponManageServiceImpl` | 后台发布、全量列表、上下架 |
| `CouponReceiveServiceImpl` | 领取、Lua 预扣、MQ、Redis 异常时的 DB 降级、异步落库 |
| `CouponCacheServiceImpl` | 模板 / 过期 ZSet 缓存、领取计数恢复、每 5 分钟对账 |
| `CouponQueryServiceImpl` | 领券中心、我的券、可用性展示 |
| `CouponRules` | 等级资格、有效期、领取状态纯规则 |

**模板状态**

| 状态 | 值 | 含义 |
|---|---:|---|
| `DRAFT` | 0 | 草稿，未发布，不可领 |
| `ON_SHELF` | 1 | 上架，可领 |
| `OFF_SHELF` | 2 | 下架，不可新领；已发券继续有效 |
| `EXPIRED` | 3 | 固定时间券有效期结束 |

**规则口径**

- **下架只停止继续领取，不撤销已发出的券**：已领取的券在 `OFF_SHELF` 状态下仍可用于下单。
- 没有“作废”链路：删除 `CouponStatusEnum.VOIDED`、`coupon_user.invalidated_count`。
- 没有退款链路：删除 `coupon_user.refunded_count`；`coupon.used_qty` 不再维护，已删除。
- 用户券计数不变量：`quantity = unused_count + locked_count + used_count + expired_count`。
- 只有 `ON_SHELF` 才能领取；领取还要校验 `releaseTime`、固定时间券的 `validStart / validEnd`、用户等级、`quantity == perUserQty`。
- **领取**走 Redis Lua 原子预扣 + RocketMQ 异步落库；Redis 不可用时保留数据库降级领取（Redisson 锁在事务外，`TransactionTemplate` 包住查重 / 扣名额 / 落券）。MQ 消费失败按 RocketMQ 重试 / DLQ 处理，**当前不自动同步落库，也不自动回退 Redis 预扣**，需要人工介入。
- **过期**：固定时间券到 `validEnd` 时，未使用用户券转过期、模板置 `EXPIRED`；领券后 N 天券按每张用户券自己的 `expireTime` 过期，模板不自动过期。定时恢复覆盖 `ON_SHELF` 和 `OFF_SHELF`。
- **下单使用**模板时只允许 `ON_SHELF` / `OFF_SHELF`；`DRAFT`、`EXPIRED` 拒绝。优惠券缓存未命中会回查数据库，但这不是领取链路的数据库降级。
- **订单取消**回滚券：用户券未过期退回 `unused_count`，已过期计入 `expired_count`，避免“过期后又退回可用”。
- 缓存失效放在事务提交之后；领券 MQ 落库成功后清对应用户券列表缓存。

**用户端展示**

- `GET /api/coupon/activity` 返回 `CouponActivityVO`，每次请求计算当前用户状态：
  - `receiveState`：`AVAILABLE / CLAIMED / PROCESSING / NOT_STARTED / ENDED / LEVEL_MISMATCH / SOLD_OUT`
  - 判定优先级：`CLAIMED > PROCESSING > LEVEL_MISMATCH > NOT_STARTED > ENDED > SOLD_OUT > AVAILABLE`
  - `CLAIMED` 查 `coupon_user`（包含历史已使用 / 已过期持有记录）；`PROCESSING` 查 Redis 领取集合，处理“已预扣但 MQ 未落库”的窗口。
- `GET /api/coupon/myList` 返回 `useScope`、`maxDiscount`、`couponStatus`、`usable`、`unusableReason`；结算页直接使用这些字段，不再回查活动列表拼模板。
- 管理端 `GET /api/admin/coupon/list` 直查数据库返回全部状态券，不走活动缓存；后台上下架 / 重新上架都基于这个列表操作。

相关：`CouponServiceImpl`、`CouponManageServiceImpl`、`CouponReceiveServiceImpl`、`CouponCacheServiceImpl`、`CouponQueryServiceImpl`、`CouponRules`、`CouponConsumer`、`CouponUseStatusChangeListener`。

### 4.7 在线客服

Netty 起 WebSocket 服务（`/ws/chat`），握手阶段用 JWT 校验并把 `userId → Channel` 注册进 `UserChannelManager`；点对点投递，离线消息落 `chat_message`，未读数按会话维护。

相关：`infrastructure/netty/`、`ChatServiceImpl`。

### 4.8 稳定性

ES 相关做了三层兜底（`ProductEsSyncServiceImpl#ensureIndexHealthy` 等）：

1. **启动不阻断**：索引初始化、热门榜预热都 try/catch，ES 挂了应用照样起（商品详情走 MySQL / Redis 不受影响）。
2. **每 5 分钟自愈**：索引不存在、或“库里非空而 ES 为 0 条” → 自动重建回填；mapping 与代码定义不一致 → 只 WARN（删索引是破坏性操作，交人工）。
3. **超时收敛**：RestClient 连接 5s / 读 10s（原来 yml 里是死配置，实际默认 30s）。

支付 / 订单的幂等已在上文；异常返回规范见 4.9，仍未解决项见第 9 节。

### 4.9 接口规范

- 统一响应：`Result<T>{ success, code, message, data }`，分页统一 `PageResult<T>{ list, total, pageNum, pageSize, totalPages }`。
- 错误码分段：`1xxx` 参数、`2xxx` 认证、`3xxx` 商品、`4xxx` 购物车、`5xxx` 优惠券、`6xxx` 订单、`8xxx` 数据库、`9xxx` 系统。全部在 `ResultCode` 一个枚举里。
- 全局异常：`GlobalExceptionHandler` + `ShiroExceptionHandler`，业务异常抛 `BusinessException`，不吞异常。
- 参数类错误统一 `400 + 1001`：参数校验失败、缺少必填参数、类型不匹配（`productId=abc`）、请求体缺失或非法 JSON（`HttpMessageNotReadableException`）都走同一种返回格式；路径不存在 `404 + 1404`，ES 不可用 `503 + 9002`。
- DTO 校验用 Jakarta Validation，entity ↔ VO 用 MapStruct，不手写 setter 堆。

### 4.10 日志与可观测

- `TraceIdFilter`（`OncePerRequestFilter`）：请求头带 `X-Trace-Id` 就复用，否则生成 16 位随机串；放进 MDC，响应头回写，`finally` 清理避免线程复用串号。
- `LogAspect`（`@Aspect`，切 Controller 公共方法）：一行访问日志记录 `类#方法 userId cost code`；业务异常和无权限记 WARN，未知异常记 ERROR（堆栈交给全局处理器打），**不打参数和返回值**，避免密码、手机号泄漏。
- `logback-spring.xml`：控制台 + `logs/app.log` 双写，按天 + 50MB 滚动，保留 7 天；日志目录可通过 `-DLOG_DIR=...` 覆盖。
- 代理：Shiro 只注册 `AuthorizationAttributeSourceAdvisor`，不再注册 `DefaultAdvisorAutoProxyCreator`；否则所有被代理 bean 会被再包一层，事务拦截执行两次。需要自调用走代理时用 `AopContext.currentProxy()`（已开启 `exposeProxy`）。

相关：`common/log/`、`logback-spring.xml`。

---

## 5. 数据模型

建库 / 建表 / CTE 造数脚本在 [`sql/`](sql/)，完整运行顺序见 [`sql/README.md`](sql/README.md)：

- [`sql/01_create_database.sql`](sql/01_create_database.sql)：创建 `ye_shop` 数据库。
- [`sql/02_create_tables.sql`](sql/02_create_tables.sql)：24 张表的完整 DDL。
- [`sql/03_seed_data.sql`](sql/03_seed_data.sql)：MySQL 8 CTE 递归造数（本次主路径）。
- [`sql/99_drop_legacy_tables.sql`](sql/99_drop_legacy_tables.sql)：旧库 10 张历史表清理脚本，仅旧库需要。

**新库保留 24 张表**：

- **代码在用（23 张）**：`address`、`banner`、`cart`、`category`、`chat_message`、`chat_session`、`collection`、`coupon`、`coupon_category`、`coupon_product`、`coupon_user`、`order`、`order_item`、`product`、`product_image`、`product_search_keyword`、`product_spec`、`sync_task`、`sys_permission`、`sys_role`、`sys_role_permission`、`sys_user`、`sys_user_role`。
- **预留（1 张）**：`order_tracking` 有实体但当前没有物流业务接口。

明确排除的 10 张历史表：`admin`、`consult(unuseable)`、`factory_info`、`faq`、`feedback`、`notice`、`operation_log`、`coupon_receive_log`、`product_comment`、`product_comment_append`。其中后两张是“项目不做评论”的遗留表。`ChatSessionMapper.xml` 原来有一个 `LEFT JOIN admin`，已同步去掉，客服会话只关联 `sys_user`。

> 本机开发库已按 01 / 02 重建为 24 张表，当前为低数据版本；旧 34 张库和旧图片备份在 `backup/20261216_before_rebuild/`（ignored，不提交）。DDL 已在临时库和本机验证：24 张表的列 / 索引 / 表选项与导出源一致。

核心表分组：

| 表 | 说明 |
|---|---|
| `sys_user` / `sys_role` / `sys_permission` / `sys_role_permission` / `sys_user_role` | RBAC |
| `product` / `product_spec` / `product_image` / `category` / `product_search_keyword` | 商品、规格、图片、分类、搜索词 |
| `cart` / `collection` | 购物车、收藏 |
| `coupon` / `coupon_user` / `coupon_product` / `coupon_category` | 优惠券模板、用户券、适用范围 |
| `order` / `order_item` / `order_tracking` | 订单主表、明细、物流（预留） |
| `address` / `banner` | 地址、轮播图 |
| `chat_session` / `chat_message` | 客服 |
| `sync_task` | 本地消息表（见 4.4） |

**建表脚本口径**：

- 由 2026-12-15 开发库 `SHOW CREATE TABLE` 导出整理。
- 已包含订单 / 优惠券最终字段与索引（`stock_restored`、`sales_synced`、`coupon_user.idx_coupon_id` 等）。
- 去掉 `AUTO_INCREMENT` 当前值，新库从 1 开始自增。
- 保留表级字符集 / 排序规则（多数为 `utf8mb4_unicode_ci`，`chat_*`、`order_tracking`、`sync_task` 为 `utf8mb4_0900_ai_ci`，`coupon_*` 关联表为 `utf8mb4_general_ci`），未做统一，避免改变现有比较语义。
- 去掉与表默认排序规则一致的列级 `COLLATE`；`order.order_no` 的 `utf8mb4_bin` 保留。
- 修正少量明显过时的注释（`sys_user.nickname`、`order.total_amount`、`order.status` 等），不改变字段、索引和默认值。
- `02` 不含 `DROP TABLE`，重复执行会因表已存在而失败；旧库清理使用 99 脚本。

**执行（本次本机实际顺序）**：

```bash
# 本机已有旧表时，确认不再需要当前演示数据后：
# DROP DATABASE IF EXISTS ye_shop;
# 1) 建库 + 建表
mysql -h 127.0.0.1 -u root -p < sql/01_create_database.sql
mysql -h 127.0.0.1 -u root -p < sql/02_create_tables.sql

# 2) 按文件名导入 120 张商品图，并生成分类图标 / 轮播图（需要 Pillow）
#    源图片：image/products/<一级分类>/<二级分类>主图.webp 和 ...细节图.webp
python scripts/fetch_images.py

# 3) CTE 造数（会 TRUNCATE 24 张表）
mysql -h 127.0.0.1 -u root -p < sql/03_seed_data.sql
```

> 造数后必须清 Redis（至少 `product:detail:*`、`product:dynamic:*`、`product:hot`、优惠券/用户券缓存）并重建 ES，否则商品详情、搜索和热门榜仍会读到旧数据。重建 ES 用管理员 token 调 `POST /api/admin/product-sync/rebuild/es`；本次结果 `dbCount=esCount=1200`。如果旧 ES 索引里有上一个大版本的文档，需要先删除 `product_index` 再重建，避免“DB 1200 条、ES 仍残留旧 ID”的假一致。

**CTE 造数 vs Python 造数**：

| 方案 | 入口 | 特点 | 运行方式 |
|---|---|---|---|
| CTE 主路径 | [`sql/03_seed_data.sql`](sql/03_seed_data.sql) | 纯 SQL + MySQL 8 递归 CTE。固定 RBAC / 分类用 INSERT，商品 / 规格 / 图片 / 订单 / 明细 / 购物车 / 收藏 / 客服用 `WITH RECURSIVE` 序列 + 公式生成。确定性、带完整注释，**本次实际使用** | `mysql ... < sql/03_seed_data.sql` |
| Python 备选 | [`scripts/seed_data.py`](scripts/seed_data.py) | 随机生成 INSERT SQL；表结构与 CTE 一致，默认也是 1200 商品 / 3000 订单 / 每商品 2 张图，品牌 / 价格 / 订单时间更随机 | `python scripts/seed_data.py --out target/seed.sql`，再 `mysql ... < target/seed.sql` |
| 图片准备 | [`scripts/fetch_images.py`](scripts/fetch_images.py) | 不是造数脚本。从 `image/products` 按文件名校验并复制 120 张 WebP，本地合成分类图 / 轮播图；需要 Pillow；不联网 | `python scripts/fetch_images.py` |

- **本次数据由 CTE 生成，Python 造数脚本仅作为备选在隔离库验证过**；`scripts/fetch_images.py` 负责本次图片导入与派生图。
- 源图片共 120 张（60 个二级分类各 1 张主图 + 1 张细节图），保持 400×400 WebP；脚本只检查文件名、格式和尺寸，不核对画面内容。
- 静态商品图统一为 `cat{分类ID}-01.webp` / `cat{分类ID}-02.webp`；中文源目录用于按文件名映射分类，不直接作为 URL，已实测中文静态路径在当前 Tomcat 下会返回 400。
- 商品名取所属分类名，与源文件名前缀一致（`手表`、`补胎工具` 也与图片文件名一致）；每个商品写入 2 行 `product_image`，封面按商品 ID 哈希选择主图或细节图。
- 图片脚本产出的 10 个分类图标（300×300 JPG）、1 个默认图标、5 张轮播图（1200×630 JPG）均由本地商品图裁剪 / 合成；映射清单写入 `target/image_manifest.json`（不入库）。当前演示图片来自本地 `image/products/`，正式发布前仍需确认素材授权。

---

## 6. 快速开始

### 6.1 前置依赖

| 依赖 | 说明 |
|---|---|
| JDK 17 | 必须；Lombok 1.18.32 在更高版本 JDK 上注解处理会失败（本项目在 JDK 24 上编译直接报 `TypeTag :: UNKNOWN`） |
| Maven 3.8+ | 或用 IDEA 自带 |
| MySQL 8 | 建库 `ye_shop` + 第 5 节的表 |
| Redis | Redisson 锁 / 延迟队列 / 布隆过滤器 / 各类缓存 |
| Elasticsearch 9 + ik 分词插件 | 索引由代码创建，不需要手工建 |
| RocketMQ 5（NameServer 9876） | 商品同步、领券消息 |
| Python 3（可选） | 运行演示数据 / 图片脚本 |

### 6.2 配置

- `src/main/resources/application.yml`：公共配置（数据源、Redis、ES、RocketMQ、JWT TTL、Netty 端口、Tomcat 线程数）。敏感项用 `${...}` 占位。
- `src/main/resources/application-dev.yml`：**本地敏感配置，未入库**（`.gitignore` 已忽略）。自己复制一份，填数据库账号、Redis 密码、JWT 密钥、OSS AK/SK。
- 当前 `application.yml` 中 MySQL 为 `localhost:3306`，Redis / ES / RocketMQ 指向开发机地址 `192.168.100.128`；换环境时改这里，或通过对应配置覆盖。
- 默认端口：HTTP 8080，Netty WebSocket 8888（本地开发常用 `--server.port=18080 --netty.port=18888` 避开占用）。
- `src/main/resources/redisCache.yml` 是缓存相关配置；`lua/coupon.lua` 是领券 Lua 脚本。

### 6.3 启动

```bash
# 编译（跳过测试）
mvn -DskipTests compile

# 运行
mvn spring-boot:run
# 或
mvn -DskipTests package
java -jar target/ye_shop-0.0.1-SNAPSHOT.jar --server.port=8080 --netty.port=8888
```

离线环境编译（本地仓库已就绪时）：

```bash
mvn -o -B -q -DskipTests compile
```

> 确保 `mvn -version` 和实际编译使用的是 JDK 17。

### 6.4 冒烟自检

按这个顺序打一遍，能覆盖主要链路（`{token}` 为登录返回的 `data.accessToken`）：

```bash
# 1. 登录
curl -X POST http://localhost:8080/api/user/login/account \
     -H "Content-Type: application/json" \
     -d '{"username":"zhangsan","password":"123456"}'

# 2. 商品详情（走缓存）
curl "http://localhost:8080/api/product/detail?productId=19&isLogin=false"

# 3. 搜索（走 ES）；sortType 可选 default / priceAsc / priceDesc / newest
curl "http://localhost:8080/api/product/search?sortType=priceAsc&querySize=10&keyword=餐桌"

# 4. 热门榜（Redis 快照）
curl "http://localhost:8080/api/product/hot?limit=10"

# 5. 订单分页 + 各页数量
curl "http://localhost:8080/api/order/page/list?pageName=allPage&pageNum=1&pageSize=10" -H "Authorization: Bearer {token}"
curl "http://localhost:8080/api/order/page/count" -H "Authorization: Bearer {token}"

# 6. 领券中心（当前用户状态）
curl "http://localhost:8080/api/coupon/activity" -H "Authorization: Bearer {token}"

# 7. 后台全站订单（需要管理员 token）
curl "http://localhost:8080/api/admin/order/page/list?pageNum=1&pageSize=10" -H "Authorization: Bearer {adminToken}"

# 8. 异常路径：缺请求体应返回 HTTP 400 + 业务码 1001（不是 500）
curl -i -X POST http://localhost:8080/api/user/login/account -H "Content-Type: application/json"
```

ES 不可用时：`detail` / `hot` 仍可用，`search` 会超时失败（见第 9 节）。

### 6.5 单元测试

`mvn test` 默认只跑不依赖中间件的单元测试（JDK 17，JUnit 5 + Mockito + AssertJ）：

```bash
mvn test
```

当前 45 个用例：

| 测试类 | 数量 | 覆盖内容 |
|---|---:|---|
| `OrderDiscountTest` | 11 | 满减 / 折扣 / 无门槛券、折扣封顶与取整、优惠分摊与尾差、实付不为负 |
| `CouponReceiveTest` | 14 | 领取前校验分支、Lua 返回码映射、Redis 异常降级 DB、MQ 发送失败回滚、两种券的过期时间 |
| `CouponUsabilityTest` | 2 | 下架券已发用户券仍可用、模板不可用判定 |
| `CouponActivityStateTest` | 4 | 领券中心用户状态与优先级 |
| `OrderStatusTransitionTest` | 9 | 管理员订单列表校验、管理员取消 / 发货、用户确认收货、支付归属校验 |
| `LoginLogoutTest` | 2 | 登出拉黑 accessToken、删除本人 refreshToken、拒绝删除他人 refreshToken |
| `LoginTokenBlacklistTest` | 2 | 黑名单指纹归一化、JWT 唯一 jti |
| `YeShopApplicationTests` | 1（默认跳过） | 启动完整 Spring 容器的冒烟测试 |

最近一次结果（2026-12-16）：

```text
Tests run: 45, Failures: 0, Errors: 0, Skipped: 1
BUILD SUCCESS
```

- 容器冒烟测试默认跳过；中间件都在线时可用 `mvn test -Dintegration.env=true` 打开。
- 单元测试不加载 `application-dev.yml`，不连接 MySQL / Redis / ES / RocketMQ；`src/test/resources/logback-test.xml` 关闭了预期异常分支的业务日志。

### 6.6 前端本地联调

前端工程在 `FrontEnd/web-app`（已纳入根仓库）：

```powershell
cd FrontEnd\web-app
npm install          # 首次
npm run dev          # http://127.0.0.1:5173，/api 代理到 8080
npm run build        # 产物在 web-app/dist
```

- 后端需要监听 HTTP `8080`，Netty WebSocket 默认 `8888`；Vite 默认代理目标见 `FrontEnd/web-app/.env.example` 的 `VITE_API_TARGET`。
- 前端页面与接口映射见 `FrontEnd/README.md`，接口契约和联调缺口见 `FrontEnd/web-app/API.md`、`FrontEnd/ISSUES.md`。

### 6.7 本次本地运行验证（2026-12-16）

- 数据库：24 张表、5 用户、70 分类、**1200 商品、3600 规格、2400 行商品图、3000 订单、6000 明细、100 购物车、500 收藏**；每个二级分类正好 20 个商品，每个商品正好 2 条图片记录。
- 图片：从 `image/products` 导入 **120 张 400×400 WebP**（120 个源文件与静态文件字节一致），静态名为 `cat11-01.webp ... cat70-02.webp`；另生成 10 个分类图标、1 个默认图标、5 张轮播图；数据库 135 个图片引用全部存在，HTTP 访问 120 个 WebP 返回 `image/webp`、15 个 JPG 返回 `image/jpeg`。
- ES / 缓存：Redis 已清空；删除含旧 2 万文档的 `product_index` 后按 DB 重建，结果 `dbCount=1200 / esCountAfter=1200 / consistent=true`，重启后热门榜为新商品。
- 接口：登录（zhangsan / admin）、分类树（10 一级 / 60 二级）、轮播（5）、热门榜（8）、商品流、分类商品（子分类 20 个）、搜索“手机”（20）、商品详情（2 图 / 3 规格）、领券中心（18）、我的券（8）、订单计数 / 已完成订单详情、后台全站订单（3000）、后台优惠券（20）、客服会话、购物车均实测通过。
- 前端：`npm run build` 通过（82 个模块）；Vite dev + 无头 Edge 检查了首页、商品详情、搜索、购物车、订单列表、订单详情、优惠券、个人中心、后台概览 / 订单 / 商品 / 优惠券 / 轮播图共 13 个页面，**0 个破图、0 个控制台错误**；首页轮播、分类图标、商品列表和详情缩略图均显示新图片。
- 备注：用户 2 的购物车数据库有 20 行，前端首次列表显示 19 个，因为其中 1 个商品 `status=0`，属正常的下架过滤；收藏 500、购物车总行数 100 已核对。
- 验证完成后测试进程已停止，未保留常驻服务。

> 这次数据是演示数据，不代表真实业务规模；页面截图和图片源清单在 `target/` 下（不入库）。

---

## 7. 接口与文档

启动后打开 Knife4j：<http://localhost:8080/doc.html>（Swagger UI：`/swagger-ui/index.html`）。

| 前缀 | 模块 |
|---|---|
| `/api/user/login/**`、`/api/user/refresh/**`、`/api/user/create/account` | 登录 / 刷新 / 注册（匿名） |
| `/api/user/logout` | 退出当前会话（jwt；`refreshToken` 可选） |
| `/api/user/**` | 个人信息、角色权限、收藏 |
| `/api/product/**` | 商品；公共查询走 `anon`，`/add`、`/update`、`/onShelf`、`/offShelf`、`/admin/keyword/*` 单独走 `jwt` + `@RequiresRoles("ROLE_ADMIN")` |
| `/api/category/**` | 分类树与后台维护 |
| `/api/cart/**` | 购物车 |
| `/api/coupon/**` | 领券中心、领取、我的券（用户） |
| `/api/admin/coupon/**` | 后台发布 / 全量列表 / 上下架（管理员） |
| `/api/order/**` | 下单、取消、支付成功、确认收货、详情、分页、计数（用户） |
| `/api/admin/order/**` | 后台全站订单列表、取消、发货（管理员） |
| `/api/address/**` | 地址 |
| `/api/banner/list`、`/api/admin/banner/**` | 前台轮播 / 后台维护 |
| `/api/chat/**` | 客服（配合 `ws://host:8888/ws/chat`） |
| `/api/admin/product-sync/rebuild/es` | 商品索引全量重建 |
| `/api/admin/sync-task/retry?bizType=` | 同步任务失败重投 |
| `/api/pay/wxpay` | 支付占位接口（前端调用保留，目前只打日志） |
| `/api/upload/image` | 图片上传（当前配置为匿名，见第 9 节） |

响应示例：

```json
{ "success": true, "code": 200, "message": "操作成功", "data": { "...": "..." } }
```

相关文档：

- [`docs/coupon-module.md`](docs/coupon-module.md)：优惠券最终业务口径、状态机、DDL、缓存和异步处理说明
- [`docs/HANDOVER.md`](docs/HANDOVER.md)：本地会话交接与验证记录
- [`sql/`](sql/)：建库、建表、CTE 造数与旧库清理脚本；执行顺序见 [`sql/README.md`](sql/README.md)
- `FrontEnd/README.md`、`FrontEnd/web-app/API.md`：前端工程说明与接口契约

---

## 8. 后台任务

| 任务 | 触发 | 做什么 |
|---|---|---|
| `ExecutorSyncHotProductCacheTask` | Cron `0 0/5 * * * ?` | 巡检 ES 索引健康度；从 ES 拉热门榜写 Redis（双缓冲） |
| `SyncTaskWorker` | 每 5s | 捞 `sync_task` 待投递任务 → 投 MQ；失败退避重试 |
| `CouponUseStatusChangeListener` | 常驻线程 | 监听 ZSet 的到期任务，驱动券状态流转 / 过期 |
| `CancelUnpaidOrderDelayJob` | Redisson 延迟队列 | 15 分钟未支付订单自动取消 |
| `CouponCacheServiceImpl.checkRedisAndRecover` | 每 5 分钟 | Redis 不可用则跳过；对账券库存 / receiveQty、重建已领用户集合 |
| `BloomFilterInitRunner` / `CouponRedisCacheInitRunner` | 启动 | 回填布隆过滤器、券模板缓存 |
| `EsIndexInitializerRunner` / `HotProductInitRunner` | 启动 | 幂等建索引、预热热门榜（失败不阻断启动） |

---

## 9. 已知限制与待办

**功能未完成 / 明确不做**

- **支付**：`/api/pay/wxpay` 是占位接口（只有日志），没有微信 / 支付宝，也没有退款；订单支付靠 `/api/order/pay/success` 手动触发。`pay/success` 已校验订单归属和状态。
- **订单列表不带商品项**：`OrderWithItemVO.orderItems` 在列表接口里是 `null`，需要一次 `IN` 查 `order_item` 后回填（避免 N+1）。后台订单详情、全站订单统计也未补。
- **运费**：继续由前端提交、后端直接采信，作为优化点；不做物流轨迹。
- **评论 / 售后**：项目不做评论 / 售后；当前 24 张表中已没有 `product_comment*` 表，订单评价状态仍作为预留状态保留。
- **优惠券历史券**：`myList` 只返回未使用和锁定中的记录，暂不返回已使用 / 已过期历史券。
- **优惠券 MQ 失败**：按人工介入处理，没有补偿后台入口 / 脚本；领取仍不改为同步落库。
- **后台优惠券编辑**：目前有发布、全量列表、上下架，没有完整的编辑表单 / 接口。
- **图片素材仅为演示**：商品图来自本地 `image/products/`，分类图标 / 轮播图由本地商品图裁剪 / 合成；静态图片目录被 `.gitignore` 忽略。正式发布前需要确认素材授权并决定是否随仓库分发。
- **首页轮播文案硬编码**：前端可见的“山野器物 / 秋季特辑”等文案写在 `HomeView.vue`，数据库 `banner.title` 只用于 alt / aria；要让图文完全对应，需要前端改为读接口字段。
- **后台概览不是全站统计**：`AdminOverview` 的订单 / 待支付 / 待发货仍按当前管理员账号统计；后台订单页本身是全站列表，全站统计接口未补。

**明确的坑（仍未解决）**

- 权限级鉴权还没用起来：角色级（`ROLE_ADMIN`）已生效，`@RequiresPermissions` 未使用——`sys_permission` 只有 `system`、`product:view`、`order:view`、`profile:view` 4 条，且 `ROLE_ADMIN` 只绑了 `system`。要做细粒度权限得先补权限数据，再给方法加注解。
- `/api/upload/image` 按配置是 `anon`，任何人都能往 OSS 上传图片（有流量与费用风险）。
- `querySize` / `limit` 无上限：`/api/product/scroll/query/list`（默认 80）、`/api/product/search` 与 `/category/list`（默认 20）、`/api/product/related`（默认 10）都能被传成大值，直接打到 ES 的 `size`。
- `ShiroExceptionHandler` 对 `AuthenticationException` 统一返回 `500 + 9001` 且没有日志，认证失败的具体原因看不到。
- `CouponMapper.selectActiveCoupons` 只按上架状态和发行时间筛选，固定时间券过期依赖状态监听把模板置为 `EXPIRED`；监听异常时对账任务可能选中已过期模板（仅用于恢复领取计数，领取接口仍会校验有效期）。
- 角色 / 权限缓存在 `login:user:{id}` Hash 里（TTL 1 天），改权限后要等缓存过期或手动删除才生效。
- 线程池配置分散在 `infrastructure/thread/` 的多个类里，队列与停机等待参数不一致，尚未统一治理。
- ES 没有熔断 / 降级标记：超时已收敛到 10s，但故障期间搜索类请求仍会等满超时。
- 前端暂无自动化测试；CI 未配置。
- 优惠券领取计数恢复任务在数据量大时逐条写入，代码里留了分批优化 TODO。

**下一步建议**

1. **真实素材与业务数据**：当前商品 / 订单 / 优惠券为演示数据，图片来自本地 `image/products/`；后续可补真实业务数据并确认图片素材授权。
2. 支付：真实微信支付预下单和回调（当前仍为假调用）。
3. 后台订单详情 / 全站统计。
4. 运费服务端统一计算。
5. 商品总数接口、后台商品编辑。
6. 优惠券剩余 backlog 按需处理（MQ 人工补偿、历史券展示等）。

**近期已修复**

- 商品后台接口缺少鉴权：`/api/product/add`、`/update`、`/onShelf`、`/offShelf`、`/admin/keyword/*` 现在走 `jwt` + `ROLE_ADMIN`。
- 不存在的路径返回 `404 + 1404`；ES 故障返回 `503 + 9002`；非法排序参数从 500 改为 `200 + 1001`。
- 登录查询漏 `sys_user.level` 导致等级券领取 500：已补，等级不匹配现在返回业务码 `5015`。
- 领券 DB 降级时“领券后 N 天券”过期时间错误且无事务：已按 `valid_mode` 分流并用事务包住降级领取。
- 领券 MQ 消费遇到“券已不存在”的消息无限重试：`CouponConsumer` 记 WARN 后确认消费。
- Shiro 多余自动代理创建器导致事务拦截两次：已移除，只保留 `AuthorizationAttributeSourceAdvisor`。
- 请求体缺失 / 非法 JSON、参数类型不匹配掉进 500：统一返回 `400 + 1001`。
- 商品详情图片重复：`ProductMapper.xml` 补 `image_id / image_product_id` 结果映射，前端图集对封面去重；低数据版详情图集为 2 张。

---

## 10. 开发约定

- **错误码**只维护 `ResultCode` 一个枚举，按段位分配，不新建第二套。
- **异常**用 `BusinessException`，不返回 `null` 糊过去；全局处理器兜底 `9xxx`。
- **分层**：controller 不写业务，service 不碰第三方客户端（走 `infrastructure`）。
- **缓存 key** 统一由 `RedisKeyGenerator` 生成，禁止在业务里拼字符串；ES 字段名统一用 `ProductDocument.Fields`。
- **提交信息**：Conventional Commits（`feat/fix/docs/test/refactor/perf/chore(scope): 中文描述`），一次提交一件事；本轮订单后端按接口拆成 9 个 commit。
- **AOP 陷阱**：`BeanPostProcessor` 必须用 `static @Bean` 声明；启动早期就被创建的 bean（如 `CustomRealm`）注入 service 时要加 `@Lazy`——否则被提前实例化的 service 拿不到事务代理，`@Transactional` 静默失效。
- **代理**：Shiro 只用 `AuthorizationAttributeSourceAdvisor` 校验 `@RequiresRoles`，不要再注册 `DefaultAdvisorAutoProxyCreator`；需要自调用走代理时用 `AopContext.currentProxy()`（`@EnableAspectJAutoProxy(exposeProxy = true)`）。
- **日志**：请求链路日志带 `traceId`；Controller 访问日志由 `LogAspect` 统一打，不在业务里重复打参数 / 返回值。
- **测试**：纯单测不启动 Spring、不连中间件；需要中间件的测试用 `@EnabledIfSystemProperty` 隔离，`mvn test` 默认只跑单测。
- **临时验证脚本与测试输出**放 `target/`（`mvn clean` 会清掉），不进版本库。
- `application-dev.yml` 是本地敏感配置，永不提交。
- **前端目录** `FrontEnd/` 已纳入根仓库；`node_modules`、构建产物和本地 `.env` 由 `FrontEnd/.gitignore` 忽略，提交时不要误带。
- **数据库 / 图片**：建库、建表、CTE 造数在 `sql/`，图片导入在 `scripts/fetch_images.py`；重新造数后必须清 Redis，并在旧索引有残留文档时先删除 `product_index` 再调重建接口。`backup/` 是本地备份，不提交。

---

## 11. 最近的主线改动

| 主题 | 做了什么 |
|---|---|
| 缓存拆分 | 商品详情拆静态（24h）/ 动态（60s），下单不再删商品缓存 |
| 一致性 | 本地消息表替代“先写库再发 MQ”，worker 投递 + 退避重试 + 死信重投 |
| ES 治理 | 索引 mapping 唯一出处、重建入口、pipeline 清理、启动不阻断、5 分钟自愈、超时收敛 |
| 热门榜 | 双缓冲 + `RENAME` 原子切换，消除同步期间读到空数据 |
| 订单后端补全 | 状态链路 `待支付 → 待发货 → 待收货 → 已完成`；管理员全站列表 / 取消 / 发货，用户确认收货；详情补金额与时间字段；`pendingEvalPage` 只统计已完成；支付成功补归属校验 |
| 订单拆分提交 | 按接口拆成 9 个后端 commit；前端改动只留在本地 `FrontEnd/` |
| 优惠券收口 | 下架不撤销已发券；删作废 / 退款 / `used_qty` 字段；补 `coupon_user.coupon_id` 索引；`myList` / 领券中心状态与可用性口径统一 |
| 优惠券后台 | 新增管理端全量列表，支持草稿 / 上架 / 下架 / 过期券筛选与上下架；管理员接口校验角色 |
| 优惠券拆分 | `CouponServiceImpl` 收薄为门面，拆成管理 / 领取 / 缓存 / 查询四个组件 + `CouponRules` 纯规则，接口和 Redis key / Lua / 事务边界不变 |
| 数据库与造数 | 建库 / 建表 / CTE 造数脚本入库（24 张表）；当前低数据版含 1200 商品、3600 规格 / 2400 图片行、3000 订单；造数后清 Redis 并重建 ES |
| 演示图片 | `scripts/fetch_images.py` 从 `image/products` 按文件名导入 120 张 400px WebP；静态名 `cat{分类ID}-01/02.webp`；分类图标 / 轮播图由本地商品图派生；商品名取分类名 |
| 图集去重 | 商品详情 SQL 补 `image_id / image_product_id` 映射；前端图集对封面去重，修复商品详情重复图 |
| 退出登录 | 新增 `POST /api/user/logout`：拉黑当前 accessToken、删除本人 refreshToken；前端商城 / 后台退出都调用后端；JWT 增加唯一 jti |
| 测试与错误处理 | 补订单状态流转、后台订单、优惠券可用性 / 活动状态、登出与 token 黑名单等单测，共 45 个；请求体 / 参数类型异常统一 400 + 1001 |
| 支付占位 | 新增 `/api/pay/wxpay` 假接口，保留前端支付调用链 |

每项的验证记录（改前 / 改后实测数据、单测日志）在开发机的 `target/` 下，随 `mvn clean` 消失，属于开发过程材料，不进仓库。
