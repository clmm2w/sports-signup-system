/*
 Navicat Premium Data Transfer

 Source Server         : demo
 Source Server Type    : MySQL
 Source Server Version : 80036
 Source Host           : localhost:3306
 Source Schema         : sport_event

 Target Server Type    : MySQL
 Target Server Version : 80036
 File Encoding         : 65001

 Date: 20/05/2026 10:44:53
*/

SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

-- ----------------------------
-- Table structure for athlete
-- ----------------------------
DROP TABLE IF EXISTS `athlete`;
CREATE TABLE `athlete`  (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `unit_id` bigint NOT NULL,
  `name` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  `identity_type` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  `issuing_country` char(2) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  `id_card` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  `phone` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL,
  `gender` varchar(10) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  `birthdate` date NOT NULL,
  `photo_url` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL,
  `created_at` datetime NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_athlete_unit_id_card`(`unit_id` ASC, `id_card` ASC) USING BTREE,
  INDEX `idx_athlete_id_card`(`id_card` ASC) USING BTREE,
  INDEX `unit_id`(`unit_id` ASC) USING BTREE,
  CONSTRAINT `athlete_ibfk_1` FOREIGN KEY (`unit_id`) REFERENCES `unit` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE = InnoDB AUTO_INCREMENT = 18 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = Dynamic;

-- ----------------------------
-- Records of athlete
-- ----------------------------
INSERT INTO `athlete` (`id`, `unit_id`, `name`, `identity_type`, `issuing_country`, `id_card`, `phone`, `gender`, `birthdate`, `created_at`, `updated_at`) VALUES (8, 6, 't的队员', 'LEGACY_UNKNOWN', 'CN', '3589', '549878963', '男', '2026-05-08', '2026-05-01 11:47:32', '2026-05-01 11:47:32');
INSERT INTO `athlete` (`id`, `unit_id`, `name`, `identity_type`, `issuing_country`, `id_card`, `phone`, `gender`, `birthdate`, `created_at`, `updated_at`) VALUES (9, 6, 't的队员2', 'LEGACY_UNKNOWN', 'CN', '6543', '3645', '女', '2026-05-23', '2026-05-01 11:55:56', '2026-05-01 11:55:56');
INSERT INTO `athlete` (`id`, `unit_id`, `name`, `identity_type`, `issuing_country`, `id_card`, `phone`, `gender`, `birthdate`, `created_at`, `updated_at`) VALUES (11, 6, '张三', 'MAINLAND_ID_CARD', 'CN', '500101201001010011', '18599999999', '男', '2010-01-01', '2026-05-02 15:02:59', '2026-05-02 15:02:59');
INSERT INTO `athlete` (`id`, `unit_id`, `name`, `identity_type`, `issuing_country`, `id_card`, `phone`, `gender`, `birthdate`, `created_at`, `updated_at`) VALUES (12, 6, '李四', 'MAINLAND_ID_CARD', 'CN', '200000000000000000', '19999999999', '女', '2022-02-15', '2026-05-02 15:02:59', '2026-05-02 15:02:59');
INSERT INTO `athlete` (`id`, `unit_id`, `name`, `identity_type`, `issuing_country`, `id_card`, `phone`, `gender`, `birthdate`, `created_at`, `updated_at`) VALUES (13, 6, '1234', 'LEGACY_UNKNOWN', 'CN', '3425', NULL, '女', '2026-05-06', '2026-05-03 17:06:54', '2026-05-03 17:06:54');
INSERT INTO `athlete` (`id`, `unit_id`, `name`, `identity_type`, `issuing_country`, `id_card`, `phone`, `gender`, `birthdate`, `created_at`, `updated_at`) VALUES (14, 7, '55555555555', 'LEGACY_UNKNOWN', 'CN', '5', NULL, '男', '2026-05-09', '2026-05-04 00:29:47', '2026-05-04 00:29:47');
INSERT INTO `athlete` (`id`, `unit_id`, `name`, `identity_type`, `issuing_country`, `id_card`, `phone`, `gender`, `birthdate`, `created_at`, `updated_at`) VALUES (15, 7, '666666666666663333333333333', 'LEGACY_UNKNOWN', 'CN', '6', NULL, '女', '2026-05-03', '2026-05-04 00:30:15', '2026-05-04 00:30:15');
INSERT INTO `athlete` (`id`, `unit_id`, `name`, `identity_type`, `issuing_country`, `id_card`, `phone`, `gender`, `birthdate`, `created_at`, `updated_at`) VALUES (16, 8, '1-1', 'LEGACY_UNKNOWN', 'CN', '1', NULL, '男', '2026-05-23', '2026-05-08 21:03:36', '2026-05-08 21:03:36');
INSERT INTO `athlete` (`id`, `unit_id`, `name`, `identity_type`, `issuing_country`, `id_card`, `phone`, `gender`, `birthdate`, `created_at`, `updated_at`) VALUES (17, 8, '1-2', 'LEGACY_UNKNOWN', 'CN', '1243', '2413', '女', '2026-05-21', '2026-05-08 21:20:36', '2026-05-08 21:20:36');

-- ----------------------------
-- Table structure for coach
-- ----------------------------
DROP TABLE IF EXISTS `coach`;
CREATE TABLE `coach`  (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `unit_id` bigint NOT NULL,
  `name` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  `phone` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL,
  `id_number` varchar(30) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL,
  `role` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL,
  `created_at` datetime NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `unit_id`(`unit_id` ASC) USING BTREE,
  CONSTRAINT `coach_ibfk_1` FOREIGN KEY (`unit_id`) REFERENCES `unit` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE = InnoDB AUTO_INCREMENT = 26 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = Dynamic;

-- ----------------------------
-- Records of coach
-- ----------------------------
INSERT INTO `coach` VALUES (12, 6, 't的主教练', '2654', '435', '教练', '2026-05-01 11:48:14', '2026-05-08 19:42:27');
INSERT INTO `coach` VALUES (13, 6, 't的副教练', '123', '213', '教练', '2026-05-01 11:55:05', '2026-05-08 19:42:27');
INSERT INTO `coach` VALUES (14, 6, 't的领队', '123', '132', '领队', '2026-05-01 11:55:16', '2026-05-01 11:55:16');
INSERT INTO `coach` VALUES (15, 6, 't的工作人员', '123', '123', '工作人员', '2026-05-01 11:55:26', '2026-05-01 11:55:26');
INSERT INTO `coach` VALUES (16, 6, 't00', '1t2', 't21', '教练', '2026-05-03 17:06:37', '2026-05-08 19:42:27');
INSERT INTO `coach` VALUES (17, 7, '66666666666', '6', '6', '教练', '2026-05-04 00:29:54', '2026-05-08 19:42:27');
INSERT INTO `coach` VALUES (18, 7, '6666666666', '66666666', '6666666', '工作人员', '2026-05-04 00:30:01', '2026-05-04 00:30:01');
INSERT INTO `coach` VALUES (19, 7, '444', '4', '44', '领队', '2026-05-08 19:10:47', '2026-05-08 19:10:47');
INSERT INTO `coach` VALUES (20, 7, '5555', '5', '55', '工作人员', '2026-05-08 19:10:53', '2026-05-08 19:10:53');
INSERT INTO `coach` VALUES (21, 6, '测试新功能', '132', '132', '教练', '2026-05-08 19:47:26', '2026-05-08 19:47:26');
INSERT INTO `coach` VALUES (22, 8, '教练2-1', '1', '1', '教练', '2026-05-08 21:03:50', '2026-05-08 21:03:50');
INSERT INTO `coach` VALUES (23, 8, '领队2-1', '32', '2311', '领队', '2026-05-08 21:03:58', '2026-05-08 21:03:58');
INSERT INTO `coach` VALUES (24, 8, '工作人员2-1', '312', '312', '工作人员', '2026-05-08 21:04:08', '2026-05-08 21:04:08');
INSERT INTO `coach` VALUES (25, 8, '2-4', '234', '4123', '工作人员', '2026-05-08 21:21:11', '2026-05-08 21:21:11');

-- ----------------------------
-- Table structure for contest
-- ----------------------------
DROP TABLE IF EXISTS `contest`;
CREATE TABLE `contest`  (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `event_id` bigint NOT NULL,
  `project_code` int NULL DEFAULT NULL,
  `name` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  `created_at` datetime NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_contest_event_project_code`(`event_id`, `project_code`) USING BTREE,
  INDEX `event_id`(`event_id` ASC) USING BTREE,
  CONSTRAINT `contest_ibfk_1` FOREIGN KEY (`event_id`) REFERENCES `event` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE = InnoDB AUTO_INCREMENT = 45 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = Dynamic;

-- ----------------------------
-- Records of contest
-- ----------------------------
INSERT INTO `contest` VALUES (36, 14, NULL, '跆拳道品势', '2026-05-03 17:01:40', '2026-05-03 17:01:40');
INSERT INTO `contest` VALUES (37, 14, NULL, '跆拳道竞技', '2026-05-03 17:01:40', '2026-05-03 17:01:40');
INSERT INTO `contest` VALUES (38, 14, NULL, '中国跤', '2026-05-03 17:01:40', '2026-05-03 17:01:40');
INSERT INTO `contest` VALUES (39, 14, NULL, '国际跤', '2026-05-03 17:01:40', '2026-05-03 17:01:40');
INSERT INTO `contest` VALUES (40, 14, NULL, '拳击', '2026-05-03 17:01:40', '2026-05-03 17:01:40');
INSERT INTO `contest` VALUES (41, 14, NULL, '柔道', '2026-05-03 17:01:40', '2026-05-03 17:01:40');
INSERT INTO `contest` VALUES (42, 14, NULL, '柔术', '2026-05-03 17:01:40', '2026-05-03 17:01:40');
INSERT INTO `contest` VALUES (44, 12, NULL, '跆拳道竞技', '2026-05-04 01:31:50', '2026-05-04 01:31:50');

-- ----------------------------
-- Table structure for contest_group
-- ----------------------------
DROP TABLE IF EXISTS `contest_group`;
CREATE TABLE `contest_group`  (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `contest_id` bigint NOT NULL,
  `event_id` bigint NOT NULL,
  `name` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  `years` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  `male_items` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  `female_items` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  `created_at` datetime NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `contest_id`(`contest_id` ASC) USING BTREE,
  INDEX `event_id`(`event_id` ASC) USING BTREE,
  CONSTRAINT `contest_group_ibfk_1` FOREIGN KEY (`contest_id`) REFERENCES `contest` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT `contest_group_ibfk_2` FOREIGN KEY (`event_id`) REFERENCES `event` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE = InnoDB AUTO_INCREMENT = 240 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = Dynamic;

-- ----------------------------
-- Records of contest_group
-- ----------------------------
INSERT INTO `contest_group` VALUES (200, 36, 14, '幼儿组', '2020-01-01 至 2022-12-31', '无体重级别', '无体重级别', '2026-05-03 17:01:40', '2026-05-03 17:01:40');
INSERT INTO `contest_group` VALUES (201, 36, 14, '少儿组', '2016-01-01 至 2019-12-31', '无体重级别', '无体重级别', '2026-05-03 17:01:40', '2026-05-03 17:01:40');
INSERT INTO `contest_group` VALUES (202, 36, 14, '少年组', '2011-01-01 至 2015-12-31', '无体重级别', '无体重级别', '2026-05-03 17:01:40', '2026-05-03 17:01:40');
INSERT INTO `contest_group` VALUES (203, 36, 14, '青年组', '2005-01-01 至 2010-12-31', '无体重级别', '无体重级别', '2026-05-03 17:01:40', '2026-05-03 17:01:40');
INSERT INTO `contest_group` VALUES (204, 36, 14, '成人组', '1980-01-01 至 2004-12-31', '无体重级别', '无体重级别', '2026-05-03 17:01:40', '2026-05-03 17:01:40');
INSERT INTO `contest_group` VALUES (205, 37, 14, '幼儿组', '2020-01-01 至 2022-12-31', '30KG-,30-34KG,34KG+', '30KG-,30-34KG,34KG+', '2026-05-03 17:01:40', '2026-05-03 17:01:40');
INSERT INTO `contest_group` VALUES (206, 37, 14, '少儿组', '2016-01-01 至 2019-12-31', '34KG-,34-38KG,38-42KG,42KG+', '34KG-,34-38KG,38-42KG,42KG+', '2026-05-03 17:01:40', '2026-05-03 17:01:40');
INSERT INTO `contest_group` VALUES (207, 37, 14, '少年组', '2011-01-01 至 2015-12-31', '42KG-,42-48KG,48-55KG,55KG+', '42KG-,42-48KG,48-55KG,55KG+', '2026-05-03 17:01:40', '2026-05-03 17:01:40');
INSERT INTO `contest_group` VALUES (208, 37, 14, '青年组', '2005-01-01 至 2010-12-31', '50KG-,50-58KG,58-68KG,68KG+', '48KG-,48-55KG,55-62KG,62KG+', '2026-05-03 17:01:40', '2026-05-03 17:01:40');
INSERT INTO `contest_group` VALUES (209, 37, 14, '成人组', '1980-01-01 至 2004-12-31', '54KG-,54-63KG,63-74KG,74-87KG,87KG+', '49KG-,49-57KG,57-67KG,67KG+', '2026-05-03 17:01:40', '2026-05-03 17:01:40');
INSERT INTO `contest_group` VALUES (210, 38, 14, '少儿组', '2016-01-01 至 2019-12-31', '35KG-,35-40KG,40-45KG,45KG+', '35KG-,35-40KG,40-45KG,45KG+', '2026-05-03 17:01:40', '2026-05-03 17:01:40');
INSERT INTO `contest_group` VALUES (211, 38, 14, '少年组', '2011-01-01 至 2015-12-31', '45KG-,45-52KG,52-60KG,60KG+', '45KG-,45-52KG,52-60KG,60KG+', '2026-05-03 17:01:40', '2026-05-03 17:01:40');
INSERT INTO `contest_group` VALUES (212, 38, 14, '青年组', '2005-01-01 至 2010-12-31', '55KG-,55-65KG,65-75KG,75KG+', '50KG-,50-60KG,60-70KG,70KG+', '2026-05-03 17:01:40', '2026-05-03 17:01:40');
INSERT INTO `contest_group` VALUES (213, 38, 14, '成人组', '1980-01-01 至 2004-12-31', '60KG-,60-70KG,70-80KG,80-90KG,90KG+', '55KG-,55-65KG,65-75KG,75KG+', '2026-05-03 17:01:40', '2026-05-03 17:01:40');
INSERT INTO `contest_group` VALUES (214, 39, 14, '少儿组', '2016-01-01 至 2019-12-31', '33KG-,33-38KG,38-43KG,43KG+', '33KG-,33-38KG,38-43KG,43KG+', '2026-05-03 17:01:40', '2026-05-03 17:01:40');
INSERT INTO `contest_group` VALUES (215, 39, 14, '少年组', '2011-01-01 至 2015-12-31', '43KG-,43-50KG,50-58KG,58KG+', '43KG-,43-50KG,50-58KG,58KG+', '2026-05-03 17:01:40', '2026-05-03 17:01:40');
INSERT INTO `contest_group` VALUES (216, 39, 14, '青年组', '2005-01-01 至 2010-12-31', '57KG-,57-65KG,65-74KG,74KG+', '53KG-,53-60KG,60-68KG,68KG+', '2026-05-03 17:01:40', '2026-05-03 17:01:40');
INSERT INTO `contest_group` VALUES (217, 39, 14, '成人组', '1980-01-01 至 2004-12-31', '61KG-,61-70KG,70-79KG,79-86KG,86KG+', '50KG-,50-58KG,58-69KG,69KG+', '2026-05-03 17:01:40', '2026-05-03 17:01:40');
INSERT INTO `contest_group` VALUES (218, 40, 14, '少儿组', '2016-01-01 至 2019-12-31', '32KG-,32-36KG,36-40KG,40KG+', '32KG-,32-36KG,36-40KG,40KG+', '2026-05-03 17:01:40', '2026-05-03 17:01:40');
INSERT INTO `contest_group` VALUES (219, 40, 14, '少年组', '2011-01-01 至 2015-12-31', '40KG-,40-46KG,46-52KG,52KG+', '40KG-,40-46KG,46-52KG,52KG+', '2026-05-03 17:01:40', '2026-05-03 17:01:40');
INSERT INTO `contest_group` VALUES (220, 40, 14, '青年组', '2005-01-01 至 2010-12-31', '51KG-,51-57KG,57-63KG,63KG+', '48KG-,48-54KG,54-60KG,60KG+', '2026-05-03 17:01:40', '2026-05-03 17:01:40');
INSERT INTO `contest_group` VALUES (221, 40, 14, '成人组', '1980-01-01 至 2004-12-31', '52KG-,52-60KG,60-69KG,69-75KG,75KG+', '48KG-,48-55KG,55-64KG,64KG+', '2026-05-03 17:01:40', '2026-05-03 17:01:40');
INSERT INTO `contest_group` VALUES (222, 41, 14, '少儿组', '2016-01-01 至 2019-12-31', '36KG-,36-42KG,42-48KG,48KG+', '36KG-,36-42KG,42-48KG,48KG+', '2026-05-03 17:01:40', '2026-05-03 17:01:40');
INSERT INTO `contest_group` VALUES (223, 41, 14, '少年组', '2011-01-01 至 2015-12-31', '48KG-,48-55KG,55-62KG,62KG+', '48KG-,48-55KG,55-62KG,62KG+', '2026-05-03 17:01:40', '2026-05-03 17:01:40');
INSERT INTO `contest_group` VALUES (224, 41, 14, '青年组', '2005-01-01 至 2010-12-31', '60KG-,60-66KG,66-73KG,73KG+', '57KG-,57-63KG,63-70KG,70KG+', '2026-05-03 17:01:40', '2026-05-03 17:01:40');
INSERT INTO `contest_group` VALUES (225, 41, 14, '成人组', '1980-01-01 至 2004-12-31', '60KG-,60-66KG,66-73KG,73-81KG,81KG+', '48KG-,48-57KG,57-70KG,70KG+', '2026-05-03 17:01:40', '2026-05-03 17:01:40');
INSERT INTO `contest_group` VALUES (226, 42, 14, '少儿组', '2016-01-01 至 2019-12-31', '35KG-,35-41KG,41-47KG,47KG+', '35KG-,35-41KG,41-47KG,47KG+', '2026-05-03 17:01:40', '2026-05-03 17:01:40');
INSERT INTO `contest_group` VALUES (227, 42, 14, '少年组', '2011-01-01 至 2015-12-31', '47KG-,47-53KG,53-60KG,60KG+', '47KG-,47-53KG,53-60KG,60KG+', '2026-05-03 17:01:40', '2026-05-03 17:01:40');
INSERT INTO `contest_group` VALUES (228, 42, 14, '青年组', '2005-01-01 至 2010-12-31', '60KG-,60-68KG,68-76KG,76KG+', '55KG-,55-63KG,63-71KG,71KG+', '2026-05-03 17:01:40', '2026-05-03 17:01:40');
INSERT INTO `contest_group` VALUES (229, 42, 14, '成人组', '1980-01-01 至 2004-12-31', '65KG-,65-75KG,75-85KG,85KG+', '58KG-,58-68KG,68-78KG,78KG+', '2026-05-03 17:01:40', '2026-05-03 17:01:40');
INSERT INTO `contest_group` VALUES (235, 44, 12, '幼儿组', '2020-01-01 至 2022-12-31', '30KG-,30-34KG,34KG+', '30KG-,30-34KG,34KG+', '2026-05-04 01:31:50', '2026-05-04 01:31:50');
INSERT INTO `contest_group` VALUES (236, 44, 12, '少儿组', '2016-01-01 至 2019-12-31', '34KG-,34-38KG,38-42KG,42KG+', '34KG-,34-38KG,38-42KG,42KG+', '2026-05-04 01:31:50', '2026-05-04 01:31:50');
INSERT INTO `contest_group` VALUES (237, 44, 12, '少年组', '2011-01-01 至 2015-12-31', '42KG-,42-48KG,48-55KG,55KG+', '42KG-,42-48KG,48-55KG,55KG+', '2026-05-04 01:31:50', '2026-05-04 01:31:50');
INSERT INTO `contest_group` VALUES (238, 44, 12, '青年组', '2005-01-01 至 2010-12-31', '50KG-,50-58KG,58-68KG,68KG+', '48KG-,48-55KG,55-62KG,62KG+', '2026-05-04 01:31:50', '2026-05-04 01:31:50');
INSERT INTO `contest_group` VALUES (239, 44, 12, '成人组', '1980-01-01 至 2004-12-31', '54KG-,54-63KG,63-74KG,74-87KG,87KG+', '49KG-,49-57KG,57-67KG,67KG+', '2026-05-04 01:31:50', '2026-05-04 01:31:50');

-- ----------------------------
-- Table structure for contest_group_item
-- ----------------------------
DROP TABLE IF EXISTS `contest_group_item`;
CREATE TABLE `contest_group_item`  (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `contest_group_id` bigint NOT NULL,
  `signup_type` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'individual',
  `gender_scope` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'all',
  `item_name` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `min_members` int NULL DEFAULT NULL,
  `max_members` int NULL DEFAULT NULL,
  `min_male` int NULL DEFAULT NULL,
  `max_male` int NULL DEFAULT NULL,
  `min_female` int NULL DEFAULT NULL,
  `max_female` int NULL DEFAULT NULL,
  `created_at` datetime NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_contest_group_item`(`contest_group_id`, `signup_type`, `gender_scope`, `item_name`) USING BTREE,
  CONSTRAINT `contest_group_item_ibfk_1` FOREIGN KEY (`contest_group_id`) REFERENCES `contest_group` (`id`) ON DELETE CASCADE ON UPDATE RESTRICT
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_unicode_ci ROW_FORMAT = Dynamic;

-- ----------------------------
-- Records of contest_group_item
-- ----------------------------

-- ----------------------------
-- Table structure for event
-- ----------------------------
DROP TABLE IF EXISTS `event`;
CREATE TABLE `event`  (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `name` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  `date` date NOT NULL,
  `location` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  `status` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  `host` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  `signup_start` datetime NOT NULL,
  `signup_end` datetime NOT NULL,
  `game_start` datetime NOT NULL,
  `game_end` datetime NOT NULL,
  `contact` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  `creator_id` bigint NULL DEFAULT NULL,
  `created_at` datetime NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `audit_status` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT 'pending' COMMENT '审核状态：pending-未审核，approved-已通过，rejected-驳回',
  `organizer_id` bigint NULL DEFAULT NULL,
  `order_book_path` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL,
  `regulation_object_key` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL,
  `regulation_file_name` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL,
  `regulation_file_size` bigint NULL DEFAULT NULL,
  `regulation_uploaded_at` datetime NULL DEFAULT NULL,
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `idx_event_audit_status`(`audit_status` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 17 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = Dynamic;

-- ----------------------------
-- Records of event
-- ----------------------------
INSERT INTO `event` VALUES (12, 'zwu', '2026-05-21', 'zwu', 'open', 'zwu', '2026-05-01 15:24:00', '2026-05-16 15:24:00', '2026-05-21 08:00:00', '2026-05-21 18:00:00', 'zwu', 3, '2026-05-02 15:25:12', '2026-05-13 20:02:40', 'approved', 3, NULL, NULL, NULL, NULL, NULL);
INSERT INTO `event` VALUES (14, 'zwu2', '2026-05-22', '123', 'open', '132', '2026-05-02 15:47:00', '2026-05-17 15:47:00', '2026-05-22 08:00:00', '2026-05-30 18:00:00', '132', 3, '2026-05-02 15:48:00', '2026-05-03 16:46:20', 'approved', 3, NULL, NULL, NULL, NULL, NULL);
INSERT INTO `event` VALUES (15, 'zwu3', '2026-05-16', '234', 'open', '1423', '2026-04-29 16:34:00', '2026-05-10 16:34:00', '2026-05-16 08:00:00', '2026-05-30 18:00:00', '412', 1, '2026-05-03 16:34:18', '2026-05-03 18:51:40', 'approved', 6, NULL, NULL, NULL, NULL, NULL);
INSERT INTO `event` VALUES (16, 'zwu4', '2026-06-05', '12', 'open', '12', '2026-05-13 16:54:00', '2026-05-24 16:54:00', '2026-06-05 08:00:00', '2026-06-07 18:00:00', '12', 1, '2026-05-03 16:54:40', '2026-05-13 20:15:02', 'approved', 6, NULL, NULL, NULL, NULL, NULL);

-- ----------------------------
-- Table structure for event_delegation_rule
-- ----------------------------
DROP TABLE IF EXISTS `event_delegation_rule`;
CREATE TABLE `event_delegation_rule`  (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `event_id` bigint NOT NULL,
  `delegation_no` int NOT NULL,
  `max_athletes` int NULL DEFAULT NULL,
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_event_delegation_rule`(`event_id`, `delegation_no`) USING BTREE,
  CONSTRAINT `event_delegation_rule_ibfk_1` FOREIGN KEY (`event_id`) REFERENCES `event` (`id`) ON DELETE CASCADE ON UPDATE RESTRICT
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_unicode_ci ROW_FORMAT = Dynamic;

-- ----------------------------
-- Table structure for signup
-- ----------------------------
DROP TABLE IF EXISTS `signup`;
CREATE TABLE `signup`  (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `event_id` bigint NOT NULL,
  `unit_id` bigint NOT NULL,
  `user_id` bigint NOT NULL,
  `status` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  `created_at` datetime NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `event_id`(`event_id` ASC) USING BTREE,
  INDEX `unit_id`(`unit_id` ASC) USING BTREE,
  INDEX `user_id`(`user_id` ASC) USING BTREE,
  INDEX `idx_signup_event_unit_id`(`event_id` ASC, `unit_id` ASC, `id` ASC) USING BTREE,
  CONSTRAINT `signup_ibfk_1` FOREIGN KEY (`event_id`) REFERENCES `event` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT `signup_ibfk_2` FOREIGN KEY (`unit_id`) REFERENCES `unit` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT `signup_ibfk_3` FOREIGN KEY (`user_id`) REFERENCES `user` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE = InnoDB AUTO_INCREMENT = 18 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = Dynamic;

-- ----------------------------
-- Records of signup
-- ----------------------------
INSERT INTO `signup` VALUES (10, 14, 6, 1, 'rejected', '2026-05-03 17:12:27', '2026-05-08 19:45:57');
INSERT INTO `signup` VALUES (11, 14, 6, 5, 'rejected', '2026-05-03 18:37:56', '2026-05-04 00:18:48');
INSERT INTO `signup` VALUES (12, 14, 6, 5, 'rejected', '2026-05-03 18:41:22', '2026-05-04 01:06:07');
INSERT INTO `signup` VALUES (13, 14, 7, 2, 'approved', '2026-05-04 00:30:55', '2026-05-04 00:31:06');
INSERT INTO `signup` VALUES (15, 14, 6, 5, 'rejected', '2026-05-08 19:45:59', '2026-05-08 19:47:11');
INSERT INTO `signup` VALUES (16, 14, 6, 5, 'approved', '2026-05-08 19:47:50', '2026-05-08 19:47:59');
INSERT INTO `signup` VALUES (17, 14, 8, 8, 'approved', '2026-05-08 21:04:30', '2026-05-08 21:05:14');

-- ----------------------------
-- Table structure for signup_draft
-- ----------------------------
DROP TABLE IF EXISTS `signup_draft`;
CREATE TABLE `signup_draft` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `event_id` bigint NOT NULL,
  `unit_id` bigint NOT NULL,
  `user_id` bigint NOT NULL,
  `payload_json` mediumtext NOT NULL,
  `content_hash` char(64) NOT NULL,
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_signup_draft_event_unit`(`event_id`, `unit_id`) USING BTREE,
  INDEX `idx_signup_draft_user_updated`(`user_id`, `updated_at`) USING BTREE,
  CONSTRAINT `fk_signup_draft_event` FOREIGN KEY (`event_id`) REFERENCES `event` (`id`) ON DELETE CASCADE ON UPDATE RESTRICT,
  CONSTRAINT `fk_signup_draft_unit` FOREIGN KEY (`unit_id`) REFERENCES `unit` (`id`) ON DELETE CASCADE ON UPDATE RESTRICT,
  CONSTRAINT `fk_signup_draft_user` FOREIGN KEY (`user_id`) REFERENCES `user` (`id`) ON DELETE CASCADE ON UPDATE RESTRICT
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_unicode_ci ROW_FORMAT = Dynamic;

-- ----------------------------
-- Table structure for signup_coach
-- ----------------------------
DROP TABLE IF EXISTS `signup_coach`;
CREATE TABLE `signup_coach`  (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `signup_id` bigint NOT NULL,
  `coach_id` bigint NOT NULL,
  `created_at` datetime NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `signup_id`(`signup_id` ASC) USING BTREE,
  INDEX `coach_id`(`coach_id` ASC) USING BTREE,
  CONSTRAINT `signup_coach_ibfk_1` FOREIGN KEY (`signup_id`) REFERENCES `signup` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT `signup_coach_ibfk_2` FOREIGN KEY (`coach_id`) REFERENCES `coach` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE = InnoDB AUTO_INCREMENT = 23 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = Dynamic;

-- ----------------------------
-- Records of signup_coach
-- ----------------------------
INSERT INTO `signup_coach` VALUES (5, 10, 12, '2026-05-03 17:12:27');
INSERT INTO `signup_coach` VALUES (6, 10, 16, '2026-05-03 17:12:27');
INSERT INTO `signup_coach` VALUES (7, 10, 13, '2026-05-03 17:12:27');
INSERT INTO `signup_coach` VALUES (8, 10, 14, '2026-05-03 17:12:27');
INSERT INTO `signup_coach` VALUES (9, 10, 15, '2026-05-03 17:12:27');
INSERT INTO `signup_coach` VALUES (10, 11, 12, '2026-05-03 18:37:56');
INSERT INTO `signup_coach` VALUES (11, 12, 13, '2026-05-03 18:41:22');
INSERT INTO `signup_coach` VALUES (12, 13, 17, '2026-05-04 00:30:55');
INSERT INTO `signup_coach` VALUES (13, 13, 18, '2026-05-04 00:30:55');
INSERT INTO `signup_coach` VALUES (15, 15, 16, '2026-05-08 19:45:59');
INSERT INTO `signup_coach` VALUES (16, 15, 14, '2026-05-08 19:45:59');
INSERT INTO `signup_coach` VALUES (17, 15, 15, '2026-05-08 19:45:59');
INSERT INTO `signup_coach` VALUES (18, 16, 21, '2026-05-08 19:47:50');
INSERT INTO `signup_coach` VALUES (19, 16, 14, '2026-05-08 19:47:50');
INSERT INTO `signup_coach` VALUES (20, 17, 22, '2026-05-08 21:04:30');
INSERT INTO `signup_coach` VALUES (21, 17, 23, '2026-05-08 21:04:30');
INSERT INTO `signup_coach` VALUES (22, 17, 24, '2026-05-08 21:04:30');

-- ----------------------------
-- Table structure for signup_participant
-- ----------------------------
DROP TABLE IF EXISTS `signup_participant`;
CREATE TABLE `signup_participant`  (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `event_id` bigint NOT NULL,
  `unit_id` bigint NOT NULL,
  `signup_id` bigint NULL DEFAULT NULL,
  `delegation_no` int NOT NULL DEFAULT 1,
  `participant_type` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'individual',
  `name` varchar(120) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `roster_key` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `roster_hash` char(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci GENERATED ALWAYS AS (sha2(`roster_key`,256)) STORED,
  `participant_number` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `created_at` datetime NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_signup_participant_number`(`event_id`, `participant_number`) USING BTREE,
  UNIQUE INDEX `uk_signup_participant_identity`(`event_id`, `unit_id`, `participant_type`, `name`, `roster_hash`) USING BTREE,
  INDEX `idx_signup_participant_signup_id`(`signup_id`) USING BTREE,
  INDEX `idx_signup_participant_delegation`(`signup_id`, `delegation_no`) USING BTREE,
  INDEX `idx_signup_participant_unit_id`(`unit_id`) USING BTREE,
  CONSTRAINT `signup_participant_ibfk_1` FOREIGN KEY (`event_id`) REFERENCES `event` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT `signup_participant_ibfk_2` FOREIGN KEY (`unit_id`) REFERENCES `unit` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT `signup_participant_ibfk_3` FOREIGN KEY (`signup_id`) REFERENCES `signup` (`id`) ON DELETE SET NULL ON UPDATE RESTRICT
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_unicode_ci ROW_FORMAT = Dynamic;

-- ----------------------------
-- Records of signup_participant
-- ----------------------------

-- ----------------------------
-- Table structure for signup_participant_member
-- ----------------------------
DROP TABLE IF EXISTS `signup_participant_member`;
CREATE TABLE `signup_participant_member`  (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `participant_id` bigint NOT NULL,
  `athlete_id` bigint NOT NULL,
  `member_order` int NOT NULL DEFAULT 1,
  `created_at` datetime NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_signup_participant_member`(`participant_id`, `athlete_id`) USING BTREE,
  INDEX `idx_signup_participant_member_athlete_id`(`athlete_id`) USING BTREE,
  CONSTRAINT `signup_participant_member_ibfk_1` FOREIGN KEY (`participant_id`) REFERENCES `signup_participant` (`id`) ON DELETE CASCADE ON UPDATE RESTRICT,
  CONSTRAINT `signup_participant_member_ibfk_2` FOREIGN KEY (`athlete_id`) REFERENCES `athlete` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_unicode_ci ROW_FORMAT = Dynamic;

-- ----------------------------
-- Records of signup_participant_member
-- ----------------------------

-- ----------------------------
-- Table structure for signup_detail
-- ----------------------------
DROP TABLE IF EXISTS `signup_detail`;
CREATE TABLE `signup_detail`  (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `signup_id` bigint NOT NULL,
  `athlete_id` bigint NULL DEFAULT NULL,
  `participant_id` bigint NULL DEFAULT NULL,
  `signup_type` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'individual',
  `contest_group_id` bigint NOT NULL,
  `item` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  `created_at` datetime NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `signup_id`(`signup_id` ASC) USING BTREE,
  INDEX `athlete_id`(`athlete_id` ASC) USING BTREE,
  INDEX `idx_signup_detail_participant_id`(`participant_id` ASC) USING BTREE,
  INDEX `idx_signup_detail_signup_type`(`signup_type` ASC) USING BTREE,
  INDEX `contest_group_id`(`contest_group_id` ASC) USING BTREE,
  CONSTRAINT `signup_detail_ibfk_1` FOREIGN KEY (`signup_id`) REFERENCES `signup` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT `signup_detail_ibfk_2` FOREIGN KEY (`athlete_id`) REFERENCES `athlete` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT `signup_detail_ibfk_3` FOREIGN KEY (`contest_group_id`) REFERENCES `contest_group` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT `signup_detail_ibfk_4` FOREIGN KEY (`participant_id`) REFERENCES `signup_participant` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE = InnoDB AUTO_INCREMENT = 28 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = Dynamic;

-- ----------------------------
-- Records of signup_detail
-- ----------------------------
INSERT INTO `signup_detail` (`id`, `signup_id`, `athlete_id`, `contest_group_id`, `item`, `created_at`, `updated_at`) VALUES (14, 10, 8, 200, '无体重级别', '2026-05-03 17:12:27', '2026-05-03 17:12:27');
INSERT INTO `signup_detail` (`id`, `signup_id`, `athlete_id`, `contest_group_id`, `item`, `created_at`, `updated_at`) VALUES (15, 10, 9, 201, '无体重级别', '2026-05-03 17:12:27', '2026-05-03 17:12:27');
INSERT INTO `signup_detail` (`id`, `signup_id`, `athlete_id`, `contest_group_id`, `item`, `created_at`, `updated_at`) VALUES (16, 10, 11, 215, '43-50KG', '2026-05-03 17:12:27', '2026-05-03 17:12:27');
INSERT INTO `signup_detail` (`id`, `signup_id`, `athlete_id`, `contest_group_id`, `item`, `created_at`, `updated_at`) VALUES (17, 10, 12, 222, '36KG-', '2026-05-03 17:12:27', '2026-05-04 00:25:44');
INSERT INTO `signup_detail` (`id`, `signup_id`, `athlete_id`, `contest_group_id`, `item`, `created_at`, `updated_at`) VALUES (18, 10, 13, 207, '55KG+', '2026-05-03 17:12:27', '2026-05-04 00:25:30');
INSERT INTO `signup_detail` (`id`, `signup_id`, `athlete_id`, `contest_group_id`, `item`, `created_at`, `updated_at`) VALUES (19, 11, 9, 214, '43KG+', '2026-05-03 18:37:56', '2026-05-04 00:17:07');
INSERT INTO `signup_detail` (`id`, `signup_id`, `athlete_id`, `contest_group_id`, `item`, `created_at`, `updated_at`) VALUES (22, 13, 14, 211, '60KG+', '2026-05-04 00:30:55', '2026-05-04 00:30:55');
INSERT INTO `signup_detail` (`id`, `signup_id`, `athlete_id`, `contest_group_id`, `item`, `created_at`, `updated_at`) VALUES (23, 13, 15, 209, '67KG+', '2026-05-04 00:30:55', '2026-05-04 00:30:55');
INSERT INTO `signup_detail` (`id`, `signup_id`, `athlete_id`, `contest_group_id`, `item`, `created_at`, `updated_at`) VALUES (25, 15, 8, 200, '无体重级别', '2026-05-08 19:45:59', '2026-05-08 19:45:59');
INSERT INTO `signup_detail` (`id`, `signup_id`, `athlete_id`, `contest_group_id`, `item`, `created_at`, `updated_at`) VALUES (26, 16, 12, 224, '70KG+', '2026-05-08 19:47:50', '2026-05-08 19:47:50');
INSERT INTO `signup_detail` (`id`, `signup_id`, `athlete_id`, `contest_group_id`, `item`, `created_at`, `updated_at`) VALUES (27, 17, 16, 223, '55-62KG', '2026-05-08 21:04:30', '2026-05-08 21:04:30');

-- ----------------------------
-- Table structure for unit
-- ----------------------------
DROP TABLE IF EXISTS `unit`;
CREATE TABLE `unit`  (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `name` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  `area` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL,
  `contact_person` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL,
  `contact_phone` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL,
  `address` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL,
  `type` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  `created_at` datetime NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 9 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = Dynamic;

-- ----------------------------
-- Records of unit
-- ----------------------------
INSERT INTO `unit` VALUES (6, 't的单位。', '北京市 / 市辖区 / 朝阳区', '2140', '18650322589', '福建省福清市', '学校', '2026-05-01 11:40:22', '2026-05-02 15:15:15');
INSERT INTO `unit` VALUES (7, '123', '北京市 / 市辖区 / 朝阳区', '123', '123', '12', '个人', '2026-05-01 14:17:23', '2026-05-01 14:17:23');
INSERT INTO `unit` VALUES (8, '588', '内蒙古自治区 / 呼和浩特市 / 赛罕区', '88', '8', '8', '学校', '2026-05-08 21:03:13', '2026-05-08 21:03:13');

-- ----------------------------
-- Table structure for user
-- ----------------------------
DROP TABLE IF EXISTS `user`;
CREATE TABLE `user`  (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `username` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  `password` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  `nickname` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  `real_name` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL,
  `phone` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL,
  `identity_type` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL,
  `issuing_country` char(2) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL,
  `id_card` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL,
  `gender` varchar(10) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL,
  `birthdate` date NULL DEFAULT NULL,
  `avatar_url` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL,
  `role` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  `user_type` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL,
  `unit_id` bigint NULL DEFAULT NULL,
  `enabled` tinyint(1) NULL DEFAULT 1,
  `created_at` datetime NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `username`(`username` ASC) USING BTREE,
  UNIQUE INDEX `phone`(`phone` ASC) USING BTREE,
  UNIQUE INDEX `uk_user_id_card`(`id_card` ASC) USING BTREE,
  INDEX `unit_id`(`unit_id` ASC) USING BTREE,
  CONSTRAINT `user_ibfk_1` FOREIGN KEY (`unit_id`) REFERENCES `unit` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE = InnoDB AUTO_INCREMENT = 9 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = Dynamic;

-- ----------------------------
-- Records of user
-- ----------------------------
INSERT INTO `user` (`id`, `username`, `password`, `nickname`, `phone`, `role`, `unit_id`, `enabled`, `created_at`, `updated_at`) VALUES (1, 'admin', '123456', '系统管理员3', '18777777777', 'admin', NULL, 1, '2026-04-29 01:10:08', '2026-05-02 15:21:53');
INSERT INTO `user` (`id`, `username`, `password`, `nickname`, `phone`, `role`, `unit_id`, `enabled`, `created_at`, `updated_at`) VALUES (2, 'test', '123456', '测试用户', '18555555555', 'user', 7, 1, '2026-04-29 01:10:08', '2026-05-01 14:17:23');
INSERT INTO `user` (`id`, `username`, `password`, `nickname`, `phone`, `role`, `unit_id`, `enabled`, `created_at`, `updated_at`) VALUES (3, 'organizer', '123456', '测试编排方1', '18888888888', 'organizer', NULL, 1, '2026-04-29 17:50:08', '2026-05-02 15:38:31');
INSERT INTO `user` (`id`, `username`, `password`, `nickname`, `phone`, `role`, `unit_id`, `enabled`, `created_at`, `updated_at`) VALUES (4, 'admin2', '123456', '12', '12', 'admin', NULL, 1, '2026-04-29 23:56:34', '2026-04-29 23:56:34');
INSERT INTO `user` (`id`, `username`, `password`, `nickname`, `phone`, `role`, `unit_id`, `enabled`, `created_at`, `updated_at`) VALUES (5, 't', 't', 't2', 't', 'user', 6, 1, '2026-04-30 00:05:02', '2026-05-02 15:13:00');
INSERT INTO `user` (`id`, `username`, `password`, `nickname`, `phone`, `role`, `unit_id`, `enabled`, `created_at`, `updated_at`) VALUES (6, 'organizer2', '1', 'oo', 'oo', 'organizer', NULL, 1, '2026-04-30 21:36:45', '2026-04-30 21:36:45');
INSERT INTO `user` (`id`, `username`, `password`, `nickname`, `phone`, `role`, `unit_id`, `enabled`, `created_at`, `updated_at`) VALUES (7, '123', '1234', '123', '123', 'admin', NULL, 1, '2026-05-02 15:06:25', '2026-05-02 15:06:55');
INSERT INTO `user` (`id`, `username`, `password`, `nickname`, `phone`, `role`, `unit_id`, `enabled`, `created_at`, `updated_at`) VALUES (8, '18559836180', '123456', '5888', '18559836180', 'user', 8, 1, '2026-05-08 21:02:13', '2026-05-08 21:03:13');

SET FOREIGN_KEY_CHECKS = 1;
