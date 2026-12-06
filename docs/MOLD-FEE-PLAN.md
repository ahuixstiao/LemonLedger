# 模具费方案（factory_mold_fee）

> 需求：成衣厂有时会叫开模具（用户垫付），开了不一定用到；出账单时要把模具费附上。
> 确认的业务口径：
> 1. 模具费按「成衣厂 + 开模日期」记；
> 2. 开了模具没做货也要向厂方收取模具费（用户垫付的钱）；
> 3. 成衣厂账单「结算」和「导出」时带上；导出 Excel 把模具费列在最后方，与账单隔开两行距离。

## 一、数据设计

### 1. 新表 `factory_mold_fee`

```sql
CREATE TABLE `factory_mold_fee` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '模具费ID',
  `factory_id` int NOT NULL COMMENT '成衣厂ID',
  `mold_name` varchar(64) DEFAULT NULL COMMENT '模具名称，如「后袋压花模具」',
  `style_number` varchar(32) DEFAULT NULL COMMENT '款式编号（可选，有的模具不对应具体款）',
  `fee` decimal(12,2) NOT NULL COMMENT '模具费金额',
  `mold_date` date DEFAULT NULL COMMENT '开模日期',
  `status` tinyint NOT NULL DEFAULT '0' COMMENT '0 未结算 1 已结算',
  `image_path` varchar(255) DEFAULT NULL COMMENT '模具图片访问路径，如 /lemonLedgerImages/moldFee/3/xxx.png',
  `version` int DEFAULT '0' COMMENT '版本号',
  `created_date` date NOT NULL COMMENT '创建日期',
  `updated_date` date DEFAULT NULL COMMENT '更新时间',
  `flag` tinyint(1) NOT NULL DEFAULT '0' COMMENT '删除标记 0正常 1删除',
  `remark` varchar(255) DEFAULT NULL COMMENT '备注',
  PRIMARY KEY (`id`),
  KEY `idx_mold_fee_factory` (`factory_id`, `flag`),
  KEY `idx_mold_fee_mold_date` (`mold_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='成衣厂模具费表';
```

迁移脚本：`deploy/migrate-0.0.9-mold-fee.sql`。

### 2. 结算快照兼容（不动快照主表结构，明细加类型）

`factory_bill_settlement_item` 加一列：

```sql
ALTER TABLE `factory_bill_settlement_item`
  ADD COLUMN `fee_type` tinyint NOT NULL DEFAULT '0' COMMENT '费用类型 0计件账单 1模具费' AFTER `amount`;
```

- 模具费也快照进 `settlement_item`：`fee_type=1`，`number` 存模具名称或「模具费」，`style_number` 存款式编号，`amount` 存金额，`quantity` 存 0，`price` 空。
- 结算主表 `total_amount` = 计件账单合计 + 模具费合计；`bill_count` 仍只数计件账单条数（不把模具费算进床数）。

## 二、后端改动

### 1. 实体 / Mapper / Service（ledger-db）

- 新建 `entity/FactoryMoldFee.java`（extends ParentEntity，字段与上表一致，含 imagePath）。
- 新建 `mapper/FactoryMoldFeeMapper.java`（extends BaseMapper）。
- 新建 `service/factory/IFactoryMoldFeeService.java` + `impl/factory/FactoryMoldFeeServiceImpl.java`：
  - `queryMoldFeeList(factoryId, startDate, endDate, status, currentPage, pageSize)` 分页；
  - `saveMoldFee / updateMoldFee / deleteMoldFee`（软删除 flag=1，与现有页面一致）；
  - `queryUnsettledByFactory(factoryId, startDate, endDate)` 供导出/快照取数；
  - `markPaid(settlement...)` 结清后置 status=1（挂在结算 `settle` 动作里）；
  - `uploadMoldFeeImage(id, file)` / `deleteMoldFeeImage(id)`：照 FactoryStyleServiceImpl 模式，复用 `ImageStorage`（`IMAGE_SUB_DIR = "moldFee"`），上传成功回写 image_path，失败回滚删磁盘文件。

### 2. 控制器（ledger-api）

- 新建 `controller/admin/factory/AdminMoldFeeController.java`：
  - `GET /admin/moldFee`（分页列表，参数 factoryId/status/startDate/endDate/currentPage/pageSize）
  - `POST /admin/moldFee`（新增）
  - `PUT /admin/moldFee/{id}`（编辑）
  - `DELETE /admin/moldFee/{id}`（软删）
  - `POST /admin/moldFee/{id}/image`（上传模具图片，MultipartFile file，返回访问路径）
  - `DELETE /admin/moldFee/{id}/image`（删除模具图片，磁盘一起删）
  - `GET /admin/moldFee/imageView/**`（读图片文件兜底，照 AdminFactoryStyleController.viewFactoryStyleImage 实现）
  - 所有接口在 `SaTokenConfig` 的 `/admin/**` 拦截范围内，天然受登录保护；但 **`/admin/moldFee/imageView/**` 必须加进 excludePathPatterns**——浏览器 img 请求不带 lemon-token header，后台页面预览图会 401（与款式 imageView 同理）。

### 3. 导出（两处）

`FactoryBillController.exportFactoryBillExcelByCondition`：
- 查账单后，同时查该厂该区间内未结算的模具费（`flag=0` 且 `mold_date` 落在区间内，区间为空则全部）。
- Excel 尾部布局（用户要求「模具费列在最后方、与账单隔开两行」）：

```
…账单明细…
(空行)
账单总计              ¥X
(空行)
(空行)
模具费 · 后袋压花模具 · 2026-12-01    ¥Y
…（每笔模具费一行，可多行）
```

  实现方式：复用 `FactoryBillDto` 导出（模具费行填 factoryName/床号列写「模具费」+ styleNumber 写款式 + 日期列写开模日期 + bill 列写金额）——不用新 DTO，Excel 列结构不变。行序列：`[账单…, 空行, 总计, 空行, 空行, 模具费行…]`。
- 快照 `snapshotOnExport` 同步把模具费写进 `settlement_item`（`fee_type=1`），`total_amount` 含模具费。

`AdminSettlementController.exportSnapshot`：
- 按快照重导出时，`fee_type=1` 的明细行按同样的尾部布局输出（保持「当时导出什么样，重导出就什么样」）。

### 4. 结算结清联动

`FactoryBillSettlementServiceImpl.settle(...)`：登记结清时，把该快照里涉及的模具费（快照 item 中 `fee_type=1` 对应的 `factory_mold_fee`）置 `status=1`。作废结算单时同样回滚置 0。

## 三、前端改动（ledger-view）

### 1. 新页面 `view/Admin/AdminComponent/MoldFee.vue`

- 照现有页面骨架（页头 AdminPageHeader + 筛选卡 + 表格卡片 + 分页固定贴底，参照 FactoryPieceRate.vue）：
  - 筛选卡：成衣厂下拉、开模日期范围、状态（未结算/已结算）、查询/重置；
  - 表格列：成衣厂、模具名称、款式编号、金额、开模日期、状态、模具图片（缩略图，点开 el-image 大图预览；无图显示「暂无」）、创建日期、操作（编辑/删除）；
  - 弹窗：成衣厂（下拉）、模具名称、款式编号（选填）、金额、开模日期、备注（图片不在弹窗内传，照 FactoryStyle.vue：保存记录后行内「传图片/换图片/删图」按钮 + 隐藏 input 上传）。
- 路由 `router.js`：`/admin` children 加 `moldFeeList`，标题「模具费」，desc 说明「按厂记录开模垫付的费用，结算和导出账单时自动带上」。
- 侧边菜单：放「账单与统计」组，在「账单结算」之后。

### 2. 结算页展示

- 结算单明细弹窗（Settlement.vue）把 `fee_type=1` 的行单独分区显示（「模具费」小标题 + 行），总计显示结算单 total_amount（已含模具费）。

## 四、验收清单

1. 迁移 SQL 执行成功，新表可增删改查；
2. 模具费页面：新增/编辑/软删/筛选/分页正常，样式与现有后台页一致；
3. 导出：某厂区间内账单 + 2 笔模具费 → Excel 尾部「空行 ×2 + 模具费行 ×2」，金额正确；
4. 快照：导出后结算单 total_amount = 账单 + 模具费；明细里能看到 fee_type=1 的模具费行；
5. 按快照重导出：布局与首次一致；
6. 结清登记后模具费 status=1；作废后回到 0；
7. 前端守卫：未登录访问 /admin/moldFee 401；
8. 老数据回归：没有模具费的厂导出与之前完全一致（空行+总计行不变）；
9. 模具图片：上传 → 表格缩略图可见 + 点开大图正常；删除后缩略图消失、磁盘文件删除；无 token 直接访问 imageView 图片 200（排除生效）。

## 五、不动的地方

- 毛利统计口径暂不动（仍按「账单 − 工资」），模具费只进结算金额；等以后用户要求再考虑并入毛利。
- 对账（reconcile）不动：模具费没有数量，不参与数量比对。
