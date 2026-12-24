package com.ledger.db.impl.settlement;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ledger.common.exception.BizException;
import com.ledger.common.result.Result;
import com.ledger.db.entity.Factory;
import com.ledger.db.entity.FactoryBillSettlement;
import com.ledger.db.entity.FactoryBillSettlementItem;
import com.ledger.db.entity.FactoryBillSettlementPayment;
import com.ledger.db.entity.FactoryMoldFee;
import com.ledger.db.entity.dto.FactoryBillExportSnapshot;
import com.ledger.db.entity.dto.FactoryBillDto;
import com.ledger.db.mapper.FactoryBillMapper;
import com.ledger.db.mapper.FactoryBillSettlementItemMapper;
import com.ledger.db.mapper.FactoryBillSettlementMapper;
import com.ledger.db.mapper.FactoryBillSettlementPaymentMapper;
import com.ledger.db.service.factory.IFactoryBillService;
import com.ledger.db.service.factory.IFactoryService;
import com.ledger.db.service.factory.IFactoryMoldFeeService;
import com.ledger.db.service.settlement.IFactoryBillSettlementService;
import com.ledger.db.util.SettlementItemDisplayOrder;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * 成衣厂账单结算单实现。
 *
 * @author ahui
 * @since 2026-11-22
 */
@Service
@RequiredArgsConstructor(onConstructor_ = {@Autowired})
public class FactoryBillSettlementServiceImpl implements IFactoryBillSettlementService {

    /** 快照明细费用类型：计件账单 */
    private static final int FEE_TYPE_BILL = 0;
    /** 快照明细费用类型：模具费 */
    private static final int FEE_TYPE_MOLD = 1;

    private final FactoryBillSettlementMapper settlementMapper;
    private final FactoryBillSettlementItemMapper itemMapper;
    private final FactoryBillSettlementPaymentMapper paymentMapper;
    private final FactoryBillMapper billMapper;
    private final IFactoryMoldFeeService moldFeeService;
    private final IFactoryBillService billService;
    private final IFactoryService factoryService;

    /**
     * 计算并生成结算单时，在同一事务内读取费用、校验跨结算单占用并生成/刷新快照。
     *
     * <p>锁住成衣厂行后，所有生成结算都按工厂串行；读取账单、读取模具费、检查其它结算单占用、
     * 写入快照在同一个事务中，任一步失败都不会留下半套快照，也不会把未落快照的数据当成功生成。</p>
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public FactoryBillExportSnapshot generateSettlementOnExport(Integer factoryId,
                                                                 LocalDate startDate,
                                                                 LocalDate endDate,
                                                                 List<String> sortFields,
                                                                 List<String> sortOrders) {
        if (factoryId == null) {
            throw new BizException("工厂ID不能为空");
        }
        // 锁必须早于任何读取：后到的事务要等前一笔生成结算提交，再读取最新未结费用与占用关系。
        billMapper.lockFactoryForUpdate(factoryId);
        List<FactoryBillDto> queriedBills = billService.exportFactoryBillExcelByCondition(
                factoryId, dateText(startDate), dateText(endDate), sortFields, sortOrders);
        List<FactoryBillDto> bills = queriedBills == null ? new ArrayList<>() : new ArrayList<>(queriedBills);
        List<FactoryMoldFee> queriedMoldFees = moldFeeService.queryUnsettledByFactory(factoryId, startDate, endDate);
        List<FactoryMoldFee> moldFeeRows = queriedMoldFees == null ? new ArrayList<>() : new ArrayList<>(queriedMoldFees);

        FactoryBillExportSnapshot export = new FactoryBillExportSnapshot();
        export.setBills(bills);
        export.setMoldFees(moldFeeRows);

        // 这一批没有可生成的费用（区间内账单都已结清 / 都被删掉）：不建 0 元结算单，
        // 也不要拿空数据把已有未结清单刷成 0，原样保留。
        if (bills.isEmpty() && moldFeeRows.isEmpty()) {
            return export;
        }

        // 同厂同区间尚未结清的草稿可以被刷新，它自己原来占用的行不算冲突。
        FactoryBillSettlement target = settlementMapper.selectOne(new LambdaQueryWrapper<FactoryBillSettlement>()
                .eq(FactoryBillSettlement::getFactoryId, factoryId)
                .eq(FactoryBillSettlement::getFlag, 0)
                .eq(FactoryBillSettlement::getStatus, FactoryBillSettlement.STATUS_UNPAID)
                .eq(FactoryBillSettlement::getPaidAmount, BigDecimal.ZERO)
                .eq(startDate != null, FactoryBillSettlement::getStartDate, startDate)
                .isNull(startDate == null, FactoryBillSettlement::getStartDate)
                .eq(endDate != null, FactoryBillSettlement::getEndDate, endDate)
                .isNull(endDate == null, FactoryBillSettlement::getEndDate)
                .orderByDesc(FactoryBillSettlement::getId)
                .last("limit 1 for update"));
        Long targetId = target == null ? null : target.getId().longValue();

        // 账单/模具费只能落在一张有效结算单上。其他草稿或已结清单已经引用的，直接拒绝整次生成。
        Set<Long> occupiedSettlementIds = new TreeSet<>();
        List<Long> billIds = bills.stream()
                .map(FactoryBillDto::getId)
                .filter(Objects::nonNull)
                .map(Integer::longValue)
                .distinct()
                .collect(Collectors.toList());
        if (!billIds.isEmpty()) {
            List<Long> ids = itemMapper.selectOtherActiveSettlementIdsByBillIds(billIds, targetId);
            if (ids != null) {
                occupiedSettlementIds.addAll(ids);
            }
        }
        List<Long> moldFeeIds = moldFeeRows.stream()
                .map(FactoryMoldFee::getId)
                .filter(Objects::nonNull)
                .map(Integer::longValue)
                .distinct()
                .collect(Collectors.toList());
        if (!moldFeeIds.isEmpty()) {
            List<Long> ids = itemMapper.selectOtherActiveSettlementIdsByMoldFeeIds(moldFeeIds, targetId);
            if (ids != null) {
                occupiedSettlementIds.addAll(ids);
            }
        }
        if (!occupiedSettlementIds.isEmpty()) {
            throw new BizException(buildOccupiedMessage(occupiedSettlementIds));
        }

        String factoryName = bills.stream()
                .map(FactoryBillDto::getFactoryName)
                .filter(this::hasText)
                .findFirst()
                .orElse(null);
        if (!hasText(factoryName)) {
            Factory factory = factoryService.getById(factoryId);
            factoryName = factory != null && hasText(factory.getFactoryName()) ? factory.getFactoryName() : "成衣厂";
        }
        export.setSettlement(persistSnapshot(factoryId, factoryName, startDate, endDate, target, bills, moldFeeRows));
        return export;
    }

    /** 把已经锁定并校验过的费用写成未结清快照；调用方必须处于同一事务。 */
    private FactoryBillSettlement persistSnapshot(Integer factoryId,
                                                  String factoryName,
                                                  LocalDate startDate,
                                                  LocalDate endDate,
                                                  FactoryBillSettlement target,
                                                  List<FactoryBillDto> bills,
                                                  List<FactoryMoldFee> moldFeeRows) {
        BigDecimal totalAmount = BigDecimal.ZERO;
        int totalQuantity = 0;
        for (FactoryBillDto bill : bills) {
            totalAmount = totalAmount.add(Objects.requireNonNullElse(bill.getBill(), BigDecimal.ZERO));
            totalQuantity += Objects.requireNonNullElse(bill.getQuantity(), 0);
        }
        for (FactoryMoldFee moldFee : moldFeeRows) {
            totalAmount = totalAmount.add(Objects.requireNonNullElse(moldFee.getFee(), BigDecimal.ZERO));
        }

        // 同一区间还没结清的那条，直接把金额和明细刷新掉，免得每点一次生成结算就多一条。
        FactoryBillSettlement settlement = target;
        boolean create = settlement == null;
        if (create) {
            settlement = new FactoryBillSettlement();
            settlement.setFactoryId(factoryId);
            settlement.setPaidAmount(BigDecimal.ZERO);
            settlement.setStatus(FactoryBillSettlement.STATUS_UNPAID);
            settlement.setFlag(0);
            settlement.setCreatedDate(LocalDate.now());
        }

        settlement.setFactoryName(factoryName);
        settlement.setStartDate(startDate);
        settlement.setEndDate(endDate);
        settlement.setBillCount(bills.size());
        settlement.setTotalQuantity(totalQuantity);
        settlement.setTotalAmount(totalAmount);

        if (create) {
            settlementMapper.insert(settlement);
        } else {
            settlementMapper.updateById(settlement);
            // 明细整批重建：区间内删掉的床不应该还留在快照里
            itemMapper.delete(new LambdaQueryWrapper<FactoryBillSettlementItem>()
                    .eq(FactoryBillSettlementItem::getSettlementId, settlement.getId()));
        }

        for (FactoryBillDto bill : bills) {
            FactoryBillSettlementItem item = new FactoryBillSettlementItem();
            item.setSettlementId(settlement.getId().longValue());
            item.setBillId(bill.getId() == null ? null : bill.getId().longValue());
            item.setNumber(bill.getNumber());
            item.setStyleNumber(bill.getStyleNumber());
            item.setCategory(bill.getCategory());
            item.setQuantity(Objects.requireNonNullElse(bill.getQuantity(), 0));
            item.setPrice(bill.getPrice());
            item.setAmount(bill.getBill());
            item.setFeeType(FEE_TYPE_BILL);
            item.setItemDate(bill.getCreatedDate());
            item.setFlag(0);
            item.setCreatedDate(LocalDate.now());
            itemMapper.insert(item);
        }

        // 模具费也快照进明细，结清登记时据此把模具费置为已结算
        for (FactoryMoldFee moldFee : moldFeeRows) {
            FactoryBillSettlementItem item = new FactoryBillSettlementItem();
            item.setSettlementId(settlement.getId().longValue());
            item.setBillId(null);
            item.setNumber(FactoryMoldFee.ROW_LABEL);
            item.setStyleNumber(moldFee.getStyleNumber());
            item.setCategory(moldFee.getMoldName());
            item.setQuantity(0);
            item.setPrice(null);
            item.setAmount(moldFee.getFee());
            item.setFeeType(FEE_TYPE_MOLD);
            item.setMoldFeeId(moldFee.getId().longValue());
            item.setMoldDate(moldFee.getMoldDate());
            item.setItemDate(moldFee.getMoldDate());
            item.setFlag(0);
            item.setCreatedDate(LocalDate.now());
            itemMapper.insert(item);
        }

        return settlement;
    }

    /** 按工厂、结算状态和创建日期范围分页查询结算单。 */
    @Override
    public Result<Object> querySettlementList(Integer factoryId, Integer status, String startDate, String endDate,
                                              Integer currentPage, Integer pageSize) {
        Page<FactoryBillSettlement> page = new Page<>(
                currentPage == null || currentPage < 1 ? 1 : currentPage,
                pageSize == null || pageSize < 1 ? 10 : pageSize);

        LambdaQueryWrapper<FactoryBillSettlement> wrapper = new LambdaQueryWrapper<FactoryBillSettlement>()
                .eq(FactoryBillSettlement::getFlag, 0)
                .eq(factoryId != null, FactoryBillSettlement::getFactoryId, factoryId)
                .eq(status != null, FactoryBillSettlement::getStatus, status)
                .ge(hasText(startDate), FactoryBillSettlement::getCreatedDate, startDate)
                .le(hasText(endDate), FactoryBillSettlement::getCreatedDate, endDate)
                .orderByDesc(FactoryBillSettlement::getId);

        return Result.ok(settlementMapper.selectPage(page, wrapper));
    }

    /** 查询某张结算单下的明细：费用日期、床号、款式、工种、数量与金额，按日期、床号升序。 */
    @Override
    public Result<Object> querySettlementItems(Integer id) {
        if (id == null) {
            throw new BizException("结算单ID不能为空");
        }
        List<FactoryBillSettlementItem> items = itemMapper.selectList(new LambdaQueryWrapper<FactoryBillSettlementItem>()
                .eq(FactoryBillSettlementItem::getSettlementId, id.longValue())
                .eq(FactoryBillSettlementItem::getFlag, 0));
        items.sort(SettlementItemDisplayOrder.COMPARATOR);
        return Result.ok(items);
    }

    /** 查询有效结算单的付款/反结算流水，按追加顺序展示。 */
    @Override
    public Result<Object> queryPayments(Integer id) {
        loadActiveSettlement(id);
        return Result.ok(listPayments(id.longValue()));
    }

    /** 追加本次付款，已付余额和付款日期由全部不可变流水推导。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Result<Object> addPayment(Integer id, BigDecimal amount, LocalDate paidDate, String remark,
                                     Integer expectedVersion, String operatorId, String operatorName) {
        FactoryBillSettlement settlement = lockActiveSettlement(id);
        checkExpectedVersion(settlement, expectedVersion);
        BigDecimal normalizedAmount = normalizePositiveAmount(amount);
        if (paidDate == null) {
            throw new BizException("请选择付款日期");
        }
        String cleanRemark = normalizeRemark(remark, 255, "付款备注");

        BigDecimal total = scaleMoney(Objects.requireNonNullElse(settlement.getTotalAmount(), BigDecimal.ZERO));
        BigDecimal currentPaid = scaleMoney(Objects.requireNonNullElse(settlement.getPaidAmount(), BigDecimal.ZERO));
        BigDecimal outstanding = total.subtract(currentPaid);
        if (outstanding.signum() <= 0) {
            throw new BizException("该结算单已结清，无需再登记付款；如需更正，请先对原付款办理反结算");
        }
        if (normalizedAmount.compareTo(outstanding) > 0) {
            throw new BizException("本次付款不能超过未付余额 ¥" + outstanding.toPlainString());
        }

        FactoryBillSettlementPayment entry = new FactoryBillSettlementPayment();
        entry.setSettlementId(id.longValue());
        entry.setEntryType(FactoryBillSettlementPayment.TYPE_PAYMENT);
        entry.setAmount(normalizedAmount);
        entry.setPaidDate(paidDate);
        entry.setRemark(cleanRemark);
        entry.setReversedPaymentId(null);
        entry.setOperatorId(operatorId);
        entry.setOperatorName(operatorName);
        entry.setCreatedAt(LocalDateTime.now());
        paymentMapper.insert(entry);

        List<FactoryBillSettlementPayment> ledger = listPayments(id.longValue());
        BigDecimal expectedPaid = currentPaid.add(normalizedAmount);
        applyLedgerToSettlement(settlement, ledger, expectedPaid, cleanRemark);
        syncStatusDependents(settlement);
        return Result.ok("付款登记成功", settlement);
    }

    /** 对原付款整笔反结算：追加等额负数流水，原付款行保持原样。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Result<Object> reversePayment(Integer settlementId, Long paymentId, String reason, Integer expectedVersion,
                                         String operatorId, String operatorName) {
        FactoryBillSettlement settlement = lockActiveSettlement(settlementId);
        checkExpectedVersion(settlement, expectedVersion);
        if (paymentId == null) {
            throw new BizException("请选择要反结算的付款记录");
        }
        String cleanReason = normalizeRemark(reason, 255, "反结算原因");
        if (cleanReason == null) {
            throw new BizException("请填写反结算原因");
        }
        FactoryBillSettlementPayment original = paymentMapper.selectById(paymentId);
        if (original == null || !Objects.equals(original.getSettlementId(), settlementId.longValue())) {
            throw new BizException("付款记录不存在或不属于当前结算单");
        }
        if (!Objects.equals(original.getEntryType(), FactoryBillSettlementPayment.TYPE_PAYMENT)
                || original.getAmount() == null || original.getAmount().signum() <= 0) {
            throw new BizException("只能对原始付款记录办理反结算，反结算流水不能再次撤销");
        }
        Long reversedCount = paymentMapper.selectCount(new LambdaQueryWrapper<FactoryBillSettlementPayment>()
                .eq(FactoryBillSettlementPayment::getReversedPaymentId, paymentId));
        if (reversedCount != null && reversedCount > 0) {
            throw new BizException("该笔付款已反结算，不能重复操作");
        }

        BigDecimal currentPaid = scaleMoney(Objects.requireNonNullElse(settlement.getPaidAmount(), BigDecimal.ZERO));
        BigDecimal reverseAmount = original.getAmount().negate().setScale(2, RoundingMode.UNNECESSARY);
        if (currentPaid.add(reverseAmount).signum() < 0) {
            throw new IllegalStateException("结算单已付金额小于待反结算的原付款金额，请先核对付款流水");
        }
        FactoryBillSettlementPayment reversal = new FactoryBillSettlementPayment();
        reversal.setSettlementId(settlementId.longValue());
        reversal.setEntryType(FactoryBillSettlementPayment.TYPE_REVERSAL);
        reversal.setAmount(reverseAmount);
        reversal.setPaidDate(LocalDate.now());
        reversal.setRemark(cleanReason);
        reversal.setReversedPaymentId(paymentId);
        reversal.setOperatorId(operatorId);
        reversal.setOperatorName(operatorName);
        reversal.setCreatedAt(LocalDateTime.now());
        paymentMapper.insert(reversal);

        List<FactoryBillSettlementPayment> ledger = listPayments(settlementId.longValue());
        BigDecimal expectedPaid = currentPaid.add(reverseAmount);
        applyLedgerToSettlement(settlement, ledger, expectedPaid, cleanReason);
        syncStatusDependents(settlement);
        return Result.ok("已反结算该笔付款", settlement);
    }

    private FactoryBillSettlement loadActiveSettlement(Integer id) {
        if (id == null) {
            throw new BizException("结算单ID不能为空");
        }
        FactoryBillSettlement settlement = settlementMapper.selectById(id);
        if (settlement == null || Objects.equals(settlement.getFlag(), 1)) {
            throw new BizException("结算单不存在或已作废");
        }
        return settlement;
    }

    private FactoryBillSettlement lockActiveSettlement(Integer id) {
        if (id == null) {
            throw new BizException("结算单ID不能为空");
        }
        FactoryBillSettlement settlement = settlementMapper.selectOne(new LambdaQueryWrapper<FactoryBillSettlement>()
                .eq(FactoryBillSettlement::getId, id)
                .last("for update"));
        if (settlement == null || Objects.equals(settlement.getFlag(), 1)) {
            throw new BizException("结算单不存在或已作废");
        }
        return settlement;
    }

    private void checkExpectedVersion(FactoryBillSettlement settlement, Integer expectedVersion) {
        if (expectedVersion == null) {
            throw new BizException("页面版本缺失，请刷新结算单后重试");
        }
        int actual = Objects.requireNonNullElse(settlement.getVersion(), 0);
        if (expectedVersion != actual) {
            throw new BizException("该结算单已被其他人更新，请刷新后重试");
        }
    }

    private BigDecimal normalizePositiveAmount(BigDecimal amount) {
        if (amount == null) {
            throw new BizException("请输入本次付款金额");
        }
        if (amount.stripTrailingZeros().scale() > 2) {
            throw new BizException("付款金额最多保留两位小数");
        }
        if (amount.signum() <= 0) {
            throw new BizException("本次付款金额必须大于 0");
        }
        if (amount.compareTo(new BigDecimal("9999999999.99")) > 0) {
            throw new BizException("付款金额超出可登记范围");
        }
        return amount.setScale(2, RoundingMode.UNNECESSARY);
    }

    private String normalizeRemark(String value, int maxLength, String label) {
        if (!hasText(value)) {
            return null;
        }
        String clean = value.trim();
        if (clean.length() > maxLength) {
            throw new BizException(label + "不能超过 " + maxLength + " 个字");
        }
        return clean;
    }

    private BigDecimal scaleMoney(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    private List<FactoryBillSettlementPayment> listPayments(Long settlementId) {
        return paymentMapper.selectList(new LambdaQueryWrapper<FactoryBillSettlementPayment>()
                .eq(FactoryBillSettlementPayment::getSettlementId, settlementId)
                .orderByAsc(FactoryBillSettlementPayment::getId));
    }

    /**
     * 以流水为准更新结算单头表。条件更新同时再次校验版本，任何并发或计算不一致都回滚整笔追加。
     */
    private void applyLedgerToSettlement(FactoryBillSettlement settlement,
                                         List<FactoryBillSettlementPayment> ledger,
                                         BigDecimal expectedPaid,
                                         String latestRemark) {
        BigDecimal ledgerPaid = BigDecimal.ZERO;
        Set<Long> reversedIds = ledger.stream()
                .filter(e -> Objects.equals(e.getEntryType(), FactoryBillSettlementPayment.TYPE_REVERSAL))
                .map(FactoryBillSettlementPayment::getReversedPaymentId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        LocalDate latestPaidDate = null;
        for (FactoryBillSettlementPayment entry : ledger) {
            BigDecimal amount = Objects.requireNonNullElse(entry.getAmount(), BigDecimal.ZERO);
            ledgerPaid = ledgerPaid.add(amount);
            if (Objects.equals(entry.getEntryType(), FactoryBillSettlementPayment.TYPE_PAYMENT)
                    && !reversedIds.contains(entry.getId()) && entry.getPaidDate() != null) {
                if (latestPaidDate == null || entry.getPaidDate().isAfter(latestPaidDate)) {
                    latestPaidDate = entry.getPaidDate();
                }
            }
        }
        ledgerPaid = scaleMoney(ledgerPaid);
        if (ledgerPaid.compareTo(expectedPaid) != 0) {
            throw new IllegalStateException("结算单付款流水合计与预期已付金额不一致，已取消本次操作");
        }
        BigDecimal total = scaleMoney(Objects.requireNonNullElse(settlement.getTotalAmount(), BigDecimal.ZERO));
        if (ledgerPaid.signum() < 0 || ledgerPaid.compareTo(total) > 0) {
            throw new IllegalStateException("结算单付款流水合计超出合法范围，已取消本次操作");
        }
        int status = ledgerPaid.signum() == 0
                ? FactoryBillSettlement.STATUS_UNPAID
                : (ledgerPaid.compareTo(total) == 0 ? FactoryBillSettlement.STATUS_PAID : FactoryBillSettlement.STATUS_PARTIAL);
        int oldVersion = Objects.requireNonNullElse(settlement.getVersion(), 0);
        int updated = settlementMapper.update(null, new LambdaUpdateWrapper<FactoryBillSettlement>()
                .set(FactoryBillSettlement::getPaidAmount, ledgerPaid)
                .set(FactoryBillSettlement::getPaidDate, latestPaidDate)
                .set(FactoryBillSettlement::getStatus, status)
                .set(FactoryBillSettlement::getRemark, latestRemark)
                .set(FactoryBillSettlement::getUpdatedDate, LocalDate.now())
                .set(FactoryBillSettlement::getVersion, oldVersion + 1)
                .eq(FactoryBillSettlement::getId, settlement.getId())
                .eq(FactoryBillSettlement::getVersion, oldVersion)
                .eq(FactoryBillSettlement::getFlag, 0));
        if (updated != 1) {
            throw new BizException("该结算单已被其他人更新，请刷新后重试");
        }
        settlement.setPaidAmount(ledgerPaid);
        settlement.setPaidDate(latestPaidDate);
        settlement.setStatus(status);
        settlement.setRemark(latestRemark);
        settlement.setUpdatedDate(LocalDate.now());
        settlement.setVersion(oldVersion + 1);
    }

    private void syncStatusDependents(FactoryBillSettlement settlement) {
        Integer id = settlement.getId();
        // 模具费状态跟着结算单走；部分/未结清时恢复未结算，已结清才置为已结算。
        moldFeeService.markPaidByIds(queryMoldFeeIds(id),
                Objects.equals(settlement.getStatus(), FactoryBillSettlement.STATUS_PAID)
                        ? FactoryMoldFee.STATUS_PAID : FactoryMoldFee.STATUS_UNPAID);
        // 只有出现在「已结清」结算单里的账单才算已结清。
        recomputeBillSettlementStatus(queryBillIds(id));
    }

    /** 作废结算单，结算单与明细一起逻辑删除。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Result<Object> voidSettlement(Integer id) {
        FactoryBillSettlement settlement = settlementMapper.selectOne(new LambdaQueryWrapper<FactoryBillSettlement>()
                .eq(FactoryBillSettlement::getId, id)
                .last("for update"));
        if (settlement == null || Objects.equals(settlement.getFlag(), 1)) {
            throw new BizException("结算单不存在或已作废");
        }
        List<FactoryBillSettlementPayment> ledger = listPayments(id.longValue());
        BigDecimal paid = ledger.stream().map(e -> Objects.requireNonNullElse(e.getAmount(), BigDecimal.ZERO))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (paid.signum() > 0) {
            throw new BizException("该结算单尚有已付金额，不能直接作废；请先逐笔反结算并填写原因，余额归零后再作废");
        }
        List<Integer> billIds = queryBillIds(id);
        // 作废后模具费回到未结算，下次生成结算时会再次带上
        moldFeeService.markPaidByIds(queryMoldFeeIds(id), FactoryMoldFee.STATUS_UNPAID);
        // @TableLogic 的逻辑删除字段不会被 updateById 写进 SET，必须走 deleteById 才会真正置 flag=1
        settlementMapper.deleteById(id);
        itemMapper.delete(new LambdaQueryWrapper<FactoryBillSettlementItem>()
                .eq(FactoryBillSettlementItem::getSettlementId, id.longValue()));
        // 该结算单已作废，账单按「是否还处于已结清结算单」重新判定
        recomputeBillSettlementStatus(billIds);
        return Result.ok(null);
    }

    /** 取快照明细里的模具费ID集合（fee_type=1 且有关联ID）。 */
    private List<Integer> queryMoldFeeIds(Integer settlementId) {
        return itemMapper.selectList(new LambdaQueryWrapper<FactoryBillSettlementItem>()
                        .eq(FactoryBillSettlementItem::getSettlementId, settlementId.longValue())
                        .eq(FactoryBillSettlementItem::getFeeType, FEE_TYPE_MOLD)
                        .isNotNull(FactoryBillSettlementItem::getMoldFeeId))
                .stream()
                .map(item -> item.getMoldFeeId().intValue())
                .distinct()
                .collect(Collectors.toList());
    }

    /** 取快照明细里的账单ID集合（fee_type=0 且已回填 bill_id）。 */
    private List<Integer> queryBillIds(Integer settlementId) {
        return itemMapper.selectList(new LambdaQueryWrapper<FactoryBillSettlementItem>()
                        .eq(FactoryBillSettlementItem::getSettlementId, settlementId.longValue())
                        .eq(FactoryBillSettlementItem::getFeeType, FEE_TYPE_BILL)
                        .isNotNull(FactoryBillSettlementItem::getBillId))
                .stream()
                .map(item -> item.getBillId().intValue())
                .distinct()
                .collect(Collectors.toList());
    }

    /**
     * 按「是否处于未作废的已结清结算单」重算账单的结算状态。
     * 处于已结清单内的置 1，其余一律归 0（部分结清结算单里的账单仍算未结清）。
     */
    private void recomputeBillSettlementStatus(List<Integer> billIds) {
        if (billIds == null || billIds.isEmpty()) {
            return;
        }
        List<Long> longs = billIds.stream().map(Integer::longValue).collect(Collectors.toList());
        List<Long> paidIds = billMapper.selectPaidBillIds(longs);
        List<Long> paid = paidIds == null ? new ArrayList<>() : paidIds;
        List<Long> unpaid = longs.stream()
                .filter(id -> !paid.contains(id))
                .collect(Collectors.toList());
        if (!paid.isEmpty()) {
            billMapper.updateSettlementStatusByBillIds(paid, 1);
        }
        if (!unpaid.isEmpty()) {
            billMapper.updateSettlementStatusByBillIds(unpaid, 0);
        }
    }

    /** 按ID取未作废的结算单，不存在或已作废时返回 null。 */
    @Override
    public FactoryBillSettlement getSettlement(Integer id) {
        FactoryBillSettlement settlement = settlementMapper.selectById(id);
        if (settlement == null || Objects.equals(settlement.getFlag(), 1)) {
            return null;
        }
        return settlement;
    }

    /** 按结算单ID取未删除的明细列表。 */
    @Override
    public List<FactoryBillSettlementItem> getSettlementItems(Integer id) {
        return itemMapper.selectList(new LambdaQueryWrapper<FactoryBillSettlementItem>()
                .eq(FactoryBillSettlementItem::getSettlementId, id.longValue())
                .eq(FactoryBillSettlementItem::getFlag, 0)
                .orderByAsc(FactoryBillSettlementItem::getId));
    }

    /** 导出查询沿用 ISO 日期字符串；未传日期保持为空。 */
    private String dateText(LocalDate date) {
        return date == null ? null : date.toString();
    }

    /** 把占用本次费用的结算单编号列给用户，便于到「账单结算」页定位处理。 */
    private String buildOccupiedMessage(Set<Long> occupiedSettlementIds) {
        String numbers = occupiedSettlementIds.stream()
                .limit(5)
                .map(id -> "#" + id)
                .collect(Collectors.joining("、"));
        if (occupiedSettlementIds.size() > 5) {
            numbers = numbers + " 等 " + occupiedSettlementIds.size() + " 张";
        }
        return "生成结算失败：本次待结算的账单或模具费已被其他未作废结算单占用（" + numbers
                + "）。同一笔费用不能重复结算，请先到「货款结算」处理对应结算单后再生成";
    }

    /** 判断字符串去掉首尾空白后是否还有内容。 */
    private boolean hasText(String value) {
        return value != null && !value.trim().isEmpty();
    }
}
