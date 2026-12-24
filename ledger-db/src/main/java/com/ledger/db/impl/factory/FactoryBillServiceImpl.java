package com.ledger.db.impl.factory;

import cn.hutool.core.util.ObjectUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ledger.common.exception.BizException;
import com.ledger.common.result.Result;
import com.ledger.common.util.MoneyUtil;
import com.ledger.common.util.WorkOrderQuantityUtil;
import com.ledger.db.entity.Batch;
import com.ledger.db.entity.FactoryBill;
import com.ledger.db.impl.LedgerServiceImpl;
import com.ledger.db.util.BillDuplicateCheckUtil;
import com.ledger.db.util.FactoryBillExportSortUtil;
import com.ledger.db.entity.FactoryPieceRate;
import com.ledger.db.entity.FactoryStyle;
import com.ledger.db.entity.JobWorkOrder;
import com.ledger.db.entity.dto.FactoryBillDto;
import com.ledger.db.entity.dto.FactoryBillSaveDto;
import com.ledger.db.entity.dto.GrossTrendPointDTO;
import com.ledger.db.entity.dto.ManualBillCandidateDTO;
import com.ledger.db.mapper.FactoryBillMapper;
import com.ledger.db.mapper.FactoryMapper;
import com.ledger.db.mapper.JobWorkOrderMapper;
import com.ledger.db.service.IBatchService;
import com.ledger.db.service.factory.IFactoryBillService;
import com.ledger.db.service.factory.IFactoryPieceRateService;
import com.ledger.db.service.factory.IFactoryStyleService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * <p>
 * 成衣厂账单表 服务实现类
 * </p>
 *
 * @author ahui
 * @since 2025-10-15
 */
@Service
@Slf4j
@RequiredArgsConstructor(onConstructor_ = @Autowired)
public class FactoryBillServiceImpl extends LedgerServiceImpl<FactoryBillMapper, FactoryBill> implements IFactoryBillService {

    private final FactoryBillMapper factoryBillMapper;

    private final IFactoryPieceRateService factoryPieceRateService;

    private final IBatchService batchService;

    private final IFactoryStyleService factoryStyleService;

    private final FactoryMapper factoryMapper;

    private final JobWorkOrderMapper jobWorkOrderMapper;

    /**
     * 账单查重的日期窗口（天），来自配置 ledger.bill.duplicate-window-days。
     * 原来是写死的 20 天，返工/补做时没有放行手段。
     */
    @Value("${ledger.bill.duplicate-window-days:20}")
    private int duplicateWindowDays;

    /**
     * 按条件查询成衣厂账单列表（款式来源于计件单价表）
     *
     * @param factoryId   工厂ID
     * @param number      床号
     * @param styleNumber 款式编号（计件单价表）
     * @param flag        删除状态 0否 1是
     * @param startDate   开始日期
     * @param endDate     结束日期
     * @param currentPage 当前页
     * @param pageSize    页面条数
     * @return result
     */
    @Override
    @Transactional(readOnly = true)
    public Result<Object> queryFactoryBillListByCondition(Integer factoryId, String number, String styleNumber, String category, Integer flag, Integer settlementStatus, String startDate, String endDate, Integer currentPage, Integer pageSize) {

        // 规整日期参数：过滤空串/"0"/非法日期，避免传入 SQL 导致 Incorrect DATE value
        startDate = normalizeDateParam(startDate);
        endDate = normalizeDateParam(endDate);

        // 配置分页参数
        Page<FactoryBillDto> page = new Page<>(currentPage, pageSize);

        page = factoryBillMapper.selectFactoryBillList(
                page,
                factoryId, number, styleNumber, category, flag,
                settlementStatus,
                startDate, endDate);

        // 空结果返回空分页，而不是 fail。
        // 查不到数据是正常情况：返回 fail 会让前端把它当出错处理（列表清空、可能弹错误提示），
        // 而且「翻到第 2 页恰好没有数据」与「真的查询失败」在调用方看来一模一样。
        return Result.ok(page);
    }

    /**
     * 统计成衣厂账单
     *
     * @param factoryId 成衣厂ID
     * @param startDate 起止日期
     * @param endDate   起止日期
     * @param flag      状态
     * @return result
     */
    @Override
    public Result<Object> statisticalBill(Integer factoryId, String startDate, String endDate, Integer flag) {
        startDate = normalizeDateParam(startDate);
        endDate = normalizeDateParam(endDate);

        // 统计成衣厂账单
        FactoryBillDto factoryBillDto = factoryBillMapper.calculateBillByFactoryIdAndDate(factoryId, startDate, endDate, flag);

        if (ObjectUtil.isNotEmpty(factoryBillDto)) {
            return Result.ok(factoryBillDto);
        }

        return Result.fail("暂无账单");
    }

    /**
     * 保存账单信息
     *
     * @param input 手工账单入参（成衣厂、床号用于定位计件项和床）
     * @return result
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Result<Object> saveFactoryBillInfo(FactoryBillSaveDto input, boolean confirmDuplicate) {
        if (ObjectUtil.isNull(input)) {
            throw new BizException("参数为空");
        }
        Integer factoryId = input.getFactoryId();
        if (ObjectUtil.isNull(factoryId)) {
            throw new BizException("请选择成衣厂");
        }
        String number = StrUtil.trim(input.getNumber());
        if (StrUtil.isBlank(number)) {
            throw new BizException("床号不能为空");
        }
        Integer pieceRateId = input.getPieceRateId();
        if (ObjectUtil.isNull(pieceRateId)) {
            throw new BizException("计件单价ID不能为空");
        }
        Integer quantity = input.getQuantity();
        if (ObjectUtil.isNull(quantity)) {
            throw new BizException("数量不能为空");
        }
        if (quantity <= 0) {
            throw new BizException("数量必须大于 0");
        }

        // 判重与写入必须在同一把工厂行锁下串行执行，否则并发保存会同时通过查重、各写入一条重复账单
        lockFactoriesForDuplicateCheck(factoryId, factoryId);

        // 款式、账单类型和单价均由所选计件项决定；账单不再重复保存工厂、床号
        FactoryPieceRate matchedPrice = factoryPieceRateService.lambdaQuery()
                .eq(FactoryPieceRate::getId, pieceRateId)
                .eq(FactoryPieceRate::getFactoryId, factoryId)
                .oneOpt()
                .orElseThrow(() -> new BizException("找不到对应的成衣厂计件单价信息，请检查计件单价ID与工厂ID是否正确"));
        if (matchedPrice.getPrice() == null) {
            throw new BizException("该计件单价没有填写单价，无法计算账单金额");
        }
        String styleNumber = resolveStyleNumber(matchedPrice);

        // 检查是否存在相同的账单信息（按工厂 + 床号 + 款式 + 计件单价，在配置的天数窗口内判重）
        if (!confirmDuplicate) {
            String duplicateDateTips = BillDuplicateCheckUtil.findDuplicateBillDates(
                    factoryBillMapper,
                    factoryId,
                    number,
                    styleNumber,
                    pieceRateId,
                    input.getCreatedDate(),
                    null,
                    duplicateWindowDays
            );
            if (StrUtil.isNotBlank(duplicateDateTips)) {
                throw new BizException("保存失败：在所选日期（" + input.getCreatedDate() + "）前后"
                        + duplicateWindowDays + "天内，已存在相同账单。重复日期：" + duplicateDateTips
                        + "。如果确实是返工/补做，请确认后强制保存。");
            }
        }

        // 手工录入只创建手工账单；来源、金额、结算状态等字段由服务端决定，不能由请求伪造
        FactoryBill bill = new FactoryBill();
        bill.setVersion(0);
        bill.setFlag(0);
        bill.setWorkOrderId(null);
        bill.setSettlementStatus(0);
        bill.setPieceRateId(pieceRateId);
        bill.setQuantity(quantity);
        bill.setUnitPrice(matchedPrice.getPrice());
        bill.setCreatedDate(input.getCreatedDate());
        bill.setBill(MoneyUtil.scale(BigDecimal.valueOf(quantity).multiply(matchedPrice.getPrice())));

        // 床 = (厂, 床号, 款式)，款式从计件单价上取；账单只挂 batchId，厂名和床号读取时由床带出
        Batch batch = batchService.findOrCreate(factoryId, number, styleNumber);
        bill.setBatchId(batch.getId());

        if (!save(bill)) {
            throw new BizException("保存账单失败，请重试");
        }

        return Result.ok();
    }

    /**
     * 锁定成衣厂行，把「判重 + 写入」串行化。
     *
     * <p>手工账单的重复校验覆盖配置的天数窗口，窗口内同一张表单的并发提交必须排队：
     * 第一个请求持锁查重并写入，第二个请求拿到锁后再查就能看到刚写入的那条。</p>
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
        // 按 id 升序加锁，避免两笔「A 厂改到 B 厂 / B 厂改到 A 厂」的请求互相等待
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
     * 取计件单价对应的款式编号：款式编号已迁到 factory_style，按 styleId 查。
     *
     * @param pieceRate 计件单价
     * @return 款式编号
     */
    private String resolveStyleNumber(FactoryPieceRate pieceRate) {
        if (ObjectUtil.isEmpty(pieceRate.getStyleId())) {
            throw new BizException("该计件单价没有绑定款式，无法确定床号对应的款式");
        }
        FactoryStyle style = factoryStyleService.getById(pieceRate.getStyleId());
        if (ObjectUtil.isEmpty(style) || StrUtil.isBlank(style.getStyleNumber())) {
            throw new BizException("该计件单价绑定的款式不存在，请到「成衣厂款式」检查");
        }
        if (!Objects.equals(style.getFactoryId(), pieceRate.getFactoryId())) {
            throw new BizException("该计件单价绑定的款式不属于所选成衣厂，请到「成衣厂款式」检查");
        }
        return style.getStyleNumber();
    }

    /**
     * 修改账单信息
     *
     * @param input 手工账单入参（未传的厂/床/计件项/数量/日期默认沿用原值）
     * @return result
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Result<Object> updateFactoryBillInfo(FactoryBillSaveDto input, boolean confirmDuplicate) {

        // 判断传递过来的对象是否为空
        if (ObjectUtil.isEmpty(input) || input.getId() == null) {
            throw new BizException("参数为空");
        }

        // 查询原账单，避免更新时未传 factoryId/quantity 导致计算失败
        FactoryBill originalBill = lambdaQuery()
                .eq(FactoryBill::getId, input.getId())
                .last("for update")
                .one();
        if (ObjectUtil.isEmpty(originalBill)) {
            throw new BizException("账单不存在");
        }
        if (originalBill.getWorkOrderId() != null) {
            throw new BizException("该账单由工单自动生成，请到工单管理修改对应工单");
        }
        // 已结清或已计入（未作废）结算单的账单一律锁死，要改先作废结算单
        assertBillNotLocked(originalBill, "修改");

        // 版本校验：客户端回传的版本号必须与库里当前版本一致，否则说明别人已经改过、这份表单已过期
        if (input.getVersion() != null && !Objects.equals(input.getVersion(), originalBill.getVersion())) {
            throw new BizException("修改账单失败：该账单已被其他人修改，请刷新后重试");
        }

        // 原账单的成衣厂、床号、款式统一从它关联的床读取；账单不再保存这些副本
        Integer oldBatchId = originalBill.getBatchId();
        Batch originalBatch = oldBatchId == null ? null : batchService.getById(oldBatchId);
        if (originalBatch == null) {
            throw new BizException("原账单未关联有效的床，无法修改，请核对数据");
        }
        Integer oldFactoryId = originalBatch.getFactoryId();
        Integer factoryId = ObjectUtil.defaultIfNull(input.getFactoryId(), oldFactoryId);
        String number = StrUtil.trim(ObjectUtil.defaultIfNull(input.getNumber(), originalBatch.getNumber()));
        Integer pieceRateId = ObjectUtil.defaultIfNull(input.getPieceRateId(), originalBill.getPieceRateId());
        Integer quantity = ObjectUtil.defaultIfNull(input.getQuantity(), originalBill.getQuantity());
        LocalDate selectedDate = ObjectUtil.defaultIfNull(input.getCreatedDate(), originalBill.getCreatedDate());
        // 同厂、同一计件项的编辑保留成交时的单价快照；只有明确更换计件项或成衣厂才取新项目的当前价。
        // 这样调价后修改历史账单的数量不会把它按现价重算，已失效/为空的历史关联也仍可正常改数量。
        boolean keepOriginalPricing = Objects.equals(factoryId, oldFactoryId)
                && Objects.equals(pieceRateId, originalBill.getPieceRateId());

        if (StrUtil.isBlank(number)) {
            throw new BizException("床号不能为空");
        }
        // 原关联为空时允许继续按成交快照修改；换厂或原本有关联却被清空，则必须明确选择有效计件项。
        if (ObjectUtil.isNull(pieceRateId) && !keepOriginalPricing) {
            throw new BizException("计件单价ID不能为空");
        }
        if (quantity == null) {
            throw new BizException("数量不能为空");
        }
        if (quantity <= 0) {
            throw new BizException("数量必须大于 0");
        }
        // 判重与写入在同一把工厂行锁下串行执行（改厂时旧厂、新厂按 id 升序一起锁）
        lockFactoriesForDuplicateCheck(oldFactoryId, factoryId);

        BigDecimal effectiveUnitPrice;
        String styleNumber;
        if (keepOriginalPricing) {
            effectiveUnitPrice = originalBill.getUnitPrice();
            if (effectiveUnitPrice == null) {
                throw new BizException("这张历史账单缺少成交单价快照，请选择有效的计件单价后保存");
            }
            // 不跟随现价，也不因计件项后来被停用/删除而改变原床的款式。
            styleNumber = StrUtil.trim(originalBatch.getStyleNumber());
        } else {
            // 仅按 pieceRateId 匹配新价，禁止按款式编号/工作类型回退猜测
            FactoryPieceRate matchedPrice = factoryPieceRateService.lambdaQuery()
                    .eq(FactoryPieceRate::getId, pieceRateId)
                    .eq(FactoryPieceRate::getFactoryId, factoryId)
                    .oneOpt()
                    .orElseThrow(() -> new BizException("找不到对应的成衣厂计件单价信息，请检查计件单价ID与工厂ID是否正确"));
            if (matchedPrice.getPrice() == null) {
                throw new BizException("该计件单价没有填写单价，无法计算账单金额");
            }
            effectiveUnitPrice = matchedPrice.getPrice();
            styleNumber = resolveStyleNumber(matchedPrice);
        }

        // 修改时同样做重复校验（排除当前账单自身），确认过则跳过
        if (!confirmDuplicate) {
            String duplicateDateTips = BillDuplicateCheckUtil.findDuplicateBillDates(
                    factoryBillMapper,
                    factoryId,
                    number,
                    styleNumber,
                    pieceRateId,
                    selectedDate,
                    originalBill.getId(),
                    duplicateWindowDays
            );
            if (StrUtil.isNotBlank(duplicateDateTips)) {
                throw new BizException("修改失败：在所选日期（" + selectedDate + "）前后"
                        + duplicateWindowDays + "天内，已存在相同账单。重复日期：" + duplicateDateTips
                        + "。如果确实是返工/补做，请确认后强制保存。");
            }
        }

        // 床号/款式/厂变了，先改床本身（它会同步工单和工作记录上的冗余列）；
        // 账单仍只引用 batchId，跟随床的新厂/床号/款式。
        // 目标床号+款式已经存在另一张床时，renameBatch 会直接返回那张床（把账单挪过去），不会报错
        Integer batchId = batchService.renameBatch(oldBatchId, factoryId, number, styleNumber).getId();

        // 只更新业务可改字段；来源工单保持为空，结算状态只由结算流程维护
        FactoryBill bill = new FactoryBill();
        bill.setId(originalBill.getId());
        bill.setVersion(originalBill.getVersion());
        bill.setWorkOrderId(null);
        bill.setSettlementStatus(originalBill.getSettlementStatus());
        bill.setPieceRateId(pieceRateId);
        bill.setQuantity(quantity);
        bill.setUnitPrice(effectiveUnitPrice);
        bill.setCreatedDate(selectedDate);
        // 只改床号/日期等非金额字段且数量、计价口径未变时，原账单金额原样保留；
        // 数量变化时才按历史成交单价快照重算，金额统一保留两位小数（四舍五入）。
        boolean amountUnchanged = keepOriginalPricing && Objects.equals(quantity, originalBill.getQuantity())
                && originalBill.getBill() != null;
        bill.setBill(amountUnchanged ? originalBill.getBill()
                : MoneyUtil.scale(BigDecimal.valueOf(quantity).multiply(effectiveUnitPrice)));
        bill.setBatchId(batchId);

        if (!updateById(bill)) {
            throw new BizException("修改账单失败：该账单不存在，或已被其他人修改，请刷新后重试");
        }

        // 账单从旧床挪走了，旧床若已空就顺手删掉
        if (!oldBatchId.equals(batchId)) {
            batchService.deleteIfEmpty(oldBatchId);
        }
        return Result.ok();
    }

    /**
     * 删除账单信息
     *
     * @param id 账单ID
     * @return result
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Result<Object> deleteFactoryBillInfo(Integer id) {

        FactoryBill originalBill = lambdaQuery()
                .eq(FactoryBill::getId, id)
                .last("for update")
                .one();
        if (ObjectUtil.isEmpty(originalBill)) {
            throw new BizException("删除账单失败：该账单不存在或已被删除");
        }
        if (originalBill.getWorkOrderId() != null) {
            throw new BizException("该账单由工单自动生成，请到工单管理删除对应工单");
        }
        Long linkedWorkOrders = jobWorkOrderMapper.selectCount(
                com.baomidou.mybatisplus.core.toolkit.Wrappers.<JobWorkOrder>lambdaQuery()
                        .eq(JobWorkOrder::getManualBillId, id)
                        .eq(JobWorkOrder::getFlag, 0));
        if (linkedWorkOrders != null && linkedWorkOrders > 0) {
            throw new BizException("该手工账单已被 " + linkedWorkOrders
                    + " 张工单沿用，不能删除；请先处理关联工单，原账单金额和付款记录不会被工单操作改写");
        }
        assertBillNotLocked(originalBill, "删除");

        if (!removeById(id)) {
            throw new BizException("删除账单失败：该账单不存在或已被删除，请刷新后重试");
        }

        return Result.ok();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ManualBillCandidateDTO> findMatchingManualBills(JobWorkOrder workOrder) {
        if (workOrder == null || workOrder.getFactoryId() == null || workOrder.getPieceRateId() == null
                || workOrder.getCreatedDate() == null || StrUtil.isBlank(workOrder.getNumber())
                || StrUtil.isBlank(workOrder.getStyleNumber())) {
            return java.util.Collections.emptyList();
        }
        List<ManualBillCandidateDTO> candidates = factoryBillMapper.selectMatchingManualBills(
                workOrder.getFactoryId(), StrUtil.trim(workOrder.getNumber()),
                StrUtil.trim(workOrder.getStyleNumber()), workOrder.getPieceRateId(),
                workOrder.getCreatedDate());
        return candidates == null ? java.util.Collections.emptyList() : candidates;
    }

    /**
     * 已结清、或已被未作废结算单计入的账单不允许修改/删除，必须先作废对应结算单。
     */
    private void assertBillNotLocked(FactoryBill bill, String action) {
        if (Integer.valueOf(1).equals(bill.getSettlementStatus())
                || factoryBillMapper.countActiveSettlementRefs(bill.getId()) > 0) {
            throw new BizException("该账单已结清或已计入结算单，不能" + action + "；请先作废对应结算单");
        }
    }

    /**
     * 从工单的计件项重新取当前有效的单价、款式和金额，保证自动账单的来源口径唯一。
     */
    private FactoryBill buildAutoBill(JobWorkOrder workOrder) {
        FactoryPieceRate matchedPrice = factoryPieceRateService.lambdaQuery()
                .eq(FactoryPieceRate::getId, workOrder.getPieceRateId())
                .eq(FactoryPieceRate::getFactoryId, workOrder.getFactoryId())
                .oneOpt()
                .orElseThrow(() -> new BizException("工单选择的计件项不存在、已删除或不属于该成衣厂，请重新选择"));
        if (matchedPrice.getPrice() == null) {
            throw new BizException("工单选择的计件项还没有填写单价，请先到「成衣厂计件单价」完善");
        }
        // 数量 ×2 只翻倍工单的可认领/计薪数量；账单恒按基础数量 Q 计费
        int billQuantity = WorkOrderQuantityUtil.resolveBillQuantity(
                workOrder.getQuantity(), workOrder.getClaimMultiplier());
        FactoryBill bill = new FactoryBill();
        bill.setPieceRateId(matchedPrice.getId());
        bill.setQuantity(billQuantity);
        bill.setUnitPrice(matchedPrice.getPrice());
        bill.setCreatedDate(workOrder.getCreatedDate());
        bill.setBill(MoneyUtil.scale(BigDecimal.valueOf(billQuantity).multiply(matchedPrice.getPrice())));
        return bill;
    }

    /**
     * 按来源工单查自动账单；加锁版本与工单的 FOR UPDATE 配合，避免并发删除或改动。
     */
    private FactoryBill findAutoBillByWorkOrderId(Integer workOrderId, boolean forUpdate) {
        if (workOrderId == null) {
            return null;
        }
        var query = lambdaQuery()
                .eq(FactoryBill::getWorkOrderId, workOrderId)
                .eq(FactoryBill::getFlag, 0);
        if (forUpdate) {
            query.last("for update");
        }
        return query.one();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public FactoryBill createAutoBillForWorkOrder(JobWorkOrder workOrder) {
        if (workOrder == null || workOrder.getId() == null || workOrder.getPieceRateId() == null) {
            throw new BizException("工单缺少计件项，无法自动生成工厂账单");
        }
        if (workOrder.getCreatedDate() == null || workOrder.getQuantity() == null) {
            throw new BizException("工单缺少日期或数量，无法自动生成工厂账单");
        }
        if (workOrder.getQuantity() <= 0) {
            throw new BizException("工单数量必须大于 0，无法自动生成工厂账单");
        }
        String number = StrUtil.trim(workOrder.getNumber());
        if (StrUtil.isBlank(number)) {
            throw new BizException("工单缺少床号，无法自动生成工厂账单");
        }
        FactoryBill bill = buildAutoBill(workOrder);
        FactoryPieceRate matchedPrice = factoryPieceRateService.getById(workOrder.getPieceRateId());
        String styleNumber = resolveStyleNumber(matchedPrice);
        // 自动建账也保护手工账单：同一张床、同一天、同一个计价项已经手工记过，就不重复生成
        String duplicateDateTips = BillDuplicateCheckUtil.findDuplicateBillDates(
                factoryBillMapper, workOrder.getFactoryId(), number, styleNumber,
                bill.getPieceRateId(), bill.getCreatedDate(), null, 0);
        if (StrUtil.isNotBlank(duplicateDateTips)) {
            throw new BizException("保存失败：该床在 " + duplicateDateTips
                    + " 已经有一张相同计价项的工厂账单，未重复生成自动账单；请核对已有账单后再保存工单");
        }
        Batch batch = batchService.findOrCreate(workOrder.getFactoryId(), number, styleNumber);
        bill.setBatchId(batch.getId());
        bill.setWorkOrderId(workOrder.getId());
        bill.setSettlementStatus(0);
        bill.setFlag(0);
        try {
            if (!save(bill)) {
                throw new BizException("工单已校验，但自动生成工厂账单失败，工单未保存，请重试");
            }
        } catch (DuplicateKeyException exception) {
            throw new BizException("该工单已经生成过工厂账单，未重复创建");
        }
        return bill;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void syncAutoBillForWorkOrder(JobWorkOrder workOrder) {
        FactoryBill bill = findAutoBillByWorkOrderId(workOrder.getId(), true);
        if (bill == null) {
            throw new BizException("该工单已选择计件项，但找不到对应的工厂账单，请先核对账单数据，工单未修改");
        }
        Batch originalBatch = bill.getBatchId() == null ? null : batchService.getById(bill.getBatchId());
        FactoryBill desired = buildAutoBill(workOrder);
        FactoryPieceRate matchedPrice = factoryPieceRateService.getById(workOrder.getPieceRateId());
        String styleNumber = resolveStyleNumber(matchedPrice);
        String number = StrUtil.trim(workOrder.getNumber());
        if (StrUtil.isBlank(number)) {
            throw new BizException("工单缺少床号，无法同步工厂账单");
        }
        Batch batch = batchService.findOrCreate(workOrder.getFactoryId(), number, styleNumber);

        // 同厂、同一计件项时，调数量或搬床沿用原账单成交单价（与手工账单一致）。
        // 只有明确改选计费项/成衣厂，或历史上没有快照时，才按当前价建立新快照。
        // 调价接口主动重算时已同步改写自动账单的这两列，因此之后的编辑不会再次套用现价。
        boolean keepOriginalPricing = originalBatch != null
                && Objects.equals(originalBatch.getFactoryId(), workOrder.getFactoryId())
                && Objects.equals(bill.getPieceRateId(), desired.getPieceRateId())
                && bill.getUnitPrice() != null;
        BigDecimal effectiveUnitPrice = keepOriginalPricing ? bill.getUnitPrice() : desired.getUnitPrice();
        BigDecimal effectiveBill = keepOriginalPricing
                && Objects.equals(bill.getQuantity(), desired.getQuantity())
                && bill.getBill() != null
                ? bill.getBill()
                : MoneyUtil.scale(BigDecimal.valueOf(desired.getQuantity()).multiply(effectiveUnitPrice));

        boolean changed = !Objects.equals(bill.getBatchId(), batch.getId())
                || !Objects.equals(bill.getPieceRateId(), desired.getPieceRateId())
                || !Objects.equals(bill.getQuantity(), desired.getQuantity())
                || bill.getUnitPrice() == null
                || bill.getUnitPrice().compareTo(effectiveUnitPrice) != 0
                || !Objects.equals(bill.getCreatedDate(), desired.getCreatedDate())
                || bill.getBill() == null
                || bill.getBill().compareTo(effectiveBill) != 0;
        if (!changed) {
            return;
        }
        assertBillNotLocked(bill, "修改会影响账单金额、工厂、床号、款式、计价项、数量或日期（工单未修改）");
        // 工单搬到新床/新计价项/新日期后，自动账单也要遵守手工补账同样的判重：
        // 同床同日同计价项已有另一张有效账单（手工或别的工单生成）时整单回滚。
        // 必须排除当前这张账单自身，否则任何调整都会误判成重复。
        String duplicateDateTips = BillDuplicateCheckUtil.findDuplicateBillDates(
                factoryBillMapper, workOrder.getFactoryId(), number, styleNumber,
                desired.getPieceRateId(), desired.getCreatedDate(), bill.getId(), 0);
        if (StrUtil.isNotBlank(duplicateDateTips)) {
            throw new BizException("修改失败：该床在 " + duplicateDateTips
                    + " 已经有一张相同计价项的工厂账单，不能重复生成自动账单；请核对已有账单后再修改工单");
        }
        bill.setPieceRateId(desired.getPieceRateId());
        bill.setQuantity(desired.getQuantity());
        bill.setUnitPrice(effectiveUnitPrice);
        bill.setCreatedDate(desired.getCreatedDate());
        bill.setBill(effectiveBill);
        bill.setBatchId(batch.getId());
        if (!updateById(bill)) {
            throw new BizException("同步工厂账单失败：账单可能已被其他人修改，请刷新后重试");
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteAutoBillForWorkOrder(JobWorkOrder workOrder) {
        FactoryBill bill = findAutoBillByWorkOrderId(workOrder.getId(), true);
        if (bill == null) {
            return;
        }
        assertBillNotLocked(bill, "删除工单");
        if (!removeById(bill.getId())) {
            throw new BizException("删除工单失败：对应的工厂账单未能删除，请刷新后重试");
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void lockEditableAutoBill(JobWorkOrder original, JobWorkOrder updated) {
        if (original == null || original.getId() == null || original.getPieceRateId() == null) {
            return;
        }
        FactoryBill bill = findAutoBillByWorkOrderId(original.getId(), true);
        if (bill == null) {
            throw new BizException("该工单已选择计件项，但找不到对应的工厂账单，请先核对账单数据，工单未修改");
        }
        boolean billFieldChanged = !Objects.equals(original.getFactoryId(), updated.getFactoryId())
                || !Objects.equals(original.getNumber(), updated.getNumber())
                || !Objects.equals(original.getStyleNumber(), updated.getStyleNumber())
                || !Objects.equals(original.getPieceRateId(), updated.getPieceRateId())
                || resolveBillQuantity(original) != resolveBillQuantity(updated)
                || !Objects.equals(original.getCreatedDate(), updated.getCreatedDate());
        if (billFieldChanged) {
            assertBillNotLocked(bill, "修改会影响账单金额、工厂、床号、款式、计价项、数量或日期（工单未修改）");
        }
    }

    /**
     * 工单对应的账单基础数量。倍数只改变工单可认领数量，不改变账单计费数量。
     */
    private int resolveBillQuantity(JobWorkOrder workOrder) {
        return WorkOrderQuantityUtil.resolveBillQuantity(workOrder.getQuantity(), workOrder.getClaimMultiplier());
    }

    /**
     * 按条件查询要导出的成衣厂账单信息。
     * 日期排序按月份处理：未指定排序时默认按月份升序，选择创建日期时同样按月份排序。
     *
     * @param factoryId 成衣厂ID
     * @param startDate 起始日期
     * @param endDate   截止日期
     */
    @Override
    public List<FactoryBillDto> exportFactoryBillExcelByCondition(
            Integer factoryId,
            String startDate,
            String endDate,
            List<String> sortFields,
            List<String> sortOrders
    ) {
        startDate = normalizeDateParam(startDate);
        endDate = normalizeDateParam(endDate);

        FactoryBillExportSortUtil.ResolvedSort resolvedSort = FactoryBillExportSortUtil.resolve(sortFields, sortOrders);

        return factoryBillMapper.selectExportFactoryBillExcelByCondition(
                factoryId,
                startDate,
                endDate,
                resolvedSort.getColumns(),
                resolvedSort.getDirections()
        );
    }

    /**
     * 按成衣厂统计毛利（账单收入 - 工资支出）。
     *
     * <p>日期不传时按「本月 1 号到今天」，和其它报表的默认区间一致。</p>
     *
     * @param startDate 起始日期 yyyy-MM-dd，可为空
     * @param endDate   结束日期 yyyy-MM-dd，可为空
     * @return result
     */
    @Override
    public Result<Object> queryGrossProfit(String startDate, String endDate) {
        LocalDate today = LocalDate.now();
        LocalDate start = LocalDate.parse(Objects.requireNonNullElse(
                normalizeDateParam(startDate), today.withDayOfMonth(1).toString()));
        LocalDate end = LocalDate.parse(Objects.requireNonNullElse(
                normalizeDateParam(endDate), today.toString()));
        if (start.isAfter(end)) {
            throw new BizException("开始日期不能晚于结束日期");
        }
        return Result.ok(factoryBillMapper.selectGrossProfitByDate(start.toString(), end.toString()));
    }

    /**
     * 毛利趋势：按天汇总账单收入与工资支出。
     *
     * <p>日期区间默认最近 30 天；只有一边有数据的日期也会保留（另一边补 0），
     * 折线不会因为缺天而被拉直。总量在服务端算好，省得前端再遍历一遍。</p>
     */
    @Override
    public Result<Object> queryGrossTrend(Integer factoryId, String startDate, String endDate) {
        LocalDate today = LocalDate.now();
        LocalDate start = LocalDate.parse(Objects.requireNonNullElse(
                normalizeDateParam(startDate), today.minusDays(29).toString()));
        LocalDate end = LocalDate.parse(Objects.requireNonNullElse(
                normalizeDateParam(endDate), today.toString()));
        if (start.isAfter(end)) {
            throw new BizException("开始日期不能晚于结束日期");
        }
        List<GrossTrendPointDTO> points = factoryBillMapper.selectGrossTrendByDate(
                factoryId, start.toString(), end.toString());
        BigDecimal totalBill = BigDecimal.ZERO;
        BigDecimal totalSalary = BigDecimal.ZERO;
        for (GrossTrendPointDTO point : points) {
            totalBill = totalBill.add(Objects.requireNonNullElse(point.getBillTotal(), BigDecimal.ZERO));
            totalSalary = totalSalary.add(Objects.requireNonNullElse(point.getSalaryTotal(), BigDecimal.ZERO));
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("startDate", start.toString());
        result.put("endDate", end.toString());
        result.put("totalBill", totalBill);
        result.put("totalSalary", totalSalary);
        result.put("totalGross", totalBill.subtract(totalSalary));
        result.put("points", points);
        return Result.ok(result);
    }

    /**
     * 规整日期参数：
     * 1) 空值/空串/"0" 视为未传；
     * 2) 合法日期统一为 ISO yyyy-MM-dd；
     * 3) 非法日期视为未传，避免拼接到 SQL 中。
     */
    private String normalizeDateParam(String dateParam) {
        if (StrUtil.isBlank(dateParam)) {
            return null;
        }
        String value = dateParam.trim();
        if ("0".equals(value)) {
            return null;
        }
        try {
            return LocalDate.parse(value).format(DateTimeFormatter.ISO_DATE);
        } catch (Exception exception) {
            return null;
        }
    }

    /**
     * 账单与认领对账：按床统计区间内「厂里报了多少」和「员工做了多少」。
     *
     * <p>日期不传时按「本月 1 号到今天」，和其它报表的默认区间一致。</p>
     *
     * @param factoryId 成衣厂ID，可为空
     * @param startDate 起始日期 yyyy-MM-dd，可为空
     * @param endDate   结束日期 yyyy-MM-dd，可为空
     * @return result
     */
    @Override
    public Result<Object> queryReconcile(Integer factoryId, String startDate, String endDate) {
        LocalDate today = LocalDate.now();
        LocalDate start = LocalDate.parse(Objects.requireNonNullElse(
                normalizeDateParam(startDate), today.withDayOfMonth(1).toString()));
        LocalDate end = LocalDate.parse(Objects.requireNonNullElse(
                normalizeDateParam(endDate), today.toString()));
        if (start.isAfter(end)) {
            throw new BizException("开始日期不能晚于结束日期");
        }
        return Result.ok(factoryBillMapper.selectReconcileByBatch(factoryId, start.toString(), end.toString()));
    }
}
