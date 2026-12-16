-- ============================================================
-- ye_shop 建库脚本
-- 适用范围：MySQL 8.0+
-- 用法：mysql -h 127.0.0.1 -u root -p < sql/01_create_database.sql
-- 说明：只创建数据库，不删除已存在的 ye_shop；建表见 02_create_tables.sql
-- ============================================================

-- 如若要反复执行该脚本取消下文注释，执行以下语句删除已存在的 ye_shop 数据库
-- DROP DATABASE IF EXISTS `ye_shop`;

-- 创建 ye_shop 数据库，执行以下语句：

SET NAMES utf8mb4;

CREATE DATABASE IF NOT EXISTS `ye_shop`
  DEFAULT CHARACTER SET utf8mb4
  DEFAULT COLLATE utf8mb4_0900_ai_ci;

USE `ye_shop`;
