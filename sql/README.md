# SQL 脚本说明

> 适用：MySQL 8.0+。脚本完整路径按仓库根目录计算。
> 完整项目说明见根目录 `README.md`，图片脚本见 `scripts/fetch_images.py`。
>
> 当前默认是低数据演示版本：**1,200 商品 / 3,000 订单 / 120 张 400×400 WebP 商品图**。
> 商品图源文件在 `image/products/<一级分类>/<二级分类>主图.webp` 和 `...细节图.webp`，
> 由 `scripts/fetch_images.py` 按文件名映射、复制到静态目录，不联网下载。
> 静态文件名统一为 `cat{分类ID}-01.webp`（主图）和 `cat{分类ID}-02.webp`（细节图），
> 中文源文件名不直接作为 URL，避免 Tomcat 静态路径返回 400。

## 文件

| 文件 | 作用 | 是否破坏数据 |
|---|---|---|
| `01_create_database.sql` | 创建 `ye_shop` 数据库（utf8mb4 / `utf8mb4_0900_ai_ci`） | 否，只 `CREATE DATABASE IF NOT EXISTS` |
| `02_create_tables.sql` | 24 张表的建表语句 | 否，脚本不含 DROP；重复执行会报表已存在 |
| `03_seed_data.sql` | CTE 递归造数，24 张表演示数据 | **是**，会 TRUNCATE 全部表 |
| `99_drop_legacy_tables.sql` | 清理旧库中 10 张历史表 | **是**，删除表结构和数据 |

## 新库执行顺序

```bash
# 1. 建库 + 建表
mysql -h 127.0.0.1 -u root -p < sql/01_create_database.sql
mysql -h 127.0.0.1 -u root -p < sql/02_create_tables.sql

# 2. 按文件名导入 120 张商品图，并生成分类图标 / 轮播图（需要 Pillow）
python scripts/fetch_images.py

# 3. CTE 造数（会清空 24 张表并重建演示数据）
mysql -h 127.0.0.1 -u root -p < sql/03_seed_data.sql
```

如果本机已经有 24 张表的旧数据，需要彻底重建，先显式删除库再执行 01 → 02 → 03。
当前大数据库不再额外备份：它是 `03_seed_data.sql` 生成的演示数据，本次直接替换为低数据版本。
`backup/20261216_before_rebuild/` 是更早的旧 34 表库备份，不是当前 24 表数据版本。

## 03_seed_data.sql 生成规模

| 数据 | 数量 |
|---|---:|
| RBAC 用户 / 角色 / 权限 | 5 / 2 / 4 |
| 分类（一级 / 二级） | 10 / 60 |
| 商品 | 1200（每个二级分类 20 个） |
| 商品规格 | 3600 |
| 商品图片 | 2400 行（引用 120 个 WebP 文件，每个分类 2 个文件复用） |
| 地址 | 10 |
| 轮播图 | 5 |
| 优惠券模板 / 用户券 | 20 / 40 |
| 订单 / 订单明细 | 3000 / 6000 |
| 购物车 / 收藏 | 100 / 500 |
| 客服会话 / 消息 | 4 / 120 |

数据规则：

- 二级分类名与图片文件名前缀一致（`手表`、`补胎工具` 与图片同名），商品名取所属分类名；
- 每个分类有 `主图` 和 `细节图` 两张 400×400 WebP；同一分类的 20 个商品共用这 2 张图，
  `product_image` 每个商品 2 行，封面按商品 ID 哈希在两张图之间选择；
- 图片 URL 形如 `/images/product/cat11-01.webp`（手机主图）/ `cat11-02.webp`（手机细节图）；
  源文件 `image/products/数码/手机主图.webp` 与静态文件的映射写入 `target/image_manifest.json`；
- 商品价格取最低规格价，库存取规格库存之和；订单总价 = 明细小计之和 + 运费；
- 订单状态按 `n % 100` 分布：待支付 12%、待发货 15%、待收货 15%、已完成 48%、已取消 10%；每单 1～3 条明细，3,000 单合计 6,000 条；
- 订单状态时间线用 `LEAST(NOW(), ...)` 截断，避免已完成订单出现未来发货 / 收货时间；
- 固定维度数据用普通 INSERT；批量明细用 `WITH RECURSIVE` 生成数字序列，再取模 / `CRC32` / 日期公式造行。

## 造数后必须做的事

重新造数后，旧缓存和 ES 文档会指向旧商品：

1. 清 Redis：至少避免旧 `product:detail:*`、`product:dynamic:*`、`product:hot` 和优惠券缓存；
2. 重启应用让启动预热重新执行；
3. 用管理员 token 调 `POST /api/admin/product-sync/rebuild/es` 重建商品索引；
4. 重启一次应用，让 `HotProductInitRunner` 从新 ES 预热热门榜。

本次低数据版本的验证结果见根 `README.md` 与 `docs/HANDOVER.md`。

## CTE 与 Python 备选方案

| 方案 | 入口 | 说明 |
|---|---|---|
| CTE（主路径） | `sql/03_seed_data.sql` | 纯 SQL，MySQL 递归 CTE；本次实际使用 |
| Python（备选） | `scripts/seed_data.py` | 随机生成 SQL；默认规模与图片命名和 CTE 一致，订单/品牌/价格等更随机 |
| 图片 | `scripts/fetch_images.py` | 只导入 / 校验图片并生成派生图，不生成数据 |

Python 备选造数运行方式（不会自动建库 / 建表）：

```bash
python scripts/seed_data.py --out target/seed.sql
mysql -h 127.0.0.1 -u root -p ye_shop < target/seed.sql
```

当前默认参数：`--products 1200 --orders 3000 --images-per 2 --cart-per-user 20 --collect-per-user 100`。
注意：`scripts/seed_data.py` 使用默认用户 id `2,3,4,5,6`，需要先有 RBAC 用户数据；
它只 TRUNCATE 业务表，不会重建 `sys_*` 表。已在隔离库验证通过：1200 商品、3000 订单、
2400 行商品图、100 购物车、500 收藏。

## 旧库清理

`99_drop_legacy_tables.sql` 只用于还保留 10 张历史表的旧库；当前本机库已重建为 24 张表，
不需要再执行。对旧库执行前务必先备份，例如：

```bash
mysqldump -h 127.0.0.1 -u root -p --single-transaction ye_shop > target/ye_shop_before_cleanup.sql
mysql -h 127.0.0.1 -u root -p ye_shop < sql/99_drop_legacy_tables.sql
```
