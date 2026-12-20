package com.ledger.db.impl.settlement;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ledger.common.exception.BizException;
import com.ledger.common.result.Result;
import com.ledger.db.entity.Factory;
import com.ledger.db.entity.FactoryBillSettlement;
import com.ledger.db.entity.FactoryBillSettlementItem;
import com.ledger.db.entity.FactoryMoldFee;
import com.ledger.db.entity.dto.FactoryBillExportSnapshot;
import com.ledger.db.entity.dto.FactoryBillDto;
import com.ledger.db.mapper.FactoryBillMapper;
import com.ledger.db.mapper.FactoryBillSettlementItemMapper;
import com.ledger.db.mapper.FactoryBillSettlementMapper;
import com.ledger.db.service.factory.IFactoryBillService;
import com.ledger.db.service.factory.IFactoryService;
import com.ledger.db.service.factory.IFactoryMoldFeeService;
import com.ledger.db.service.settlement.IFactoryBillSettlementService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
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
    private final FactoryBillMapper billMapper;
    private final IFactoryMoldFeeService moldFeeService;
    private final IFactoryBillService billService;
    private final IFactoryService factoryService;

    /**
     * 导出时在同一事务内读取费用、校验跨结算单占用并生成/刷新快照。
     *
     * <p>锁住成衣厂行后，所有导出都按工厂串行；读取账单、读取模具费、检查其它结算单占用、
     * 写入快照在同一个事务中，任一步失败都不会留下半套快照，也不会把未落快照的数据当成功导出。</p>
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
        // 锁必须早于任何读取：后到的事务要等前一笔导出提交，再读取最新未结费用与占用关系。
        billMapper.lockFactoryForUpdate(factoryId);
        List<FactoryBillDto> queriedBills = billService.exportFactoryBillExcelByCondition(
                factoryId, dateText(startDate), dateText(endDate), sortFields, sortOrders);
        List<FactoryBillDto> bills = queriedBills == null ? new ArrayList<>() : new ArrayList<>(queriedBills);
        List<FactoryMoldFee> queriedMoldFees = moldFeeService.queryUnsettledByFactory(factoryId, startDate, endDate);
        List<FactoryMoldFee> moldFeeRows = queriedMoldFees == null ? new ArrayList<>() : new ArrayList<>(queriedMoldFees);

        FactoryBillExportSnapshot export = new FactoryBillExportSnapshot();
        export.setBills(bills);
        export.setMoldFees(moldFeeRows);

        // 这一批什么都没导出来（区间内账单都已结清 / 都被删掉）：不建 0 元结算单，
        // 也不要拿空数据把已有未结清单刷成 0，原样保留。
        if (bills.isEmpty() && moldFeeRows.isEmpty()) {
            return export;
        }

        // 同厂同区间尚未结清的草稿可以被刷新，它自己原来占用的行不算冲突。
        FactoryBillSettlement target = settlementMapper.selectOne(new LambdaQueryWrapper<FactoryBillSettlement>()
                .eq(FactoryBillSettlement::getFactoryId, factoryId)
                .eq(FactoryBillSettlement::getFlag, 0)
                .ne(FactoryBillSettlement::getStatus, FactoryBillSettlement.STATUS_PAID)
                .eq(startDate != null, FactoryBillSettlement::getStartDate, startDate)
                .isNull(startDate == null, FactoryBillSettlement::getStartDate)
                .eq(endDate != null, FactoryBillSettlement::getEndDate, endDate)
                .isNull(endDate == null, FactoryBillSettlement::getEndDate)
                .orderByDesc(FactoryBillSettlement::getId)
                .last("limit 1 for update"));
        Long targetId = target == null ? null : target.getId().longValue();

        // 账单/模具费只能落在一张有效结算单上。其他草稿或已结清单已经引用的，直接拒绝整次导出。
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

        // 同一区间还没结清的那条，直接把金额和明细刷新掉，免得每点一次导出就多一条。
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

    /** 查询某张结算单下的明细：床号、款式、工种、数量与金额。 */
    @Override
    public Result<Object> querySettlementItems(Integer id) {
        if (id == null) {
            throw new BizException("结算单ID不能为空");
        }
        List<FactoryBillSettlementItem> items = itemMapper.selectList(new LambdaQueryWrapper<FactoryBillSettlementItem>()
                .eq(FactoryBillSettlementItem::getSettlementId, id.longValue())
                .eq(FactoryBillSettlementItem::getFlag, 0)
                .orderByAsc(FactoryBillSettlementItem::getId));
        return Result.ok(items);
    }

    /** 登记结算单的已付金额与付款日期，并按付款比例回写未付/部分/已结清状态。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Result<Object> settle(Integer id, BigDecimal paidAmount, LocalDate paidDate, String remark) {
        FactoryBillSettlement settlement = settlementMapper.selectOne(new LambdaQueryWrapper<FactoryBillSettlement>()
                .eq(FactoryBillSettlement::getId, id)
                .last("for update"));
        if (settlement == null || Objects.equals(settlement.getFlag(), 1)) {
            throw new BizException("结算单不存在或已作废");
        }

        BigDecimal paid = paidAmount == null ? settlement.getPaidAmount() : paidAmount;
        if (paid == null) {
            paid = BigDecimal.ZERO;
        }
        if (paid.compareTo(BigDecimal.ZERO) < 0) {
            throw new BizException("已付金额不能是负数");
        }
        BigDecimal total = Objects.requireNonNullElse(settlement.getTotalAmount(), BigDecimal.ZERO);
        if (paid.compareTo(total) > 0) {
            throw new BizException("已付金额不能超过账单总额 " + total.toPlainString());
        }

        settlement.setPaidAmount(paid);
        if (paidDate != null) {
            settlement.setPaidDate(paidDate);
        }
        if (hasText(remark)) {
            settlement.setRemark(remark);
        }
        settlement.setStatus(paid.compareTo(BigDecimal.ZERO) <= 0
                ? FactoryBillSettlement.STATUS_UNPAID
                : (paid.compareTo(total) >= 0 ? FactoryBillSettlement.STATUS_PAID : FactoryBillSettlement.STATUS_PARTIAL));
        settlementMapper.updateById(settlement);

        // 模具费状态跟着结算单走：结清时置为已结算；从已结清调低、退回到部分/未结清时同步退回未结算
        moldFeeService.markPaidByIds(queryMoldFeeIds(id),
                Objects.equals(settlement.getStatus(), FactoryBillSettlement.STATUS_PAID)
                        ? FactoryMoldFee.STATUS_PAID : FactoryMoldFee.STATUS_UNPAID);

        // 重算快照里各账单的结算状态：只有出现在「已结清」结算单里的账单才算已结清
        recomputeBillSettlementStatus(queryBillIds(id));
        return Result.ok(settlement);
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
        List<Integer> billIds = queryBillIds(id);
        // 作废后模具费回到未结算，重新导出时会再次带上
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
        return "导出失败：本次待导出的账单或模具费已被其他未作废结算单占用（" + numbers
                + "）。同一笔费用不能重复结算，请先到「账单结算」处理对应结算单后再导出";
    }

    /** 判断字符串去掉首尾空白后是否还有内容。 */
    private boolean hasText(String value) {
        return value != null && !value.trim().isEmpty();
    }
}
