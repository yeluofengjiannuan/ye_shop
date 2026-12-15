# 优惠券模块最终逻辑

> 适用范围：`src/main/java/com/itxindeshang` 优惠券与订单模块
> 最近确认：2026-12-15
> 本文是优惠券状态的唯一口径，后续改上架、下架、过期、下单、缓存前先看这里。

## 1. 设计原则

1. **下架只停止继续领取，不撤销已经发出去的券。**
2. 用户券是否可用，由**用户券自身有效期**和**模板是否处于可用状态**决定。
3. 没有“作废”链路：不提供后台强制作废已领取优惠券的操作。
4. 没有退款链路：不维护退款数量字段。
5. 领取仍走 Redis 预扣 + MQ 异步落库；消费彻底失败按人工介入处理，不改成同步落库。
6. Redis 只做领取并发控制和缓存，`coupon` / `coupon_user` 表是最终数据事实。
7. 缓存失效放在事务提交之后，避免提交前清缓存又被旧数据回填。

## 2. 数据模型

### 2.1 `coupon` 模板状态

| 状态 | 值 | 含义 |
|---|---:|---|
| `DRAFT` | 0 | 草稿，未发布，不可领 |
| `ON_SHELF` | 1 | 上架，可领 |
| `OFF_SHELF` | 2 | 下架，不可新领；已发券继续有效 |
| `EXPIRED` | 3 | 固定时间券有效期结束 |

删除 `VOIDED(4)`。

### 2.2 `coupon_user` 用户券计数

保留：

- `quantity`：总共领取数量
- `unused_count`：未使用
- `locked_count`：下单锁定中
- `used_count`：已核销
- `expired_count`：已过期

删除：

- `invalidated_count`（随“作废”链路移除）
- `refunded_count`（无退款链路）

字段不变量：

```text
quantity = unused_count + locked_count + used_count + expired_count
```

`coupon.used_qty` 目前代码没有维护，也删除；模板级统计如需使用，后续从 `coupon_user.used_count` 汇总。

### 2.3 建表变更

```sql
ALTER TABLE coupon_user DROP COLUMN invalidated_count;
ALTER TABLE coupon_user DROP COLUMN refunded_count;
ALTER TABLE coupon DROP COLUMN used_qty;

-- coupon_user 的下架清理、过期任务都按 coupon_id 查
ALTER TABLE coupon_user ADD INDEX idx_coupon_id (coupon_id);
```

当前开发库中 `coupon_user.invalidated_count > 0` 和 `coupon.status = 4` 的记录均为 0，删除前请再确认一次。

## 3. 模板状态流转

```text
DRAFT --上架--> ON_SHELF
ON_SHELF --下架--> OFF_SHELF
OFF_SHELF --重新上架--> ON_SHELF（validEnd 未到）
ON_SHELF / OFF_SHELF --固定时间券 validEnd 到期--> EXPIRED
```

规则：

- 只有 `ON_SHELF` 才能领取。
- `OFF_SHELF` 不在领券中心返回，领取接口拒绝，但用户已领取的券继续可用。
- `OFF_SHELF` 允许重新上架，前提是固定时间券没有过期。
- 上架时如果固定时间券 `validEnd <= now`：模板置为 `EXPIRED`，返回优惠券已过期。
- 上架一个已经处于 `ON_SHELF` 的模板：不允许重复上架。
- 不提供任何 `VOIDED` 状态和“强制作废已领券”的操作。
- 领券后 N 天券没有模板级过期，模板只会处于 `ON_SHELF` / `OFF_SHELF`；过期发生在每张用户券上。

## 4. 领取

领取接口必须校验：

- 优惠券存在
- 模板状态为 `ON_SHELF`
- `releaseTime <= now`（当前代码缺这一步，需要补）
- `validStart <= now`（固定时间券开始前不能领）
- `validEnd >= now`（固定时间券结束后不能领）
- 用户等级满足 `userLimitType`
- `quantity == perUserQty`

通过后延续现有异步链路：

```text
Redis Lua 预扣
  -> 发送领券 MQ
  -> 返回“已受理”
  -> Consumer 落 coupon_user，增加 coupon.receive_qty
  -> 领券后 N 天券把 couponUserId 放入过期 ZSet
```

用户券 `expireTime`：

- 固定时间券：`coupon.validEnd`
- 领券后 N 天券：消费者实际落库时间 + `validDays`

消费失败按现有 RocketMQ 重试；重试耗尽进入 DLQ，由人工处理，不自动改回同步落库。

## 5. 下架 / 重新上架

### 5.1 下架

`ON_SHELF -> OFF_SHELF`：

- 不改动任何 `coupon_user` 计数，不把用户券置为无效
- 不删除 `coupon:detail`，并把缓存里的模板状态更新为 `OFF_SHELF`
- 删除/失效 `coupon:activity`
- 从 `couponActivityUnBeginZSet` 移除该券
- **保留**固定时间券的有效期 ZSet
- **保留**领券后 N 天券的用户券过期 ZSet
- **不清** Redis 领取计数（`stock` / `received` / `receiveQty`），避免冲掉在途领取预扣
- 事务提交后清理持有该券用户的 `coupon:user:list:{userId}` 缓存

下架后用户已领的券仍可用于下单，但新用户不能再领。

### 5.2 重新上架

`OFF_SHELF -> ON_SHELF`：

- 不恢复任何 `invalidated` 数据（该字段已删除）
- 写回 `coupon:detail` 并把状态置为上架
- 固定时间券：重新确保其在有效期 ZSet 中
- 领券后 N 天券：重新确保已发用户券的过期 ZSet 存在
- 若 `releaseTime > now`：加入 `couponActivityUnBeginZSet`
- 否则：清 `coupon:activity` 并确保领取计数已预热
- 事务提交后清理持有该券用户的 `coupon:user:list:{userId}` 缓存

重新上架不能把已有 Redis 领取计数直接覆盖回 DB 值，只做缺失补齐。

## 6. 过期

### 6.1 固定时间券

- `validStart` 到达：从“有效期未开始 ZSet”移到“有效期进行中 ZSet”，模板状态仍为 `ON_SHELF`/`OFF_SHELF`
- `validEnd` 到达：
  - 该券下 `unused_count > 0` 的用户券：`unused -> expired`
  - `locked_count` 不处理，未支付订单继续走支付/取消
  - 模板状态：`ON_SHELF` 或 `OFF_SHELF` 都置为 `EXPIRED`
  - 清 `coupon:activity`、`coupon:detail`、领取计数
  - 清受影响用户 `coupon:user:list:{userId}` 缓存

### 6.2 领券后 N 天券

- 模板不自动过期
- 每张用户券按自己的 `expireTime` 进入过期 ZSet
- 到期消费把 `unused_count` 转入 `expired_count`，并清用户列表缓存
- 模板即使处于 `OFF_SHELF`，其已发用户券的过期任务也必须继续执行

### 6.3 ZSet 恢复

当前启动预热/定时恢复只查 `ON_SHELF`，需要扩展：

- 模板详情缓存：覆盖 `ON_SHELF`、`OFF_SHELF`
- 固定时间券有效期 ZSet：覆盖 `ON_SHELF`、`OFF_SHELF`
- 领券后 N 天券过期 ZSet：覆盖 `ON_SHELF`、`OFF_SHELF`
- 领取计数（库存、已领、用户集合）：仍然只服务于可领取券，下架券不要求恢复计数

## 7. 订单链路

### 7.1 下单

使用优惠券时：

1. 先读 `coupon:detail:{couponId}`
2. 未命中则回读 `coupon` 表（这是模板读取兜底，不是领取的数据库降级）
3. 模板状态只允许 `ON_SHELF`、`OFF_SHELF`
4. `DRAFT`、`EXPIRED` 拒绝
5. 再校验归属、`unused_count`、`expireTime`、`validStart/validEnd`、适用范围、使用门槛
6. `unused_count - 1`、`locked_count + 1`

这样下架后的已领券仍可下单；模板过期或草稿则不行。

### 7.2 支付

- 支付成功：`locked_count - 1`、`used_count + 1`
- 已经锁定的优惠券不受模板/用户券过期影响，支付事务继续完成
- 清用户列表缓存

### 7.3 取消

- 取消订单：`locked_count - 1`
- 如果用户券 `expireTime > now`：`unused_count + 1`
- 如果用户券 `expireTime <= now`：`expired_count + 1`
- 清用户列表缓存

这条可以避免“券已经过期后又退回 unused_count”的死数据。

## 8. 查询接口

### 8.1 领券中心 `/api/coupon/activity`

- 只返回 `status = ON_SHELF` 且 `releaseTime <= now` 的模板
- 模板列表走 `coupon:activity` 缓存，当前用户状态和实时数量每次请求计算，不写入全局缓存
- 返回 `CouponActivityVO`，包含 `receiveState`、`canReceive`、`remainingQty`
- `receiveState`：`AVAILABLE / CLAIMED / PROCESSING / NOT_STARTED / ENDED / LEVEL_MISMATCH / SOLD_OUT`
- 判定优先级：`CLAIMED > PROCESSING > LEVEL_MISMATCH > NOT_STARTED > ENDED > SOLD_OUT > AVAILABLE`
- `CLAIMED` 查数据库 `coupon_user`，包括已使用/已过期的历史持有记录
- `PROCESSING` 查 Redis `coupon:received:{couponId}`，处理已预扣但 MQ 尚未落库的窗口
- `receiveQty` 取数据库与 Redis `coupon:receiveQty:{couponId}` 的较大值，避免领券后「已领 X/Y」等缓存过期
- 没有活动数据时返回空数组；缓存重建锁竞争返回系统繁忙，不返回配置错误 5012

### 8.2 管理端全量列表 `/api/admin/coupon/list`

- 管理员接口，返回全部状态（草稿、上架、下架、过期）
- 按 `create_time desc, id desc` 排序
- 直接查库，不使用 `coupon:activity` 缓存，保证后台看到的状态实时
- 后台下架/重新上架都用此列表操作，避免下架后从在架列表消失

### 8.3 我的优惠券 `/api/coupon/myList`

返回 `unused_count > 0 || locked_count > 0` 的用户券，VO 增加：

- `couponStatus`：模板状态
- `usable`：是否存在可用于新订单的券
- `unusableReason`：不可用原因
- `maxDiscount`：折扣券封顶金额（结算页不再回查 activity）
- `useScope`：使用范围（结算页不再回查 activity）

判定规则：

```text
usable = unused_count > 0
         && expireTime > now
         && 模板存在
         && 模板状态 in (ON_SHELF, OFF_SHELF)
```

注意：

- `OFF_SHELF` 的模板对应的用户券仍可以是 `usable = true`
- `locked_count > 0` 但 `unused_count = 0` 时，`usable = false`
- 模板不存在、`DRAFT`、`EXPIRED` 时不可用
- `usable` 在读取时按当前时间重新计算，避免 30 分钟缓存把“已过期”写成“可用”

## 9. 缓存

必须清理缓存的时机：

| 时机 | 清理 |
|---|---|
| 上架/下架 | 事务提交后清持有该券用户的 `coupon:user:list:{userId}`、清 `coupon:activity` |
| 模板过期 | 清 `coupon:activity`、`coupon:detail`，清相关用户列表缓存 |
| 领券 MQ 消费落库 | 消费成功并提交后清对应用户列表缓存 |
| 订单锁券/支付/取消 | 清对应用户列表缓存 |
| 用户券过期 | 清对应用户列表缓存 |

领取路径：

- 发 MQ 前不要先删 `coupon:user:list:{userId}`
- 消费事务提交后再删，避免旧列表重新回填后 30 分钟不更新

## 10. 异步失败与人工处理

- Redis 预扣成功后发送 MQ，消费最终失败由 RocketMQ 重试/DLQ 承接
- 不自动把失败用户的 Redis `received`/`receiveQty` 回退，避免超卖
- 人工处理时需要：
  1. 查 LOG/DLQ 定位 `couponId`、`userId`
  2. 决定补库还是撤销预扣
  3. 手工清理 `coupon:received:{couponId}`、`coupon:receiveQty:{couponId}`
  4. 清理 `coupon:user:list:{userId}`，再让用户重试

定时恢复计数时，`receiveQty` 采用“Redis 当前值与 DB 值取大”的原则，不能把 Redis 在途预扣直接降回 DB 值。

## 11. 明确不做

- 不做强制作废已领优惠券
- 不做退款，不维护 `refunded_count`
- 不把领券改为同步落库
- 不把领取数据库降级作为当前主流程（后续单独考虑）
- 暂不返回已使用/已过期历史券，`myList` 仍只返回未使用和锁定中的记录
