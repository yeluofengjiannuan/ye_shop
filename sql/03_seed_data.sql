-- ============================================================
-- ye_shop 演示数据（MySQL 8 / CTE 递归造数）
-- 依赖：sql/01_create_database.sql、sql/02_create_tables.sql
-- 规模：5 个用户、70 个分类、1200 个商品（每个二级分类 20 个）、
--       3600 个规格、2400 行商品图（引用 120 张 400px WebP）、
--       3000 个订单、6000 条订单明细
-- 警告：本脚本会 TRUNCATE 全部 24 张表后重建数据，当前低数据版本可直接重建。
--
-- 写法说明：
--   1. RBAC、分类等固定维度用普通 INSERT，方便阅读；
--   2. 商品、规格、图片、订单、明细、购物车、收藏等批量数据用
--      WITH RECURSIVE 生成数字序列，再用取模 / ELT / CASE 生成可复现数据；
--   3. 所有随机感数据都来自确定性公式，同一份脚本重复执行结果一致；
--   4. 商品图源文件在 image/products 下，按文件名映射到分类后导出为
--      120 张静态 WebP：/images/product/cat{分类ID}-01.webp（主图）、
--      cat{分类ID}-02.webp（细节图）；静态 URL 用 ASCII 分类 ID，避免中文路径 400；
--      商品名中的分类名与源图片文件名前缀一致；
--   5. 订单初始金额先写 0，明细生成后再统一回填，保证订单主表与明细一致。
-- ============================================================

SET NAMES utf8mb4;
USE `ye_shop`;
SET SESSION cte_max_recursion_depth = 1000000;
SET FOREIGN_KEY_CHECKS = 0;
SET UNIQUE_CHECKS = 0;

-- ------------------------------------------------------------
-- 0. 清空全部表，保证脚本可重复执行
-- ------------------------------------------------------------
TRUNCATE TABLE `sys_user`;
TRUNCATE TABLE `sys_role`;
TRUNCATE TABLE `sys_permission`;
TRUNCATE TABLE `sys_role_permission`;
TRUNCATE TABLE `sys_user_role`;
TRUNCATE TABLE `category`;
TRUNCATE TABLE `product`;
TRUNCATE TABLE `product_spec`;
TRUNCATE TABLE `product_image`;
TRUNCATE TABLE `product_search_keyword`;
TRUNCATE TABLE `cart`;
TRUNCATE TABLE `collection`;
TRUNCATE TABLE `address`;
TRUNCATE TABLE `banner`;
TRUNCATE TABLE `coupon`;
TRUNCATE TABLE `coupon_user`;
TRUNCATE TABLE `coupon_product`;
TRUNCATE TABLE `coupon_category`;
TRUNCATE TABLE `order`;
TRUNCATE TABLE `order_item`;
TRUNCATE TABLE `order_tracking`;
TRUNCATE TABLE `chat_session`;
TRUNCATE TABLE `chat_message`;
TRUNCATE TABLE `sync_task`;

SET autocommit = 0;

-- ------------------------------------------------------------
-- 1. RBAC 基础数据
--    密码哈希来自当前开发库，均对应 123456；只用于本地演示。
-- ------------------------------------------------------------
INSERT INTO `sys_user`
(`id`, `username`, `password`, `nickname`, `avatar`, `phone`, `openid`, `user_type`, `is_enable`,
 `first_login_time`, `last_login_time`, `create_time`, `update_time`, `level`)
VALUES
(2, 'zhangsan', '$2a$10$5QYiyd7Wz8gXrzAtwgrf2OHJtyJvWBGL4iBTTUQO3n26WFtL2UDcu', 'zhangsan',
 '/static/images/default-avatar.png', '13715843665', NULL, 3, 1, NULL, NULL,
 NOW() - INTERVAL 180 DAY, NOW(), 1),
(3, 'lisi', '$2a$10$fFsyUTgeY.BkNfAGodgDxej6MBCyaXC.F1LWpY7foNO826zWLDrlC', 'lisi',
 '/static/images/default-avatar.png', '13553745280', NULL, 3, 1, NULL, NULL,
 NOW() - INTERVAL 180 DAY, NOW(), 1),
(4, 'yetest', '$2a$10$e8Iu2y90mmekKEmiXUdFquYxcAMBx0zb5a9MXqR4jOXL1QH6CeVrC', 'yetest',
 '/static/images/default-avatar.png', '13800138000', NULL, 3, 1, NULL, NULL,
 NOW() - INTERVAL 180 DAY, NOW(), 1),
(5, 'yetest2', '$2a$10$OjCpQrRljk1MPrmueuF5u.N3BKbWXSlzP4z4Pz/2ljzEJocaCLcfe', 'yetest2',
 '/static/images/default-avatar.png', '13800138001', NULL, 3, 1, NULL, NULL,
 NOW() - INTERVAL 180 DAY, NOW(), 1),
(6, 'admin', '$2a$10$ySbswtDNLB10ZcwAES5jY.PmPjSSZIe1Yq/xv0qa20tVIDiTx8lR6', 'admin',
 '/static/images/default-avatar.png', '15876848816', NULL, 1, 1, NULL, NULL,
 NOW() - INTERVAL 180 DAY, NOW(), 1);

INSERT INTO `sys_role` (`id`, `role_code`, `role_name`, `sort`, `is_enable`, `create_time`) VALUES
(1, 'ROLE_ADMIN', '超级管理员', 1, 1, NOW() - INTERVAL 180 DAY),
(2, 'ROLE_USER', '普通用户', 2, 1, NOW() - INTERVAL 180 DAY);

INSERT INTO `sys_permission` (`id`, `perm_code`, `perm_name`, `perm_type`, `parent_id`, `sort`, `is_enable`, `create_time`) VALUES
(1, 'system', '系统管理', 1, 0, 1, 1, NOW() - INTERVAL 180 DAY),
(2, 'product:view', '查看商品', 1, 0, 10, 1, NOW() - INTERVAL 180 DAY),
(3, 'order:view', '查看订单', 1, 0, 11, 1, NOW() - INTERVAL 180 DAY),
(4, 'profile:view', '查看个人资料', 1, 0, 12, 1, NOW() - INTERVAL 180 DAY);

INSERT INTO `sys_role_permission` (`id`, `role_id`, `perm_id`) VALUES
(1, 1, 1), (2, 2, 2), (3, 2, 3), (4, 2, 4);

INSERT INTO `sys_user_role` (`id`, `user_id`, `role_id`) VALUES
(1, 2, 2), (2, 3, 2), (3, 4, 2), (4, 5, 2), (5, 6, 1);

-- ------------------------------------------------------------
-- 2. 分类：10 个一级分类 + 60 个二级分类
--    一级分类使用 c01..c10 图标；二级分类复用所属一级分类图标。
-- ------------------------------------------------------------
INSERT INTO `category`
(`id`, `name`, `parent_id`, `icon_url`, `sort`, `status`, `create_time`, `update_time`)
VALUES
(1, '数码', 0, '/images/category/c01.jpg', 1, 1, NOW() - INTERVAL 400 DAY, NOW()),
(2, '家居', 0, '/images/category/c02.jpg', 2, 1, NOW() - INTERVAL 400 DAY, NOW()),
(3, '服饰', 0, '/images/category/c03.jpg', 3, 1, NOW() - INTERVAL 400 DAY, NOW()),
(4, '食品', 0, '/images/category/c04.jpg', 4, 1, NOW() - INTERVAL 400 DAY, NOW()),
(5, '美妆', 0, '/images/category/c05.jpg', 5, 1, NOW() - INTERVAL 400 DAY, NOW()),
(6, '运动', 0, '/images/category/c06.jpg', 6, 1, NOW() - INTERVAL 400 DAY, NOW()),
(7, '母婴', 0, '/images/category/c07.jpg', 7, 1, NOW() - INTERVAL 400 DAY, NOW()),
(8, '图书', 0, '/images/category/c08.jpg', 8, 1, NOW() - INTERVAL 400 DAY, NOW()),
(9, '家电', 0, '/images/category/c09.jpg', 9, 1, NOW() - INTERVAL 400 DAY, NOW()),
(10, '汽车', 0, '/images/category/c10.jpg', 10, 1, NOW() - INTERVAL 400 DAY, NOW()),
(11, '手机', 1, '/images/category/c01.jpg', 11, 1, NOW() - INTERVAL 400 DAY, NOW()),
(12, '笔记本', 1, '/images/category/c01.jpg', 12, 1, NOW() - INTERVAL 400 DAY, NOW()),
(13, '平板', 1, '/images/category/c01.jpg', 13, 1, NOW() - INTERVAL 400 DAY, NOW()),
(14, '耳机', 1, '/images/category/c01.jpg', 14, 1, NOW() - INTERVAL 400 DAY, NOW()),
(15, '手表', 1, '/images/category/c01.jpg', 15, 1, NOW() - INTERVAL 400 DAY, NOW()),
(16, '相机', 1, '/images/category/c01.jpg', 16, 1, NOW() - INTERVAL 400 DAY, NOW()),
(17, '沙发', 2, '/images/category/c02.jpg', 17, 1, NOW() - INTERVAL 400 DAY, NOW()),
(18, '餐桌', 2, '/images/category/c02.jpg', 18, 1, NOW() - INTERVAL 400 DAY, NOW()),
(19, '床架', 2, '/images/category/c02.jpg', 19, 1, NOW() - INTERVAL 400 DAY, NOW()),
(20, '衣柜', 2, '/images/category/c02.jpg', 20, 1, NOW() - INTERVAL 400 DAY, NOW()),
(21, '茶几', 2, '/images/category/c02.jpg', 21, 1, NOW() - INTERVAL 400 DAY, NOW()),
(22, '收纳柜', 2, '/images/category/c02.jpg', 22, 1, NOW() - INTERVAL 400 DAY, NOW()),
(23, 'T恤', 3, '/images/category/c03.jpg', 23, 1, NOW() - INTERVAL 400 DAY, NOW()),
(24, '衬衫', 3, '/images/category/c03.jpg', 24, 1, NOW() - INTERVAL 400 DAY, NOW()),
(25, '牛仔裤', 3, '/images/category/c03.jpg', 25, 1, NOW() - INTERVAL 400 DAY, NOW()),
(26, '外套', 3, '/images/category/c03.jpg', 26, 1, NOW() - INTERVAL 400 DAY, NOW()),
(27, '连衣裙', 3, '/images/category/c03.jpg', 27, 1, NOW() - INTERVAL 400 DAY, NOW()),
(28, '运动鞋', 3, '/images/category/c03.jpg', 28, 1, NOW() - INTERVAL 400 DAY, NOW()),
(29, '零食', 4, '/images/category/c04.jpg', 29, 1, NOW() - INTERVAL 400 DAY, NOW()),
(30, '坚果', 4, '/images/category/c04.jpg', 30, 1, NOW() - INTERVAL 400 DAY, NOW()),
(31, '咖啡', 4, '/images/category/c04.jpg', 31, 1, NOW() - INTERVAL 400 DAY, NOW()),
(32, '茶饮', 4, '/images/category/c04.jpg', 32, 1, NOW() - INTERVAL 400 DAY, NOW()),
(33, '生鲜', 4, '/images/category/c04.jpg', 33, 1, NOW() - INTERVAL 400 DAY, NOW()),
(34, '速食', 4, '/images/category/c04.jpg', 34, 1, NOW() - INTERVAL 400 DAY, NOW()),
(35, '面膜', 5, '/images/category/c05.jpg', 35, 1, NOW() - INTERVAL 400 DAY, NOW()),
(36, '精华', 5, '/images/category/c05.jpg', 36, 1, NOW() - INTERVAL 400 DAY, NOW()),
(37, '口红', 5, '/images/category/c05.jpg', 37, 1, NOW() - INTERVAL 400 DAY, NOW()),
(38, '洗发水', 5, '/images/category/c05.jpg', 38, 1, NOW() - INTERVAL 400 DAY, NOW()),
(39, '沐浴露', 5, '/images/category/c05.jpg', 39, 1, NOW() - INTERVAL 400 DAY, NOW()),
(40, '防晒', 5, '/images/category/c05.jpg', 40, 1, NOW() - INTERVAL 400 DAY, NOW()),
(41, '跑步机', 6, '/images/category/c06.jpg', 41, 1, NOW() - INTERVAL 400 DAY, NOW()),
(42, '哑铃', 6, '/images/category/c06.jpg', 42, 1, NOW() - INTERVAL 400 DAY, NOW()),
(43, '瑜伽垫', 6, '/images/category/c06.jpg', 43, 1, NOW() - INTERVAL 400 DAY, NOW()),
(44, '骑行', 6, '/images/category/c06.jpg', 44, 1, NOW() - INTERVAL 400 DAY, NOW()),
(45, '泳装', 6, '/images/category/c06.jpg', 45, 1, NOW() - INTERVAL 400 DAY, NOW()),
(46, '球类', 6, '/images/category/c06.jpg', 46, 1, NOW() - INTERVAL 400 DAY, NOW()),
(47, '奶粉', 7, '/images/category/c07.jpg', 47, 1, NOW() - INTERVAL 400 DAY, NOW()),
(48, '纸尿裤', 7, '/images/category/c07.jpg', 48, 1, NOW() - INTERVAL 400 DAY, NOW()),
(49, '玩具', 7, '/images/category/c07.jpg', 49, 1, NOW() - INTERVAL 400 DAY, NOW()),
(50, '童装', 7, '/images/category/c07.jpg', 50, 1, NOW() - INTERVAL 400 DAY, NOW()),
(51, '婴儿车', 7, '/images/category/c07.jpg', 51, 1, NOW() - INTERVAL 400 DAY, NOW()),
(52, '辅食', 7, '/images/category/c07.jpg', 52, 1, NOW() - INTERVAL 400 DAY, NOW()),
(53, '小说', 8, '/images/category/c08.jpg', 53, 1, NOW() - INTERVAL 400 DAY, NOW()),
(54, '技术', 8, '/images/category/c08.jpg', 54, 1, NOW() - INTERVAL 400 DAY, NOW()),
(55, '童书', 8, '/images/category/c08.jpg', 55, 1, NOW() - INTERVAL 400 DAY, NOW()),
(56, '教辅', 8, '/images/category/c08.jpg', 56, 1, NOW() - INTERVAL 400 DAY, NOW()),
(57, '传记', 8, '/images/category/c08.jpg', 57, 1, NOW() - INTERVAL 400 DAY, NOW()),
(58, '杂志', 8, '/images/category/c08.jpg', 58, 1, NOW() - INTERVAL 400 DAY, NOW()),
(59, '冰箱', 9, '/images/category/c09.jpg', 59, 1, NOW() - INTERVAL 400 DAY, NOW()),
(60, '洗衣机', 9, '/images/category/c09.jpg', 60, 1, NOW() - INTERVAL 400 DAY, NOW()),
(61, '空调', 9, '/images/category/c09.jpg', 61, 1, NOW() - INTERVAL 400 DAY, NOW()),
(62, '微波炉', 9, '/images/category/c09.jpg', 62, 1, NOW() - INTERVAL 400 DAY, NOW()),
(63, '电饭煲', 9, '/images/category/c09.jpg', 63, 1, NOW() - INTERVAL 400 DAY, NOW()),
(64, '吸尘器', 9, '/images/category/c09.jpg', 64, 1, NOW() - INTERVAL 400 DAY, NOW()),
(65, '座套', 10, '/images/category/c10.jpg', 65, 1, NOW() - INTERVAL 400 DAY, NOW()),
(66, '行车记录仪', 10, '/images/category/c10.jpg', 66, 1, NOW() - INTERVAL 400 DAY, NOW()),
(67, '车载充电', 10, '/images/category/c10.jpg', 67, 1, NOW() - INTERVAL 400 DAY, NOW()),
(68, '脚垫', 10, '/images/category/c10.jpg', 68, 1, NOW() - INTERVAL 400 DAY, NOW()),
(69, '玻璃水', 10, '/images/category/c10.jpg', 69, 1, NOW() - INTERVAL 400 DAY, NOW()),
(70, '补胎工具', 10, '/images/category/c10.jpg', 70, 1, NOW() - INTERVAL 400 DAY, NOW());

-- ------------------------------------------------------------
-- 3. 地址：每个用户 2 条，第 1 条为默认地址
-- ------------------------------------------------------------
INSERT INTO `address`
(`user_id`, `receiver`, `phone`, `province`, `city`, `district`, `detail_address`, `is_default`, `create_time`, `update_time`)
WITH seq(n) AS (
    SELECT 1 UNION ALL SELECT 2
)
SELECT
    u.id,
    u.nickname,
    u.phone,
    CASE u.id WHEN 2 THEN '广东省' WHEN 3 THEN '浙江省' WHEN 4 THEN '江苏省'
              WHEN 5 THEN '四川省' ELSE '湖北省' END,
    CASE u.id WHEN 2 THEN '深圳市' WHEN 3 THEN '杭州市' WHEN 4 THEN '南京市'
              WHEN 5 THEN '成都市' ELSE '武汉市' END,
    CASE u.id WHEN 2 THEN '南山区' WHEN 3 THEN '西湖区' WHEN 4 THEN '鼓楼区'
              WHEN 5 THEN '武侯区' ELSE '洪山区' END,
    CONCAT('演示路', u.id, '号', s.n, '栋', u.id + s.n, '室'),
    IF(s.n = 1, 1, 0),
    NOW(), NOW()
FROM `sys_user` u
CROSS JOIN seq s
WHERE u.id BETWEEN 2 AND 6;

-- ------------------------------------------------------------
-- 4. 商品：1200 个，每个二级分类 20 个
--    分类按 11..70 循环；商品名 = 品牌 + 分类名 + 版本；
--    商品价先写基准价，规格生成后再回填为最低规格价。
--    分类名已与 image/products 的文件名前缀对齐；每个分类有主图、细节图两张，
--    封面按商品 ID 哈希在 cat{分类ID}-01/02.webp 之间选择。
-- ------------------------------------------------------------
INSERT INTO `product`
(`id`, `category_id`, `name`, `sell_point`, `price`, `enterprise_price`, `stock`,
 `cover_image`, `description`, `view_count`, `sales_count`, `status`, `create_time`, `update_time`)
WITH RECURSIVE seq(n) AS (
    SELECT 1
    UNION ALL
    SELECT n + 1 FROM seq WHERE n < 1200
)
SELECT
    s.n,
    c.id,
    CONCAT(
        ELT(1 + (CRC32(CONCAT('brand:', s.n)) % 18), '雅致', '北辰', '云栖', '初见', '星河', '简木', '青野', '沐光', '白鹿',
            '远山', '朴素', '拾光', '合川', '安野', '物外', '知造', '空山', '南风'),
        ' ',
        c.name,
        ' ',
        ELT(1 + (CRC32(CONCAT('variant:', s.n)) % 9), '标准版', '升级款', '旗舰版', '轻享版', 'Pro', 'Max', 'Lite', '青春版', '尊享版')
    ),
    CONCAT(
        c.name, '精选，',
        ELT(1 + (s.n % 4), '厂家直发', '七天无理由', '限时特惠', '品质保障')
    ),
    ROUND(
        (CASE c.parent_id
            WHEN 1 THEN 1999 WHEN 2 THEN 599 WHEN 3 THEN 129 WHEN 4 THEN 39
            WHEN 5 THEN 89 WHEN 6 THEN 299 WHEN 7 THEN 69 WHEN 8 THEN 49
            WHEN 9 THEN 999 ELSE 79 END)
        * (0.55 + ((s.n * 37) % 140) / 100),
        2
    ),
    NULL,
    0,
    CONCAT('/images/product/cat', c.id, '-0',
           1 + (CRC32(CONCAT('cover:', s.n)) % 2), '.webp'),
    CONCAT(
        '<p>',
        ELT(1 + (CRC32(CONCAT('brand:', s.n)) % 18), '雅致', '北辰', '云栖', '初见', '星河', '简木', '青野', '沐光', '白鹿',
            '远山', '朴素', '拾光', '合川', '安野', '物外', '知造', '空山', '南风'),
        ' ',
        c.name,
        ' ',
        ELT(1 + (CRC32(CONCAT('variant:', s.n)) % 9), '标准版', '升级款', '旗舰版', '轻享版', 'Pro', 'Max', 'Lite', '青春版', '尊享版'),
        '，',
        ELT(1 + (s.n % 4), '厂家直发', '七天无理由', '限时特惠', '品质保障'),
        '。</p><p>本商品属于「', c.name, '」分类，图片与分类匹配；规格 3 种可选。</p><p>（演示数据，非真实商品）</p>'
    ),
    (s.n * 7919) % 200000,
    (s.n * 3571) % 5000,
    IF((s.n % 20) = 0, 0, 1),
    NOW() - INTERVAL ((s.n * 17) % 365) DAY - INTERVAL ((s.n * 5) % 24) HOUR,
    NOW() - INTERVAL ((s.n * 17) % 365) DAY
FROM seq s
JOIN `category` c ON c.id = 11 + ((s.n - 1) % 60);

-- ------------------------------------------------------------
-- 5. 商品规格：每个商品 3 个规格，共 3600 个
--    规格 ID = (商品ID - 1) * 3 + 1..3，订单明细会用到这个规律。
-- ------------------------------------------------------------
INSERT INTO `product_spec`
(`id`, `product_id`, `spec_text`, `price`, `enterprise_price`, `stock`, `create_time`, `update_time`)
WITH RECURSIVE seq(n) AS (
    SELECT 1
    UNION ALL
    SELECT n + 1 FROM seq WHERE n < 1200
)
SELECT
    (s.n - 1) * 3 + slot.k,
    s.n,
    CONCAT(
        ELT(1 + ((s.n + slot.k) % 10), '原木色', '浅灰', '曜石黑', '米白', '雾蓝',
            '橄榄绿', '樱花粉', '深棕', '银灰', '珍珠白'),
        '/',
        ELT(1 + ((s.n * 3 + slot.k) % 11), 'S', 'M', 'L', 'XL', '均码',
            '1.2m', '1.5m', '1.8m', '500ml', '1L', '3件装')
    ),
    ROUND(p.price * (CASE slot.k WHEN 1 THEN 0.90 WHEN 2 THEN 1.00 ELSE 1.15 END), 2),
    IF((s.n + slot.k) % 5 = 0, ROUND(p.price * 0.80, 2), NULL),
    20 + ((s.n * 13 + slot.k * 7) % 180),
    NOW() - INTERVAL ((s.n * 11) % 300) DAY,
    NOW()
FROM seq s
JOIN `product` p ON p.id = s.n
CROSS JOIN (SELECT 1 AS k UNION ALL SELECT 2 UNION ALL SELECT 3) slot;

-- 商品价格取最低规格价，库存取规格库存之和；20% 商品带企业价。
UPDATE `product` p
JOIN (
    SELECT product_id, MIN(price) AS min_price, SUM(stock) AS total_stock
    FROM `product_spec`
    GROUP BY product_id
) x ON x.product_id = p.id
SET p.price = x.min_price,
    p.stock = x.total_stock,
    p.enterprise_price = IF((p.id % 5) = 0, ROUND(x.min_price * 0.90, 2), NULL);

-- ------------------------------------------------------------
-- 6. 商品图片：每个商品 2 张，引用该分类的主图和细节图，共 2400 行
--    同一分类的 20 个商品共用 2 个文件；图片 ID = (商品ID - 1) * 2 + 1..2。
-- ------------------------------------------------------------
INSERT INTO `product_image`
(`id`, `product_id`, `image_url`, `sort`, `create_time`)
WITH RECURSIVE seq(n) AS (
    SELECT 1
    UNION ALL
    SELECT n + 1 FROM seq WHERE n < 1200
)
SELECT
    (s.n - 1) * 2 + slot.k,
    s.n,
    CONCAT('/images/product/cat', p.category_id, '-0', slot.k, '.webp'),
    slot.k - 1,
    NOW() - INTERVAL ((s.n * 3) % 300) DAY
FROM seq s
JOIN `product` p ON p.id = s.n
CROSS JOIN (SELECT 1 AS k UNION ALL SELECT 2) slot;

-- ------------------------------------------------------------
-- 7. 搜索关键词：取前 40 个二级分类名
-- ------------------------------------------------------------
INSERT INTO `product_search_keyword` (`keyword`, `is_hot`, `is_show`)
WITH RECURSIVE seq(n) AS (
    SELECT 1 UNION ALL SELECT n + 1 FROM seq WHERE n < 40
)
SELECT c.name, IF((s.n % 3) = 0, 1, 0), 1
FROM seq s
JOIN `category` c ON c.id = 10 + s.n;

-- ------------------------------------------------------------
-- 8. 轮播图：5 张，图片由 scripts/fetch_images.py 准备
-- ------------------------------------------------------------
INSERT INTO `banner`
(`id`, `title`, `image_url`, `link_url`, `link_type`, `sort`, `status`, `create_time`, `update_time`)
VALUES
(1, '数码焕新', '/images/banner/banner-01.jpg', '/product/detail?productId=1', 'product', 1, 1, NOW(), NOW()),
(2, '家居好物', '/images/banner/banner-02.jpg', '/product/detail?productId=427', 'product', 2, 1, NOW(), NOW()),
(3, '时尚上新', '/images/banner/banner-03.jpg', '/product/detail?productId=557', 'product', 3, 1, NOW(), NOW()),
(4, '美妆精选', '/images/banner/banner-04.jpg', '/product/detail?productId=567', 'product', 4, 1, NOW(), NOW()),
(5, '运动户外', '/images/banner/banner-05.jpg', '/product/detail?productId=154', 'product', 5, 1, NOW(), NOW());

-- ------------------------------------------------------------
-- 9. 优惠券模板：20 张
--    前 18 张上架，后 2 张下架；奇数固定时间券、偶数领券后 N 天券。
-- ------------------------------------------------------------
INSERT INTO `coupon`
(`id`, `activity_name`, `coupon_no`, `name`, `type`, `condition_amount`, `discount_amount`,
 `max_discount`, `total_qty`, `receive_qty`, `use_scope`, `user_limit_type`, `per_user_qty`,
 `valid_days`, `valid_mode`, `valid_start`, `release_time`, `valid_end`, `status`, `create_time`, `update_time`)
WITH RECURSIVE seq(n) AS (
    SELECT 1 UNION ALL SELECT n + 1 FROM seq WHERE n < 20
)
SELECT
    s.n,
    CONCAT(
        CASE s.n % 3 WHEN 1 THEN '满100减10' WHEN 2 THEN '8.5折券' ELSE '无门槛5元券' END,
        '活动'
    ),
    CONCAT('CPN', LPAD(s.n, 6, '0')),
    CASE s.n % 3 WHEN 1 THEN '满100减10' WHEN 2 THEN '8.5折券' ELSE '无门槛5元券' END,
    CASE s.n % 3 WHEN 1 THEN 1 WHEN 2 THEN 2 ELSE 3 END,
    CASE s.n % 3 WHEN 1 THEN 100.00 WHEN 2 THEN 199.00 ELSE NULL END,
    CASE s.n % 3 WHEN 1 THEN 10.00 WHEN 2 THEN 0.85 ELSE 5.00 END,
    CASE s.n % 3 WHEN 2 THEN 100.00 ELSE NULL END,
    1000,
    0,
    1,
    1,
    1,
    IF((s.n % 2) = 0, ELT(1 + ((s.n DIV 2) % 3), 7, 15, 30), NULL),
    IF((s.n % 2) = 1, 1, 2),
    IF((s.n % 2) = 1, NOW() - INTERVAL 5 DAY, NULL),
    NOW() - INTERVAL 10 DAY,
    IF((s.n % 2) = 1, NOW() + INTERVAL 30 DAY, NULL),
    IF(s.n <= 18, 1, 2),
    NOW() - INTERVAL 15 DAY,
    NOW()
FROM seq s;

-- ------------------------------------------------------------
-- 10. 用户券：每个用户领取 8 张上架券，共 40 条
--     优惠券按 (用户序号 * 7 + 领取序号 * 5) 取模 18，保证同一用户不重复。
-- ------------------------------------------------------------
INSERT INTO `coupon_user`
(`user_id`, `coupon_id`, `quantity`, `unused_count`, `locked_count`, `used_count`, `expired_count`,
 `expire_time`, `create_time`, `update_time`)
WITH RECURSIVE claim_seq(k) AS (
    SELECT 1 UNION ALL SELECT k + 1 FROM claim_seq WHERE k < 8
)
SELECT
    u.id,
    c.id,
    1,
    1,
    0,
    0,
    0,
    CASE
        WHEN c.valid_mode = 1 THEN c.valid_end
        ELSE DATE_ADD(NOW() - INTERVAL ((u.id - 2 + claim.k) % 4) DAY, INTERVAL c.valid_days DAY)
    END,
    NOW() - INTERVAL ((u.id - 2 + claim.k) % 4) DAY,
    NOW()
FROM `sys_user` u
CROSS JOIN claim_seq claim
JOIN `coupon` c ON c.id = 1 + (((u.id - 2) * 7 + claim.k * 5) % 18)
WHERE u.id BETWEEN 2 AND 6;

-- 回填券模板的已领取数量，保证领券中心展示与用户券一致。
UPDATE `coupon` c
JOIN (
    SELECT coupon_id, COUNT(*) AS cnt
    FROM `coupon_user`
    GROUP BY coupon_id
) x ON x.coupon_id = c.id
SET c.receive_qty = x.cnt;

-- ------------------------------------------------------------
-- 11. 订单：3000 个
--     n % 100 决定状态：
--       0..11  待支付（12%）
--       12..26 待发货（15%）
--       27..41 待收货（15%）
--       42..89 已完成（48%）
--       90..99 已取消（10%）
--     订单号包含创建日期和订单 ID，保证唯一。
-- ------------------------------------------------------------
INSERT INTO `order`
(`id`, `order_no`, `user_id`, `receiver_name`, `receiver_phone`, `receiver_province`, `receiver_city`,
 `receiver_district`, `receiver_detail_address`, `total_goods_amount`, `freight`, `total_amount`,
 `status`, `pay_type`, `pay_time`, `deliver_time`, `receive_time`, `cancel_time`, `cancel_reason`,
 `remark`, `is_evaluate`, `is_deleted`, `logistics_company`, `logistics_no`, `create_time`, `update_time`,
 `coupon_user_id`, `coupon_discount_amount`, `stock_restored`, `sales_synced`, `coupon_template_id`)
WITH RECURSIVE seq(n) AS (
    SELECT 1
    UNION ALL
    SELECT n + 1 FROM seq WHERE n < 3000
),
raw AS (
    SELECT
        s.n,
        ELT(1 + (s.n % 5), 2, 3, 4, 5, 6) AS user_id,
        CASE
            WHEN (s.n % 100) < 12 THEN 1
            WHEN (s.n % 100) < 27 THEN 3
            WHEN (s.n % 100) < 42 THEN 4
            WHEN (s.n % 100) < 90 THEN 5
            ELSE 6
        END AS order_status,
        -- 按状态给订单留出足够的“已过去时间”，避免已完成订单的发货/收货时间落到未来：
        -- 待支付可最近；待发货至少 1 天前；待收货至少 4 天前；已完成至少 9 天前；已取消至少 1 天前。
        NOW() - INTERVAL (CASE
            WHEN (s.n % 100) < 12 THEN ((s.n * 37) % 180)
            WHEN (s.n % 100) < 27 THEN 1 + ((s.n * 37) % 179)
            WHEN (s.n % 100) < 42 THEN 4 + ((s.n * 37) % 176)
            WHEN (s.n % 100) < 90 THEN 9 + ((s.n * 37) % 171)
            ELSE 1 + ((s.n * 37) % 179)
        END) DAY
            - INTERVAL ((s.n * 13) % 24) HOUR
            - INTERVAL ((s.n * 7) % 60) MINUTE AS created_at,
        CASE
            WHEN (s.n % 5) = 0 THEN 10.00
            WHEN (s.n % 7) = 0 THEN 8.00
            ELSE 0.00
        END AS freight
    FROM seq s
),
times AS (
    SELECT
        r.*,
        CASE WHEN r.order_status IN (3, 4, 5)
             THEN LEAST(NOW(), DATE_ADD(r.created_at, INTERVAL (5 + (r.n % 115)) MINUTE)) END AS pay_time,
        CASE WHEN r.order_status IN (4, 5)
             THEN LEAST(NOW(), DATE_ADD(
                 DATE_ADD(r.created_at, INTERVAL (5 + (r.n % 115)) MINUTE),
                 INTERVAL (2 + (r.n % 70)) HOUR
             )) END AS deliver_time,
        CASE WHEN r.order_status = 5
             THEN LEAST(NOW(), DATE_ADD(
                 DATE_ADD(
                     DATE_ADD(r.created_at, INTERVAL (5 + (r.n % 115)) MINUTE),
                     INTERVAL (2 + (r.n % 70)) HOUR
                 ),
                 INTERVAL (4 + (r.n % 164)) HOUR
             )) END AS receive_time,
        CASE WHEN r.order_status = 6
             THEN LEAST(NOW(), DATE_ADD(r.created_at, INTERVAL (5 + (r.n % 100)) MINUTE)) END AS cancel_time
    FROM raw r
)
SELECT
    t.n,
    CONCAT(DATE_FORMAT(t.created_at, '%Y%m%d'), LPAD(t.n, 8, '0'), LPAD(t.n, 6, '0')),
    t.user_id,
    a.receiver,
    a.phone,
    a.province,
    a.city,
    a.district,
    a.detail_address,
    0,
    t.freight,
    0,
    t.order_status,
    IF(t.order_status IN (3, 4, 5), 1 + (t.n % 2), 0),
    t.pay_time,
    t.deliver_time,
    t.receive_time,
    t.cancel_time,
    IF(t.order_status = 6,
       ELT(1 + (t.n % 5), '超时未支付，系统自动取消', '用户主动取消', '地址填写错误', '不想要了', '重复下单'),
       NULL),
    IF((t.n % 10) = 0, '演示订单', NULL),
    IF(t.order_status = 5 AND (t.n % 7) = 0, 1, 0),
    0,
    IF(t.order_status IN (4, 5),
       ELT(1 + (t.n % 5), '顺丰速运', '京东物流', '中通快递', '圆通速递', '韵达快递'),
       NULL),
    IF(t.order_status IN (4, 5), CONCAT('SF', LPAD(t.n, 12, '0')), NULL),
    t.created_at,
    COALESCE(t.receive_time, t.deliver_time, t.pay_time, t.cancel_time, t.created_at),
    NULL,
    0.00,
    IF(t.order_status = 6, 1, 0),
    IF(t.order_status IN (3, 4, 5), 1, 0),
    NULL
FROM times t
JOIN `address` a ON a.user_id = t.user_id AND a.is_default = 1;

-- ------------------------------------------------------------
-- 12. 订单明细：每单 1~3 条
--     商品 ID 由订单 ID + 明细序号计算；规格 ID 与商品 ID 对应。
-- ------------------------------------------------------------
INSERT INTO `order_item`
(`order_id`, `order_no`, `product_id`, `spec_id`, `product_name`, `spec_text`, `product_image`,
 `price`, `quantity`, `subtotal`, `create_time`, `pay_amount`, `discount_amount`)
WITH RECURSIVE seq(n) AS (
    SELECT 1
    UNION ALL
    SELECT n + 1 FROM seq WHERE n < 3000
),
item_seq(k) AS (
    SELECT 1 UNION ALL SELECT 2 UNION ALL SELECT 3
),
picked AS (
    SELECT
        o.id AS order_id,
        o.order_no,
        p.id AS product_id,
        sp.id AS spec_id,
        p.name AS product_name,
        sp.spec_text,
        p.cover_image AS product_image,
        sp.price,
        1 + ((s.n + it.k * 2) % 3) AS quantity,
        o.create_time
    FROM seq s
    JOIN `order` o ON o.id = s.n
    CROSS JOIN item_seq it
    JOIN `product` p ON p.id = 1 + ((s.n * 7 + it.k * 137) % 1200)
    JOIN `product_spec` sp ON sp.id = (p.id - 1) * 3 + (1 + ((s.n + it.k) % 3))
    WHERE it.k <= 1 + (s.n % 3)
)
SELECT
    order_id,
    order_no,
    product_id,
    spec_id,
    product_name,
    spec_text,
    product_image,
    price,
    quantity,
    ROUND(price * quantity, 2),
    create_time,
    ROUND(price * quantity, 2),
    0.00
FROM picked;

-- 回填订单总价：商品金额取明细小计求和，实付 = 商品金额 + 运费。
UPDATE `order` o
JOIN (
    SELECT order_id, SUM(subtotal) AS goods_amount
    FROM `order_item`
    GROUP BY order_id
) x ON x.order_id = o.id
SET o.total_goods_amount = x.goods_amount,
    o.total_amount = ROUND(x.goods_amount + o.freight, 2);

-- ------------------------------------------------------------
-- 13. 购物车：每个用户 20 条，共 100 条
-- ------------------------------------------------------------
INSERT INTO `cart` (`user_id`, `product_id`, `spec_id`, `quantity`, `checked`)
WITH RECURSIVE seq(k) AS (
    SELECT 1 UNION ALL SELECT k + 1 FROM seq WHERE k < 20
)
SELECT
    u.id,
    p.id,
    (p.id - 1) * 3 + (1 + ((u.id + s.k) % 3)),
    1 + ((u.id + s.k) % 5),
    IF((s.k % 2) = 0, 1, 0)
FROM `sys_user` u
CROSS JOIN seq s
JOIN `product` p ON p.id = 1 + (((u.id - 2) * 101 + s.k * 37) % 1200)
WHERE u.id BETWEEN 2 AND 6;

-- ------------------------------------------------------------
-- 14. 收藏：每个用户 100 条，共 500 条
-- ------------------------------------------------------------
INSERT INTO `collection` (`user_id`, `product_id`, `create_time`)
WITH RECURSIVE seq(k) AS (
    SELECT 1 UNION ALL SELECT k + 1 FROM seq WHERE k < 100
)
SELECT
    u.id,
    p.id,
    NOW() - INTERVAL (s.k % 200) DAY
FROM `sys_user` u
CROSS JOIN seq s
JOIN `product` p ON p.id = 1 + (((u.id - 2) * 1009 + s.k * 17) % 1200)
WHERE u.id BETWEEN 2 AND 6;

-- ------------------------------------------------------------
-- 15. 客服会话 /不给予会话
-- ------------------------------------------------------------
COMMIT;
--
SET UNIQUE_CHECKS = 1;
SET FOREIGN_KEY_CHECKS = 1;

-- ------------------------------------------------------------
-- 16. 执行后核对（只读）
-- ------------------------------------------------------------
SELECT 'sys_user' AS table_name, COUNT(*) AS row_count FROM `sys_user`
UNION ALL SELECT 'category', COUNT(*) FROM `category`
UNION ALL SELECT 'product', COUNT(*) FROM `product`
UNION ALL SELECT 'product_spec', COUNT(*) FROM `product_spec`
UNION ALL SELECT 'product_image', COUNT(*) FROM `product_image`
UNION ALL SELECT 'address', COUNT(*) FROM `address`
UNION ALL SELECT 'banner', COUNT(*) FROM `banner`
UNION ALL SELECT 'coupon', COUNT(*) FROM `coupon`
UNION ALL SELECT 'coupon_user', COUNT(*) FROM `coupon_user`
UNION ALL SELECT 'order', COUNT(*) FROM `order`
UNION ALL SELECT 'order_item', COUNT(*) FROM `order_item`
UNION ALL SELECT 'cart', COUNT(*) FROM `cart`
UNION ALL SELECT 'collection', COUNT(*) FROM `collection`
UNION ALL SELECT 'chat_session', COUNT(*) FROM `chat_session`
UNION ALL SELECT 'chat_message', COUNT(*) FROM `chat_message`;
