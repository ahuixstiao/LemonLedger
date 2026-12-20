package com.ledger.db.impl.settlement;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.ledger.common.exception.BizException;
import com.ledger.common.result.Result;
import com.ledger.db.entity.FactoryBillSettlement;
import com.ledger.db.entity.FactoryBillSettlementItem;
import com.ledger.db.entity.FactoryBillSettlementPayment;
import com.ledger.db.entity.FactoryMoldFee;
import com.ledger.db.mapper.FactoryBillMapper;
import com.ledger.db.mapper.FactoryBillSettlementItemMapper;
import com.ledger.db.mapper.FactoryBillSettlementMapper;
import com.ledger.db.mapper.FactoryBillSettlementPaymentMapper;
import com.ledger.db.service.factory.IFactoryBillService;
import com.ledger.db.service.factory.IFactoryMoldFeeService;
import com.ledger.db.service.factory.IFactoryService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.apache.ibatis.builder.MapperBuilderAssistant;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 付款流水：累计付款、余额联动、整笔反结算、版本冲突与作废保护。
 */
@ExtendWith(MockitoExtension.class)
class FactoryBillSettlementPaymentServiceImplTest {

    @BeforeAll
    static void initTableMetadata() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""),
                FactoryBillSettlement.class);
    }

    @Mock
    private FactoryBillSettlementMapper settlementMapper;
    @Mock
    private FactoryBillSettlementItemMapper itemMapper;
    @Mock
    private FactoryBillSettlementPaymentMapper paymentMapper;
    @Mock
    private FactoryBillMapper billMapper;
    @Mock
    private IFactoryMoldFeeService moldFeeService;
    @Mock
    private IFactoryBillService billService;
    @Mock
    private IFactoryService factoryService;

    @InjectMocks
    private FactoryBillSettlementServiceImpl service;

    @Test
    void shouldAppendPaymentAndDerivePartialBalanceFromLedger() {
        FactoryBillSettlement settlement = settlement("100.00", "0.00", FactoryBillSettlement.STATUS_UNPAID, 0);
        stubLedgerOnInsert(settlement, 101L, true);
        FactoryBillSettlementPayment entry = payment(101L, 1, "50.00", LocalDate.of(2026, 12, 20), null);
        when(paymentMapper.selectList(any())).thenReturn(List.of(entry));

        Result<Object> result = service.addPayment(10, new BigDecimal("50"), LocalDate.of(2026, 12, 20),
                "  微信转账  ", 0, "1", "财务小陈");

        assertEquals(200, result.getStatus());
        assertEquals("付款登记成功", result.getMessage());
        assertSame(settlement, result.getData());
        ArgumentCaptor<FactoryBillSettlementPayment> inserted = ArgumentCaptor.forClass(FactoryBillSettlementPayment.class);
        verify(paymentMapper).insert(inserted.capture());
        assertEquals(1, inserted.getValue().getEntryType());
        assertEquals(0, new BigDecimal("50.00").compareTo(inserted.getValue().getAmount()));
        assertEquals("微信转账", inserted.getValue().getRemark());
        assertEquals("1", inserted.getValue().getOperatorId());
        assertEquals("财务小陈", inserted.getValue().getOperatorName());
        assertNull(inserted.getValue().getReversedPaymentId());
        assertEquals(0, new BigDecimal("50.00").compareTo(settlement.getPaidAmount()));
        assertEquals(FactoryBillSettlement.STATUS_PARTIAL, settlement.getStatus());
        assertEquals(LocalDate.of(2026, 12, 20), settlement.getPaidDate());
        assertEquals(1, settlement.getVersion());
        verify(settlementMapper).update(isNull(), any());
        verify(moldFeeService).markPaidByIds(anyList(), eq(FactoryMoldFee.STATUS_UNPAID));
    }

    @Test
    void shouldMarkPaidOnlyWhenLedgerTotalEqualsTotalAmount() {
        FactoryBillSettlement settlement = settlement("100.00", "40.00", FactoryBillSettlement.STATUS_PARTIAL, 2);
        FactoryBillSettlementPayment first = payment(101L, 1, "40.00", LocalDate.of(2026, 12, 10), null);
        stubLedgerOnInsert(settlement, 102L, true);
        FactoryBillSettlementPayment second = payment(102L, 1, "60.00", LocalDate.of(2026, 12, 20), null);
        when(paymentMapper.selectList(any())).thenReturn(List.of(first, second));
        service.addPayment(10, new BigDecimal("60.00"), LocalDate.of(2026, 12, 20), "尾款", 2, "1", "财务小陈");

        assertEquals(0, new BigDecimal("100.00").compareTo(settlement.getPaidAmount()));
        assertEquals(FactoryBillSettlement.STATUS_PAID, settlement.getStatus());
        assertEquals(LocalDate.of(2026, 12, 20), settlement.getPaidDate());
        verify(moldFeeService).markPaidByIds(List.of(), FactoryMoldFee.STATUS_PAID);
    }

    @Test
    void shouldRejectStaleVersionBeforeAppendingAnything() {
        FactoryBillSettlement settlement = settlement("100.00", "20.00", FactoryBillSettlement.STATUS_PARTIAL, 3);
        when(settlementMapper.selectOne(any())).thenReturn(settlement);

        BizException error = assertThrows(BizException.class, () -> service.addPayment(10, new BigDecimal("10"),
                LocalDate.of(2026, 12, 20), null, 2, "1", "财务小陈"));

        assertTrue(error.getMessage().contains("已被其他人更新"));
        verify(paymentMapper, never()).insert(any(FactoryBillSettlementPayment.class));
        verify(settlementMapper, never()).update(any(), any());
    }

    @Test
    void shouldRejectOverpaymentAndLeaveLedgerUntouched() {
        FactoryBillSettlement settlement = settlement("100.00", "85.50", FactoryBillSettlement.STATUS_PARTIAL, 4);
        when(settlementMapper.selectOne(any())).thenReturn(settlement);

        BizException error = assertThrows(BizException.class, () -> service.addPayment(10, new BigDecimal("14.51"),
                LocalDate.of(2026, 12, 20), null, 4, "1", "财务小陈"));

        assertTrue(error.getMessage().contains("未付余额 ¥14.50"));
        verify(paymentMapper, never()).insert(any(FactoryBillSettlementPayment.class));
        verify(settlementMapper, never()).update(any(), any());
    }

    @Test
    void shouldRejectInvalidAmountsAndMissingDateWithoutWriting() {
        FactoryBillSettlement settlement = settlement("100.00", "0.00", FactoryBillSettlement.STATUS_UNPAID, 0);
        when(settlementMapper.selectOne(any())).thenReturn(settlement);
        LocalDate date = LocalDate.of(2026, 12, 20);

        assertTrue(assertThrows(BizException.class, () -> service.addPayment(10, new BigDecimal("0.00"), date,
                null, 0, "1", "财务小陈")).getMessage().contains("必须大于 0"));
        assertTrue(assertThrows(BizException.class, () -> service.addPayment(10, new BigDecimal("-1.00"), date,
                null, 0, "1", "财务小陈")).getMessage().contains("必须大于 0"));
        assertTrue(assertThrows(BizException.class, () -> service.addPayment(10, new BigDecimal("1.234"), date,
                null, 0, "1", "财务小陈")).getMessage().contains("最多保留两位小数"));
        assertTrue(assertThrows(BizException.class, () -> service.addPayment(10, new BigDecimal("10.00"), null,
                null, 0, "1", "财务小陈")).getMessage().contains("请选择付款日期"));
        verify(paymentMapper, never()).insert(any(FactoryBillSettlementPayment.class));
    }

    @Test
    void shouldRejectNewPaymentWhenAlreadyPaidInFull() {
        FactoryBillSettlement settlement = settlement("100.00", "100.00", FactoryBillSettlement.STATUS_PAID, 5);
        when(settlementMapper.selectOne(any())).thenReturn(settlement);

        BizException error = assertThrows(BizException.class, () -> service.addPayment(10, new BigDecimal("1.00"),
                LocalDate.of(2026, 12, 20), null, 5, "1", "财务小陈"));

        assertTrue(error.getMessage().contains("已结清"));
        verify(paymentMapper, never()).insert(any(FactoryBillSettlementPayment.class));
    }

    @Test
    void shouldReverseWholePaymentByAppendingNegativeEntryAndKeepOriginal() {
        FactoryBillSettlement settlement = settlement("100.00", "60.00", FactoryBillSettlement.STATUS_PARTIAL, 3);
        when(settlementMapper.selectOne(any())).thenReturn(settlement);
        FactoryBillSettlementPayment original = payment(101L, 1, "60.00", LocalDate.of(2026, 12, 15), null);
        when(paymentMapper.selectById(101L)).thenReturn(original);
        when(paymentMapper.selectCount(any())).thenReturn(0L);
        stubInsertAssignId(202L);
        when(settlementMapper.update(nullable(FactoryBillSettlement.class), any())).thenReturn(1);
        FactoryBillSettlementPayment reversal = payment(202L, 2, "-60.00", LocalDate.now(), 101L);
        when(paymentMapper.selectList(any())).thenReturn(List.of(original, reversal));

        Result<Object> result = service.reversePayment(10, 101L, "退款：金额登记错了", 3, "2", "财务主管");

        assertEquals(200, result.getStatus());
        assertEquals("已反结算该笔付款", result.getMessage());
        ArgumentCaptor<FactoryBillSettlementPayment> inserted = ArgumentCaptor.forClass(FactoryBillSettlementPayment.class);
        verify(paymentMapper).insert(inserted.capture());
        assertEquals(2, inserted.getValue().getEntryType());
        assertEquals(0, new BigDecimal("-60.00").compareTo(inserted.getValue().getAmount()));
        assertEquals(101L, inserted.getValue().getReversedPaymentId());
        assertEquals("退款：金额登记错了", inserted.getValue().getRemark());
        assertEquals("2", inserted.getValue().getOperatorId());
        assertEquals("财务主管", inserted.getValue().getOperatorName());
        assertEquals(LocalDate.now(), inserted.getValue().getPaidDate());
        assertEquals(0, BigDecimal.ZERO.compareTo(settlement.getPaidAmount()));
        assertEquals(FactoryBillSettlement.STATUS_UNPAID, settlement.getStatus());
        assertNull(settlement.getPaidDate());
        assertEquals("退款：金额登记错了", settlement.getRemark());
        assertEquals(4, settlement.getVersion());
        verify(paymentMapper, never()).deleteById(any());
        verify(paymentMapper, never()).updateById(any(FactoryBillSettlementPayment.class));
        verify(settlementMapper).update(isNull(), any());
        verify(moldFeeService).markPaidByIds(List.of(), FactoryMoldFee.STATUS_UNPAID);
    }

    @Test
    void shouldKeepLatestRemainingPaymentDateAfterReversingAnotherPayment() {
        FactoryBillSettlement settlement = settlement("100.00", "70.00", FactoryBillSettlement.STATUS_PARTIAL, 6);
        when(settlementMapper.selectOne(any())).thenReturn(settlement);
        FactoryBillSettlementPayment first = payment(101L, 1, "30.00", LocalDate.of(2026, 12, 1), null);
        FactoryBillSettlementPayment second = payment(102L, 1, "40.00", LocalDate.of(2026, 12, 10), null);
        when(paymentMapper.selectById(102L)).thenReturn(second);
        when(paymentMapper.selectCount(any())).thenReturn(0L);
        stubInsertAssignId(202L);
        when(settlementMapper.update(nullable(FactoryBillSettlement.class), any())).thenReturn(1);
        FactoryBillSettlementPayment reversal = payment(202L, 2, "-40.00", LocalDate.of(2026, 12, 20), 102L);
        when(paymentMapper.selectList(any())).thenReturn(List.of(first, second, reversal));

        service.reversePayment(10, 102L, "重复登记", 6, "1", "财务小陈");

        assertEquals(0, new BigDecimal("30.00").compareTo(settlement.getPaidAmount()));
        assertEquals(LocalDate.of(2026, 12, 1), settlement.getPaidDate());
        assertEquals(FactoryBillSettlement.STATUS_PARTIAL, settlement.getStatus());
        verify(paymentMapper, never()).updateById(any(FactoryBillSettlementPayment.class));
        verify(paymentMapper, never()).deleteById(any());
    }

    @Test
    void shouldRequireReasonForReversalAndRejectSecondReversalOrNonPayment() {
        FactoryBillSettlement settlement = settlement("100.00", "60.00", FactoryBillSettlement.STATUS_PARTIAL, 3);
        when(settlementMapper.selectOne(any())).thenReturn(settlement);
        LocalDate today = LocalDate.now();

        assertTrue(assertThrows(BizException.class, () -> service.reversePayment(10, 101L, "   ", 3,
                "1", "财务小陈")).getMessage().contains("请填写反结算原因"));
        assertEquals(FactoryBillSettlementPayment.TYPE_REVERSAL, payment(9L, 2, "-20.00", today, 8L).getEntryType());
        when(paymentMapper.selectById(8L)).thenReturn(payment(8L, 2, "-20.00", today, 7L));
        assertTrue(assertThrows(BizException.class, () -> service.reversePayment(10, 8L, "原因", 3,
                "1", "财务小陈")).getMessage().contains("只能对原始付款"));
        FactoryBillSettlementPayment original = payment(101L, 1, "60.00", LocalDate.of(2026, 12, 15), null);
        when(paymentMapper.selectById(101L)).thenReturn(original);
        when(paymentMapper.selectCount(any())).thenReturn(1L);
        assertTrue(assertThrows(BizException.class, () -> service.reversePayment(10, 101L, "重复反结算", 3,
                "1", "财务小陈")).getMessage().contains("已反结算"));
        verify(paymentMapper, never()).insert(any(FactoryBillSettlementPayment.class));
    }

    @Test
    void shouldRejectReversalThatBelongsToAnotherSettlementOrStalePage() {
        FactoryBillSettlement settlement = settlement("100.00", "30.00", FactoryBillSettlement.STATUS_PARTIAL, 2);
        when(settlementMapper.selectOne(any())).thenReturn(settlement);
        FactoryBillSettlementPayment otherSettlementPayment = payment(99L, 1, "30.00", LocalDate.of(2026, 12, 1), null);
        otherSettlementPayment.setSettlementId(11L);
        when(paymentMapper.selectById(99L)).thenReturn(otherSettlementPayment);
        assertTrue(assertThrows(BizException.class, () -> service.reversePayment(10, 99L, "原因", 2,
                "1", "财务小陈")).getMessage().contains("不属于当前结算单"));
        assertTrue(assertThrows(BizException.class, () -> service.reversePayment(10, 99L, "原因", 1,
                "1", "财务小陈")).getMessage().contains("已被其他人更新"));
        verify(paymentMapper, never()).insert(any(FactoryBillSettlementPayment.class));
    }

    @Test
    void shouldBlockVoidWhilePositivePaymentsExistAndAllowVoidAfterFullReversal() {
        FactoryBillSettlement paid = settlement("100.00", "60.00", FactoryBillSettlement.STATUS_PARTIAL, 3);
        when(settlementMapper.selectOne(any())).thenReturn(paid);
        FactoryBillSettlementPayment first = payment(101L, 1, "60.00", LocalDate.of(2026, 12, 15), null);
        when(paymentMapper.selectList(any())).thenReturn(List.of(first));
        assertTrue(assertThrows(BizException.class, () -> service.voidSettlement(10)).getMessage().contains("不能直接作废"));
        verify(settlementMapper, never()).deleteById(10);
        verify(itemMapper, never()).delete(any());

        FactoryBillSettlement zero = settlement("100.00", "0.00", FactoryBillSettlement.STATUS_UNPAID, 4);
        when(settlementMapper.selectOne(any())).thenReturn(zero);
        when(paymentMapper.selectList(any())).thenReturn(List.of(first,
                payment(202L, 2, "-60.00", LocalDate.of(2026, 12, 20), 101L)));
        when(itemMapper.selectList(any())).thenReturn(Collections.emptyList());

        Result<Object> result = service.voidSettlement(10);

        assertEquals(200, result.getStatus());
        verify(settlementMapper).deleteById(10);
        verify(moldFeeService).markPaidByIds(List.of(), FactoryMoldFee.STATUS_UNPAID);
    }

    private void stubLedgerOnInsert(FactoryBillSettlement settlement, long existingId, boolean append) {
        when(settlementMapper.selectOne(any())).thenReturn(settlement);
        stubInsertAssignId(existingId);
        when(settlementMapper.update(nullable(FactoryBillSettlement.class), any())).thenReturn(1);
    }

    private void stubInsertAssignId(long id) {
        when(paymentMapper.insert(any(FactoryBillSettlementPayment.class))).thenAnswer(invocation -> {
            FactoryBillSettlementPayment entry = invocation.getArgument(0);
            entry.setId(id);
            return 1;
        });
    }

    private FactoryBillSettlement settlement(String total, String paid, int status, int version) {
        FactoryBillSettlement settlement = new FactoryBillSettlement();
        settlement.setId(10);
        settlement.setFactoryName("测试成衣厂");
        settlement.setTotalAmount(new BigDecimal(total));
        settlement.setPaidAmount(new BigDecimal(paid));
        settlement.setStatus(status);
        settlement.setVersion(version);
        settlement.setFlag(0);
        return settlement;
    }

    private FactoryBillSettlementPayment payment(long id, int type, String amount, LocalDate date, Long reversedId) {
        FactoryBillSettlementPayment entry = new FactoryBillSettlementPayment();
        entry.setId(id);
        entry.setSettlementId(10L);
        entry.setEntryType(type);
        entry.setAmount(new BigDecimal(amount));
        entry.setPaidDate(date);
        entry.setReversedPaymentId(reversedId);
        return entry;
    }
}
