package com.ledger.db.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ledger.db.entity.FactoryMoldFee;
import com.ledger.db.entity.dto.FactoryMoldFeeDto;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * <p>
 * 成衣厂模具费 Mapper 接口
 * </p>
 *
 * @author ahui
 * @since 2026-12-06
 */
@Mapper
public interface FactoryMoldFeeMapper extends BaseMapper<FactoryMoldFee> {

    /**
     * 按条件分页查询模具费（带成衣厂名称）
     *
     * @param page      分页对象
     * @param factoryId 成衣厂ID
     * @param startDate 开模日期起
     * @param endDate   开模日期止
     * @param status    结算状态
     * @param flag      删除状态
     * @return 分页结果
     */
    Page<FactoryMoldFeeDto> selectMoldFeeListByCondition(Page<FactoryMoldFeeDto> page,
                                                         @Param("factoryId") Integer factoryId,
                                                         @Param("startDate") String startDate,
                                                         @Param("endDate") String endDate,
                                                         @Param("status") Integer status,
                                                         @Param("flag") Integer flag);
}
