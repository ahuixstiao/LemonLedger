package com.ledger.db.impl.job;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ledger.common.exception.BizException;
import com.ledger.common.result.Result;
import com.ledger.db.entity.JobPieceRate;
import com.ledger.db.entity.dto.JobPieceRateDTO;
import com.ledger.db.impl.LedgerServiceImpl;
import com.ledger.db.mapper.JobPieceRateMapper;
import com.ledger.db.service.job.IJobPieceRateService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * <p>
 * 员工计件单价表 服务实现类
 * </p>
 *
 * @author ahui
 * @since 2025-10-16
 */
@Service
@RequiredArgsConstructor(onConstructor_ = @Autowired)
public class JobPieceRateServiceImpl extends LedgerServiceImpl<JobPieceRateMapper, JobPieceRate> implements IJobPieceRateService {

    private final JobPieceRateMapper jobPieceRateMapper;

    /** 按工作方式和工作类型筛选员工计件单价，分页返回。 */
    @Override
    @Transactional(readOnly = true)
    public Result<Object> queryJobPieceRateListByCondition(
            Integer modeId,
            Integer categoryId,
            Integer currentPage,
            Integer pageSize,
            Integer flag
    ) {
        Page<JobPieceRateDTO> page = new Page<>(currentPage, pageSize);
        page = jobPieceRateMapper.selectJobPieceRateListByCondition(page, modeId, categoryId, flag);
        return Result.ok(page);
    }

    /** 新增员工计件单价：工作方式、工作类型、单价必填，单价必须大于 0；同一组合只能有一条。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Result<Object> saveJobPieceRateInfo(JobPieceRate jobPieceRate) {
        if (jobPieceRate == null) {
            throw new BizException("员工计件单价信息不能为空");
        }
        if (jobPieceRate.getModeId() == null) {
            throw new BizException("请选择工作方式");
        }
        if (jobPieceRate.getCategoryId() == null) {
            throw new BizException("请选择工作类型");
        }
        if (jobPieceRate.getPrice() == null) {
            throw new BizException("请填写计件单价");
        }
        if (jobPieceRate.getPrice().signum() <= 0) {
            throw new BizException("计件单价必须大于 0");
        }
        boolean exists = lambdaQuery()
                .eq(JobPieceRate::getModeId, jobPieceRate.getModeId())
                .eq(JobPieceRate::getCategoryId, jobPieceRate.getCategoryId())
                .exists();
        if (exists) {
            throw new BizException("员工计件单价信息已存在：同一工作方式 + 同一工作类型只能有一条计件单价");
        }
        try {
            if (!save(jobPieceRate)) {
                throw new BizException("新增员工计件单价失败，请重试");
            }
        } catch (DuplicateKeyException exception) {
            throw new BizException("员工计件单价信息已存在：同一工作方式 + 同一工作类型只能有一条计件单价");
        }
        return Result.ok();
    }

    /** 按 ID 更新员工计件单价，记录不存在或已被他人改动时提示刷新重试。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Result<Object> updateJobPieceRateInfo(JobPieceRate jobPieceRate) {
        if (jobPieceRate == null || jobPieceRate.getId() == null) {
            throw new BizException("修改员工计件单价失败：缺少计件单价ID");
        }
        if (jobPieceRate.getPrice() != null && jobPieceRate.getPrice().signum() <= 0) {
            throw new BizException("计件单价必须大于 0");
        }
        JobPieceRate original = getById(jobPieceRate.getId());
        if (original == null) {
            throw new BizException("修改员工计件单价失败：该计件单价不存在，请刷新后重试");
        }
        Integer targetModeId = jobPieceRate.getModeId() != null
                ? jobPieceRate.getModeId() : original.getModeId();
        Integer targetCategoryId = jobPieceRate.getCategoryId() != null
                ? jobPieceRate.getCategoryId() : original.getCategoryId();
        boolean duplicated = lambdaQuery()
                .eq(JobPieceRate::getModeId, targetModeId)
                .eq(JobPieceRate::getCategoryId, targetCategoryId)
                .ne(JobPieceRate::getId, original.getId())
                .exists();
        if (duplicated) {
            throw new BizException("员工计件单价信息已存在：同一工作方式 + 同一工作类型只能有一条计件单价");
        }
        try {
            if (!updateById(jobPieceRate)) {
                throw new BizException("修改员工计件单价失败：该计件单价不存在，或已被其他人修改，请刷新后重试");
            }
        } catch (DuplicateKeyException exception) {
            throw new BizException("员工计件单价信息已存在：同一工作方式 + 同一工作类型只能有一条计件单价");
        }
        return Result.ok();
    }

    /** 按 ID 删除员工计件单价，记录不存在或已删除时报错。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Result<Object> removeJobPieceRateInfo(Integer id) {
        if (!removeById(id)) {
            throw new BizException("删除员工计件单价失败：该计件单价不存在或已被删除");
        }
        return Result.ok();
    }
}
