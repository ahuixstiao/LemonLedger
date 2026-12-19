package com.ledger.common.util;

import com.ledger.common.exception.BizException;

/**
 * 工单数量与认领倍数口径。
 *
 * <p>工单 quantity 是员工可认领、可计薪的总数量；认领倍数只放大这一份数量。
 * 成衣厂账单的数量始终是基础数量（工单总数量 ÷ 认领倍数），与工单可认领数量分开。</p>
 */
public final class WorkOrderQuantityUtil {

    /** 不翻倍：工单可认领数量等于基础数量。 */
    public static final int SINGLE = 1;

    /** 仅工单可认领数量 ×2，账单仍按基础数量。 */
    public static final int DOUBLE = 2;

    private WorkOrderQuantityUtil() {
    }

    /**
     * 缺省按 1 倍处理；显式传入时只接受 1 或 2。
     */
    public static int normalizeClaimMultiplier(Integer claimMultiplier) {
        if (claimMultiplier == null) {
            return SINGLE;
        }
        if (claimMultiplier != SINGLE && claimMultiplier != DOUBLE) {
            throw new BizException("认领倍数只能为 1 或 2");
        }
        return claimMultiplier;
    }

    /**
     * 计算成衣厂账单的计费数量。
     *
     * @param claimQuantity 工单可认领总数量（落库的 job_work_order.quantity）
     * @param claimMultiplier 认领倍数；历史数据为空时按 1
     * @return 基础数量，也是自动账单的 quantity
     */
    public static int resolveBillQuantity(Integer claimQuantity, Integer claimMultiplier) {
        int multiplier = normalizeClaimMultiplier(claimMultiplier);
        if (claimQuantity == null || claimQuantity <= 0) {
            throw new BizException("工单数量必须大于 0");
        }
        if (claimQuantity % multiplier != 0) {
            throw new BizException("工单数量必须能被认领倍数 " + multiplier + " 整除，请调整数量");
        }
        return claimQuantity / multiplier;
    }
}
