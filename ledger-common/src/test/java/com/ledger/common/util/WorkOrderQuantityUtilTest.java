package com.ledger.common.util;

import com.ledger.common.exception.BizException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorkOrderQuantityUtilTest {

    @Test
    @DisplayName("历史数据或未传倍数默认按 1 倍，不会自动翻倍")
    void normalize_nullOrSingle_defaultsToOne() {
        assertEquals(1, WorkOrderQuantityUtil.normalizeClaimMultiplier(null));
        assertEquals(1, WorkOrderQuantityUtil.normalizeClaimMultiplier(1));
        assertEquals(2, WorkOrderQuantityUtil.normalizeClaimMultiplier(2));
    }

    @Test
    @DisplayName("只允许 1 或 2 倍")
    void normalize_invalidMultiplier_rejected() {
        BizException zero = assertThrows(BizException.class,
                () -> WorkOrderQuantityUtil.normalizeClaimMultiplier(0));
        BizException three = assertThrows(BizException.class,
                () -> WorkOrderQuantityUtil.normalizeClaimMultiplier(3));
        assertEquals("认领倍数只能为 1 或 2", zero.getMessage());
        assertEquals("认领倍数只能为 1 或 2", three.getMessage());
    }

    @Test
    @DisplayName("未勾选 ×2 时，工单数量和账单数量一致")
    void billQuantity_single_equalsClaimQuantity() {
        assertEquals(10, WorkOrderQuantityUtil.resolveBillQuantity(10, null));
        assertEquals(10, WorkOrderQuantityUtil.resolveBillQuantity(10, 1));
        // 未勾选时即使总数是偶数也不猜倍数：20 就是 20，不会擅自按 ×2 拆成 10。
        assertEquals(20, WorkOrderQuantityUtil.resolveBillQuantity(20, 1));
    }

    @Test
    @DisplayName("勾选 ×2 只翻倍工单数量：可认领 20 件的账单数量仍为基础数量 10")
    void billQuantity_doubled_usesBaseQuantity() {
        assertEquals(10, WorkOrderQuantityUtil.resolveBillQuantity(20, 2));
        assertEquals(5, WorkOrderQuantityUtil.resolveBillQuantity(10, 2));
        assertEquals(1, WorkOrderQuantityUtil.resolveBillQuantity(2, 2));
    }

    @Test
    @DisplayName("无法均分成基础数量的奇数工单被拒绝")
    void billQuantity_oddDoubledQuantity_rejected() {
        BizException ex = assertThrows(BizException.class,
                () -> WorkOrderQuantityUtil.resolveBillQuantity(11, 2));
        assertTrue(ex.getMessage().contains("整除"));
    }

    @Test
    @DisplayName("非正数不能作为工单数量")
    void billQuantity_nonPositive_rejected() {
        assertThrows(BizException.class, () -> WorkOrderQuantityUtil.resolveBillQuantity(null, 1));
        assertThrows(BizException.class, () -> WorkOrderQuantityUtil.resolveBillQuantity(0, 1));
        assertThrows(BizException.class, () -> WorkOrderQuantityUtil.resolveBillQuantity(-10, 2));
    }
}
