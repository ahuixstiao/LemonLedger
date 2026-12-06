package com.ledger.db.service.factory;

import com.baomidou.mybatisplus.extension.service.IService;
import com.ledger.common.result.Result;
import com.ledger.db.entity.FactoryMoldFee;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDate;
import java.util.List;

/**
 * <p>
 * 成衣厂模具费 服务类
 * </p>
 *
 * @author ahui
 * @since 2026-12-06
 */
public interface IFactoryMoldFeeService extends IService<FactoryMoldFee> {

    /**
     * 分页查询模具费
     *
     * @param factoryId   成衣厂ID
     * @param startDate   开模日期起
     * @param endDate     开模日期止
     * @param status      结算状态 0未结算 1已结算
     * @param currentPage 当前页
     * @param pageSize    每页条数
     * @return result
     */
    Result<Object> queryMoldFeeList(Integer factoryId, String startDate, String endDate,
                                    Integer status, Integer currentPage, Integer pageSize);

    /**
     * 新增模具费
     *
     * @param moldFee 模具费实体
     * @return result
     */
    Result<Object> saveMoldFee(FactoryMoldFee moldFee);

    /**
     * 修改模具费（已结算的不允许改）
     *
     * @param moldFee 模具费实体
     * @return result
     */
    Result<Object> updateMoldFee(FactoryMoldFee moldFee);

    /**
     * 删除模具费（软删除，已结算的不允许删）
     *
     * @param id 模具费ID
     * @return result
     */
    Result<Object> deleteMoldFee(Integer id);

    /**
     * 查询某厂区间内未结算、未删除的模具费（供导出与快照取数）
     *
     * @param factoryId 成衣厂ID
     * @param startDate 开模日期起
     * @param endDate   开模日期止
     * @return 模具费列表
     */
    List<FactoryMoldFee> queryUnsettledByFactory(Integer factoryId, LocalDate startDate, LocalDate endDate);

    /**
     * 上传模具图片
     *
     * @param id   模具费ID
     * @param file 图片文件
     * @return result，data 为新访问路径
     */
    Result<Object> uploadMoldFeeImage(Integer id, MultipartFile file);

    /**
     * 删除模具图片（磁盘文件一起删）
     *
     * @param id 模具费ID
     * @return result
     */
    Result<Object> deleteMoldFeeImage(Integer id);

    /**
     * 按ID批量更新结算状态（结算单结清/作废时联动）
     *
     * @param ids    模具费ID集合
     * @param status 目标状态 0未结算 1已结算
     */
    void markPaidByIds(java.util.Collection<Integer> ids, Integer status);
}
