package com.ledger.db.impl.factory;

import cn.hutool.core.util.ObjectUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ledger.common.exception.BizException;
import com.ledger.common.result.Result;
import com.ledger.db.entity.FactoryMoldFee;
import com.ledger.db.entity.dto.FactoryMoldFeeDto;
import com.ledger.db.impl.LedgerServiceImpl;
import com.ledger.db.mapper.FactoryBillSettlementItemMapper;
import com.ledger.db.mapper.FactoryMoldFeeMapper;
import com.ledger.db.service.factory.IFactoryMoldFeeService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;

/**
 * <p>
 * 成衣厂模具费 服务实现类
 * </p>
 *
 * @author ahui
 * @since 2026-12-06
 */
@Service
@RequiredArgsConstructor(onConstructor_ = @Autowired)
public class FactoryMoldFeeServiceImpl extends LedgerServiceImpl<FactoryMoldFeeMapper, FactoryMoldFee> implements IFactoryMoldFeeService {

    private static final String IMAGE_SUB_DIR = "moldFee";

    private final FactoryMoldFeeMapper factoryMoldFeeMapper;

    private final FactoryBillSettlementItemMapper settlementItemMapper;

    private final ImageStorage imageStorage;

    /**
     * 分页查询模具费
     */
    @Override
    @Transactional(readOnly = true)
    public Result<Object> queryMoldFeeList(Integer factoryId, String startDate, String endDate,
                                           Integer status, Integer currentPage, Integer pageSize) {
        Page<FactoryMoldFeeDto> page = new Page<>(
                currentPage == null || currentPage < 1 ? 1 : currentPage,
                pageSize == null || pageSize < 1 ? 10 : pageSize);
        return Result.ok(factoryMoldFeeMapper.selectMoldFeeListByCondition(
                page, factoryId, startDate, endDate, status, 0));
    }

    /**
     * 新增模具费
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Result<Object> saveMoldFee(FactoryMoldFee moldFee) {
        validateMoldFee(moldFee);
        moldFee.setId(null);
        moldFee.setStatus(FactoryMoldFee.STATUS_UNPAID);
        if (!save(moldFee)) {
            throw new BizException("新增模具费失败，请重试");
        }
        return Result.ok();
    }

    /**
     * 修改模具费（已结算的不允许改）
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Result<Object> updateMoldFee(FactoryMoldFee moldFee) {
        if (ObjectUtil.isEmpty(moldFee.getId())) {
            throw new BizException("请选择要修改的模具费");
        }
        FactoryMoldFee exists = getById(moldFee.getId());
        if (ObjectUtil.isEmpty(exists)) {
            throw new BizException("模具费不存在，请刷新后重试");
        }
        if (ObjectUtil.equal(exists.getStatus(), FactoryMoldFee.STATUS_PAID)) {
            throw new BizException("已结算的模具费不能修改，请先作废对应结算单");
        }
        if (settlementItemMapper.countActiveReferencesByMoldFeeId(exists.getId()) > 0) {
            throw new BizException("该模具费已被未作废的结算单计入，不能修改；请先作废对应结算单");
        }
        validateMoldFee(moldFee);
        // 金额、工厂、日期等业务字段可改；图片路径由专门的传图接口维护，这里不清掉
        moldFee.setStatus(null);
        moldFee.setImagePath(null);
        if (!updateById(moldFee)) {
            throw new BizException("修改模具费失败，请重试");
        }
        return Result.ok();
    }

    /**
     * 删除模具费（软删除，已结算的不允许删）
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Result<Object> deleteMoldFee(Integer id) {
        if (ObjectUtil.isEmpty(id)) {
            throw new BizException("请选择要删除的模具费");
        }
        FactoryMoldFee exists = getById(id);
        if (ObjectUtil.isEmpty(exists)) {
            throw new BizException("模具费不存在，请刷新后重试");
        }
        if (ObjectUtil.equal(exists.getStatus(), FactoryMoldFee.STATUS_PAID)) {
            throw new BizException("已结算的模具费不能删除，请先作废对应结算单");
        }
        if (settlementItemMapper.countActiveReferencesByMoldFeeId(exists.getId()) > 0) {
            throw new BizException("该模具费已被未作废的结算单计入，不能删除；请先作废对应结算单");
        }
        if (!removeById(id)) {
            throw new BizException("删除模具费失败，请重试");
        }
        if (StrUtil.isNotBlank(exists.getImagePath())) {
            imageStorage.delete(exists.getImagePath());
        }
        return Result.ok();
    }

    /**
     * 查询某厂区间内未结算、未删除的模具费（供导出与快照取数）
     */
    @Override
    @Transactional(readOnly = true)
    public List<FactoryMoldFee> queryUnsettledByFactory(Integer factoryId, LocalDate startDate, LocalDate endDate) {
        return lambdaQuery()
                .eq(FactoryMoldFee::getFactoryId, factoryId)
                .eq(FactoryMoldFee::getStatus, FactoryMoldFee.STATUS_UNPAID)
                .ge(ObjectUtil.isNotEmpty(startDate), FactoryMoldFee::getMoldDate, startDate)
                .le(ObjectUtil.isNotEmpty(endDate), FactoryMoldFee::getMoldDate, endDate)
                .orderByAsc(FactoryMoldFee::getMoldDate)
                .orderByAsc(FactoryMoldFee::getId)
                .list();
    }

    /**
     * 上传模具图片
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Result<Object> uploadMoldFeeImage(Integer id, MultipartFile file) {
        FactoryMoldFee moldFee = getById(id);
        if (ObjectUtil.isEmpty(moldFee)) {
            throw new BizException("模具费不存在");
        }
        String accessPath = imageStorage.save(file, IMAGE_SUB_DIR, id);
        if (!lambdaUpdate().eq(FactoryMoldFee::getId, id).set(FactoryMoldFee::getImagePath, accessPath).update()) {
            imageStorage.delete(accessPath);
            throw new BizException("图片已写入磁盘，但保存图片路径失败，请重试");
        }
        return Result.ok(accessPath);
    }

    /**
     * 删除模具图片（磁盘文件一起删）
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Result<Object> deleteMoldFeeImage(Integer id) {
        FactoryMoldFee moldFee = getById(id);
        if (ObjectUtil.isEmpty(moldFee)) {
            throw new BizException("模具费不存在");
        }
        if (StrUtil.isBlank(moldFee.getImagePath())) {
            throw new BizException("这条模具费暂无图片");
        }
        imageStorage.delete(moldFee.getImagePath());
        if (!lambdaUpdate().eq(FactoryMoldFee::getId, id).set(FactoryMoldFee::getImagePath, null).update()) {
            throw new BizException("图片文件已删除，但清空数据库中的图片路径失败，请重试");
        }
        return Result.ok("删除图片成功", null);
    }

    /**
     * 按ID批量更新结算状态（结算单结清/作废时联动）
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void markPaidByIds(java.util.Collection<Integer> ids, Integer status) {
        if (ObjectUtil.isEmpty(ids)) {
            return;
        }
        lambdaUpdate()
                .in(FactoryMoldFee::getId, ids)
                .eq(FactoryMoldFee::getFlag, 0)
                .set(FactoryMoldFee::getStatus, status)
                .update();
    }

    /**
     * 校验必填项与金额
     */
    private void validateMoldFee(FactoryMoldFee moldFee) {
        if (ObjectUtil.isEmpty(moldFee.getFactoryId())) {
            throw new BizException("请选择成衣厂");
        }
        if (StrUtil.isBlank(moldFee.getMoldName())) {
            throw new BizException("请填写模具名称");
        }
        if (ObjectUtil.isEmpty(moldFee.getFee())) {
            throw new BizException("请填写模具费金额");
        }
        BigDecimal fee = moldFee.getFee();
        if (fee.signum() < 0 || fee.scale() > 2) {
            throw new BizException("模具费金额格式不正确");
        }
        if (ObjectUtil.isNotEmpty(moldFee.getMoldDate()) && moldFee.getMoldDate().isAfter(LocalDate.now())) {
            throw new BizException("开模日期不能晚于今天");
        }
    }
}
