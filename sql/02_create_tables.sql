-- ============================================================
-- ye_shop 建表脚本（24 张表）
-- 适用范围：MySQL 8.0+，字符集 utf8mb4
-- 组成：23 张在用业务表 + 1 张预留表 order_tracking
--
-- 已排除的 10 张历史表：
--   admin, consult(unuseable), factory_info, faq, feedback, notice,
--   operation_log, coupon_receive_log, product_comment, product_comment_append
--
-- 整理说明：
--   1. 由 2026-12-15 开发库 SHOW CREATE TABLE 导出整理。
--   2. 已包含订单 / 优惠券最终口径字段与索引（stock_restored、sales_synced、
--      coupon_user.idx_coupon_id 等）。
--   3. 去掉 AUTO_INCREMENT 当前值，新库从 1 开始自增。
--   4. 去掉与表默认排序规则一致的列级 COLLATE；order.order_no 的
--      utf8mb4_bin 保留。
--   5. 修正少量明显过时的注释（sys_user.nickname、order.total_amount、
--      order.status 等），不改变字段、索引和默认值。
--   6. 保留现有表级排序规则（部分表为 utf8mb4_0900_ai_ci / utf8mb4_general_ci），
--      未做统一，避免改变现有比较语义。
--   7. 本脚本不含 DROP TABLE；重复执行会因表已存在而失败。
--
-- 执行方式：
--   mysql -h 127.0.0.1 -u root -p < sql/01_create_database.sql
--   mysql -h 127.0.0.1 -u root -p < sql/02_create_tables.sql
-- ============================================================

SET NAMES utf8mb4;
USE `ye_shop`;


-- ============================================================
-- 1. RBAC：用户 / 角色 / 权限
-- ============================================================

CREATE TABLE `sys_user` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `username` varchar(50) NOT NULL COMMENT '登录名 ',
  `password` varchar(60) NOT NULL COMMENT '密码（JBCrypt加密，固定60位）',
  `nickname` varchar(100) DEFAULT '' COMMENT '昵称',
  `avatar` varchar(255) NOT NULL DEFAULT '/static/images/default-avatar.png' COMMENT '头像地址',
  `phone` varchar(20) DEFAULT NULL COMMENT '手机号',
  `openid` varchar(100) DEFAULT NULL COMMENT '微信openid（小程序唯一标识）',
  `user_type` tinyint NOT NULL DEFAULT '3' COMMENT '电商用户类型 1-系统管理员 2-普通管理员 3-普通买家 ',
  `is_enable` tinyint NOT NULL DEFAULT '1' COMMENT '是否启用 1-启用 0-禁用（禁用后无法登录）',
  `first_login_time` datetime DEFAULT NULL COMMENT '第一次登录时间',
  `last_login_time` datetime DEFAULT NULL COMMENT '最近登录时间',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `level` tinyint NOT NULL DEFAULT '1' COMMENT '用户等级（1-新人 2-普通用户 3-会员）',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_username` (`username`),
  UNIQUE KEY `sys_openid` (`openid`),
  KEY `idx_user_type` (`user_type`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='系统用户表（电商全角色）';

CREATE TABLE `sys_role` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `role_code` varchar(50) NOT NULL COMMENT '角色编码（唯一，Shiro规范：ROLE_开头）',
  `role_name` varchar(50) NOT NULL COMMENT '角色名称',
  `sort` int NOT NULL DEFAULT '0' COMMENT '排序（前端展示）',
  `is_enable` tinyint NOT NULL DEFAULT '1' COMMENT '是否启用 1-启用 0-禁用',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_role_code` (`role_code`),
  KEY `idx_is_enable_code` (`is_enable`,`role_code`) COMMENT '联合索引：过滤+查询'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='系统角色表';

CREATE TABLE `sys_permission` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `perm_code` varchar(100) NOT NULL COMMENT '权限编码（唯一，三级结构：模块:功能:操作）',
  `perm_name` varchar(50) NOT NULL COMMENT '权限名称',
  `perm_type` tinyint NOT NULL DEFAULT '2' COMMENT '权限类型 1-菜单权限 2-按钮/接口权限',
  `parent_id` bigint NOT NULL DEFAULT '0' COMMENT '父权限ID（0为顶级）',
  `sort` int NOT NULL DEFAULT '0' COMMENT '排序（前端展示）',
  `is_enable` tinyint NOT NULL DEFAULT '1' COMMENT '是否启用 1-启用 0-禁用',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_perm_code` (`perm_code`),
  KEY `idx_is_enable_perm` (`is_enable`,`perm_code`) COMMENT '联合索引：过滤+查询',
  KEY `idx_parent_id` (`parent_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='系统权限表（电商三级）';

CREATE TABLE `sys_role_permission` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `role_id` bigint NOT NULL COMMENT '关联角色ID',
  `perm_id` bigint NOT NULL COMMENT '关联权限ID',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_role_perm` (`role_id`,`perm_id`) COMMENT '唯一索引：避免角色重复绑定同一权限',
  KEY `idx_perm_id` (`perm_id`),
  KEY `idx_role_id` (`role_id`) COMMENT '核心索引：按角色查权限'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='角色-权限关联表';

CREATE TABLE `sys_user_role` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `user_id` bigint NOT NULL COMMENT '关联用户ID',
  `role_id` bigint NOT NULL COMMENT '关联角色ID',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_role` (`user_id`,`role_id`) COMMENT '唯一索引：避免用户重复绑定同一角色',
  KEY `idx_role_id` (`role_id`),
  KEY `idx_user_id` (`user_id`) COMMENT '核心索引：按用户查角色'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户-角色关联表';


-- ============================================================
-- 2. 商品与分类
-- ============================================================

CREATE TABLE `category` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '分类ID（主键）',
  `name` varchar(50) NOT NULL COMMENT '分类名称',
  `parent_id` bigint NOT NULL DEFAULT '0' COMMENT '父分类ID（0-一级分类）',
  `icon_url` varchar(648) DEFAULT '/static/images/default-category.png' COMMENT '分类图标URL（仅一级分类）',
  `sort` int NOT NULL DEFAULT '0' COMMENT '排序（数字越小越靠前）',
  `status` tinyint(1) NOT NULL DEFAULT '1' COMMENT '状态（0-禁用，1-启用）',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_parent_id` (`parent_id`),
  KEY `idx_sort` (`sort`),
  KEY `idx_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='商品分类表（支持一级/二级分类）';

CREATE TABLE `product` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '商品ID（主键）',
  `category_id` bigint NOT NULL COMMENT '关联分类ID（外键）',
  `name` varchar(100) NOT NULL COMMENT '商品名称',
  `sell_point` varchar(255) DEFAULT NULL COMMENT '商品卖点/简介',
  `price` decimal(10,2) NOT NULL COMMENT '基础价格（最低规格价格）',
  `enterprise_price` decimal(10,2) DEFAULT NULL COMMENT '企业批量价格（有值则表示启用企业价）',
  `stock` int NOT NULL DEFAULT '0' COMMENT '总库存数量（所有规格库存之和）',
  `cover_image` varchar(648) DEFAULT '/static/images/empty-product.png' COMMENT '商品封面图URL',
  `description` text COMMENT '商品详情（富文本）',
  `view_count` int NOT NULL DEFAULT '0' COMMENT '浏览量',
  `sales_count` int NOT NULL DEFAULT '0' COMMENT '销量',
  `status` tinyint(1) NOT NULL DEFAULT '1' COMMENT '状态（0-下架，1-上架）',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_category_id` (`category_id`),
  KEY `idx_create_time` (`create_time`),
  KEY `idx_name` (`name`),
  KEY `idx_product_category_id_id` (`category_id`,`id`),
  KEY `idx_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='商品表';

CREATE TABLE `product_spec` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '规格ID（主键）',
  `product_id` bigint NOT NULL COMMENT '关联商品ID（外键）',
  `spec_text` varchar(100) NOT NULL COMMENT '规格描述（如：1.2m×0.8m/原木色）',
  `price` decimal(10,2) NOT NULL COMMENT '规格单价',
  `enterprise_price` decimal(10,2) DEFAULT NULL COMMENT '企业批量价格（有值则表示启用）',
  `stock` int NOT NULL DEFAULT '0' COMMENT '规格库存',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_product_id` (`product_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='商品规格表';

CREATE TABLE `product_image` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '图片ID（主键）',
  `product_id` bigint NOT NULL COMMENT '关联商品ID（外键）',
  `image_url` varchar(255) NOT NULL COMMENT '图片URL',
  `sort` int NOT NULL DEFAULT '0' COMMENT '排序（数字越小越靠前）',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  KEY `idx_product_id` (`product_id`),
  KEY `idx_sort` (`sort`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='商品图片表（支持多图）';

CREATE TABLE `product_search_keyword` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `keyword` varchar(64) NOT NULL COMMENT '搜索关键词，如：短袖T恤、无线耳机',
  `is_hot` tinyint unsigned NOT NULL DEFAULT '0' COMMENT '是否为热门推荐 0-否 1-是',
  `is_show` tinyint unsigned NOT NULL DEFAULT '1' COMMENT '是否展示 0-隐藏 1-展示（违规词可隐藏）',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '首次搜索时间【仅创建时赋值，永不修改】',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间【创建+更新时自动赋值】',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_keyword` (`keyword`) COMMENT '唯一索引：保证关键词唯一，核心业务依赖'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='商品搜索关键词表';


-- ============================================================
-- 3. 购物车 / 收藏 / 地址 / 轮播
-- ============================================================

CREATE TABLE `cart` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '购物车ID（主键）',
  `user_id` bigint NOT NULL COMMENT '关联用户ID（外键）',
  `product_id` bigint NOT NULL COMMENT '关联商品ID（外键）',
  `spec_id` bigint DEFAULT NULL COMMENT '关联规格ID（外键，可空）',
  `quantity` int NOT NULL DEFAULT '1' COMMENT '购买数量',
  `checked` tinyint(1) NOT NULL DEFAULT '0' COMMENT '是否选中（0-否，1-是）',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_product_spec` (`user_id`,`product_id`,`spec_id`),
  KEY `fk_cart_product` (`product_id`),
  KEY `fk_cart_spec` (`spec_id`),
  KEY `idx_user_id` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='购物车表';

CREATE TABLE `collection` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '收藏ID（主键）',
  `user_id` bigint NOT NULL COMMENT '关联用户ID（外键）',
  `product_id` bigint NOT NULL COMMENT '关联商品ID（外键）',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '收藏时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_product` (`user_id`,`product_id`),
  KEY `fk_collection_product` (`product_id`),
  KEY `idx_create_time` (`create_time`),
  KEY `idx_user_id` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='商品收藏表';

CREATE TABLE `address` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '地址ID（主键）',
  `user_id` bigint NOT NULL COMMENT '关联用户ID（外键）',
  `receiver` varchar(50) NOT NULL COMMENT '收件人姓名',
  `phone` varchar(11) NOT NULL COMMENT '收件人手机号',
  `province` varchar(20) NOT NULL COMMENT '省份',
  `city` varchar(20) NOT NULL COMMENT '城市',
  `district` varchar(20) NOT NULL COMMENT '区县',
  `detail_address` varchar(255) NOT NULL COMMENT '详细地址（街道/门牌号）',
  `is_default` tinyint(1) NOT NULL DEFAULT '0' COMMENT '是否默认地址（0-否，1-是）',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_is_default` (`is_default`),
  KEY `idx_user_id` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='收货地址表';

CREATE TABLE `banner` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '轮播图ID（主键）',
  `title` varchar(100) DEFAULT NULL COMMENT '轮播图标题',
  `image_url` varchar(255) NOT NULL COMMENT '图片URL',
  `link_url` varchar(255) DEFAULT NULL COMMENT '跳转链接（如：/product/detail?productId=123）',
  `link_type` varchar(20) DEFAULT NULL COMMENT '链接类型（product、category、url等）',
  `sort` int NOT NULL DEFAULT '0' COMMENT '排序（数字越小越靠前）',
  `status` tinyint(1) NOT NULL DEFAULT '1' COMMENT '状态（0-禁用，1-启用）',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_sort` (`sort`),
  KEY `idx_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='首页轮播图表';


-- ============================================================
-- 4. 优惠券
-- ============================================================

CREATE TABLE `coupon` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `activity_name` varchar(100) NOT NULL COMMENT '活动名称',
  `coupon_no` varchar(50) NOT NULL COMMENT '优惠券模板编号',
  `name` varchar(100) NOT NULL COMMENT '券名称',
  `type` tinyint NOT NULL COMMENT '类型（1-满减/2-折扣/3-无门槛）',
  `condition_amount` decimal(10,2) DEFAULT NULL COMMENT '满减门槛金额',
  `discount_amount` decimal(10,2) DEFAULT NULL COMMENT '优惠金额/折扣率',
  `max_discount` decimal(10,2) DEFAULT NULL COMMENT '折扣券封顶金额',
  `total_qty` int NOT NULL COMMENT '总库存',
  `receive_qty` int NOT NULL DEFAULT '0' COMMENT '已领取数量',
  `use_scope` tinyint NOT NULL DEFAULT '1' COMMENT '使用范围（1-全场/2-指定商品/3-指定分类）',
  `user_limit_type` tinyint NOT NULL DEFAULT '1' COMMENT '用户限制类型（1-全部/2-新人/3-会员/4-指定人群）',
  `per_user_qty` int NOT NULL DEFAULT '1' COMMENT '每人限领数量',
  `valid_days` int DEFAULT NULL COMMENT '领取后有效天数',
  `valid_mode` tinyint NOT NULL COMMENT '有效期模式（1-固定时间/2-领券后N天）',
  `valid_start` datetime DEFAULT NULL COMMENT '固定开始时间',
  `release_time` datetime NOT NULL COMMENT '发行时间',
  `valid_end` datetime DEFAULT NULL COMMENT '固定结束时间',
  `status` tinyint NOT NULL DEFAULT '0' COMMENT '状态（0-草稿，1-上架，2-已下架，3-已过期）',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_coupon_no` (`coupon_no`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='优惠券活动表';

CREATE TABLE `coupon_product` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `coupon_id` bigint NOT NULL COMMENT '优惠券模板ID',
  `product_id` bigint NOT NULL COMMENT '商品ID',
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_coupon_product` (`coupon_id`,`product_id`),
  KEY `idx_product_id` (`product_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='优惠券-商品关联表';

CREATE TABLE `coupon_category` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `coupon_id` bigint NOT NULL COMMENT '优惠券模板ID',
  `category_id` bigint NOT NULL COMMENT '分类ID',
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_coupon_category` (`coupon_id`,`category_id`),
  KEY `idx_category_id` (`category_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='优惠券-分类关联表';

CREATE TABLE `coupon_user` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id` bigint NOT NULL COMMENT '用户ID',
  `coupon_id` bigint NOT NULL COMMENT '券模板ID',
  `quantity` int NOT NULL COMMENT '总领取数量',
  `unused_count` int NOT NULL DEFAULT '0' COMMENT '未使用数量',
  `locked_count` int NOT NULL DEFAULT '0' COMMENT '已锁定数量（下单时锁定，未支付）',
  `used_count` int NOT NULL DEFAULT '0' COMMENT '已使用数量',
  `expired_count` int NOT NULL DEFAULT '0' COMMENT '已过期数量',
  `expire_time` datetime NOT NULL COMMENT '过期时间',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_coupon` (`user_id`,`coupon_id`),
  KEY `idx_user_id` (`user_id`),
  KEY `idx_coupon_id` (`coupon_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户持有优惠券表';


-- ============================================================
-- 5. 订单
-- ============================================================

CREATE TABLE `order` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '订单ID（主键）',
  `order_no` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL COMMENT '订单编号（唯一，格式：年月日+随机数）',
  `user_id` bigint NOT NULL COMMENT '关联用户ID',
  `receiver_name` varchar(50) NOT NULL COMMENT '收件人姓名',
  `receiver_phone` varchar(20) NOT NULL COMMENT '收件人手机号',
  `receiver_province` varchar(50) DEFAULT NULL COMMENT '省',
  `receiver_city` varchar(50) DEFAULT NULL COMMENT '市',
  `receiver_district` varchar(50) DEFAULT NULL COMMENT '区/县',
  `receiver_detail_address` varchar(255) NOT NULL COMMENT '详细地址',
  `total_goods_amount` decimal(10,2) NOT NULL COMMENT '商品总价',
  `freight` decimal(10,2) NOT NULL DEFAULT '0.00' COMMENT '运费',
  `total_amount` decimal(10,2) NOT NULL COMMENT '实付款金额（商品总价 + 运费 - 优惠券抵扣）',
  `status` int NOT NULL DEFAULT '1' COMMENT '订单状态（1-待支付，2-待确认，3-待发货，4-待收货，5-已完成，6-已取消，7-售后，8-已评价，9-已追评；2/7/8/9 为预留状态）',
  `pay_type` tinyint DEFAULT '0' COMMENT '支付方式（0-未支付，1-微信支付，2-支付宝支付）',
  `pay_time` datetime DEFAULT NULL COMMENT '支付时间',
  `deliver_time` datetime DEFAULT NULL COMMENT '发货时间',
  `receive_time` datetime DEFAULT NULL COMMENT '确认收货时间',
  `cancel_time` datetime DEFAULT NULL COMMENT '取消时间',
  `cancel_reason` varchar(255) DEFAULT NULL COMMENT '订单取消原因（仅当 status=6 已取消时有效）',
  `remark` varchar(500) DEFAULT NULL COMMENT '订单备注（用户填写）',
  `is_evaluate` tinyint NOT NULL DEFAULT '0' COMMENT '是否评价( 0-否 , 1-是 )',
  `is_deleted` tinyint NOT NULL DEFAULT '0' COMMENT '是否删除( 0-未删除 , 1-已删除 )',
  `logistics_company` varchar(50) DEFAULT NULL COMMENT '物流公司（预留）',
  `logistics_no` varchar(50) DEFAULT NULL COMMENT '物流单号（预留）',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `coupon_user_id` bigint DEFAULT NULL COMMENT '用户优惠券id',
  `coupon_discount_amount` decimal(10,2) NOT NULL DEFAULT '0.00' COMMENT '优惠券抵扣金额',
  `stock_restored` tinyint NOT NULL DEFAULT '0' COMMENT '库存是否已恢复(0-否,1-是)，取消消息幂等标记',
  `sales_synced` tinyint NOT NULL DEFAULT '0' COMMENT '销量是否已同步(0-否,1-是)，支付消息幂等标记',
  `coupon_template_id` bigint DEFAULT NULL COMMENT '优惠券模板ID',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_order_no` (`order_no`),
  KEY `idx_create_time` (`create_time`),
  KEY `idx_pay_time` (`pay_time`),
  KEY `idx_status` (`status`),
  KEY `idx_user_id` (`user_id`),
  KEY `idx_user_create` (`user_id`,`create_time`),
  KEY `idx_user_status` (`user_id`,`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='订单表';

CREATE TABLE `order_item` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '明细ID（主键）',
  `order_id` bigint NOT NULL COMMENT '关联订单ID',
  `order_no` varchar(50) NOT NULL COMMENT '关联订单编号',
  `product_id` bigint NOT NULL COMMENT '关联商品ID',
  `spec_id` bigint NOT NULL COMMENT '关联规格ID',
  `product_name` varchar(100) NOT NULL COMMENT '商品名称（下单时快照）',
  `spec_text` varchar(100) DEFAULT NULL COMMENT '规格描述（下单时快照）',
  `product_image` varchar(255) DEFAULT NULL COMMENT '商品图片（下单时快照）',
  `price` decimal(10,2) NOT NULL COMMENT '购买单价（下单时价格）',
  `quantity` int NOT NULL COMMENT '购买数量',
  `subtotal` decimal(10,2) NOT NULL COMMENT '小计金额（price×quantity）',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `pay_amount` decimal(10,2) NOT NULL DEFAULT '0.00' COMMENT '实付金额（小计 - 分摊优惠）',
  `discount_amount` decimal(10,2) NOT NULL DEFAULT '0.00' COMMENT '分摊的优惠金额',
  PRIMARY KEY (`id`),
  KEY `fk_item_spec` (`spec_id`),
  KEY `idx_order_id` (`order_id`),
  KEY `idx_order_no` (`order_no`),
  KEY `idx_product_id` (`product_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='订单明细表';

CREATE TABLE `order_tracking` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '物流跟踪 id(主键)',
  `logistics_no` varchar(50) NOT NULL COMMENT '物流单号（预留）',
  `order_id` bigint NOT NULL COMMENT '关联订单id',
  `logistics_status` tinyint NOT NULL DEFAULT '1' COMMENT '物流状态(1-揽收, 2-运输, 3-派送, 4-签收)',
  `location` varchar(25) NOT NULL COMMENT '所在地点',
  `description` varchar(150) DEFAULT NULL,
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间(跟踪时间)',
  PRIMARY KEY (`id`),
  UNIQUE KEY `order_tracking_one` (`logistics_no`),
  KEY `order_tracking_order_id_index` (`order_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='订单物流跟踪表';


-- ============================================================
-- 6. 在线客服
-- ============================================================

CREATE TABLE `chat_session` (
  `id` bigint NOT NULL COMMENT '主键ID',
  `user_id` bigint NOT NULL COMMENT '用户ID (较小值)',
  `contact_id` bigint NOT NULL COMMENT '联系人ID (较大值)',
  `last_msg_content` varchar(500) DEFAULT '' COMMENT '最后一条消息摘要',
  `last_msg_time` datetime DEFAULT CURRENT_TIMESTAMP COMMENT '最后一条消息时间',
  `unread_count_a` int DEFAULT '0' COMMENT 'user_id 的未读数',
  `unread_count_b` int DEFAULT '0' COMMENT 'contact_id 的未读数',
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_contact` (`user_id`,`contact_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='聊天会话列表表';

CREATE TABLE `chat_message` (
  `id` bigint NOT NULL COMMENT '主键ID',
  `from_user_id` bigint NOT NULL COMMENT '发送者ID (关联 sys_user.id)',
  `to_user_id` bigint NOT NULL COMMENT '接收者ID (关联 sys_user.id)',
  `content` text NOT NULL COMMENT '消息内容 (文本或 JSON 格式)',
  `msg_type` tinyint DEFAULT '0' COMMENT '消息类型: 0-文本, 1-图片, 2-商品卡片, 3-语音',
  `product_id` bigint DEFAULT NULL COMMENT '关联商品ID (可选)',
  `is_read` tinyint DEFAULT '0' COMMENT '是否已读: 0-未读, 1-已读',
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP COMMENT '发送时间',
  PRIMARY KEY (`id`),
  KEY `idx_from_to` (`from_user_id`,`to_user_id`),
  KEY `idx_to_from` (`to_user_id`,`from_user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='实时聊天消息记录表';


-- ============================================================
-- 7. 本地消息表
-- ============================================================

CREATE TABLE `sync_task` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `biz_type` varchar(32) NOT NULL COMMENT '业务类型，如 PRODUCT',
  `biz_id` bigint NOT NULL COMMENT '业务主键，如商品 id',
  `status` tinyint NOT NULL DEFAULT '0' COMMENT '0待执行 2已失败',
  `retry_count` int NOT NULL DEFAULT '0' COMMENT '已重试次数',
  `next_retry_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '下次可执行时间',
  `last_error` varchar(512) DEFAULT NULL COMMENT '最后一次失败原因',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_biz` (`biz_type`,`biz_id`),
  KEY `idx_status_retry` (`status`,`next_retry_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='派生数据同步任务（本地消息表）';
