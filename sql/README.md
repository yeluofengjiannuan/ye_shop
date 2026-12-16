# SQL 脚本说明

> 适用 MySQL 8.0+。路径按仓库根目录计算，完整项目说明见根目录 [README.md](../README.md)。

当前默认是低数据演示版本：**1,200 商品 / 3,000 订单 / 120 张 400×400 WebP 商品图**。

## 文件

| 文件 | 作用 | 是否破坏数据 |
|---|---|---|
| `01_create_database.sql` | 创建 `ye_shop` 数据库（utf8mb4） | 否，只做 `CREATE DATABASE IF NOT EXISTS` |
| `02_create_tables.sql` | 24 张表的建表语句 | 否；重复执行会提示表已存在 |
| `03_seed_data.sql` | CTE 递归造数，24 张表演示数据 | **是**，会 `TRUNCATE` 全部表 |

## 新库执行顺序

```bash
mysql -h 127.0.0.1 -u root -p < sql/01_create_database.sql
mysql -h 127.0.0.1 -u root -p < sql/02_create_tables.sql
mysql -h 127.0.0.1 -u root -p < sql/03_seed_data.sql
```

如果本地已有同结构的旧数据并需要彻底重建，先删除数据库，再按上面的顺序执行。

## 种子数据规模

| 数据 | 数量 |
|---|---:|
| RBAC 用户 / 角色 / 权限 | 5 / 2 / 4 |
| 分类（一级 / 二级） | 10 / 60 |
| 商品 | 1,200（每个二级分类 20 个） |
| 商品规格 | 3,600 |
| 商品图片 | 2,400 行（复用 120 个 WebP 文件） |
| 地址 / 轮播图 | 10 / 5 |
| 优惠券模板 / 用户券 | 20 / 40 |
| 订单 / 订单明细 | 3,000 / 6,000 |
| 购物车 / 收藏 | 100 / 500 |

## 数据规则

- 商品名取所属二级分类名；每个分类有主图、细节图两张 400×400 WebP，同分类商品共用，封面按商品 ID 哈希选择。
- 商品图片 URL 形如 `/images/product/cat11-01.webp`、`cat11-02.webp`；源图在本地 `image/products/`（ignored），静态文件已提交在 `src/main/resources/static/images/`。
- 商品价格取最低规格价，库存取规格库存之和；订单总价 = 明细小计之和 + 运费。
- 订单状态按 `n % 100` 分布：待支付 12%、待发货 15%、待收货 15%、已完成 48%、已取消 10%；每单 1～3 条明细，共 6,000 条。
- 固定维度数据用普通 `INSERT`；批量明细用 `WITH RECURSIVE` 生成序列后按规则生成。

## 造数后必须做

重新造数后，旧缓存和 ES 文档会指向旧商品：

1. 清理 Redis 中的商品、优惠券等缓存；
2. 重启应用让启动预热重新执行；
3. 用管理员 token 调 `POST /api/admin/product-sync/rebuild/es` 重建商品索引；
4. 再重启一次应用，让热门榜从新 ES 预热。

如果索引里有旧版本残留文档，先删除 `product_index` 再重建。
