package com.ledger.db.impl.rank;

import com.ledger.common.exception.BizException;
import com.ledger.common.result.Result;
import com.ledger.db.entity.dto.EmployeeRankDTO;
import com.ledger.db.mapper.JobMapper;
import com.ledger.db.service.rank.IAdminRankService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static org.springframework.util.StringUtils.hasText;

/**
 * 员工产能排行实现。
 *
 * <p>工序件数、工资、出勤天数按每条工作记录汇总：压花和刮胶分别是各自的一道工序，
 * 不做成品折算，也不把团队完成量算到个人。平均工序单价（元/道）= 工资 ÷ 工序件数，
 * 为按件数加权的平均值。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor(onConstructor_ = {@Autowired})
public class AdminRankServiceImpl implements IAdminRankService {

    private final JobMapper jobMapper;

    /** 按日期范围统计员工产能排行，汇总工序件数与工资并计算平均工序单价和总计。 */
    @Override
    public Result<Object> queryEmployeeRank(Integer employeeId, String startDate, String endDate) {
        LocalDate today = LocalDate.now();
        LocalDate start = LocalDate.parse(Objects.requireNonNullElse(
                normalizeDateParam(startDate), today.minusDays(29).toString()));
        LocalDate end = LocalDate.parse(Objects.requireNonNullElse(
                normalizeDateParam(endDate), today.toString()));
        if (start.isAfter(end)) {
            throw new BizException("开始日期不能晚于结束日期");
        }

        List<EmployeeRankDTO> rows = jobMapper.selectEmployeeRank(employeeId, start.toString(), end.toString());

        BigDecimal totalSalary = BigDecimal.ZERO;
        long totalQuantity = 0;
        for (EmployeeRankDTO row : rows) {
            totalQuantity += Objects.requireNonNullElse(row.getQuantity(), 0);
            totalSalary = totalSalary.add(Objects.requireNonNullElse(row.getSalary(), BigDecimal.ZERO));
            // 平均工序单价（元/道）：工序件数为 0 时留空，前端显示「–」
            row.setAvgPrice(row.getQuantity() != null && row.getQuantity() > 0
                    ? row.getSalary().divide(BigDecimal.valueOf(row.getQuantity()), 2, RoundingMode.HALF_UP)
                    : null);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("startDate", start.toString());
        result.put("endDate", end.toString());
        result.put("people", rows.size());
        result.put("totalQuantity", totalQuantity);
        result.put("totalSalary", totalSalary);
        result.put("rows", rows);
        return Result.ok(result);
    }

    /**
     * 规整日期参数：空值/空串/"0" 视为未传，非法日期也视为未传。
     */
    private String normalizeDateParam(String dateParam) {
        if (!hasText(dateParam)) {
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
}
