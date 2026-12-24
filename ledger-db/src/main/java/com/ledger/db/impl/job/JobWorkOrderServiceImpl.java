package com.ledger.db.impl.job;

import cn.hutool.core.util.ObjectUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ledger.common.exception.BizException;
import com.ledger.common.result.Result;
import com.ledger.common.util.MoneyUtil;
import com.ledger.common.util.WorkOrderQuantityUtil;
import com.ledger.db.entity.Batch;
import com.ledger.db.entity.Employee;
import com.ledger.db.entity.FactoryBill;
import com.ledger.db.entity.FactoryPieceRate;
import com.ledger.db.entity.FactoryStyle;
import com.ledger.db.entity.Job;
import com.ledger.db.entity.JobPieceRate;
import com.ledger.db.entity.JobWorkOrder;
import com.ledger.db.entity.dto.JobWorkOrderDTO;
import com.ledger.db.entity.dto.JobWorkOrderProgressDTO;
import com.ledger.db.entity.dto.JobWorkOrderSummaryDTO;
import com.ledger.db.entity.dto.ManualBillCandidateDTO;
import com.ledger.db.entity.dto.WorkOrderBillingCandidateDTO;
import com.ledger.db.entity.dto.WorkOrderBillingOptionsDTO;
import com.ledger.db.impl.LedgerServiceImpl;
import com.ledger.db.mapper.FactoryMapper;
import com.ledger.db.mapper.JobMapper;
import com.ledger.db.mapper.JobWorkOrderMapper;
import com.ledger.db.service.IBatchService;
import com.ledger.db.service.IEmployeeService;
import com.ledger.db.service.factory.IFactoryBillService;
import com.ledger.db.service.factory.IFactoryPieceRateService;
import com.ledger.db.service.factory.IFactoryStyleService;
import com.ledger.db.service.job.IJobPieceRateService;
import com.ledger.db.service.job.IJobWorkOrderService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * <p>
 * 工作工单表 服务实现类
 * </p>
 *
 * @author ahui
 * @since 2026-02-26
 */
@Service
@RequiredArgsConstructor(onConstructor_ = @Autowired)
public class JobWorkOrderServiceImpl extends LedgerServiceImpl<JobWorkOrderMapper, JobWorkOrder> implements IJobWorkOrderService {

    private static final String BILLING_AUTO = "AUTO";
    private static final String BILLING_LINK = "LINK";
    private static final String BILLING_SEPARATE = "SEPARATE";
    private static final String BILLING_USE_MANUAL = "USE_MANUAL";

    private final JobWorkOrderMapper jobWorkOrderMapper;

    private final JobMapper jobMapper;

    private final FactoryMapper factoryMapper;

    private final IEmployeeService employeeService;

    private final IBatchService batchService;

    private final IFactoryPieceRateService factoryPieceRateService;

    private final IFactoryStyleService factoryStyleService;

    private final IFactoryBillService factoryBillService;

    private final IJobPieceRateService jobPieceRateService;

    /**
     * 按条件统计工单合计，供列表底部展示（不分页，覆盖整个筛选结果）。
     */
    @Override
    @Transactional(readOnly = true)
    public Result<Object> queryWorkOrderSummary(
            Integer factoryId,
            String number,
            String styleNumber,
            Integer categoryId,
            String startDate,
            String endDate,
            Integer flag,
            Integer claimStatus
    ) {
        JobWorkOrderSummaryDTO summary = jobWorkOrderMapper.selectWorkOrderSummary(
                factoryId, number, styleNumber, categoryId, startDate, endDate, flag, claimStatus
        );
        return Result.ok(summary == null ? new JobWorkOrderSummaryDTO() : summary);
    }

    /**
     * 按条件分页查询工单列表。
     *
     * @param factoryId 成衣厂ID
     * @param number 床号
     * @param styleNumber 款式编号
     * @param categoryId 工作类型ID
     * @param startDate 查询开始日期（含）
     * @param endDate 查询结束日期（含）
     * @param currentPage 当前页
     * @param pageSize 每页条数
     * @param flag 逻辑标识
     * @param claimStatus 认领状态
     * @param sortField 排序字段（仅支持 createdDate）
     * @param sortOrder 排序方向（asc / desc）
     * @return 分页后的工单列表
     */
    @Override
    @Transactional(readOnly = true)
    public Result<Object> queryWorkOrderListByCondition(
            Integer factoryId,
            String number,
            String styleNumber,
            Integer categoryId,
            String startDate,
            String endDate,
            Integer currentPage,
            Integer pageSize,
            Integer flag,
            Integer claimStatus,
            String sortField,
            String sortOrder
    ) {
        // 只开放服务端明确支持的排序维度，绝不把请求参数拼入 SQL。
        String normalizedField = "createdDate".equalsIgnoreCase(sortField == null ? null : sortField.trim())
                ? "createdDate" : null;
        String normalizedOrder = "asc".equalsIgnoreCase(sortOrder == null ? null : sortOrder.trim()) ? "asc"
                : "desc".equalsIgnoreCase(sortOrder == null ? null : sortOrder.trim()) ? "desc" : null;
        if (normalizedField == null || normalizedOrder == null) {
            normalizedField = null;
            normalizedOrder = null;
        }
        Page<JobWorkOrderDTO> page = jobWorkOrderMapper.selectWorkOrderListByCondition(
                new Page<>(currentPage, pageSize),
                factoryId,
                number,
                styleNumber,
                categoryId,
                startDate,
                endDate,
                flag,
                claimStatus,
                normalizedField,
                normalizedOrder
        );

        return Result.ok(page);
    }

    /**
     * 新增工单。
     *
     * 新增前会校验提交数据在所选日期当天是否存在重复记录，若存在则拒绝保存。
     *
     * @param workOrder 待保存的工单数据
     * @return 保存结果
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Result<Object> saveWorkOrder(JobWorkOrder workOrder, String billingAction, Integer linkedWorkOrderId,
                                        Integer linkedManualBillId) {
        if (workOrder == null) {
            throw new BizException("工单信息不能为空");
        }
        if (ObjectUtil.isNull(workOrder.getFactoryId())) {
            throw new BizException("请选择成衣厂");
        }
        if (StrUtil.isBlank(workOrder.getNumber())) {
            throw new BizException("床号不能为空");
        }
        if (ObjectUtil.isNull(workOrder.getCategoryId())) {
            throw new BizException("请选择工作类型");
        }
        if (ObjectUtil.isNull(workOrder.getPieceRateId())) {
            throw new BizException("请选择工厂计件项");
        }
        if (ObjectUtil.isNull(workOrder.getQuantity()) || workOrder.getQuantity() <= 0) {
            throw new BizException("数量必须大于 0");
        }
        String action = normalizeBillingAction(billingAction);
        // 未传倍数视为不翻倍；提交的 quantity 是工单可认领总量，必须是倍数能整除的基础数量之和
        int claimMultiplier = WorkOrderQuantityUtil.normalizeClaimMultiplier(workOrder.getClaimMultiplier());
        WorkOrderQuantityUtil.resolveBillQuantity(workOrder.getQuantity(), claimMultiplier);
        workOrder.setClaimMultiplier(claimMultiplier);
        // 新增时主键、版本、逻辑删除标记和床关联均由服务端维护，不能沿用请求里的值
        workOrder.setId(null);
        workOrder.setVersion(0);
        workOrder.setFlag(0);
        workOrder.setBatchId(null);
        workOrder.setUpdatedDate(null);
        workOrder.setNumber(workOrder.getNumber().trim());
        workOrder.setBillingParentId(null);
        workOrder.setManualBillId(null);
        applyActiveRateMapping(workOrder);
        workOrder.setCreatedDate(ObjectUtil.defaultIfNull(workOrder.getCreatedDate(), LocalDate.now()));

        // 判重与写入必须在同一把成衣厂行锁下串行执行，否则两个并发请求会同时查不到重复、各写一张工单
        lockFactoriesForDuplicateCheck(workOrder.getFactoryId(), workOrder.getFactoryId());

        if (hasDuplicateWorkOrderInSameDay(workOrder, null)) {
            throw new BizException("所选日期当天已存在相同工单数据，不允许重复提交");
        }
        WorkOrderBillingCandidateDTO linkedCandidate = null;
        ManualBillCandidateDTO manualCandidate = null;
        if (BILLING_LINK.equals(action)) {
            linkedCandidate = resolveLinkedCandidate(workOrder, linkedWorkOrderId, null);
            workOrder.setBillingParentId(linkedCandidate.getWorkOrderId());
        } else if (BILLING_USE_MANUAL.equals(action)) {
            manualCandidate = resolveManualCandidate(workOrder, linkedManualBillId);
            workOrder.setManualBillId(manualCandidate.getBillId());
        } else if (BILLING_AUTO.equals(action)) {
            List<WorkOrderBillingCandidateDTO> autoCandidates = findBillingCandidates(workOrder, null);
            List<ManualBillCandidateDTO> manualCandidates = factoryBillService.findMatchingManualBills(workOrder);
            if (!autoCandidates.isEmpty() || manualCandidates.size() > 1) {
                throw new BizException(buildAvailableBillingChoiceMessage(autoCandidates, manualCandidates));
            }
            if (manualCandidates.size() == 1) {
                // 同一张已登记手工账单已经涵盖了这张补单，唯一匹配时静默沿用，不新增账单也不重算。
                manualCandidate = manualCandidates.get(0);
                workOrder.setManualBillId(manualCandidate.getBillId());
            }
        }
        // 床是 (厂, 床号, 款式) 的唯一记录，工单只挂 batchId，不再各自抄一份
        Batch batch = batchService.findOrCreate(workOrder.getFactoryId(), workOrder.getNumber(), workOrder.getStyleNumber());
        workOrder.setBatchId(batch.getId());

        // 计数列只由认领/撤销维护，新增时即使请求里带了也不采纳（落库按默认 0）
        workOrder.setClaimedEmboss(null);
        workOrder.setClaimedGlue(null);

        if (!save(workOrder)) {
            throw new BizException("新增工单失败，请重试");
        }

        if (linkedCandidate != null) {
            return Result.ok("工单已保存，已与工单 #" + linkedCandidate.getWorkOrderId()
                    + " 共用工厂账单（¥" + linkedCandidate.getBillAmount().toPlainString()
                    + "），不重复生成账单", linkedCandidate.getBillId());
        }
        if (manualCandidate != null) {
            return Result.ok("工单已保存，已沿用已登记的手工账单 #" + manualCandidate.getBillId()
                    + "（¥" + manualCandidate.getBillAmount().toPlainString()
                    + "），不新增、不重算账单，也不重复计费", manualCandidate.getBillId());
        }
        // 工单与自动账单同一事务：任一步失败都整体回滚，不留下无账单的工单或孤立账单
        FactoryBill bill = factoryBillService.createAutoBillForWorkOrder(workOrder);
        return Result.ok("工单已保存，已自动生成工厂账单（¥" + bill.getBill().toPlainString() + "）", bill.getId());
    }

    /**
     * 修改工单。
     *
     * 修改前会校验提交数据在所选日期当天是否存在重复记录，校验时会排除当前编辑记录本身。
     *
     * @param workOrder 待更新的工单数据
     * @return 更新结果
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Result<Object> updateWorkOrder(JobWorkOrder workOrder, String billingAction, Integer linkedWorkOrderId,
                                          Integer linkedManualBillId) {
        if (workOrder == null || ObjectUtil.isNull(workOrder.getId())) {
            throw new BizException("工单ID不能为空");
        }
        String action = normalizeBillingAction(billingAction);

        // 锁住工单行：认领那边是靠一条带条件的 UPDATE 扣减计数，这里如果只查不算锁，
        // 就会出现「读到还没被认领 → 把数量改到比已认领还小」的并发窗口。
        JobWorkOrder original = lambdaQuery()
                .eq(JobWorkOrder::getId, workOrder.getId())
                .eq(JobWorkOrder::getFlag, 0)
                .last("for update")
                .one();
        if (original == null) {
            throw new BizException("修改工单失败：该工单不存在或已被删除");
        }

        // 合并为完整工单后再做统一校验和落库；部分更新不应把原字段清空
        workOrder.setFactoryId(ObjectUtil.defaultIfNull(workOrder.getFactoryId(), original.getFactoryId()));
        workOrder.setNumber(StrUtil.trim(ObjectUtil.defaultIfNull(workOrder.getNumber(), original.getNumber())));
        workOrder.setStyleNumber(ObjectUtil.defaultIfNull(workOrder.getStyleNumber(), original.getStyleNumber()));
        workOrder.setCategoryId(ObjectUtil.defaultIfNull(workOrder.getCategoryId(), original.getCategoryId()));
        workOrder.setQuantity(ObjectUtil.defaultIfNull(workOrder.getQuantity(), original.getQuantity()));
        // 部分更新未带倍数时保留原口径；老数据空值按 1 倍
        int claimMultiplier = workOrder.getClaimMultiplier() == null
                ? WorkOrderQuantityUtil.normalizeClaimMultiplier(original.getClaimMultiplier())
                : WorkOrderQuantityUtil.normalizeClaimMultiplier(workOrder.getClaimMultiplier());
        workOrder.setClaimMultiplier(claimMultiplier);
        workOrder.setCreatedDate(ObjectUtil.defaultIfNull(workOrder.getCreatedDate(), original.getCreatedDate()));
        // 版本校验：客户端回传的版本号过期说明别人已改过这张工单，直接拒绝，不能用旧表单覆盖
        if (workOrder.getVersion() != null && !Objects.equals(workOrder.getVersion(), original.getVersion())) {
            throw new BizException("修改工单失败：该工单已被其他人修改，请刷新后重试");
        }
        workOrder.setVersion(original.getVersion());
        workOrder.setFlag(original.getFlag());
        if (StrUtil.isBlank(workOrder.getNumber())) {
            throw new BizException("床号不能为空");
        }
        if (ObjectUtil.isNull(workOrder.getQuantity())) {
            throw new BizException("数量不能为空");
        }
        if (workOrder.getQuantity() <= 0) {
            throw new BizException("数量必须大于 0");
        }
        WorkOrderQuantityUtil.resolveBillQuantity(workOrder.getQuantity(), claimMultiplier);
        if (ObjectUtil.isNull(workOrder.getCategoryId())) {
            throw new BizException("请选择工作类型");
        }

        boolean wasMapped = original.getPieceRateId() != null;
        boolean wasLinked = original.getBillingParentId() != null;
        boolean wasManualCovered = original.getManualBillId() != null;
        if (wasLinked) {
            if (linkedRequestChangesIdentity(original, workOrder)) {
                throw new BizException("该工单已与主工单共用工厂账单，不能修改成衣厂、床号或款式编号与构建账单；"
                        + "仍可修改工作类型、基础数量、工单日期和认领倍数");
            }
        }
        if (wasManualCovered) {
            if (linkedRequestChangesIdentity(original, workOrder)) {
                throw new BizException("该工单已沿用已登记的手工账单，不能修改成衣厂、床号或款式编号与构建账单；"
                        + "仍可修改工作类型、基础数量、工单日期和认领倍数");
            }
        }
        if (wasMapped && workOrder.getPieceRateId() == null) {
            // 已经由工单自动记账的工单不允许通过清空计价项来“解绑”，否则会留下无来源账目
            workOrder.setPieceRateId(original.getPieceRateId());
        }
        if (workOrder.getPieceRateId() != null) {
            applyActiveRateMapping(workOrder);
        } else {
            // 兼容上线前的历史自由录入工单：未选择计价项时仍可编辑款式，不自动建账
            if (StrUtil.isBlank(workOrder.getStyleNumber())) {
                throw new BizException("款式编号不能为空");
            }
            workOrder.setStyleNumber(workOrder.getStyleNumber().trim());
        }
        boolean nowMapped = workOrder.getPieceRateId() != null;
        // 账单归属只能由服务端根据明确的 billingAction 变更，不能由请求体直接覆盖。
        workOrder.setBillingParentId(original.getBillingParentId());
        workOrder.setManualBillId(original.getManualBillId());

        // 判重与写入串行化：把原厂与新厂（改厂时两个都锁，按 id 升序）锁住再判重
        lockFactoriesForDuplicateCheck(original.getFactoryId(), workOrder.getFactoryId());

        if (hasDuplicateWorkOrderInSameDay(workOrder, workOrder.getId())) {
            throw new BizException("所选日期当天已存在相同工单数据，不允许重复提交");
        }

        // 数量不能被改到「已经认领的量」以下：
        // 一床布压花、刮胶各领一遍，用的是同一个预设数量，所以只要任一个工种已经领了，
        // 数量就不能小于它，否则那部分认领记录就凭空超出工单了。
        // 已认领数量以 job 明细汇总为准：工单上的计数列只是加速用的冗余列，和明细可能不一致。
        Integer newQuantity = workOrder.getQuantity();
        if (ObjectUtil.isNotNull(newQuantity) && !newQuantity.equals(original.getQuantity())) {
            int claimed = ObjectUtil.defaultIfNull(
                    jobMapper.selectMaxClaimedQuantity(original.getId()), 0);
            if (newQuantity < claimed) {
                throw new BizException("该工单已被认领 " + claimed + " 件，数量不能小于 " + claimed
                        + "；如需下调，请先撤销多出来的认领记录");
            }
        }

        boolean ownerHasLinked = wasMapped && !wasLinked && !wasManualCovered
                && countLinkedWorkOrders(original.getId()) > 0;
        if (ownerHasLinked) {
            if (changesBillingIdentity(original, workOrder)) {
                throw new BizException("该工单是共用账单的主工单，已有关联工单；不能修改成衣厂、床号或计费项，"
                        + "仍可修改工作类型、基础数量、工单日期和认领倍数");
            }
        }
        if (wasLinked && !BILLING_AUTO.equals(action)) {
            throw new BizException("该工单已与主工单共用工厂账单，沿用现有归属即可，不能再次合并或独立计费");
        }
        if (wasManualCovered && !BILLING_AUTO.equals(action)) {
            throw new BizException("该工单已沿用已登记的手工账单，沿用现有归属即可，不能再次合并或独立计费");
        }
        WorkOrderBillingCandidateDTO linkedCandidate = null;
        ManualBillCandidateDTO manualCandidate = null;
        boolean demotingOwner = false;
        FactoryBill sharedBill = null;
        if (BILLING_LINK.equals(action)) {
            if (!nowMapped) {
                throw new BizException("请先选择款式编号与构建账单，才能关联共用已有账单");
            }
            linkedCandidate = resolveLinkedCandidate(workOrder, linkedWorkOrderId, workOrder.getId());
            if (wasMapped && !wasLinked) {
                if (ownerHasLinked) {
                    throw new BizException("该工单是主账单工单且已有关联工单，不能合并到其他账单");
                }
                demotingOwner = true;
            }
            workOrder.setBillingParentId(linkedCandidate.getWorkOrderId());
        } else if (BILLING_USE_MANUAL.equals(action)) {
            if (wasMapped) {
                throw new BizException("该工单已有计费归属，不能改挂到其他手工账单");
            }
            if (!nowMapped) {
                throw new BizException("请先选择款式编号与构建账单，才能沿用手工账单");
            }
            manualCandidate = resolveManualCandidate(workOrder, linkedManualBillId);
            workOrder.setManualBillId(manualCandidate.getBillId());
        } else if (BILLING_AUTO.equals(action) && nowMapped && !wasLinked && !wasManualCovered) {
            List<WorkOrderBillingCandidateDTO> autoCandidates = findBillingCandidates(workOrder, workOrder.getId());
            if (wasMapped) {
                if (!autoCandidates.isEmpty()) {
                    throw new BizException(buildBillingChoiceMessage(autoCandidates));
                }
            } else {
                List<ManualBillCandidateDTO> manualCandidates = factoryBillService.findMatchingManualBills(workOrder);
                if (!autoCandidates.isEmpty() || manualCandidates.size() > 1) {
                    throw new BizException(buildAvailableBillingChoiceMessage(autoCandidates, manualCandidates));
                }
                if (manualCandidates.size() == 1) {
                    // 补单找到唯一已登记手工账单：挂到它上面，原账单数量、金额、结算状态全部保留。
                    manualCandidate = manualCandidates.get(0);
                    workOrder.setManualBillId(manualCandidate.getBillId());
                }
            }
        }
        if (wasLinked) {
            sharedBill = requireSharedBill(original.getBillingParentId());
        }

        if (wasMapped && !wasLinked && !wasManualCovered && !demotingOwner) {
            // 先锁住来源账单再改床/工单：已结清时提前拒绝；并发结清要等本事务结束才可继续
            factoryBillService.lockEditableAutoBill(original, workOrder);
        }

        // 计数列只由认领/撤销维护，编辑工单时不能用请求里的值覆盖
        workOrder.setClaimedEmboss(null);
        workOrder.setClaimedGlue(null);

        // 编辑一张工单只移动、刷新这一张工单和它自己的认领记录。
        // 床（厂 + 床号 + 款式）可能同时被别的工单、手工工作记录和账单引用，
        // 不能重命名整张共用床，也不能按 batch_id 批量改其它单据。
        Integer oldBatchId = original.getBatchId();
        Batch targetBatch = batchService.findOrCreate(
                workOrder.getFactoryId(), workOrder.getNumber(), workOrder.getStyleNumber());
        Integer batchId = targetBatch.getId();
        workOrder.setBatchId(batchId);

        if (!updateById(workOrder)) {
            throw new BizException("修改工单失败：该工单不存在，或已被其他人修改，请刷新后重试");
        }

        // 认领记录上的床号、款式、厂和类型都是认领时抄下的派生列：
        // 本工单搬到新床时只跟过去，工作类型改了还要按新类型重算工资。
        // 缺价时抛异常，让工单、认领记录和账单在同一事务里一起回滚。
        syncClaimedJobs(original, workOrder, targetBatch);

        FactoryBill backfilledBill = null;
        if (nowMapped) {
            if (!wasMapped) {
                if (linkedCandidate != null) {
                    return Result.ok("工单已更新，已与工单 #" + linkedCandidate.getWorkOrderId()
                            + " 共用工厂账单（¥" + linkedCandidate.getBillAmount().toPlainString()
                            + "），只按主工单一张数量计费，本次不重复生成账单", linkedCandidate.getBillId());
                }
                if (manualCandidate != null) {
                    if (oldBatchId != null && !oldBatchId.equals(batchId)) {
                        batchService.deleteIfEmpty(oldBatchId);
                    }
                    return Result.ok("工单已更新，已沿用已登记的手工账单 #" + manualCandidate.getBillId()
                            + "（¥" + manualCandidate.getBillAmount().toPlainString()
                            + "），不新增、不重算账单，只记录生产、认领和款式，本次不重复计费",
                            manualCandidate.getBillId());
                }
                // 历史工单第一次选择计价项时，为这一张工单补生成对应账单
                backfilledBill = factoryBillService.createAutoBillForWorkOrder(workOrder);
            } else if (wasManualCovered) {
                return Result.ok("工单已更新，继续沿用已登记的手工账单 #" + original.getManualBillId()
                        + "，原账单数量、金额及收付款记录保持不变，本工单不重复计费", original.getManualBillId());
            } else if (wasLinked) {
                return Result.ok("工单已更新，继续与工单 #" + original.getBillingParentId()
                        + " 共用工厂账单（¥" + sharedBill.getBill().toPlainString()
                        + "），只按主工单一张数量计费，本工单不重复计费", sharedBill.getId());
            } else if (demotingOwner) {
                // 已独立计费的工单改为从属于已有主工单：撤销自己的未锁定账单，主账单金额保持不变。
                factoryBillService.deleteAutoBillForWorkOrder(original);
                return Result.ok("工单已更新，已与工单 #" + linkedCandidate.getWorkOrderId()
                        + " 共用工厂账单（¥" + linkedCandidate.getBillAmount().toPlainString()
                        + "），本工单原独立自动账单已撤销，只按主工单一张数量计费", linkedCandidate.getBillId());
            } else if (autoBillFieldsChanged(original, workOrder)) {
                // 只有影响账单的字段变化才重算；仅改备注、工作类型等不触碰账单（尤其已结清账单）
                factoryBillService.syncAutoBillForWorkOrder(workOrder);
            }
        }

        // 工单及其来源账单都挪走后，旧床若已空再清理，避免暂时还有引用时误留空床
        if (oldBatchId != null && !oldBatchId.equals(batchId)) {
            batchService.deleteIfEmpty(oldBatchId);
        }
        if (backfilledBill != null) {
            return Result.ok("工单已更新，已为这张历史工单补生成工厂账单（¥"
                    + backfilledBill.getBill().toPlainString() + "）", backfilledBill.getId());
        }
        return Result.ok();
    }

    /**
     * 新工单及已映射工单的结算依据：按“成衣厂 + 计件项”校验有效单价，再取款式表里的真实款式编号。
     * 款式写入工单和床，单价和金额由计件项决定；工单的工作类型由用户选择，用于认领计薪，不随计件项覆盖。
     */
    private FactoryPieceRate applyActiveRateMapping(JobWorkOrder workOrder) {
        if (ObjectUtil.isNull(workOrder.getFactoryId())) {
            throw new BizException("请选择成衣厂");
        }
        FactoryPieceRate matchedPrice = factoryPieceRateService.lambdaQuery()
                .eq(FactoryPieceRate::getId, workOrder.getPieceRateId())
                .eq(FactoryPieceRate::getFactoryId, workOrder.getFactoryId())
                .oneOpt()
                .orElseThrow(() -> new BizException("所选计件项不存在、已删除或不属于该成衣厂，请重新选择"));
        if (matchedPrice.getPrice() == null) {
            throw new BizException("所选计件项还没有填写单价，请先到「成衣厂计件单价」完善");
        }
        if (ObjectUtil.isEmpty(matchedPrice.getStyleId())) {
            throw new BizException("所选计件项没有绑定款式，请到「成衣厂计件单价」检查");
        }
        FactoryStyle style = factoryStyleService.getById(matchedPrice.getStyleId());
        if (ObjectUtil.isEmpty(style) || StrUtil.isBlank(style.getStyleNumber())
                || !Objects.equals(style.getFactoryId(), matchedPrice.getFactoryId())) {
            throw new BizException("所选计件项绑定的款式不存在、不属于该成衣厂或已删除，请到「成衣厂款式」检查");
        }
        // 款式以所选计件项为准；工作类型是员工计薪口径，保留用户选择的值
        workOrder.setStyleNumber(style.getStyleNumber().trim());
        return matchedPrice;
    }

    /**
     * 判断本次修改是否会影响自动账单的金额、来源或床归属。
     */
    private boolean autoBillFieldsChanged(JobWorkOrder original, JobWorkOrder updated) {
        return !Objects.equals(original.getFactoryId(), updated.getFactoryId())
                || !Objects.equals(original.getNumber(), updated.getNumber())
                || !Objects.equals(original.getStyleNumber(), updated.getStyleNumber())
                || !Objects.equals(original.getPieceRateId(), updated.getPieceRateId())
                || resolveBillQuantity(original) != resolveBillQuantity(updated)
                || !Objects.equals(original.getCreatedDate(), updated.getCreatedDate());
    }

    /**
     * 账单只认基础数量；仅切换认领倍数而基础数量不变时，不应误锁或重写账单。
     */
    private int resolveBillQuantity(JobWorkOrder workOrder) {
        return WorkOrderQuantityUtil.resolveBillQuantity(workOrder.getQuantity(), workOrder.getClaimMultiplier());
    }

    /**
     * 锁定成衣厂行，把「判重 + 写入」串行化。
     *
     * <p>工单判重是「查一下当天有没有相同数据，没有就写」——不加锁时两个并发请求会
     * 同时查到 0 条、各写一条。以成衣厂行作为串行化锚点；改厂时把原厂与新厂按 id 升序一起锁，
     * 避免两笔方向相反的改厂请求互相等待。</p>
     */
    private void lockFactoriesForDuplicateCheck(Integer oldFactoryId, Integer newFactoryId) {
        if (ObjectUtil.isNull(newFactoryId)) {
            throw new BizException("请选择成衣厂");
        }
        if (ObjectUtil.isNull(oldFactoryId) || oldFactoryId.equals(newFactoryId)) {
            if (factoryMapper.lockFactoryRow(newFactoryId) == null) {
                throw new BizException("成衣厂不存在，请刷新后重试");
            }
            return;
        }
        Integer first = oldFactoryId < newFactoryId ? oldFactoryId : newFactoryId;
        Integer second = oldFactoryId < newFactoryId ? newFactoryId : oldFactoryId;
        if (factoryMapper.lockFactoryRow(first) == null) {
            throw new BizException("成衣厂不存在，请刷新后重试");
        }
        if (factoryMapper.lockFactoryRow(second) == null) {
            throw new BizException("成衣厂不存在，请刷新后重试");
        }
    }

    /**
     * 校验工单是否在目标日期当天存在重复数据。
     *
     * 判重维度：成衣厂ID、床号、款式编号、工作类型、数量。
     * 编辑场景会排除当前记录本身。
     */
    private boolean hasDuplicateWorkOrderInSameDay(JobWorkOrder workOrder, Integer excludeId) {
        LocalDate targetDate = ObjectUtil.defaultIfNull(workOrder.getCreatedDate(), LocalDate.now());

        Long duplicateCount = lambdaQuery()
                .eq(JobWorkOrder::getFactoryId, workOrder.getFactoryId())
                .eq(JobWorkOrder::getNumber, workOrder.getNumber())
                .eq(JobWorkOrder::getStyleNumber, workOrder.getStyleNumber())
                .eq(JobWorkOrder::getCategoryId, workOrder.getCategoryId())
                .eq(JobWorkOrder::getQuantity, workOrder.getQuantity())
                // 仅在正常状态（未逻辑删除）的数据中判重
                .eq(JobWorkOrder::getFlag, 0)
                .eq(JobWorkOrder::getCreatedDate, targetDate)
                .ne(ObjectUtil.isNotEmpty(excludeId), JobWorkOrder::getId, excludeId)
                .count();

        return duplicateCount > 0;
    }

    /**
     * 查询可以共用账单的候选主工单：除日期外，与当前工单的生产归属、工作类型、数量倍数、款式和计费项完全相同，
     * 且已经拥有有效的独立自动账单。日期故意不参与匹配，兼容前后袋隔日完成的情况。
     */
    private List<WorkOrderBillingCandidateDTO> findBillingCandidates(JobWorkOrder target, Integer excludeId) {
        List<JobWorkOrder> owners = lambdaQuery()
                .eq(JobWorkOrder::getFlag, 0)
                .eq(JobWorkOrder::getFactoryId, target.getFactoryId())
                .eq(JobWorkOrder::getNumber, target.getNumber())
                .eq(JobWorkOrder::getStyleNumber, target.getStyleNumber())
                .eq(JobWorkOrder::getCategoryId, target.getCategoryId())
                .eq(JobWorkOrder::getQuantity, target.getQuantity())
                .eq(JobWorkOrder::getClaimMultiplier, target.getClaimMultiplier())
                .eq(JobWorkOrder::getPieceRateId, target.getPieceRateId())
                .isNull(JobWorkOrder::getBillingParentId)
                .ne(ObjectUtil.isNotEmpty(excludeId), JobWorkOrder::getId, excludeId)
                .orderByAsc(JobWorkOrder::getCreatedDate)
                .orderByAsc(JobWorkOrder::getId)
                .list();
        List<WorkOrderBillingCandidateDTO> candidates = new ArrayList<>();
        if (owners == null) {
            return candidates;
        }
        for (JobWorkOrder owner : owners) {
            FactoryBill bill = factoryBillService.lambdaQuery()
                    .eq(FactoryBill::getWorkOrderId, owner.getId())
                    .eq(FactoryBill::getFlag, 0)
                    .one();
            if (bill == null) {
                continue;
            }
            WorkOrderBillingCandidateDTO candidate = new WorkOrderBillingCandidateDTO();
            candidate.setWorkOrderId(owner.getId());
            candidate.setBillId(bill.getId());
            candidate.setWorkOrderDate(owner.getCreatedDate() == null ? null : owner.getCreatedDate().toString());
            candidate.setBillDate(bill.getCreatedDate() == null ? null : bill.getCreatedDate().toString());
            candidate.setBillQuantity(bill.getQuantity());
            candidate.setUnitPrice(bill.getUnitPrice());
            candidate.setBillAmount(bill.getBill());
            candidate.setSettlementStatus(bill.getSettlementStatus());
            candidates.add(candidate);
        }
        return candidates;
    }

    private WorkOrderBillingCandidateDTO resolveLinkedCandidate(JobWorkOrder target, Integer linkedWorkOrderId,
                                                                Integer excludeId) {
        if (ObjectUtil.isNull(linkedWorkOrderId)) {
            throw new BizException("请选择要共用账单的已有工单");
        }
        return findBillingCandidates(target, excludeId).stream()
                .filter(candidate -> Objects.equals(candidate.getWorkOrderId(), linkedWorkOrderId))
                .findFirst()
                .orElseThrow(() -> new BizException("所选共用账单已失效，或对应工单与本工单的工厂、床号、款式、"
                        + "工作类型、数量、倍数或计费项不再相同，请重新核对后再选择"));
    }

    private ManualBillCandidateDTO resolveManualCandidate(JobWorkOrder target, Integer linkedManualBillId) {
        if (ObjectUtil.isNull(linkedManualBillId)) {
            throw new BizException("请选择要沿用的已登记手工账单");
        }
        return factoryBillService.findMatchingManualBills(target).stream()
                .filter(candidate -> Objects.equals(candidate.getBillId(), linkedManualBillId))
                .findFirst()
                .orElseThrow(() -> new BizException("所选手工账单已失效，或与本工单的工厂、床号、款式、"
                        + "计费项或日期不再匹配，请重新核对后再选择"));
    }

    private String buildBillingChoiceMessage(List<WorkOrderBillingCandidateDTO> candidates) {
        String detail = candidates.stream()
                .map(candidate -> "工单 #" + candidate.getWorkOrderId() + "（账单 #" + candidate.getBillId()
                        + "，" + candidate.getBillDate() + "，¥" + candidate.getBillAmount().toPlainString() + "）")
                .collect(Collectors.joining("、"));
        return "发现已有相同工单生成了自动账单：" + detail
                + "。请选择「共用已有账单」或「独立计费」后再保存，避免重复生成账单";
    }

    private String buildAvailableBillingChoiceMessage(List<WorkOrderBillingCandidateDTO> autoCandidates,
                                                       List<ManualBillCandidateDTO> manualCandidates) {
        if (manualCandidates.isEmpty()) {
            // 保留原来的自动账单共用提示，避免改变已有交互和用户预期。
            return buildBillingChoiceMessage(autoCandidates);
        }
        if (autoCandidates.isEmpty()) {
            String detail = manualCandidates.stream()
                    .map(candidate -> "手工账单 #" + candidate.getBillId() + "（" + candidate.getBillDate()
                            + "，¥" + candidate.getBillAmount().toPlainString() + "）")
                    .collect(Collectors.joining("、"));
            return "发现多张可沿用的已登记手工账单：" + detail
                    + "。请选择具体沿用哪一张已登记账单后再保存，避免重复计费";
        }
        List<String> details = new ArrayList<>();
        for (WorkOrderBillingCandidateDTO candidate : autoCandidates) {
            details.add("工单 #" + candidate.getWorkOrderId() + " 的自动账单 #" + candidate.getBillId()
                    + "（" + candidate.getBillDate() + "，¥" + candidate.getBillAmount().toPlainString() + "）");
        }
        for (ManualBillCandidateDTO candidate : manualCandidates) {
            details.add("已登记手工账单 #" + candidate.getBillId()
                    + "（" + candidate.getBillDate() + "，¥" + candidate.getBillAmount().toPlainString() + "）");
        }
        return "发现多张可复用的已有账单：" + String.join("、", details)
                + "。请选择具体沿用哪一张已有账单后再保存，避免重复计费";
    }

    /**
     * 配套工单（从属于账单主工单）的请求是否试图改变账单归属或计费项。
     * 局部更新未传计费项时视为保留原值，不构成修改。
     */
    static boolean linkedRequestChangesIdentity(JobWorkOrder original, JobWorkOrder requested) {
        return !Objects.equals(original.getFactoryId(), requested.getFactoryId())
                || !Objects.equals(StrUtil.trim(original.getNumber()), StrUtil.trim(requested.getNumber()))
                || (requested.getPieceRateId() != null
                && !Objects.equals(original.getPieceRateId(), requested.getPieceRateId()));
    }

    /**
     * 已有从属工单的主工单是否改变了会破坏共用关系的计费归属。
     */
    static boolean changesBillingIdentity(JobWorkOrder original, JobWorkOrder updated) {
        return !Objects.equals(original.getFactoryId(), updated.getFactoryId())
                || !Objects.equals(StrUtil.trim(original.getNumber()), StrUtil.trim(updated.getNumber()))
                || !Objects.equals(original.getPieceRateId(), updated.getPieceRateId());
    }

    static String normalizeBillingAction(String billingAction) {
        if (StrUtil.isBlank(billingAction) || BILLING_AUTO.equalsIgnoreCase(billingAction.trim())) {
            return BILLING_AUTO;
        }
        if (BILLING_LINK.equalsIgnoreCase(billingAction.trim())) {
            return BILLING_LINK;
        }
        if (BILLING_SEPARATE.equalsIgnoreCase(billingAction.trim())) {
            return BILLING_SEPARATE;
        }
        if (BILLING_USE_MANUAL.equalsIgnoreCase(billingAction.trim())) {
            return BILLING_USE_MANUAL;
        }
        throw new BizException("账单处理方式不正确，请刷新页面后重试");
    }

    private long countLinkedWorkOrders(Integer primaryWorkOrderId) {
        if (ObjectUtil.isNull(primaryWorkOrderId)) {
            return 0;
        }
        Long count = lambdaQuery()
                .eq(JobWorkOrder::getBillingParentId, primaryWorkOrderId)
                .eq(JobWorkOrder::getFlag, 0)
                .count();
        return ObjectUtil.defaultIfNull(count, 0L);
    }

    private FactoryBill requireSharedBill(Integer primaryWorkOrderId) {
        JobWorkOrder owner = lambdaQuery()
                .eq(JobWorkOrder::getId, primaryWorkOrderId)
                .eq(JobWorkOrder::getFlag, 0)
                .one();
        if (owner == null) {
            throw new BizException("本工单关联的主工单不存在或已删除，请核对共用账单数据");
        }
        FactoryBill bill = factoryBillService.lambdaQuery()
                .eq(FactoryBill::getWorkOrderId, primaryWorkOrderId)
                .eq(FactoryBill::getFlag, 0)
                .one();
        if (bill == null) {
            throw new BizException("本工单关联的主账单不存在或已删除，请核对共用账单数据");
        }
        return bill;
    }

    @Override
    @Transactional(readOnly = true)
    public Result<Object> queryBillingLinkCandidates(JobWorkOrder workOrder) {
        if (!prepareBillingQuery(workOrder)) {
            return Result.ok(new ArrayList<WorkOrderBillingCandidateDTO>());
        }
        return Result.ok(findBillingCandidates(workOrder, workOrder.getId()));
    }

    /**
     * 补单或变更计费项前，同时查自动账单候选和匹配的已登记手工账单。
     * 两类分开返回，前端才能让用户明确选择；本方法只读，不挂接、不生成、不修改任何账单。
     */
    @Override
    @Transactional(readOnly = true)
    public Result<Object> queryBillingOptions(JobWorkOrder workOrder) {
        WorkOrderBillingOptionsDTO options = new WorkOrderBillingOptionsDTO();
        if (!prepareBillingQuery(workOrder)) {
            return Result.ok(options);
        }
        options.setAutoCandidates(findBillingCandidates(workOrder, workOrder.getId()));
        options.setManualCandidates(factoryBillService.findMatchingManualBills(workOrder));
        return Result.ok(options);
    }

    /**
     * 规范化查询参数并解析款式、计费项。返回 false 表示工单尚未选择计费项，此时没有可复用账单。
     */
    private boolean prepareBillingQuery(JobWorkOrder workOrder) {
        if (workOrder == null || ObjectUtil.isNull(workOrder.getFactoryId())) {
            throw new BizException("请选择成衣厂");
        }
        if (ObjectUtil.isNull(workOrder.getPieceRateId())) {
            return false;
        }
        if (ObjectUtil.isNull(workOrder.getQuantity()) || workOrder.getQuantity() <= 0) {
            throw new BizException("数量必须大于 0");
        }
        int claimMultiplier = WorkOrderQuantityUtil.normalizeClaimMultiplier(workOrder.getClaimMultiplier());
        WorkOrderQuantityUtil.resolveBillQuantity(workOrder.getQuantity(), claimMultiplier);
        workOrder.setClaimMultiplier(claimMultiplier);
        workOrder.setNumber(StrUtil.trim(workOrder.getNumber()));
        applyActiveRateMapping(workOrder);
        return true;
    }

    /**
     * 删除工单。
     *
     * <p>已经有人认领的工单不允许直接删：认领记录仍然指向它，删掉之后
     * 「这床活是从哪张工单派下来的」就断了，工资也再核对不了。
     * 要删就先撤销认领（删掉对应的工作记录）。</p>
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Result<Object> deleteWorkOrder(Integer id) {
        if (ObjectUtil.isNull(id)) {
            throw new BizException("工单ID不能为空");
        }

        // 锁住再判断：不锁的话可能刚查完「没人认领」、下一秒另一笔认领就进来了，
        // 然后把一张已经有认领的工单删掉
        JobWorkOrder workOrder = lambdaQuery()
                .eq(JobWorkOrder::getId, id)
                .eq(JobWorkOrder::getFlag, 0)
                .last("for update")
                .one();
        if (ObjectUtil.isNull(workOrder)) {
            throw new BizException("删除工单失败：该工单不存在或已被删除");
        }
        // 与新增/编辑/关联使用同一成衣厂锁，避免「刚检查没有关联工单，另一事务又关联进来」。
        if (workOrder.getFactoryId() != null) {
            factoryMapper.lockFactoryRow(workOrder.getFactoryId());
        }

        // 以实际工作记录为准判断能否删除；只看工单计数列会漏掉「计数为 0 但有残留 Job」的情况
        Long claimedCount = jobMapper.selectCount(
                Wrappers.<Job>lambdaQuery()
                        .eq(Job::getWorkOrderId, id)
                        .eq(Job::getFlag, 0));
        if (claimedCount != null && claimedCount > 0) {
            throw new BizException("该工单已有 " + ObjectUtil.defaultIfNull(claimedCount, 0L)
                    + " 条认领记录，不能直接删除；请先撤销认领");
        }

        if (workOrder.getBillingParentId() == null && workOrder.getManualBillId() == null) {
            long linkedCount = countLinkedWorkOrders(workOrder.getId());
            if (linkedCount > 0) {
                throw new BizException("该工单是共用账单的主工单，还有 " + linkedCount
                        + " 张关联工单；请先删除关联工单后再删除本工单，主账单不会提前删除");
            }
            // 主工单删除时一并撤销自己的自动账单（已结清或已计入结算单会被拒绝）；手工账单不会被误删
            factoryBillService.deleteAutoBillForWorkOrder(workOrder);
        }
        // 关联工单/沿用手工账单的工单只记录生产与款式，不拥有账单，删除它不会删除或改变原账单。

        if (!removeById(id)) {
            throw new BizException("删除工单失败：该工单不存在或已被删除");
        }

        // 这张床如果既没有工单、也没有账单/工作记录，就顺手逻辑删除，别在床列表里留空床
        if (ObjectUtil.isNotNull(workOrder.getBatchId())) {
            batchService.deleteIfEmpty(workOrder.getBatchId());
        }
        return Result.ok();
    }

    /**
     * 同步本工单下未删除的认领记录，不触碰同床的手工记录或其他工单的记录。
     *
     * <p>床/厂/款式字段始终以目标床为准；只有工作类型变化时才改 categoryId，
     * 并按新类型 + 原工作方式对应的计件单价重算工资。原工作方式保持不变。</p>
     */
    private void syncClaimedJobs(JobWorkOrder original, JobWorkOrder updated, Batch targetBatch) {
        List<Job> claimedJobs = jobMapper.selectList(
                Wrappers.<Job>lambdaQuery()
                        .eq(Job::getWorkOrderId, original.getId())
                        .eq(Job::getFlag, 0));
        if (claimedJobs == null || claimedJobs.isEmpty()) {
            return;
        }
        Integer newCategoryId = updated.getCategoryId();
        boolean categoryChanged = !Objects.equals(original.getCategoryId(), newCategoryId);
        Map<Integer, BigDecimal> priceByMode = new HashMap<>();
        if (categoryChanged) {
            List<JobPieceRate> rates = jobPieceRateService.lambdaQuery()
                    .eq(JobPieceRate::getCategoryId, newCategoryId)
                    .list();
            for (JobPieceRate rate : rates) {
                if (rate.getModeId() != null && rate.getPrice() != null
                        && rate.getPrice().signum() > 0) {
                    priceByMode.putIfAbsent(rate.getModeId(), rate.getPrice());
                }
            }
        }
        for (Job job : claimedJobs) {
            boolean changed = false;
            if (!Objects.equals(job.getBatchId(), targetBatch.getId())) {
                job.setBatchId(targetBatch.getId());
                changed = true;
            }
            if (!Objects.equals(job.getFactoryId(), targetBatch.getFactoryId())) {
                job.setFactoryId(targetBatch.getFactoryId());
                changed = true;
            }
            if (!Objects.equals(job.getNumber(), targetBatch.getNumber())) {
                job.setNumber(targetBatch.getNumber());
                changed = true;
            }
            if (!Objects.equals(job.getStyleNumber(), targetBatch.getStyleNumber())) {
                job.setStyleNumber(targetBatch.getStyleNumber());
                changed = true;
            }
            if (categoryChanged) {
                BigDecimal price = job.getModeId() == null ? null : priceByMode.get(job.getModeId());
                if (price == null) {
                    throw new BizException("该工单已被认领，但员工计件单价里缺少新工作类型对应的价格，"
                            + "不能修改工作类型；请先补充员工计件单价");
                }
                if (job.getQuantity() == null || job.getQuantity() <= 0) {
                    throw new BizException("该工单存在数量异常的工作记录，不能修改工作类型");
                }
                job.setCategoryId(newCategoryId);
                job.setSalary(MoneyUtil.scale(BigDecimal.valueOf(job.getQuantity()).multiply(price)));
                changed = true;
            }
            if (changed && jobMapper.updateById(job) != 1) {
                throw new BizException("同步认领记录失败，请刷新后重试");
            }
        }
    }

    /**
     * 查询工单在指定工作方式下的认领进度。
     *
     * <p>给认领弹窗用：员工在填数量之前就能看到「还剩多少」，
     * 不用先提交一个大数字、被系统驳回之后再改小。</p>
     */
    @Override
    @Transactional(readOnly = true)
    public Result<Object> queryWorkOrderProgress(Integer workOrderId, Integer employeeId, Integer modeId) {
        if (ObjectUtil.isNull(workOrderId)) {
            throw new BizException("工单ID不能为空");
        }

        JobWorkOrder workOrder = lambdaQuery()
                .eq(JobWorkOrder::getId, workOrderId)
                .eq(JobWorkOrder::getFlag, 0)
                .one();
        if (ObjectUtil.isNull(workOrder)) {
            throw new BizException("工单不存在或已被删除");
        }

        Integer queryModeId = modeId;
        if (ObjectUtil.isNull(queryModeId) && ObjectUtil.isNotNull(employeeId)) {
            Employee employee = employeeService.lambdaQuery()
                    .eq(Employee::getId, employeeId)
                    .eq(Employee::getFlag, 0)
                    .one();
            if (ObjectUtil.isNull(employee)) {
                throw new BizException("员工不存在或已被删除");
            }
            queryModeId = employee.getModeId();
        }

        int claimed = 0;
        if (ObjectUtil.isNotNull(queryModeId)) {
            // 读工单上的计数列即可，不用再 SUM 一遍明细
            Integer counter = ObjectUtil.equal(queryModeId, 1)
                    ? workOrder.getClaimedEmboss()
                    : workOrder.getClaimedGlue();
            claimed = ObjectUtil.defaultIfNull(counter, 0);
        }

        int total = ObjectUtil.defaultIfNull(workOrder.getQuantity(), 0);
        JobWorkOrderProgressDTO progress = new JobWorkOrderProgressDTO();
        progress.setWorkOrderId(workOrderId);
        progress.setQuantity(total);
        progress.setModeId(queryModeId);
        progress.setClaimedQuantity(claimed);
        progress.setRemainQuantity(Math.max(total - claimed, 0));
        return Result.ok(progress);
    }
}
