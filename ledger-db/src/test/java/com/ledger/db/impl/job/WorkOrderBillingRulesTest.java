package com.ledger.db.impl.job;

import com.ledger.common.exception.BizException;
import com.ledger.db.entity.JobWorkOrder;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 共用账单的归属判断测试。
 */
class WorkOrderBillingRulesTest {

    private static JobWorkOrder order(Integer factoryId, String number, Integer pieceRateId) {
        JobWorkOrder workOrder = new JobWorkOrder();
        workOrder.setFactoryId(factoryId);
        workOrder.setNumber(number);
        workOrder.setPieceRateId(pieceRateId);
        return workOrder;
    }

    @Test
    void shouldDefaultBlankOrUnspecifiedBillingActionToAuto() {
        assertEquals("AUTO", JobWorkOrderServiceImpl.normalizeBillingAction(null));
        assertEquals("AUTO", JobWorkOrderServiceImpl.normalizeBillingAction("  "));
        assertEquals("AUTO", JobWorkOrderServiceImpl.normalizeBillingAction(" auto "));
    }

    @Test
    void shouldNormalizeExplicitBillingActions() {
        assertEquals("LINK", JobWorkOrderServiceImpl.normalizeBillingAction(" link "));
        assertEquals("SEPARATE", JobWorkOrderServiceImpl.normalizeBillingAction("Separate"));
        assertEquals("USE_MANUAL", JobWorkOrderServiceImpl.normalizeBillingAction(" use_manual "));
    }

    @Test
    void shouldTreatManualBillReferenceAsBillingIdentityForLinkedEdits() {
        JobWorkOrder original = order(3, "U-01", 7);
        original.setManualBillId(42);
        JobWorkOrder updated = order(3, "U-01", 7);
        updated.setQuantity(20);
        updated.setCategoryId(2);
        updated.setClaimMultiplier(2);
        assertFalse(JobWorkOrderServiceImpl.linkedRequestChangesIdentity(original, updated));
        assertTrue(JobWorkOrderServiceImpl.linkedRequestChangesIdentity(original, order(4, "U-01", 7)));
        assertTrue(JobWorkOrderServiceImpl.linkedRequestChangesIdentity(original, order(3, "U-02", 7)));
        assertTrue(JobWorkOrderServiceImpl.linkedRequestChangesIdentity(original, order(3, "U-01", 8)));
    }

    @Test
    void shouldRejectUnknownBillingAction() {
        BizException error = assertThrows(BizException.class,
                () -> JobWorkOrderServiceImpl.normalizeBillingAction("MERGE"));
        assertTrue(error.getMessage().contains("账单处理方式不正确"));
    }

    @Test
    void shouldAllowLinkedWorkOrderToEditItsOwnQuantityOrCategory() {
        JobWorkOrder original = order(3, "U-01", 7);
        JobWorkOrder updated = order(3, "U-01", 7);
        updated.setQuantity(15);
        updated.setCategoryId(2);
        updated.setClaimMultiplier(2);

        assertFalse(JobWorkOrderServiceImpl.linkedRequestChangesIdentity(original, updated));
    }

    @Test
    void shouldNotMistakePartialUpdateWithoutPieceRateForIdentityChange() {
        JobWorkOrder original = order(3, "U-01", 7);
        JobWorkOrder partialUpdate = order(3, " U-01 ", null);

        assertFalse(JobWorkOrderServiceImpl.linkedRequestChangesIdentity(original, partialUpdate));
    }

    @Test
    void shouldRejectLinkedWorkOrderMovingFactoryOrChangingRate() {
        JobWorkOrder original = order(3, "U-01", 7);

        assertTrue(JobWorkOrderServiceImpl.linkedRequestChangesIdentity(original, order(4, "U-01", 7)));
        assertTrue(JobWorkOrderServiceImpl.linkedRequestChangesIdentity(original, order(3, "U-02", 7)));
        assertTrue(JobWorkOrderServiceImpl.linkedRequestChangesIdentity(original, order(3, "U-01", 8)));
    }

    @Test
    void shouldProtectPrimaryWorkOrderBillingIdentityWhenItHasLinkedOrders() {
        JobWorkOrder original = order(3, "U-01", 7);
        JobWorkOrder updated = order(3, "U-01", 7);
        updated.setQuantity(15);
        updated.setCategoryId(2);
        assertFalse(JobWorkOrderServiceImpl.changesBillingIdentity(original, updated));

        assertTrue(JobWorkOrderServiceImpl.changesBillingIdentity(original, order(4, "U-01", 7)));
        assertTrue(JobWorkOrderServiceImpl.changesBillingIdentity(original, order(3, "U-02", 7)));
        assertTrue(JobWorkOrderServiceImpl.changesBillingIdentity(original, order(3, "U-01", null)));
    }

    @Test
    void shouldIgnoreOuterWhitespaceAroundUnchangedWorkOrderNumber() {
        JobWorkOrder original = order(3, "U-01", 7);
        JobWorkOrder updated = order(3, "  U-01  ", 7);

        assertFalse(JobWorkOrderServiceImpl.changesBillingIdentity(original, updated));
    }
}
