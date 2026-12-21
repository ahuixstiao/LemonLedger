package com.ledger.db.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ledger.db.entity.Job;
import com.ledger.db.entity.dto.EmployeeRankDTO;
import com.ledger.db.entity.dto.JobDTO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * <p>
 * 工作内容表 Mapper 接口
 * </p>
 *
 * @author ahui
 * @since 2025-10-02
 */
@Mapper
public interface JobMapper extends BaseMapper<Job> {

    /**
     * 根据员工ID查询员工工作信息
     *
     * @param page       分页参数
     * @param employeeId 员工ID
     * @param startDate  开始日期
     * @param endDate    结束日期
     * @param factoryId   指定工厂
     * @param number      指定床号
     * @param categoryId  指定工作类型
     * @param sortField   排序字段（仅支持 quantity）
     * @param sortOrder   排序方向 asc / desc
     * @return 以分页后的方式返回工作信息列表
     */
    Page<JobDTO> selectJobListByCondition(
            Page<JobDTO> page,
            @Param("employeeId") Integer employeeId,
            @Param("startDate") String startDate,
            @Param("endDate") String endDate,
            @Param("factoryId") Integer factoryId,
            @Param("number") String number,
            @Param("categoryId") Integer categoryId,
            @Param("flag") Integer flag,
            @Param("sortField") String sortField,
            @Param("sortOrder") String sortOrder);


    /**
     * 根据员工ID统计薪水
     * @param employeeId 员工ID
     * @param startDate 开始日期
     * @param endDate 结束日期
     * @param flag 删除状态 0否 1是
     * @return BigDecimal 薪水总额
     */
    JobDTO calculateSalaryByEmployeeIdAndDate(
            @Param("employeeId") Integer employeeId,
            @Param("startDate") String startDate,
            @Param("endDate") String endDate,
            @Param("flag") Integer flag);


    /**
     * 员工产能排行：区间内按员工汇总件数、工资、出勤天数与两道工序的件数。
     *
     * @param employeeId 员工ID，可为空
     * @param startDate 起始日期 yyyy-MM-dd
     * @param endDate   结束日期 yyyy-MM-dd
     * @return list，按件数倒序
     */
    List<EmployeeRankDTO> selectEmployeeRank(
            @Param("employeeId") Integer employeeId,
            @Param("startDate") String startDate,
            @Param("endDate") String endDate
    );

    /**
     * 取工单下各工作方式已认领数量的最大值（以 job 明细为准，不依赖工单上的计数列）。
     *
     * @param workOrderId 工单ID
     * @return 已认领数量最大值；没有认领记录时为 0
     */
    @Select("SELECT COALESCE(MAX(total), 0) FROM ("
            + "SELECT SUM(quantity) AS total FROM job "
            + "WHERE work_order_id = #{workOrderId} AND flag = 0 GROUP BY mode_id"
            + ") t")
    Integer selectMaxClaimedQuantity(@Param("workOrderId") Integer workOrderId);
}
