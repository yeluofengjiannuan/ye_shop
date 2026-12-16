# ye_shop

从零手写的 B2C 电商项目：Spring Boot 3 单体后端 + Vue 3 + Vite 前端。重点覆盖缓存、搜索、消息最终一致性、订单库存和优惠券并发。

默认演示数据：24 张表、1,200 商品、3,000 订单、120 张 400×400 WebP 商品图。

## 目录

- [1. 项目概览](#1-项目概览)
- [2. 技术栈](#2-技术栈)
- [3. 目录结构](#3-目录结构)
- [4. 核心设计](#4-核心设计)
- [5. 数据模型](#5-数据模型)
- [6. 快速开始](#6-快速开始)
- [7. 接口与文档](#7-接口与文档)
- [8. 后台任务](#8-后台任务)
- [9. 已知限制](#9-已知限制)
- [10. 开发约定](#10-开发约定)

---

## 1. 项目概览

| 模块 | 能力 |
|---|---|
| 用户 | 注册、登录、刷新令牌、登出、个人信息、角色权限、收藏 |
| 商品 | 游标列表与排序、ES 搜索、详情、规格价格、上下架、热门榜、相关推荐 |
| 分类 | 分类树（Caffeine + Redis）、后台维护 |
| 购物车 | 增删改查、清空；Redisson 锁防并发覆盖 |
| 优惠券 | 领券、我的券、固定时间券 / 领券后 N 天券、后台全量列表与上下架、过期流转 |
| 订单 | 下单、取消、支付成功、确认收货、详情、分页、tab 计数；后台全站列表 / 取消 / 发货 |
| 地址 / 轮播 | 地址增删改查；前台轮播、后台维护 |
| 在线客服 | Netty WebSocket 长连接、会话列表、历史消息、未读数 |
| 运维 | 商品索引全量重建、同步任务失败重投、图片上传 |

项目边界：

- 单体应用 + 外部中间件（Redis / Elasticsearch / RocketMQ），未做微服务和高可用集群。
- 支付只保留联调占位链路，未接真实支付渠道和退款；`order_tracking` 表预留但暂无物流业务；不做评论 / 售后。
- 前端工程在 `FrontEnd/`，与后端统一由根仓库管理；`node_modules`、构建产物和本地 `.env` 不入库。

---

## 2. 技术栈

| 分类 | 选型 |
|---|---|
| 语言 / 框架 | Java 17、Spring Boot 3.3.0、Spring AOP、Bean Validation |
| 数据 | MySQL 8（`ye_shop`）、MyBatis 3.5.16、MyBatis-Plus 3.5.6 |
| 缓存 | Redis + Redisson、Caffeine |
| 搜索 / 消息 | Elasticsearch 9.3（ik 分词）、RocketMQ 5 |
| 认证 / 实时通信 | Shiro 2.0.6、JWT、Netty 4 WebSocket |
| 文档 / 对象存储 | Knife4j 4.5.0、阿里云 OSS SDK 3.17.4 |
| 转换 / 日志 / 测试 | MapStruct 1.5.5、Lombok、SLF4J + Logback、JUnit 5 + Mockito + AssertJ |

---

## 3. 目录结构

```text
ye_shop/
├── src/main/java/com/itxindeshang/
│   ├── controller/ service/ mapper/ pojo/     # 业务分层
│   ├── security/ handler/ context/            # 鉴权、异常与当前登录用户
│   ├── infrastructure/                        # es / mq / netty / redis / mp / thread
│   └── job/ config/ util/ common/
├── src/main/resources/
│   ├── application.yml                        # 公共配置
│   ├── application-dev.yml                    # 本地敏感配置（ignored）
│   ├── lua/coupon.lua
│   ├── mapper/                                # Mapper XML
│   └── static/images/                         # 商品图、分类图标、轮播图
├── src/test/java/                             # 单测 + 默认跳过的容器冒烟
├── sql/                                       # 建库、建表、CTE 造数
├── docs/coupon-module.md                      # 优惠券业务口径与实现说明
├── FrontEnd/                                  # Vue 3 + Vite 前端
├── image/products/                            # 本地商品图源（ignored）
├── pom.xml
└── README.md
```

第三方客户端统一收口在 `infrastructure`，业务层不直接依赖 ES client、Redisson 或 RocketMQTemplate。

---

## 4. 核心设计

### 4.1 认证与授权

- `ShiroConfig`：登录、注册、刷新和公共商品 / 分类查询走 `anon`；商品详情走 `optionalJwt`；其余请求走 `jwt`。
- 登录返回 `accessToken`（JWT，默认 2h，每次签发带唯一 `jti`）和 `refreshToken`（UUID，存 Redis 15 天）。刷新时换发新 refreshToken 并删除旧值，防止重放。
- 登出接口 `POST /api/user/logout`：将当前 accessToken 按 SHA-256 指纹写入黑名单直到自然过期，并删除当前用户的 refreshToken。JWTFilter 和 Netty WebSocket 握手都会检查黑名单；只失效当前会话。
- `CustomRealm` 从数据库加载用户 → 角色 → 权限，授权使用 `role_code / perm_code`；后台订单、商品写接口和优惠券管理接口校验 `ROLE_ADMIN`。密码使用 BCrypt 存储。

### 4.2 缓存与搜索

| 缓存 | key | TTL | 说明 |
|---|---|---|---|
| 商品静态 | `product:detail:{id}` | 24h | 名称、主图、价格、描述、规格结构 |
| 商品动态 | `product:dynamic:{id}` | 60s | 库存、销量、规格库存 |
| 分类树 | Caffeine + Redis | — | 本地一层挡热点，改动时失效 |
| 热门榜 | `product:hot` | — | ES 热门结果快照 |

- 下单只影响动态缓存，等 TTL 自然过期，不再删除整条商品缓存。
- Redisson 布隆过滤器挡不存在的商品 ID，启动时回填；`SETNX product:view:{id}:{userId}` 做 7 天 UV 去重。
- ES 索引 `product_index` 的 mapping 唯一出处是 `EsIndexInitializerServiceImpl`；支持关键词、分类 / 价格过滤、价格 / 销量 / 浏览排序和 `search_after` 游标。
- 热门榜使用双缓冲：先写 `copy` key，再 `RENAME` 原子切换，避免读到半份快照。
- 索引可通过 `POST /api/admin/product-sync/rebuild/es` 全量重建。

### 4.3 数据一致性：本地消息表

```text
写商品 + 写 sync_task（同一事务）
        ↓
SyncTaskWorker（每 5s，Redisson 锁）
        ↓ 投递 MQ（product / sync-save）
ProductSyncSaveESConsumer → bulk 写 ES
```

- 失败按 `5s → 30s → 2min → 5min → 10min → 30min → 1h` 退避，累计 8 次后转失败态。
- `sync_task` 以 `(biz_type, biz_id)` 唯一键保证幂等；失败任务可调 `POST /api/admin/sync-task/retry?bizType=` 重投。

### 4.4 订单

状态链路：`pendingPayment 待支付 → pendingShipment 待发货 → pendingReceipt 待收货 → completed 已完成`；已取消为 `canceled`。

- **支付**：`/api/pay/wxpay` 只打日志，随后由 `/api/order/pay/success` 推进订单；`paySuccess` 校验订单归属和状态，支付成功后的优惠券核销、销量累加和商品同步任务在同一事务内完成。
- **取消**：Redisson 延迟队列 15 分钟未支付自动取消；是否取消以状态 CAS 判断。用户取消与管理员取消复用同一回滚逻辑：库存回补、优惠券回滚、商品同步任务，`stock_restored` 保证幂等；只允许取消待支付订单。
- **后台订单**：`/api/admin/order/**` 提供全站分页列表（状态、订单号、用户 ID）、管理员取消和发货；发货推进到待收货并记录 `deliverTime`。
- **用户订单**：`/api/order/**` 提供创建、取消、支付成功、确认收货、详情、分页列表和分类计数，除创建校验外均按当前登录用户过滤。
- 订单列表查询和计数下推到数据库，`pageSize` 上限 50；列表暂不带订单明细，详情接口回填。
- 运费当前由前端计算后提交、后端校验非负后采信，服务端统一计算留作优化点。

### 4.5 优惠券

`CouponServiceImpl` 是对外门面，拆分为 `CouponManageServiceImpl`（后台管理）、`CouponReceiveServiceImpl`（领取与异步落库）、`CouponCacheServiceImpl`（缓存与对账）、`CouponQueryServiceImpl`（用户查询）和 `CouponRules`（纯规则）。

状态：`DRAFT 0` 草稿、`ON_SHELF 1` 上架、`OFF_SHELF 2` 下架、`EXPIRED 3` 已过期。

- 只有 `ON_SHELF` 可以领取；下架只停止新领，已发出的券继续有效。
- 不设作废 / 退款链路，也不维护 `coupon.used_qty`；用户券计数满足 `quantity = unused_count + locked_count + used_count + expired_count`。
- 领取走 Redis Lua 原子预扣 + RocketMQ 异步落库；Redis 不可用时保留数据库降级（Redisson 锁 + 事务）。MQ 消费失败按重试 / 死信处理，当前需要人工介入。
- 固定时间券到 `validEnd` 时未使用用户券转过期、模板置 `EXPIRED`；领券后 N 天券按每张用户券的 `expireTime` 过期。
- 订单取消时，未过期的用户券退回 `unused_count`，已过期计入 `expired_count`。
- `GET /api/coupon/activity` 计算当前用户领取状态：`AVAILABLE / CLAIMED / PROCESSING / NOT_STARTED / ENDED / LEVEL_MISMATCH / SOLD_OUT`；`GET /api/coupon/myList` 返回 `useScope`、`maxDiscount`、`couponStatus`、`usable`、`unusableReason`。
- 管理端 `GET /api/admin/coupon/list` 直查数据库返回全部状态券，支持上下架；完整优惠券编辑尚未实现。

### 4.6 客服、稳定性与可观测

- **客服**：Netty WebSocket 路径 `/ws/chat`，握手阶段校验 JWT 并注册 `userId → Channel`；离线消息落 `chat_message`，未读数按会话维护。
- **ES 兜底**：启动不阻断；每 5 分钟检查索引，必要时自动重建；mapping 不一致只告警；RestClient 连接 5s、读 10s。
- **接口规范**：响应统一为 `Result<T>{ success, code, message, data }`，错误码集中在 `ResultCode`（`1xxx` 参数、`2xxx` 认证、`3xxx` 商品、`4xxx` 购物车、`5xxx` 优惠券、`6xxx` 订单、`8xxx` 数据库、`9xxx` 系统）；参数错误统一 `400 + 1001`。
- **日志**：`TraceIdFilter` 处理 `X-Trace-Id` 和 MDC；`LogAspect` 记录 Controller 访问日志但不打印参数和返回值；Logback 写控制台和滚动文件。

---

## 5. 数据模型

脚本在 [`sql/`](sql/)，执行顺序见 [`sql/README.md`](sql/README.md)：

- [`01_create_database.sql`](sql/01_create_database.sql)：创建 `ye_shop` 数据库。
- [`02_create_tables.sql`](sql/02_create_tables.sql)：24 张表的 DDL。
- [`03_seed_data.sql`](sql/03_seed_data.sql)：MySQL 8 递归 CTE 造数，会 `TRUNCATE` 全部表。

24 张表分为：RBAC 5 张、商品相关 5 张、购物车 / 收藏 2 张、优惠券 4 张、订单 3 张（`order_tracking` 预留）、地址 / 轮播 2 张、客服 2 张、`sync_task` 1 张。

种子数据：

| 数据 | 规模 |
|---|---:|
| 用户 / 角色 / 权限 | 5 / 2 / 4 |
| 分类（一级 / 二级） | 10 / 60 |
| 商品 / 规格 / 商品图 | 1,200 / 3,600 / 2,400 行（120 个 WebP 文件） |
| 订单 / 订单明细 | 3,000 / 6,000 |
| 地址 / 轮播 | 10 / 5 |
| 优惠券模板 / 用户券 | 20 / 40 |
| 购物车 / 收藏 | 100 / 500 |

```bash
mysql -h 127.0.0.1 -u root -p < sql/01_create_database.sql
mysql -h 127.0.0.1 -u root -p < sql/02_create_tables.sql
mysql -h 127.0.0.1 -u root -p < sql/03_seed_data.sql
```

- 120 张 400×400 WebP 商品图已提交在 `src/main/resources/static/images/`，商品图 URL 形如 `/images/product/cat11-01.webp`；源图在本地 `image/products/`，已被 `.gitignore` 忽略。
- 重新造数后需清理 Redis 中的商品、优惠券缓存并重建 ES：用管理员 token 调 `POST /api/admin/product-sync/rebuild/es`。如果旧索引里还有大版本残留文档，先删除 `product_index` 再重建。
- 默认数据是确定性演示数据，每个二级分类 20 个商品、每个商品 2 条图片记录。

---

## 6. 快速开始

### 6.1 环境

| 依赖 | 说明 |
|---|---|
| JDK 17 | 必须；项目在当前 Lombok 版本下使用更高版本 JDK 编译会失败 |
| Maven 3.8+ | 或使用 IDEA 内置 Maven |
| MySQL 8 | 建库 `ye_shop` 并执行 `sql/` |
| Redis | 锁、延迟队列、布隆过滤器、缓存 |
| Elasticsearch 9 + ik | 索引由应用创建 |
| RocketMQ 5 | NameServer 默认 9876，用于商品同步和领券消息 |

### 6.2 配置与启动

- `application.yml` 是公共配置；`application-dev.yml` 是本地敏感配置，已被忽略，需按自己的 MySQL、Redis、ES、RocketMQ、JWT 和 OSS 配置补齐。
- 默认 HTTP 端口 `8080`，Netty WebSocket 端口 `8888`；可用 `--server.port`、`--netty.port` 覆盖。
- 本地敏感配置（数据库密码、JWT 密钥、OSS AK/SK 等）不要提交。

```bash
mvn -DskipTests compile
mvn spring-boot:run

# 或打包后运行
mvn -DskipTests package
java -jar target/ye_shop-0.0.1-SNAPSHOT.jar
```

离线环境可在 Maven 命令中加 `-o`，并确认 `mvn -version` 实际使用的是 JDK 17。

### 6.3 测试

```bash
mvn test
```

默认运行 45 个用例：44 个通过，1 个需要完整 Spring 容器的集成冒烟默认跳过。中间件在线时可用 `mvn test -Dintegration.env=true` 打开集成测试。单元测试不连接 MySQL / Redis / ES / RocketMQ。

### 6.4 前端

前端需要 Node.js 18+，后端 HTTP `8080` 和 WebSocket `8888` 启动后：

```powershell
cd FrontEnd\web-app
npm ci
npm run dev
```

详见 [`FrontEnd/README.md`](FrontEnd/README.md)。启动后接口文档地址：<http://localhost:8080/doc.html>。

---

## 7. 接口与文档

| 前缀 | 模块 |
|---|---|
| `/api/user/login/**`、`/api/user/refresh/**`、`/api/user/create/account` | 登录 / 刷新 / 注册（匿名） |
| `/api/user/logout` | 退出当前会话（JWT） |
| `/api/user/**` | 个人信息、角色权限、收藏 |
| `/api/product/**` | 商品查询；写接口和关键词管理需要 `ROLE_ADMIN` |
| `/api/category/**` | 分类树与后台维护 |
| `/api/cart/**` | 购物车 |
| `/api/coupon/**`、`/api/admin/coupon/**` | 用户领券 / 我的券；后台发布、列表、上下架 |
| `/api/order/**`、`/api/admin/order/**` | 用户订单；后台全站订单、取消、发货 |
| `/api/address/**` | 地址 |
| `/api/banner/list`、`/api/admin/banner/**` | 前台轮播 / 后台维护 |
| `/api/chat/**` | 客服（配合 `ws://host:8888/ws/chat`） |
| `/api/admin/product-sync/rebuild/es`、`/api/admin/sync-task/retry` | 索引重建、同步任务重投 |
| `/api/pay/wxpay`、`/api/upload/image` | 支付占位、图片上传 |

相关文档：

- [`docs/coupon-module.md`](docs/coupon-module.md)：优惠券业务口径、状态机、DDL、缓存和异步处理。
- [`FrontEnd/README.md`](FrontEnd/README.md)、[`FrontEnd/web-app/API.md`](FrontEnd/web-app/API.md)、[`FrontEnd/ISSUES.md`](FrontEnd/ISSUES.md)：前端启动、接口契约和已知问题。
- [`sql/README.md`](sql/README.md)：SQL 执行顺序和造数说明。

---

## 8. 后台任务

| 任务 | 触发 | 做什么 |
|---|---|---|
| `ExecutorSyncHotProductCacheTask` | 每 5 分钟 | 巡检 ES 索引健康度，拉取热门榜写 Redis |
| `SyncTaskWorker` | 每 5 秒 | 投递 `sync_task` 到 MQ，失败退避重试 |
| `CouponUseStatusChangeListener` | 常驻线程 | 监听券到期任务并推进券状态 / 过期 |
| `CancelUnpaidOrderDelayJob` | Redisson 延迟队列 | 15 分钟未支付订单自动取消 |
| `CouponCacheServiceImpl.checkRedisAndRecover` | 每 5 分钟 | Redis 可用时对账券库存和领取计数 |
| `BloomFilterInitRunner`、`CouponRedisCacheInitRunner` | 启动 | 回填布隆过滤器、加载券模板缓存 |
| `EsIndexInitializerRunner`、`HotProductInitRunner` | 启动 | 幂等初始化 ES 索引、预热热门榜 |

---

## 9. 已知限制

- **支付**：没有真实支付渠道和退款链路；订单支付由前端依次调用 `/api/pay/wxpay` 和 `/api/order/pay/success` 驱动。
- **订单**：列表不返回 `orderItems`；后台订单详情和全站统计接口尚未补，后台概览仍按当前管理员账号统计。运费仍由前端提交。
- **优惠券**：`myList` 只返回未使用 / 锁定中的券；MQ 消费失败没有自动补偿入口；管理端没有完整编辑表单。
- **鉴权与上传**：`@RequiresPermissions` 细粒度鉴权尚未启用；`/api/upload/image` 目前配置为匿名上传；角色权限缓存 TTL 为 1 天。
- **查询与稳定性**：部分列表的 `querySize` / `limit` 没有上限；ES 没有熔断，故障时搜索请求会等待超时；认证失败返回 `500 + 9001` 且缺少原因日志。
- **测试与工程化**：前端暂无自动化测试，CI 未配置；线程池配置分散在多个类中，尚未统一治理。
---

## 10. 开发约定

- 错误码只在 `ResultCode` 维护；业务异常用 `BusinessException`，全局异常处理器兜底。
- 分层保持 controller 不写业务、service 不直接调用第三方客户端；缓存 key 用 `RedisKeyGenerator`，ES 字段名用 `ProductDocument.Fields`。
- Shiro 只注册 `AuthorizationAttributeSourceAdvisor`；需要自调用代理时用 `AopContext.currentProxy()`，避免事务代理失效。
- 请求链路日志带 `traceId`；Controller 访问日志统一由 `LogAspect` 输出，不在业务层重复打印参数和返回值。
- 单测不启动 Spring、不连中间件；需要中间件的测试用系统属性隔离。
- `application-dev.yml` 永不提交；临时输出放 `target/`；前端依赖和构建产物不入库。
- 图片、数据库脚本和前端文档都随根仓库管理；`image/`、`backup/`、`target/` 等本地目录保持忽略。
