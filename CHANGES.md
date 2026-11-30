
## 43. 修复列表分页串页（第 2 页切第 3 页重复数据）（2026-11-30）

- 现象：后台「成衣厂计件单价」从第 2 页切到第 3 页时，只有第一行是新的，其余仍是第 2 页的数据；切其他页正常。
- 根因：列表 SQL 的 `order by` 只有非唯一列（如 `order by factory.factory_name desc`），同厂大量并列；MySQL 对并列行用 filesort 排序，不同 `LIMIT/OFFSET` 语句的返回顺序不稳定，于是同一行会同时出现在两页、另一些行永远翻不到。前端分页参数本身没问题。
- 修法：所有分页列表的排序尾部补一列唯一键（同时补在导出、对账这类同源查询上）：
  - `FactoryPieceRateMapper.xml`：`order by factory.factory_name desc, fq.id desc`；
  - `FactoryStyleMapper.xml`：追加 `, fs.id desc`；
  - `JobMapper.xml`：工单列表追加 `, job.id asc`，员工产能追加 `, j.employee_id asc`；
  - `FactoryBillMapper.xml`：账单列表追加 `, fb.id asc`，按厂毛利追加 `, f.id asc`，对账 Top5 追加 `, t.id asc`；
  - `JobWorkOrderMapper.xml`：认领工单列表追加 `, t.id desc`。
- 顺带修复（同一次排查发现）：`FactoryBillMapper` 的账单列表与导出 SQL 仍在取 `fq.style_number`，而该列在 0.0.7 已迁到 `factory_style`，导致 `/admin/factoryBill` 直接 500。改为 `left join factory_style fs on fq.style_id = fs.id and fs.flag = 0`，取 `fs.style_number`，款式筛选与导出排序白名单同步改掉。
- 验证：
  - SQL 直连复现修复前：页 1 与页 2 的 id 交集 `{41, 63}`；修复后 6 页共 60 条 distinct = 60。
  - 接口逐页拉取：计件单价 60/60、成衣厂款式 50/50、账单 40/40、员工计件单价 18/18、员工 12/12、账单结算 8/8、认领工单 30/30，均无重复。
  - 浏览器实测（临时账号，测后已删）：第 2 页 → 第 3 页 10 行全部不同，页码高亮 3，分页显示「共 720 条」。
- 部署镜像 2.29（compose 同步）。


## 44. 筛选改成输入即查，去掉「查询」按钮（2026-11-30）

### 需求
- 后台成衣厂款式页的款式编号搜索框改成输入就查，不再需要点「查询」；
- 所有页面的筛选都这样改。

### 改法
- 新增 `src/base/autoQuery.js` 的 `useFilterAutoQuery(getValues, run, wait = 300)`：watch 住参与筛选的字段，变化后压 300ms 再查一次，页面卸载时清计时器。
- 后台 7 个带筛选的页面（数据看板、员工产能、成衣厂账单、成衣厂款式、毛利统计、账单对账、账单结算）：
  - 删掉「查询」按钮，只留「重置」；
  - 去掉筛选字段上的 `@change` / `@input` / `@clear` / `@keyup.enter` 立即触发，统一交给 `useFilterAutoQuery`；
  - 调用语句放在 `<script setup>` 末尾（放在处理函数定义之前会踩 const 的暂时性死区，整页白屏）。
- 前台 `CommonFilterBar` 去掉「查询」按钮与 `queryText` 入参，保留 300ms 防抖自动查询；工单总览、认领工单、压花图片三页随之生效。
- `docs/UI-PAGE-TEMPLATE.md`：骨架去掉查询按钮与回车触发，补 `useFilterAutoQuery` 约定、下拉必须 `filterable`、自检清单增加「筛选区没有查询按钮」。

### 验证
- 款式页：输入 `11` → 自动发 `GET /api/admin/factoryStyle?styleNumber=11&currentPage=1&pageSize=10&flag=0`，共 717 条 → 33 条，筛选区只剩「重置」。
- 账单页：输入床号 `204` → 自动发 `GET /api/admin/factoryBill?number=204&flag=0&startDate=2026-11-01&endDate=2026-11-30&currentPage=1&pageSize=10`。
- 前台三页筛选区无按钮（只剩重置），改条件后自动刷新。
- 验证用的临时账号 `__qa_auto` 已删除，`sys_user` 只剩 admin。

### 部署
- 纯前端改动：`npm run build` 后由 nginx 直接生效，未重建镜像（当前镜像仍为 2.29）。
