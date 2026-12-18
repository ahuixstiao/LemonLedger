package com.ledger.db.impl.factory;

import cn.hutool.core.util.ObjectUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ledger.common.exception.BizException;
import com.ledger.common.result.Result;
import com.ledger.db.entity.FactoryBill;
import com.ledger.db.entity.FactoryPieceRate;
import com.ledger.db.entity.FactoryStyle;
import com.ledger.db.entity.JobWorkOrder;
import com.ledger.db.entity.dto.FactoryPieceRateDto;
import com.ledger.db.impl.LedgerServiceImpl;
import com.ledger.db.mapper.FactoryBillMapper;
import com.ledger.db.mapper.FactoryPieceRateMapper;
import com.ledger.db.mapper.JobWorkOrderMapper;
import com.ledger.db.service.factory.IFactoryStyleService;
import com.ledger.db.service.factory.IFactoryPieceRateService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Map;

/**
 * <p>
 * 成衣厂计件单价表 服务实现类
 * </p>
 *
 * @author ahui
 * @since 2025-10-16
 */
@Service
@RequiredArgsConstructor(onConstructor_ = @Autowired)
public class FactoryPieceRateServiceImpl extends LedgerServiceImpl<FactoryPieceRateMapper, FactoryPieceRate> implements IFactoryPieceRateService {

    private final FactoryPieceRateMapper factoryPieceRateMapper;

    private final FactoryBillMapper factoryBillMapper;

    private final JobWorkOrderMapper jobWorkOrderMapper;

    private final IFactoryStyleService factoryStyleService;

    /**
     * 查询成衣厂计件单价列表 如果有条件则按条件查询
     *
     * @param factoryId   工厂ID
     * @param styleNumber 款式编号
     * @param categoryId  工作类型ID
     * @param currentPage 当前页
     * @param pageSize    页面条数
     * @param flag        状态
     * @return result
     */
    @Override
    @Transactional(readOnly = true)
    public Result<Object> queryFactoryPieceRateListByCondition(
            Integer factoryId, String styleNumber, Integer categoryId,
            Integer currentPage, Integer pageSize, Integer flag) {

        // 构建分页对象
        Page<FactoryPieceRateDto> page = new Page<>(currentPage, pageSize);

        page = factoryPieceRateMapper.selectFactoryPieceRateListByCondition(page, factoryId, styleNumber, categoryId, flag);

        return Result.ok(page);
    }

    /**
     * 账单用：查询某成衣厂的计件单价下拉项
     *
     * @param factoryId 成衣厂ID
     * @param flag      删除状态 0否 1是
     * @return result
     */
    @Override
    @Transactional(readOnly = true)
    public Result<Object> queryPieceRateOptionsByFactoryId(Integer factoryId, Integer flag) {
        return Result.ok(factoryPieceRateMapper.selectPieceRateOptionsByFactoryId(factoryId, flag));
    }

    /**
     * 保存成衣厂计件单价信息：同一款式 + 同一工作类型只能有一条
     *
     * @param factoryPieceRate 成衣厂计件单价实体
     * @return result
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Result<Object> saveFactoryPieceRateInfo(FactoryPieceRate factoryPieceRate) {
        if (ObjectUtil.isEmpty(factoryPieceRate.getCategoryId())) {
            throw new BizException("请选择工作类型");
        }
        if (ObjectUtil.isEmpty(factoryPieceRate.getPrice())) {
            throw new BizException("请填写计件单价");
        }
        if (factoryPieceRate.getPrice().signum() <= 0) {
            throw new BizException("计件单价必须大于 0");
        }

        // 成衣厂取自款式本身，避免前端传错厂；没有款式时按「厂 + 编号」自动创建
        FactoryStyle style = resolveStyle(factoryPieceRate);
        factoryPieceRate.setStyleId(style.getId());
        factoryPieceRate.setFactoryId(style.getFactoryId());

        boolean exists = lambdaQuery()
                .eq(FactoryPieceRate::getStyleId, factoryPieceRate.getStyleId())
                .eq(FactoryPieceRate::getCategoryId, factoryPieceRate.getCategoryId())
                .exists();
        if (exists) {
            throw new BizException("计件单价信息已存在：同一款式 + 同一工作类型只能有一条计件单价");
        }

        try {
            if (!save(factoryPieceRate)) {
                throw new BizException("新增计件单价失败，请重试");
            }
        } catch (DuplicateKeyException exception) {
            throw new BizException("计件单价信息已存在：同一款式 + 同一工作类型只能有一条计件单价");
        }
        return Result.ok();
    }

    /**
     * 解析要挂的款式：优先按 styleId 取已有款式；
     * 没选款式时按「成衣厂 + 款式编号」找，找不到就自动创建一条款式，
     * 这样在单价页直接输入新编号即可，不用先去「成衣厂款式」页面添加。
     *
     * @param input 提交的计件单价信息
     * @return 解析出的款式（可能刚自动创建）
     */
    private FactoryStyle resolveStyle(FactoryPieceRate input) {
        if (ObjectUtil.isNotEmpty(input.getStyleId())) {
            FactoryStyle style = factoryStyleService.getById(input.getStyleId());
            if (ObjectUtil.isEmpty(style)) {
                throw new BizException("款式不存在，请刷新后重试");
            }
            return style;
        }

        if (StrUtil.isBlank(input.getStyleNumber())) {
            throw new BizException("请先选择或输入款式编号");
        }
        if (ObjectUtil.isEmpty(input.getFactoryId())) {
            throw new BizException("请选择成衣厂");
        }

        String styleNumber = input.getStyleNumber().trim();
        FactoryStyle style = factoryStyleService.lambdaQuery()
                .eq(FactoryStyle::getFactoryId, input.getFactoryId())
                .eq(FactoryStyle::getStyleNumber, styleNumber)
                .eq(FactoryStyle::getFlag, 0)
                .one();
        if (ObjectUtil.isNotEmpty(style)) {
            return style;
        }

        style = new FactoryStyle();
        style.setFactoryId(input.getFactoryId());
        style.setStyleNumber(styleNumber);
        if (!factoryStyleService.save(style)) {
            throw new BizException("自动创建款式失败，请重试");
        }
        return style;
    }

    /**
     * 更新成衣厂计件单价信息；单价有变化时按新单价重算指定日期区间内的账单金额。
     *
     * @param factoryPieceRate 成衣厂计件单价实体
     * @param startDate        受影响账单的开始日期（改单价时必填）
     * @param endDate          受影响账单的结束日期（改单价时必填）
     * @return result，data 里带同步的账单条数
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Result<Object> updateFactoryPieceRateInfo(FactoryPieceRate factoryPieceRate, String startDate, String endDate) {

        if (factoryPieceRate == null || ObjectUtil.isEmpty(factoryPieceRate.getId())) {
            throw new BizException("修改计件单价失败：缺少计件单价ID");
        }
        if (factoryPieceRate.getPrice() != null && factoryPieceRate.getPrice().signum() <= 0) {
            throw new BizException("计件单价必须大于 0");
        }

        FactoryPieceRate original = getById(factoryPieceRate.getId());
        if (ObjectUtil.isEmpty(original)) {
            throw new BizException("修改计件单价失败：该计件单价不存在，请刷新后重试");
        }

        // 已被工单或账单引用的计价项是历史数据的依据：只允许调价，不允许再换款式、成衣厂或工作类型，
        // 否则历史工单/账单和它对应的计件关系就对不上了。需要新组合时请新增计件项。
        boolean referenced = isReferencedByWorkOrder(original.getId())
                || isReferencedByBill(original.getId());
        boolean categoryChanged = factoryPieceRate.getCategoryId() != null
                && !ObjectUtil.equal(original.getCategoryId(), factoryPieceRate.getCategoryId());
        if (referenced && categoryChanged) {
            throw new BizException("该计件单价已被工单或账单使用，不能更换工作类型；如需调整请新增计件项");
        }

        // 换款式时成衣厂跟着款式走；输入新编号时自动创建款式
        boolean styleSubmitted = ObjectUtil.isNotEmpty(factoryPieceRate.getStyleId())
                || StrUtil.isNotBlank(factoryPieceRate.getStyleNumber());
        if (referenced && !styleSubmitted && factoryPieceRate.getFactoryId() != null
                && !ObjectUtil.equal(original.getFactoryId(), factoryPieceRate.getFactoryId())) {
            throw new BizException("该计件单价已被工单或账单使用，不能迁移到其他成衣厂；如需调整请新增计件项");
        }
        if (styleSubmitted) {
            FactoryStyle targetStyle = referenced
                    ? resolveExistingStyleForReferencedRate(factoryPieceRate, original)
                    : resolveStyle(factoryPieceRate);
            if (referenced && (!ObjectUtil.equal(original.getStyleId(), targetStyle.getId())
                    || !ObjectUtil.equal(original.getFactoryId(), targetStyle.getFactoryId()))) {
                throw new BizException("该计件单价已被工单或账单使用，不能更换款式或成衣厂；如需调整请新增计件项");
            }
            factoryPieceRate.setStyleId(targetStyle.getId());
            factoryPieceRate.setFactoryId(targetStyle.getFactoryId());
        }

        // 保存前的判重：同一款式 + 同一工作类型不能有第二条（排除自己）
        Integer targetStyleId = ObjectUtil.defaultIfNull(factoryPieceRate.getStyleId(), original.getStyleId());
        Integer targetCategoryId = ObjectUtil.defaultIfNull(factoryPieceRate.getCategoryId(), original.getCategoryId());
        boolean duplicated = lambdaQuery()
                .eq(FactoryPieceRate::getStyleId, targetStyleId)
                .eq(FactoryPieceRate::getCategoryId, targetCategoryId)
                .ne(FactoryPieceRate::getId, original.getId())
                .exists();
        if (duplicated) {
            throw new BizException("计件单价信息已存在：同一款式 + 同一工作类型只能有一条计件单价");
        }

        // 只有单价真的变了才需要重算账单；改款式/工种不触发
        boolean priceChanged = ObjectUtil.isNotEmpty(factoryPieceRate.getPrice())
                && (ObjectUtil.isEmpty(original.getPrice())
                || original.getPrice().compareTo(factoryPieceRate.getPrice()) != 0);

        int affectedBills = 0;
        if (priceChanged) {
            if (StrUtil.isBlank(startDate) || StrUtil.isBlank(endDate)) {
                throw new BizException("改单价时要先选择受影响的账单日期范围");
            }
            LocalDate syncStart = parseSyncDate(startDate, "受影响账单开始日期");
            LocalDate syncEnd = parseSyncDate(endDate, "受影响账单结束日期");
            if (syncStart.isAfter(syncEnd)) {
                throw new BizException("受影响账单的开始日期不能晚于结束日期");
            }
            affectedBills = factoryBillMapper.updateBillAmountByPieceRate(
                    factoryPieceRate.getId(),
                    factoryPieceRate.getPrice(),
                    syncStart.toString(),
                    syncEnd.toString());
        }

        try {
            if (!updateById(factoryPieceRate)) {
                throw new BizException("修改计件单价失败：该计件单价不存在，或已被其他人修改，请刷新后重试");
            }
        } catch (DuplicateKeyException exception) {
            throw new BizException("计件单价信息已存在：同一款式 + 同一工作类型只能有一条计件单价");
        }

        if (priceChanged) {
            return Result.ok("单价已更新，同步重算 " + affectedBills + " 张未结清且未计入结算单的账单（已结清或已计入结算单的保持原额）",
                    Map.of("affectedBills", affectedBills));
        }
        return Result.ok();
    }

    /**
     * 已被引用的计件项换款式时只解析已有款式，不自动新建；新组合应显式新增计件项。
     */
    private FactoryStyle resolveExistingStyleForReferencedRate(FactoryPieceRate input, FactoryPieceRate original) {
        if (ObjectUtil.isNotEmpty(input.getStyleId())) {
            FactoryStyle style = factoryStyleService.getById(input.getStyleId());
            if (ObjectUtil.isEmpty(style)) {
                throw new BizException("款式不存在，请刷新后重试");
            }
            return style;
        }
        String styleNumber = input.getStyleNumber().trim();
        Integer factoryId = ObjectUtil.defaultIfNull(input.getFactoryId(), original.getFactoryId());
        FactoryStyle style = factoryStyleService.lambdaQuery()
                .eq(FactoryStyle::getFactoryId, factoryId)
                .eq(FactoryStyle::getStyleNumber, styleNumber)
                .eq(FactoryStyle::getFlag, 0)
                .one();
        if (ObjectUtil.isEmpty(style)) {
            throw new BizException("该计件单价已被工单或账单使用，不能更换为新款式或迁移到其他成衣厂；如需调整请新增计件项");
        }
        return style;
    }

    private boolean isReferencedByWorkOrder(Integer pieceRateId) {
        if (pieceRateId == null) {
            return false;
        }
        return jobWorkOrderMapper.selectCount(new LambdaQueryWrapper<JobWorkOrder>()
                .eq(JobWorkOrder::getPieceRateId, pieceRateId)) > 0;
    }

    /**
     * 是否被工厂账单引用：手工账单直接存 pieceRateId，自动账单由工单生成但同样带 pieceRateId。
     */
    private boolean isReferencedByBill(Integer pieceRateId) {
        if (pieceRateId == null) {
            return false;
        }
        return factoryBillMapper.selectCount(new LambdaQueryWrapper<FactoryBill>()
                .eq(FactoryBill::getPieceRateId, pieceRateId)) > 0;
    }

    /**
     * 解析同步账单用的日期，格式不对时给出明确提示。
     *
     * @param value 日期文本
     * @param label 字段名，用于拼错误提示
     * @return 解析后的日期
     */
    private LocalDate parseSyncDate(String value, String label) {
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException exception) {
            throw new BizException(label + "格式不对，应为 yyyy-MM-dd");
        }
    }

    /**
     * 删除成衣厂计件单价信息
     *
     * @param id 成衣厂计件单价ID
     * @return result
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Result<Object> deleteFactoryPieceRateById(Integer id) {
        if (isReferencedByWorkOrder(id) || isReferencedByBill(id)) {
            throw new BizException("该计件单价已被工单或账单使用，不能删除；请先处理对应工单或账单");
        }
        if (!removeById(id)) {
            throw new BizException("删除计件单价失败：该计件单价不存在或已被删除");
        }
        return Result.ok();
    }
}
