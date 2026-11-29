-- 统一连接字符集，避免中文注释被按 latin1 存成乱码
SET NAMES utf8mb4;

-- ============================================================
-- 0.0.8：后台登录鉴权（Sa-Token）。
--        新增 sys_user 用户表 + 初始管理员账号 admin / admin123。
-- 执行前提：已备份数据库（deploy/backup-mysql.sh）。
-- ============================================================

-- 1. 后台登录用户表
CREATE TABLE IF NOT EXISTS `sys_user` (
  `id` int NOT NULL AUTO_INCREMENT COMMENT '主键',
  `username` varchar(50) NOT NULL COMMENT '登录账号',
  `password_hash` varchar(100) NOT NULL COMMENT '密码哈希（BCrypt）',
  `nickname` varchar(50) NOT NULL COMMENT '显示名',
  `role` varchar(20) NOT NULL DEFAULT 'admin' COMMENT '角色（预留，当前单角色不启用校验）',
  `version` int DEFAULT '0' COMMENT '乐观锁版本',
  `created_date` date DEFAULT NULL COMMENT '创建日期',
  `updated_date` date DEFAULT NULL COMMENT '修改日期',
  `flag` tinyint(1) NOT NULL DEFAULT '0' COMMENT '删除状态 0正常 1停用',
  `remark` varchar(255) DEFAULT NULL COMMENT '备注',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_sys_user_username` (`username`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='后台登录用户';

-- 2. 初始管理员（admin / admin123，首次登录后请及时修改）
INSERT INTO `sys_user` (`username`, `password_hash`, `nickname`, `role`, `version`, `created_date`, `updated_date`, `flag`)
VALUES ('admin', '$2a$10$B3bKyIXzN.QkV8npw.OAZ.X7ralWXyoxVObJzsUGOB8fMnFYiQ/Aq', '管理员', 'admin', 0, CURDATE(), CURDATE(), 0);
