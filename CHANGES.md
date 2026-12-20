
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


## 45. 后台筛选下拉支持输入搜索，筛选规范固化（2026-11-30）

### 需求
- 后台所有页面筛选条件的下拉都支持输入搜索（数据一多不用翻半天），只保留「正常/已删除」这类状态下拉不可输入；
- 作为以后新建页面的固定规范：下拉可输入（状态类除外）、搜索框输入即触发、去掉查询按钮只留重置。

### 改法
- 后台 12 个带筛选下拉的页面，筛选区 `el-select` 统一加 `filterable`：成衣厂、工作类型、工作方式、员工、款式等共 16 个；`data.flag`（正常/已删除）与结算页 `data.status`（未结清/部分结清/已结清）保持不可输入。
- 顺手把员工档案、成衣厂列表、工作类型、工作方式、成衣厂计件单价、员工计件单价 6 个页面里还残留的 `@input`/`@change` 立即触发改成 `useFilterAutoQuery`（300ms 防抖），跟上一节的规范对齐。
- `docs/UI-PAGE-TEMPLATE.md`：骨架示例的下拉补 `filterable`，约定改为「筛查下拉一律 filterable，只有状态类不加」，自检清单加一条。

### 验证
- 成衣厂计件单价页：筛选区三个下拉 → 成衣厂/工作类型 `filterable=true`、状态 `false`；输入款式编号 `9` 自动发 `GET /api/admin/factoryPieceRate?styleNumber=9&currentPage=1&pageSize=10&flag=0`，共 179 条 → 179 条（过滤生效），筛选区只剩「重置」。
- 账单结算页：成衣厂 `filterable=true`、状态 `false`。
- 验证用临时账号 `__qa_auto` 已删除。

### 踩坑
- 给页面插 `useFilterAutoQuery` 时只替换了模板片段里的锚点，import 语句加到了模板区里（等于没加），页面运行时报 `useFilterAutoQuery is not defined` 整页空白；改为在整文件里按 `import AdminPageHeader` 行插入才修好。

### 部署
- 纯前端改动：`npm run build` 后由 nginx 直接生效，未重建镜像（当前镜像仍为 2.29）。

## 46. 认领工单底部改为五项合计（2026-12-01）

需求：底部统计要显示「工单总数、已领总数、压花领取总数、刮胶领取总数、剩余总数」。

- 原来底部是前端按**当前页**算的四项（件数/压花/刮胶/剩），翻页就变，且不含「已领」。
- 新增后端统计：`JobWorkOrderMapper.selectWorkOrderSummary`（把筛选条件抽成 `<sql id="workOrderCondition">`，列表与合计共用，避免口径跑偏），
  `GET /emp/workOrder/summary` 返回 `orderCount / totalQuantity / totalEmboss / totalGlue / totalClaimed / totalRemain`。
- 「已领」沿用列表里每行的口径：`least(claimed_emboss, claimed_glue)`——一床要压花、刮胶两道都领过才算这一件做完了，直接相加会得到 2 倍数量；
  `totalRemain = Σ(quantity - least(...))`，所以 `工单总数 - 已领总数 = 剩余总数` 恒成立（实测 190,051 - 97,963 = 92,088）。
- 前端 `WorkOrderTable.vue` 底部改为五项（桌面 `.front-summary`、手机 `.m-summary` 共用同一组 `summaryItems`），`JobWorkOrder.vue` 列表返回后并行拉一次合计；没拿到合计时退回本页合计兜底。

验证：`GET /api/emp/workOrder/summary?startDate=2026-11-02&endDate=2026-12-01&flag=0` 与页面显示一致；桌面 1440、手机 390 均正常（手机自动换行成三行）。

## 47. 认领工单加「认领状态」筛选（2026-12-01）

需求：认领工单页给认领状态加个筛选。

- 选项：全部状态 / 未认领（压花、刮胶都没领）/ 认领中（领过但没满）/ 已认满（两道都够数）；按新规范属于状态类下拉，所以**不加** `filterable`。
- 后端：`JobWorkOrderMapper.xml` 的 `workOrderCondition` 里加 `claimStatus` 条件（1 = `claimed_emboss = 0 and claimed_glue = 0`；2 = `least(...) < quantity and (emboss > 0 or glue > 0)`；3 = `least(...) >= quantity`），列表与底部合计共用，`GET /emp/workOrder` 和 `/summary` 都接 `claimStatus`。
- 前端：`JobWorkOrder.vue` 增加 `data.claimStatus`（默认空=全部）、筛选字段（放在日期之前）、请求与合计都带上；`CommonFilterBar` 新增 `narrow` 字段选项（150px），床号/款式编号/认领状态用它把七项筛选挤进一行。

验证（2026-11-02 ~ 2026-12-01）：全部 368 单 / 190,051 件；未认领 139 / 65,957；认领中 35 / 15,894；已认满 194 / 108,200，三档相加与「全部」完全吻合；UI 选「已认满」后 194 条、每行状态都是已认满、底部合计同步为 108,200/0。移动端 390 宽无横向溢出。

## 48. 前台列表的工作类型改为彩色标签（2026-12-01）

反馈：前台列表里工作类型都是白底黑字，不好区分。

- 新增 `ledger-view/src/view/Home/HomeComponent/CategoryTag.vue`：`<CategoryTag :name="row.category" />`，按工种名查固定色号（15 色柔和底色 + 深色文字 + 同色系描边），未知工种按名字散列到 15 色之一，同一个工种在任何页面颜色都一样。
- 工种与色号的对应写在组件里的 `KNOWN_TONES`（小花/大花/中花/特大花/裤页/裤头/牛仔衣/短裤页/机头/前袋/后袋/前袋+后袋/机头+后袋/裤页+后袋/裤页+前袋 各占一色），以后加新工种只要补一行。
- 替换了工单总览（`HomeTable.vue`）与认领工单（`WorkOrderTable.vue`）桌面表格 + 手机卡片里的 `el-tag type="info"`。
- `docs/UI-PAGE-TEMPLATE.md` 补一条：前台列表的工作类型统一用 CategoryTag，不要退回灰底 el-tag。

验证：工单总览里小花为蓝灰、机头为橙，两者底色 `rgb(234,239,244)` / `rgb(253,241,230)`，同屏可区分。

## 49. 新增「模具费用」：单开表 + 结算/导出带上 + 模具图片（2026-12-06）

需求：成衣厂开模（压花板等）的费用单开一张表记，按厂 + 开模日期记账；开了模没做货也要向厂方收（厂方先垫付）；账单结算与 Excel 导出时把模具费一起带上；表里加图片字段存模具图片，方便后台查看做了哪些模具。

- 迁移：`deploy/migrate-0.0.9-mold-fee.sql`——新建 `factory_mold_fee`（factory_id / mold_name / style_number / fee decimal(12,2) / mold_date / status 0未结1已结 / image_path，含 factory_id+flag 与 mold_date 索引），`factory_bill_settlement_item` 加 `fee_type`（0 计件、1 模具费）/ `mold_fee_id` / `mold_date` 三列。
- 后端：
  - 新增 `FactoryMoldFee` 实体、`FactoryMoldFeeDto`（fee 用 BigDecimal，列表接口直接返回原始 DECIMAL，前端 formatMoney 做千分位；之前 MySQL `format()` 会给 ≥1000 的金额加逗号，前端 `Number("1,200.00")=NaN` 显示成「—」）、`FactoryMoldFeeMapper`、`IFactoryMoldFeeService` / `FactoryMoldFeeServiceImpl`、`AdminMoldFeeController`（`GET/POST/PUT/DELETE /admin/moldFee` + 图片三接口 `POST/DELETE /{id}/image`、`GET /imageView/**`，图片存 `../lemonLedgerImages/moldFee/<id>/`）。
  - 已结算保护：status=1 时修改/删除报「已结算的模具费不能修改/删除，请先作废对应结算单」；删除时同步清图片。
  - 结算联动：`FactoryBillSettlementServiceImpl`——`snapshotOnExport` 把未结算模具费写进结算明细（number=「模具费」、category=模具名称、amount=fee、fee_type=1），`total_amount` 含模具费（`bill_count` 仍只数账单）；`settle()` 结清时 `markPaidByIds` 把模具费置 1；`voidSettlement()` 作废先回 0 再删。
  - 导出：首次导出（`FactoryBillController.excel/{factoryId}`）与按快照重导（`AdminSettlementController.excel/{id}`）尾部统一为「账单行 → 空行 → 账单总计 → 空行 → 空行 → 模具费行（床号列写「模具费」、款式编号、类型=模具名称、账单=金额、日期=开模日期）」；只导出模具费、区间无账单时快照厂名从 factory 表回退取，不再落「成衣厂」占位。
  - `SaTokenConfig` 排除 `/admin/moldFee/imageView/**`（img 标签不带 token）。
- 前端：
  - 新增 `MoldFee.vue`（照 FactoryPieceRate 骨架：页头 + 筛选卡「成衣厂/开模日期起止/结算状态」+ 表格 + 分页贴底），列：厂名/模具名称（单行省略）/款式编号/费用（¥ 千分位）/开模日期/模具图片（传图/换图/删图 + 预览）/结算状态 tag/创建日期/状态/操作；弹窗表单（厂必选、模具名称、款式编号、费用、开模日期禁未来、备注）。
  - 路由 `/admin/moldFeeList`，菜单「账单与统计」组「账单结算」后加「模具费用」。
- 验证：后端全链 curl 通过（未登录 401、增删改查、图片上传后无 token 可看图、删图清文件、导出布局、快照、结清联动、已结算拒改拒删、作废回退）；前端截图复核通过（金额单行 ¥ 千分位、创建日期完整、状态标签完整、风格与后台一致）。部署镜像 2.30。

## 50. 账单加「结算状态」：列表筛选 + 导出自动排除已结清（2026-12-09）

需求：结算单结清后，成衣厂账单列表里看不出哪些已结清，且导出时不该再带上已结清账单；列表要有「结算状态」筛选。两档：未结清 / 已结清。

- 迁移：`deploy/migrate-0.0.10-bill-settlement-status.sql`——`factory_bill` 加 `settlement_status tinyint NOT NULL DEFAULT 0`（0 未结清 / 1 已结清，加索引）；把 1,558 条 `bill_id` 为空的快照明细按「厂 + 床号 + 款式 + 工作类型 + 数量 + 金额」回填 `bill_id`（全字段匹配唯一，0 冲突）；再按「账单是否处于 status=2 已结清结算单的快照明细」回填 `settlement_status`。结果：2,903 张账单 → 1,041 已结清 / 1,862 未结清。
- 后端：
  - `FactoryBillMapper.xml` 列表查询 select 加 `fb.settlement_status`，where 加 `settlementStatus` 条件（只判 null，不判空串，0 值不能被绕过）；导出查询 `selectExportFactoryBillExcelByCondition` 补上 `fb.id`（新导出的快照明细 `bill_id` 不再断链）+ `and fb.settlement_status = 0`（已结清不导出）。
  - `FactoryBillMapper` / `IFactoryBillService` / `FactoryBillServiceImpl` / `FactoryBillController` 列表签名同步加 `settlementStatus`；`FactoryBillDto` 加 `@ExcelIgnore Integer settlementStatus`。
  - 新增 `selectPaidBillIds` 与 `updateSettlementStatusByBillIds`；`FactoryBillSettlementServiceImpl` 的 `settle()` 结清后把该单快照里每张账单置 1（部分结清不算），`voidSettlement()` 作废前先收集账单 id、作废后重算回 0。
- 前端：`FactoryBill.vue` 筛选区第二行加「结算状态」下拉（全部/未结清/已结清，即选即查）；表格在「账单」与「日期」之间加「结算状态」列（绿 = 已结清、橙 = 未结清，`style.css` 加 `.status-pill.is-settled / .is-unsettled`）；列宽重排（厂名 145 / 床号 90 / 款式 115 / 类型 105 / 数量 90 / 账单 130 / 结算状态 90 / 日期 105 / 状态 85 / 操作 140），不出现横向滚动、金额不挤。
- 验证：接口全链通过（三种筛选 1,862 / 1,041 / 2,903 精确；结清 109 张的测试快照 → 全部变已结清、已结清总数 +109；作废该单 → 全部回未结清、总数还原）；前端截图复核（1920×1080 下 10 行完整、分页贴底无遮挡）。部署镜像 2.32。

## 49. 修「导出账单后结算页金额是 0」（2026-12-09）

现象：导出账单后，「账单结算」页新增了一条金额 ¥0.00 的结算单。

根因：不是金额算错，是**空导出也落了快照**。导出接口只导「未结清」的账单（`fb.settlement_status = 0`），
而当事人那个区间（王健 02-27 ~ 08-31）的 543 笔 / ¥98,443.39 早就在 11-22 那次结算里结清了，
导出查到 0 行 → 仍然生成一个只有表头的 Excel，并且照常落了一条 bill_count=0、total_amount=0 的结算单。

修法：
- `FactoryBillController`：一条账单、一笔模具费都没有时直接返回 409 + 提示「这个区间没有可导出的账单，可能已经全部结清；已结清的请到『账单结算』页面用『重导』导出」，不再生成空文件。
- `FactoryBillSettlementServiceImpl.snapshotOnExport`：入参为空时直接返回，既不新建 0 元结算单，也不拿空数据把已有未结清单刷成 0。
- `FactoryBill.vue`：导出接口返回 `application/json`（409）时按提示语报错，不再把 JSON 存成 xlsx。

数据清理：把这次产生的 0 元空结算单（id 36）软删除（flag=1，可恢复）。

验证：同一区间再导出 → 409 提示、结算页不再多 0 元单；未结清区间导出正常（159 笔 / 43,077 件 / ¥16,618.93 落快照）。
部署镜像 2.32。

## 50. 导出接口报错时把后端提示弹出来（2026-12-09）

现象：上一节改成「已结清区间导出返回 409 + 提示语」之后，页面上仍然没有提示。

根因：导出接口是 `responseType: 'blob'`，HTTP 409 时 axios 直接走 reject，
而错误拦截器只是 `Promise.reject(error)`，`FactoryBill.vue` 里也没 catch，
提示语躺在 Blob 里没人解析，页面就什么都没发生。

修法：
- `src/base/request.js` 的响应错误拦截器：响应体是 Blob 且 `content-type` 含 `application/json` 时，
  读成文本、解析出 `message`，用 `ElMessage.error` 弹出来，再 reject 一个带 `__handled` 标记的 Error。
- `FactoryBill.vue` 的导出调 `try/catch`：`__handled` 为真就不再重复弹，别的情况下弹 `error.message`，
  并且不再往下走「存成 xlsx」的流程。

验证（浏览器实测，王健 2026-02-27 ~ 2026-08-31）：统计接口 200，导出接口 409，
页面弹出「这个区间没有可导出的账单，可能已经全部结清；已结清的请到『账单结算』页面用『重导』导出」，且没有触发下载、结算页没有新增 0 元单。

## 51. 后台左侧菜单按方案 B 改名并重新分组（2026-12-17）

需求：后台左侧菜单的命名要直观；先讨论方向、由用户确认后执行。用户选定方案 B（轻量重新分组 + 改名）。

- 菜单（`Admin.vue` 的 `menuGroups`）由 4 组 15 项改为 5 组 15 项，按「看数据的 / 记账单的 / 定工价的 / 填档案的 / 系统」分开：
  - **统计看板**：数据看板、毛利统计、员工产能 → **员工产量排行**
  - **账单往来**：成衣厂账单、账单对账 → **数量对账**、账单结算 → **货款结算**、模具费用
  - **款式与工价**（从原「计件单价」组改名并独立成组）：成衣厂款式、成衣厂计件单价、员工计件单价
  - **基础档案**：员工档案、成衣厂列表 → **成衣厂档案**、工作类型 → **工种**、工作方式 → **加工方式**
  - **系统**：数据库备份
- 同步改名：`router.js` 的 `meta.title`（决定面包屑）与 6 个页面的 `AdminPageHeader` 大标题（FactoryList / Reconcile / EmployeeRank / Settlement / JobCategory / JobMode），保证「左侧高亮项 = 面包屑 = 页面大标题」三处一致。
- 顺带把 `.admin-nav` 组间距 18px → 14px：多出一组后，1440×900 屏幕侧栏原本溢出 11px 出现滚动条，收紧后 900 高正好不滚动（≤880 仍自动滚动，不削内容）。
- **没有动**：路由 path / URL、后端接口、数据库、按钮与弹窗文案、表头与筛选占位符里仍写着「工作类型 / 工作方式」的页内文字、前台顶部导航（工单总览 / 认领工单 / 压花图片）。
- 说明：「已配价工种」「工种」等叫法沿用页面里既有的「已配价工种」用词；工序字典（小花、大花、裤页、裤头、机头、前袋、后袋…）本质是花型/部位，纯名录仍存在 `job_category` 表，未改表名与字段。

验证（Chrome/Edge 无头浏览器，临时 QA 账号，测完已删）：1440×1000 下 5 组 15 项全部显示且导航无滚动条；`/admin/dashboard`、`reconcile`、`settlement`、`employeeRank`、`factoryList`、`jobCategoryList`、`jobModeList`、`grossProfit`、`factoryStyleList`、`factoryPieceRateList`、`jobPieceRateList` 面包屑、页面大标题、左侧高亮项逐一核对一致，控制台无报错；1440×900 侧栏不滚动（scrollHeight = clientHeight = 868）。纯前端改动，构建 `dist` 由 nginx 直接挂载生效，后端与镜像 2.32 未变。

## 52. 修「数据库备份」页的过期警告被压扁裁切（2026-12-17）

反馈：后台数据库备份页面的警告信息样式显示不全，被上下挤压、裁掉。经用户确认后按最小改动修复。

- 现象：触发「最近一次备份已经超过 36 小时」警告时，橙色警告条只剩一条细横条，告警图标、标题和两行说明都被上下裁切，文案不可读。
- 根因：`Backup.vue` 的根容器 `.admin-page` 是 `height: 100%` 的纵向 flex；Element Plus 的 `.el-alert` 默认 `flex: 0 1 auto`，又自带 `overflow: hidden`，而它的自动最小高度为 0，内容总高超出页面容器时只有警告条在吸收负空间。修复前无头 Edge 实测（14 份备份）：1440×900 下警告条被压到 16px（只剩上下各 8px 内边距），`scrollHeight = 40 > clientHeight = 16`，内部标题 + 说明实际占 47px，上下各溢出 15.5px 被裁掉；1920×1080 下同样被压到 16px。
- 改法：只改 `ledger-view/src/view/Admin/AdminComponent/Backup.vue`，在 `.backup-alert` 加 `flex-shrink: 0;`，让警告条不参与收缩、按内容撑开完整高度；页面继续由现有的 `.admin-content`（窄屏为窗口）纵向滚动。未改公共样式、其他页面、子项顺序、后端、数据库和镜像（仍为 2.32）。
- 验证（`npm run build` 后由无头 Edge 加载 nginx 实际提供的 `dist`，不注入任何样式；仅用 Playwright 路由拦截返回 `stale: true` + 14 份备份的接口数据，因当天已有新备份、真实接口当前不会触发警告，未改动任何真实数据）：
  - 1440×900 / 1920×1080：警告条高 63px，说明 1 行；1366×768 / 1280×720 / 1024×768 / 768×1024：高 82px，说明正常折成 2 行；390×844：高 120px，说明正常折成 4 行。所有尺寸下 `scrollHeight = clientHeight`，图标、标题、完整说明均位于警告框内，无横向溢出，控制台无报错。
  - 滚动到底后，底部「自动备份是怎么跑的」「要恢复某一天」两张说明卡片完整可见，与警告条及上方表格无重叠。
  - `stale: false`（不显示警告）与仅 3 份备份时布局正常；构建产物 `Backup-C7SRiR6s.css` 已包含 `flex-shrink: 0`，由 nginx 直接生效。

## 53. 认领工单关联工厂计件项，自动生成并联动成衣厂账单（2026-12-17）

需求：员工在「认领工单」新增/编辑工单时，直接选择该成衣厂已配价的计件项，不再手写款式编号、工作类型和单价；保存后自动记入对应成衣厂的账单，修改或删除工单时账单跟着联动。后台手工账单保持原有能力，历史工单和历史账单不能被误伤。

- 数据迁移（`deploy/migrate-0.0.11-workorder-auto-bill.sql`，已执行）：`job_work_order` 新增可空 `piece_rate_id` 及普通索引；`factory_bill` 新增可空 `work_order_id` 及唯一索引，一张工单最多对应一张自动账单。历史数据不回填，仍为 `NULL`；执行前已按约定备份数据库。
- 工单与自动账单：新工单必须选本厂有效计件项，且必须选择工单自己的工作类型（认领和员工工资按这个类型走）；款式、账单类型（计件项的工作类型）、单价由所选计件项确定，金额按数量 × 单价保留两位计算，不信任前端传来的金额。工单与自动账单在同一事务写入，账单记下来源工单。编辑数量、计件项、床号、日期或工单工作类型时，由后端维护同一张自动账单（ID、账单类型和金额规则不变，不重复出账）；删除未结清工单时同时逻辑删除关联账单。账单被结算单占用或已结清时拒绝修改/删除工单，作废结算、恢复未结清后重新可编辑，并按当前工单/单价重算。
- 手工账单隔离：没有来源工单的账单的编辑、删除、手工新增/确认等逻辑保持原样；通过计件项调价重算未结清账单时，手工未结清账单仍按原规则处理，不被自动账单的只读/删除逻辑误伤。历史未关联计件项的工单仍可在「认领工单」改原有字段，不补记账单。
- 计件单价保护：已被工单引用的计件项只能调价，不能改厂、款式、工作类型或删除；修改单价时按所选日期范围重算未结清账单，工单自动生成的未结清账单会随工单金额同步为新单价，已结清账单保留原额。员工端新增计件项选项接口，返回本厂正常状态的已配价项；后台计件单价弹窗补充了上述规则说明。
- 前端：`JobWorkOrder.vue` 新增/编辑弹窗改用计件项下拉，带出款式、单价、金额预览和只读的「账单类型」（计件项类型）；「工作类型」是独立可选项，不再被计件项覆盖。编辑时同时回显工单原工作类型与所选计件项，删除确认说明将一并删除的自动账单金额；历史工单展示单独提示。后台 `FactoryBill.vue` 对自动账单行显示锁定标识「工单自动 · 只读」和说明提示，不再出现编辑/删除入口；手工账单仍可操作。
- 弹窗适配：新增内容后「认领工单」表单在 1440×900 下会超出视口，计件单价编辑弹窗也因长说明被下缘裁切。公共 `style.css` 新增可选的 `.app-dialog.app-dialog--scroll`（限定视口高度、标题和底部按钮固定、只滚动表单主体），由这两类弹窗显式启用；其他弹窗不受影响。
- 部署：后端按约定打包、构建并在 `docker-compose.yml` 升级为 `794862853/lemonledger:2.34`（2.33 验收后按用户要求简化为独立工单工作类型，重新打包发布 2.34）；当前容器运行新镜像，前端由 nginx 直接提供新 `dist`。`mvn test` 通过。
- 验收：2.33 的 39 项后端隔离回归和 29 项真实浏览器回归覆盖建单自动出账、改单同步同账单、改项/改日期、结清/作废/调价联动、删除联动、手工及历史数据隔离与弹窗滚动适配。简化后的 2.34 又对真实运行服务（非 mock）做隔离 QA：后端 18 项全部通过——选择「小花／压花」工单匹配到「后袋 ¥0.18」计件项，自动账单按后袋记 ¥1.80，工单改大花再改回小花均不改账单；认领压花 4 件按工单小花工资 ¥0.04×4=¥0.16 计薪，自动账单仍为后袋 ¥1.80；后袋大花工单 ¥0.36 正常出账，缺少工作类型被后端拒绝且未落库。无头 Edge 真实页面 15 项全部通过，控制台/页面异常为 0：新增弹窗中把工单工作类型从大花改回小花，只读账单类型始终为后袋；实际提交保存 ¥1.80，编辑回显小花并改成大花后保存成功，列表变更为大花、自动账单保留原额与后袋类型。所有临时 QA 账号、登录态、工厂、款式、计件项、员工、批次、工单、账单及认领记录均已清理（含测试中逻辑删除的记录），复核临时数据残留为 0，账单总数恢复为 3024 条、工单 6426 条、用户 1 个。现有自动关联的旧工单未自动改工种，需要时可在「认领工单」手动编辑。

## 54. 工单弹窗「计件项」改名为「款式编号与构建账单」（2026-12-17）

- 反馈：「计件项」单看名字不容易明白这一项要填什么；经用户多轮确认，最终名称定为「款式编号与构建账单」。新增／编辑工单共用表单的字段标签使用该名称，表示这一项选取该成衣厂某个款式的计件单价组合，决定款式编号、自动账单的类型和金额（下拉仍展示款式编号 · 类型 · 每件单价）。
- 同一弹窗的相关文案统一：选择框内的提示词统一为「请选择款式编号」，必填校验也提示「请选择款式编号」；未选时预览说明为「款式编号、账单类型、计件单价和金额会自动带出，不能手动填写」，款式待带出占位为「选择后自动带出」。加载、无可用项、失效、历史工单提示均改用「款式编号与构建账单」，不再让用户看到孤立的「计件项」或旧名称。后台菜单「成衣厂计件单价」与接口、字段名、业务逻辑均未变。
- 仅改 `ledger-view/src/view/Home/JobWorkOrder.vue` 并重新 `npm run build`；无头 Edge 实测通过：新标签、选择框提示词、说明、必填校验正确显示，无旧文案与脚本异常，仅打开弹窗并触发校验未新增数据。临时验证账号已退出并删除。后端与镜像仍为 2.34。

## 55. 账务锁定、结算单并发与回退、认领记录编辑边界（2026-12-18）

按 12-18 业务自检，先修第 1/2/3 项：

- 手工账单锁定：`FactoryBillServiceImpl` 的编辑/删除在事务内先 `SELECT ... FOR UPDATE` 锁行；账单已结清（settlement_status=1）或已被未作废结算单引用（`factory_bill_settlement_item` 中 fee_type=0 且所属结算单 flag=0）时一律拒绝，提示先作废对应结算单。自动账单的同步、锁定、删除也统一走同一拦截（原先只查已结清，漏了未结清结算单占用）。新增 `FactoryBillMapper.countActiveSettlementRefs`。
- 调价重算范围：`FactoryBillMapper.updateBillAmountByPieceRate` 增加 `settlement_status = 0` 和排除未作废结算单引用；调价后提示文案同步说明只重算未结清且未计入结算单的账单。
- 结算单并发与回退：新增 `FactoryBillMapper.lockFactoryForUpdate`，`snapshotOnExport` 先锁成衣厂行、再 `FOR UPDATE` 查同区间未结清结算单，避免并发生成重复快照；`settle`、`voidSettlement` 对结算单行加 `FOR UPDATE`；`voidSettlement` 加 `@Transactional(rollbackFor = Exception.class)`；`settle` 时模具费跟随结算单状态双向同步（已结清→已结算；从已结清调低退回→未结算）。
- 认领记录编辑边界：`updateJobInfo` 仅允许修改数量和工作方式，员工、工厂、床号、款式、创建日期、工作类型、工单归属、床ID、版本号一律按原记录回填；数量与工作方式必须大于 0。
- 验证：后端 `mvn test` 通过（MoneyUtilTest 8、FactoryBillExportSortUtilTest 4、GlobalExceptionHandlerTest 3）；未改前端、数据库脚本和线上数据；自检里的 4-9 项未动。

## 56. 数量/单价正数校验、计件单价引用保护与唯一索引、模具费结算快照保护、工单改类型/删除（2026-12-18）

按 12-18 业务自检继续修第 4–8 项：

- 数量与单价正数校验：`FactoryBillServiceImpl` 手工账单新增/编辑、工单自动生成账单校验数量 > 0；`JobWorkOrderServiceImpl` 工单新增/编辑校验数量 > 0；`JobServiceImpl.saveJobRecord` 手工补录与认领共用写入校验数量 > 0；`FactoryPieceRateServiceImpl` 保存/更新计件单价校验单价 > 0；`JobPieceRateServiceImpl` 保存校验工作方式、工作类型、单价必填且单价 > 0。
- 成衣厂计件单价引用保护：`FactoryPieceRateServiceImpl` 原先只查工单引用，现同时查 `factory_bill.piece_rate_id`（手工账单与自动账单都带此字段）；被引用后禁止更换工作类型、款式、成衣厂，删除也一并拦截。保存/更新补同款式+同工作类型判重，并捕获 `DuplicateKeyException` 转为业务提示。
- 员工计件单价：`JobPieceRateServiceImpl` 保存/更新补同工作方式+同工作类型判重（排除自身）、记录存在校验，以及 `DuplicateKeyException` 转业务提示；原先这两个入口没有任何校验。
- 唯一索引兜底：新增 `deploy/migrate-0.0.12-piece-rate-unique.sql`，用生成列 `active_flag = IF(flag = 0, 0, NULL)` 在 `factory_piece_rate(style_id, category_id, active_flag)` 和 `job_piece_rate(mode_id, category_id, active_flag)` 上建唯一索引，只约束未删除行，已逻辑删除的历史重复数据不受影响（执行前已在实库确认当前无重复的正常记录）。
- 模具费结算快照保护：`FactoryMoldFeeServiceImpl` 修改、删除原先只拦已结算（status=1）；现通过 `FactoryBillSettlementItemMapper.countActiveReferencesByMoldFeeId` 查未作废结算单快照明细（fee_type=1、明细与结算单 flag=0），被计入的模具费禁止修改/删除，提示先作废结算单。
- 工单改工作类型联动认领记录：`JobWorkOrderServiceImpl.updateWorkOrder` 工作类型变化时调用 `syncClaimedJobCategories`，把该工单未删除的 Job 记录 categoryId 改为新工作类型，按新工作类型查员工计件单价重算 salary；缺价或异常抛业务异常，整单事务回滚，不留半新半旧数据。
- 工单数量与删除以明细为准：改数量时已认领上限改用 `JobMapper.selectMaxClaimedQuantity`（对 job 按 work_order_id + mode_id 分组 SUM 取最大值，flag=0），不再依赖工单上的计数列；删除工单改为直接统计 job 表未删除认领记录数 > 0 即拒绝，修复「计数为 0 但残留 Job」可删出孤儿记录的问题。
- 验证：后端 `mvn clean compile` 与 `mvn test` 通过（MoneyUtilTest 8、FactoryBillExportSortUtilTest 4、GlobalExceptionHandlerTest 3，共 15 个）；未改前端；迁移脚本未在生产库执行，线上服务尚未重新部署。自检里的第 9 项（乐观锁/判重并发）不在本轮范围，未动。

## 57. 乐观锁版本校验与判重串行化（2026-12-18）

按 12-18 业务自检修第 9 项：

- 乐观锁真正生效：账单、工单、工作记录、员工计件单价、成衣厂计件单价、模具费、成衣厂款式、工作类型、工作方式等列表查询把 `version` 一并返回；对应编辑弹窗提交时把行上的 `version` 原样回传（工单编辑表单 `JobWorkOrder.vue` 单独补了 version）；服务端更新前比对客户端版本与原记录，不一致抛「已被其他人修改，请刷新后重试」并拒绝覆盖，一致才继续更新。
- 判重并发：手工账单新增/编辑、工单新增/编辑的判重由「查完就写」改为在事务内先 `SELECT ... FOR UPDATE` 锁成衣厂行（改厂时按 id 升序同时锁原厂与新厂），再判重、写入；同一厂下的并发重复请求被串行化，后到的请求会看到前一条并给出重复提示。工单新增/编辑仍要求成衣厂存在。
- 不改数据库结构：无新增迁移脚本（version 列和现有索引保持原样）。
- 部署：后端重新打包并构建/推送镜像 `794862853/lemonledger:2.36`，`docker-compose.yml` 升级到 2.36 后重建容器；前端重新 `npm run build` 由 nginx 直接生效。
- 验证：后端 `mvn test` 15 个通过（MoneyUtilTest 8、FactoryBillExportSortUtilTest 4、GlobalExceptionHandlerTest 3）；前端 `npm run build` 通过。

## 58. 成衣厂账单移除冗余工厂、床号列（2026-12-18）

按业务确认，账单的成衣厂、床号、款式只保留一份权威数据，避免工单改厂/改床/改款式时账单冗余列不同步导致前后端显示或统计不一致。

- 数据库：新增 `deploy/migrate-0.0.13-drop-bill-redundant-fields.sql`，先删除旧单列及联合索引，再删除 `factory_bill.factory_id`、`factory_bill.number`；`batch_id` 保留，账单仍通过它关联 `batch`。同步更新 `ledger.sql` 建表脚本。
- 写入：`FactoryBillServiceImpl` 手工新增只把工厂/床号/款式交给 `BatchService.findOrCreate`，账单记录只写生成的 `batch_id`；编辑时按 `FactoryBillSaveDto` 更新计价项、数量、日期、金额和床引用，厂/床/款式变化通过 `BatchService.renameBatch` 调整床，不再改账单冗余列。工单新增、编辑、删除同步的自动账单也只读写 `batch_id`/`piece_rate_id` 等账单自身字段；只改工单工作类型不会改动账单。
- 读取与统计：`FactoryBillMapper.xml` 的列表筛选、按厂统计、毛利汇总/趋势、对账、导出排序和重复判重全部改为沿 `factory_bill.batch_id -> batch` 取厂、床、款式；服务层校验、工厂删除保护也改为按该关联统计。接口入参/出参保持原字段名，前端不需要改。
- 验证：
  - `mvn -q -pl ledger-db -am test` 及 `mvn -q package` 通过（含已有的计费与导出排序测试），前端重新 `npm run build` 通过。
  - 迁移前用 `deploy/backup-mysql.sh` 备份至 `backups/ledger-20261218-190628.sql.gz`；核对账单 3025 条（活动 2991 条）与床的厂/床号/款式及 `batch_id` 关系一致后执行迁移。迁移后 `factory_bill` 已无 `number`、`factory_id`，活动账单无悬空 `batch_id`。
  - 实库真实 HTTP 回归 45/45：手工账单新增/跨厂改床/同位置重建床/判重与确认返工/修改版本冲突/删除后判重；工单自动账单生成、只改工作类型、改计价项换款式、跨厂改床、删除联动；参数校验、工厂删除保护；列表、毛利、趋势、按厂统计、对账、XLSX 导出及结算快照读取均通过。
  - 真实 Edge 浏览器回归 11/11、控制台/页面异常 0：管理员登录，认领工单页选择计件项后仍带出款式/账单类型/单价，独立工作类型可选且不覆盖账单类型，保存后生成 ¥5.00 自动账单，工单列表、后台账单列表（含来源只读提示）、毛利统计均正确显示；临时账号和业务数据测后全删。
- 部署：已构建并启动 `794862853/lemonledger:2.37`，`docker-compose.yml` 同步升级到 2.37。迁移已执行，旧版本 2.36 不再适配当前库结构。

## 59. 工作方式改为认领时选择并默认员工设置，工作记录仅可改数量（2026-12-19）

按业务确认：工作方式决定这笔认领的工资口径，应在认领时确定；工作记录编辑只负责修正数量，不再允许改工作方式。

- 认领弹窗：`JobWorkOrder.vue` 始终显示工作方式选择，选择/切换员工时带出该员工档案配置的默认工作方式；用户仍可按本次实际工作改选，提交后只记到该认领记录，不回写员工档案。之后重新打开并沿用上次员工时，仍重新带出其档案默认方式。员工未配置默认方式时显示占位并必填拦截，不会拿上一次的方式乱填。认领进度按当前选中的工作方式实时查询，并用请求序号避免慢响应覆盖新选择。
- 工作记录编辑：`JobEditDialog.vue` 移除工作方式字段、选项与校验，`Home.vue` 不再加载工作方式列表或提交 `modeId`，提交内容只有 `id`、`version`、`quantity`；员工、成衣厂、床号、工作类型、款式、工作日期继续锁定，提示文案明确工作方式按原记录锁定。
- 后端兜底：`JobServiceImpl.updateJobInfo` 始终保留原记录的工作方式，按原工作方式重算工资并只调整该方式的认领进度；新请求不传 `modeId` 正常保存，旧调用方传入相同值兼容，传入不同值明确拒绝，事务不落库。保留乐观锁、数量上限校验及相应提示。同步修正 `WorkOrderClaimDTO`、`Employee` 注释。
- 不改表结构：没有新增迁移脚本。
- 验证：后端编译打包通过，已有 15 项单元测试全部通过，前端生产构建通过。实库 HTTP 回归 28/28：默认方式认领、显式改选、不传方式兼容、切换方式被拒且原记录/工资/进度不变、同方式旧客户端兼容、乐观锁与超量回滚。真实 Edge 浏览器回归 28/28、页面与控制台异常 0：认领弹窗默认员工方式、切换员工、改选刮胶、未配置默认方式拦截、不改档案、默认提交；工作记录编辑仅 7 个业务字段且无工作方式控件，只改数量 4→6 后原刮胶记录及工资 ¥0.36 正确，列表刷新一致。临时账号与测试数据测后清理，业务表计数恢复基线。
- 部署：已构建并启动 `794862853/lemonledger:2.38`，`docker-compose.yml` 同步升级到 2.38，健康检查 HTTP 200。

## 60. 工单总览与认领工单的操作按钮优化（2026-12-19）

按反馈优化两个前台工单页面的操作列，只调整前端样式和操作按钮组件。

- 新增 `HomeComponent/RecordActions.vue`：把纯文字链接按钮换成带图标的浅色底按钮，编辑为蓝色系（铅笔图标）、删除为红色系（垃圾桶图标），统一圆角、字重、内边距和按钮间距；点击区域更大，并区分默认、悬停、按下和键盘聚焦反馈，支持减少动态效果偏好。
- `HomeTable.vue`、`WorkOrderTable.vue`：桌面表格和移动端卡片都统一使用新组件，认领工单页的只读禁用分支保持不变；操作列桌面宽度分别由 120px、124px 调整为 168px，避免按钮换行。
- 尺寸：桌面端每个按钮 68×34px、图标 14px、文字 13px，双按钮间距 8px；移动端每个按钮至少 74×38px、图标 15px、文字 13.5px。
- 验证：前端生产构建通过；真实 Edge 分别在 1440×900、1366×768、390×844 检查工单总览和认领工单两页，默认/悬停/移动布局目视正常，按钮同排且均在操作列和视口内；真实浏览器回归既有工作方式流程 28/28 通过，页面和控制台异常为 0，临时账号已清理。本次没有后端、数据库或镜像变更，线上仍运行 `794862853/lemonledger:2.38`。

## 61. 工单数量×2只增加认领/计薪数量，工厂账单按基础数量（2026-12-19）

按业务确认：勾选「工单数量 ×2」时，只把工单的可认领、可计薪数量翻倍；成衣厂自动账单的数量和金额仍按基础数量计算，不跟着翻倍。工单的 `quantity` 始终表示可认领/计薪总量，新增 `claim_multiplier` 只记录这张工单的认领倍数。

- 数据：新增 `deploy/migrate-0.0.14-workorder-claim-multiplier.sql`，在 `job_work_order` 增加 `claim_multiplier tinyint unsigned NOT NULL DEFAULT 1` 及 `CHECK (claim_multiplier IN (1,2))`，同步更新 `ledger.sql`。历史工单默认 1 倍，不重写历史账单。迁移实库前备份到 `backups/ledger-20261219-125626.sql.gz`；线上库已确认新列、默认值、检查约束生效，原有 6431 条工单均为默认 1 倍。
- 后端：新增 `WorkOrderQuantityUtil`，统一认领倍数校验和账单基础数量换算。新增时未传倍数兼容为 1；显式倍数仅允许 1 或 2；`quantity` 必须大于 0 且能被倍数整除，不能靠“偶数”猜测倍数。编辑时未带倍数保留原值；按基础数量校验并被工单引用、已锁定账单的保护逻辑改为比较换算后的基础数量，所以只切换认领倍数不会误报账单被改动，也不会重写账单。工单自动账单的 `quantity` 改为 `quantity ÷ claim_multiplier`，金额按该基础数量乘计件项单价计算；认领、工资与认领进度继续按工单总量 `quantity`。工单实体、DTO 和列表 SQL 补充返回倍数供编辑回填。
- 前端：`JobWorkOrder.vue` 的「基础数量」与「工单数量 ×2」新增、编辑共用，新增默认不勾选。预览同时明确展示「工单可认领」和「工厂账单数量」：勾选后前者翻倍并标「仅工单 ×2」，后者不变并标「不翻倍」，金额只按基础数量计算；未勾选时两份数量都等于基础数量。提交时工单总量只乘一次倍数；编辑用已落库总量还原基础数量及勾选状态，取消勾选只改工单，不误改账单。`WorkOrderTable.vue` 桌面表格和手机卡片给翻倍工单加「×2」徽标及说明，提示只影响认领数量。
- 验证：
  - `mvn -q test` 通过，共 21 项单元测试无失败，其中新增 `WorkOrderQuantityUtilTest` 6 项；`mvn -q package` 通过并完成前端生产构建。`npm run build` 通过。
  - 实库隔离 HTTP 回归 41/41：旧客户端不传倍数默认 1、显式 1 倍偶数工单不自动拆分、×2 新增与自动账单按基础数量、普通/历史工单兼容、非法倍数 0/3、×2 奇数/非正数量拒绝且不落库、编辑/取消×2/保留倍数/账单保护、删除、认领与工资按工单总量、数据库 CHECK 兜底等；临时数据全删，业务表计数与基线一致。
  - 真实 Edge 浏览器回归 46/46，页面和控制台异常 0。覆盖新增未勾选/勾选预览与保存、自动账单真实落库、重开新增自动复位、普通工单、编辑回填且不重复翻倍、取消×2账单数量/金额/版本不变、改成基础 12×2 后可认领 24 而账单 12 件 ¥6.00；以员工默认压花、刮胶分别真实认领 15、9 件，工资 ¥0.60、¥0.36，合计 24 件全部来自工单可认领量且工厂账单仍为 12 件 ¥6.00；后台账单列表与员工工作记录、只读修改弹窗均正常。同时检查 1366×768 和 390×844 的预览、基础数量、勾选区与提交按钮未被挤压，临时夹具全删、无残留。既有工作方式规则继续通过回归：工作记录弹窗无工作方式控件，认领时默认带出员工档案方式并可本次改选。
- 部署：已构建并启动 `794862853/lemonledger:2.39`，`docker-compose.yml` 同步升级至 2.39，站点入口 HTTP 200。旧版 2.38 不写入新倍数，旧版核算会自动把 ×2 工单账单多算一倍，必须使用 2.39 及以上版本。

## 62. 工单弹窗预览字段名称调整（2026-12-19）

按反馈统一 `JobWorkOrder.vue` 新增/编辑工单预览窗的展示名称：

- 选好款式编号后的预览窗中，原「账单类型」改为「工作类型」，原「工厂账单数量」改为「账单数量」；未选择时的提示、基础数量提示、勾选「工单数量 ×2」的悬浮说明和数量说明同步使用新名称。
- 不改工单独立的工作类型选择、款式编号与构建账单标签、工厂账单金额、计费口径、接口字段或数据库；这是纯前端展示文案调整，成衣厂后台账单页面的字段保持原样。
- 验证：`npm run build` 生产构建通过；真实 Edge 浏览器回归 47/47 通过，页面与控制台异常为 0。确认新增未勾选/勾选、编辑回填与取消勾选，以及 1366×768、390×844 布局下「工作类型」「账单数量」显示正常，旧名称和旧悬浮说明不再出现，金额与数量口径未变；临时数据已清理。
- 本次只更新前端静态资源，没有后端、数据库或镜像变更，线上仍运行 `794862853/lemonledger:2.39`。

## 64. 图片上传统一对齐50MB、独立超时与明确错误提示（2026-12-20）

排查确认：此前款式和模具图片的页面/后端业务校验都写100MB，但 Nginx 和 Spring multipart 未配置，实际约1MiB便失败；Nginx 在12-19至12-20共记录3次大图上传HTTP413，其余39次较小上传成功。本次按确认将真实可用上限统一为50MB：

- 入口与后端：`nginx.conf` 设置 `client_max_body_size 52m` 并已热加载；`application.yml` 设置 `spring.servlet.multipart.max-file-size: 50MB`、`max-request-size: 52MB`。单文件业务上限是50MB（52,428,800字节）；入口和整请求预留到52MiB以容纳 multipart 边界/头部，避免恰好50MB的合法文件被请求总大小误拒。`ImageStorage` 单文件校验改为50MB，提示“图片大小不能超过 50MB”。
- 异常反馈：`GlobalExceptionHandler` 单独处理 `MaxUploadSizeExceededException`，释放幂等键并返回明确业务提示“图片大小不能超过 50MB”；若请求超过入口52MiB，Nginx返回HTTP413，前端同样映射为大小超限提示，不再显示笼统失败。
- 前端：新增 `base/upload.js` 作为唯一上限/超时/错误文案来源。`FactoryStyle.vue`、`MoldFee.vue` 本地校验改为50MB并给出明确提示；两个上传接口及预留的计件项图片上传封装设置独立120秒超时，其他请求保持原全局15秒超时。网络超时提示“上传超时，请检查网络后重试”，服务端返回业务原因时优先展示该原因。未改图片类型校验、压缩/缩放策略、存储路径或业务数据。
- 自动化测试：`mvn -q test` 与 `mvn -q package` 通过，共24项单元测试无失败；新增 `GlobalExceptionHandlerTest.maxUploadSizeExceeded_hasClearMessage`、`ImageStorageTest`（50MiB整可保存、50MiB+1字节拒绝），重新打包后的配置已核对。前端模块断言通过，`npm run build`生产构建通过。
- 实库隔离回归34/34：经Nginx真实登录，对成衣厂款式、模具费用两个上传接口分别验证1.2MiB成功、恰好50MiB成功、50MiB+1由Spring明确拒绝且原图不被破坏、55MiB由Nginx返回413；成功上传的磁盘字节、SHA-256及经图片查看接口回读一致。真实Edge浏览器在1440×900逐页点击上传约1.2MiB的有效PNG，两页均返回成功并在表格解码显示；选择50MiB+1字节文件时两页均显示“图片大小不能超过 50MB”，且网络记录确认未发出上传请求；页面与控制台异常0。
- 部署与清理：已构建并启动 `794862853/lemonledger:2.40`，`docker-compose.yml`同步升级至2.40，Nginx配置语法通过并重载，站点入口HTTP200。无数据库结构或数据改动，无需迁移；验收临时管理员、款式、模具费、上传文件全部清理，业务表计数和图片目录恢复基线。

## 63. 工单弹窗「工厂账单金额」改为「账单金额」（2026-12-19）

- 按反馈继续统一 `JobWorkOrder.vue` 新增/编辑工单预览窗的字段名称：原「工厂账单金额」改为「账单金额」，与同窗的「账单数量」保持一致；金额如何计算、接口字段和数据库均不变，成衣厂后台账单页面的字段保持原样。
- 验证：`npm run build` 生产构建通过；真实 Edge 浏览器回归 47/47 通过，页面与控制台异常为 0。确认新增未勾选/勾选、编辑回填与取消勾选，以及 1366×768、390×844 布局下预览窗显示「工作类型」「账单金额」「账单数量」，旧名称不再出现，¥5.00／¥6.00 金额及原有计费口径未变；临时数据已清理。
- 本次只更新前端静态资源，没有后端、数据库或镜像变更，线上仍运行 `794862853/lemonledger:2.39`。
