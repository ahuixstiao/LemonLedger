package com.ledger.db.util;

import cn.hutool.core.util.ObjectUtil;
import cn.hutool.core.util.StrUtil;
import com.ledger.db.mapper.FactoryBillMapper;

import java.time.LocalDate;
import java.util.List;

/**
 * 账单重复校验工具类。
 */
public class BillDuplicateCheckUtil {

    /**
     * 检查指定账单维度在所选日期前后 windowDays 天内是否存在重复账单，并返回重复日期提示。
     *
     * <p>窗口天数来自配置（ledger.bill.duplicate-window-days），不再写死 20：
     * 改一次配置就能调整松紧，返工、补做这类确实需要重复记账的情况由调用方用"确认后强制保存"放行。</p>
     *
     * @param billMapper    账单 Mapper（通过 batch 关联厂、床号、款式）
     * @param factoryId     工厂ID
     * @param number        床号
     * @param styleNumber   款式编号
     * @param pieceRateId   计件单价ID
     * @param selectedDate  所选日期
     * @param excludeBillId 需要排除的账单ID，新增时传 null，修改时传当前账单ID
     * @param windowDays    前后各查多少天
     * @return 重复日期提示；若无重复返回空字符串
     */
    public static String findDuplicateBillDates(
            FactoryBillMapper billMapper,
            Integer factoryId,
            String number,
            String styleNumber,
            Integer pieceRateId,
            LocalDate selectedDate,
            Integer excludeBillId,
            int windowDays
    ) {
        if (ObjectUtil.isNull(billMapper) || ObjectUtil.isNull(factoryId) || StrUtil.isBlank(number)
                || StrUtil.isBlank(styleNumber)
                || ObjectUtil.isNull(pieceRateId) || ObjectUtil.isNull(selectedDate) || windowDays < 0) {
            return StrUtil.EMPTY;
        }

        LocalDate startDate = selectedDate.minusDays(windowDays);
        LocalDate endDate = selectedDate.plusDays(windowDays);

        List<LocalDate> duplicateDates = billMapper.selectDuplicateBillDates(
                factoryId, number.trim(), styleNumber.trim(), pieceRateId, startDate, endDate, excludeBillId);
        if (ObjectUtil.isEmpty(duplicateDates)) {
            return StrUtil.EMPTY;
        }

        return duplicateDates.stream()
                .filter(ObjectUtil::isNotNull)
                .distinct()
                .sorted()
                .map(LocalDate::toString)
                .reduce((left, right) -> left + "、" + right)
                .orElse(StrUtil.EMPTY);
    }
}
