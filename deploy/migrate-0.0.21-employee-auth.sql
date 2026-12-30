-- 0.0.21 前台员工登录鉴权：新增员工账号 user / user000（role = employee）
-- 幂等执行：已存在 user 账号时不重复插入。

ALTER TABLE `sys_user`
  MODIFY COLUMN `role` varchar(20) NOT NULL DEFAULT 'admin' COMMENT '角色：admin 管理员 / employee 前台员工';

INSERT INTO `sys_user` (`username`, `password_hash`, `nickname`, `role`, `version`, `created_date`, `updated_date`, `flag`)
SELECT 'user', '$2a$10$kOtm5vtnKu2M9o8bltxdk.sxW7Wz4IfAe//yZU37s0l5chxn0hKT.', '员工', 'employee', 0, CURDATE(), CURDATE(), 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_user` WHERE `username` = 'user');
