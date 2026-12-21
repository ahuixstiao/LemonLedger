package com.ledger.db.impl.settlement;

import com.ledger.common.exception.BizException;
import com.ledger.db.entity.FactoryBillSettlement;
import com.ledger.db.entity.FactoryBillSettlementItem;
import com.ledger.db.entity.FactoryMoldFee;
import com.ledger.db.entity.dto.FactoryBillDto;
import com.ledger.db.entity.dto.FactoryBillExportSnapshot;
import com.ledger.db.mapper.FactoryBillMapper;
import com.ledger.db.mapper.FactoryBillSettlementItemMapper;
import com.ledger.db.mapper.FactoryBillSettlementMapper;
import com.ledger.db.service.factory.IFactoryBillService;
import com.ledger.db.service.factory.IFactoryMoldFeeService;
import com.ledger.db.service.factory.IFactoryService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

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
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 导出结算快照的占用校验与事务内编排单元测试。
 */
@ExtendWith(MockitoExtension.class)
class FactoryBillSettlementServiceImplTest {

    private static final Integer FACTORY_ID = 7;
    private static final LocalDate START = LocalDate.of(2026, 12, 1);
    private static final LocalDate END = LocalDate.of(2026, 12, 20);

    @Mock
    private FactoryBillSettlementMapper settlementMapper;
    @Mock
    private FactoryBillSettlementItemMapper itemMapper;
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
    void shouldRejectWholeExportBeforeWritingWhenBillOccupiedByAnotherSettlement() {
        FactoryBillDto bill = bill(11, "100.00", 10);
        when(billMapper.lockFactoryForUpdate(FACTORY_ID)).thenReturn(FACTORY_ID);
        when(billService.exportFactoryBillExcelByCondition(FACTORY_ID, "2026-12-01", "2026-12-20",
                Collections.emptyList(), Collections.emptyList())).thenReturn(List.of(bill));
        when(moldFeeService.queryUnsettledByFactory(FACTORY_ID, START, END)).thenReturn(Collections.emptyList());
        when(settlementMapper.selectOne(any())).thenReturn(null);
        when(itemMapper.selectOtherActiveSettlementIdsByBillIds(List.of(11L), null)).thenReturn(List.of(99L));

        BizException error = assertThrows(BizException.class,
                () -> service.generateSettlementOnExport(FACTORY_ID, START, END,
                        Collections.emptyList(), Collections.emptyList()));

        assertTrue(error.getMessage().contains("#99"));
        assertTrue(error.getMessage().contains("不能重复结算"));
        InOrder order = inOrder(billMapper, billService, itemMapper);
        order.verify(billMapper).lockFactoryForUpdate(FACTORY_ID);
        order.verify(billService).exportFactoryBillExcelByCondition(FACTORY_ID, "2026-12-01", "2026-12-20",
                Collections.emptyList(), Collections.emptyList());
        order.verify(itemMapper).selectOtherActiveSettlementIdsByBillIds(List.of(11L), null);
        verify(settlementMapper, never()).insert(any(FactoryBillSettlement.class));
        verify(settlementMapper, never()).updateById(any(FactoryBillSettlement.class));
        verify(itemMapper, never()).delete(any());
        verify(itemMapper, never()).insert(any(FactoryBillSettlementItem.class));
    }

    @Test
    void shouldRejectWholeExportWhenMoldFeeOccupiedAndExcludeCurrentDraftFromCheck() {
        FactoryBillDto bill = bill(11, "100.00", 10);
        FactoryMoldFee mold = mold(22, "20.00");
        FactoryBillSettlement currentDraft = settlement(7);
        when(billMapper.lockFactoryForUpdate(FACTORY_ID)).thenReturn(FACTORY_ID);
        when(billService.exportFactoryBillExcelByCondition(FACTORY_ID, null, null,
                Collections.emptyList(), Collections.emptyList())).thenReturn(List.of(bill));
        when(moldFeeService.queryUnsettledByFactory(FACTORY_ID, null, null)).thenReturn(List.of(mold));
        when(settlementMapper.selectOne(any())).thenReturn(currentDraft);
        when(itemMapper.selectOtherActiveSettlementIdsByBillIds(List.of(11L), 7L)).thenReturn(Collections.emptyList());
        when(itemMapper.selectOtherActiveSettlementIdsByMoldFeeIds(List.of(22L), 7L)).thenReturn(List.of(105L));

        BizException error = assertThrows(BizException.class,
                () -> service.generateSettlementOnExport(FACTORY_ID, null, null,
                        Collections.emptyList(), Collections.emptyList()));

        assertTrue(error.getMessage().contains("#105"));
        verify(settlementMapper, never()).updateById(any(FactoryBillSettlement.class));
        verify(settlementMapper, never()).insert(any(FactoryBillSettlement.class));
        verify(itemMapper, never()).delete(any());
        verify(itemMapper, never()).insert(any(FactoryBillSettlementItem.class));
    }

    @Test
    void shouldRefreshOwnDraftAndReturnExactRowsWrittenToSnapshot() {
        FactoryBillDto bill = bill(11, "100.00", 10);
        FactoryMoldFee mold = mold(22, "20.00");
        FactoryBillSettlement currentDraft = settlement(7);
        when(billMapper.lockFactoryForUpdate(FACTORY_ID)).thenReturn(FACTORY_ID);
        when(billService.exportFactoryBillExcelByCondition(FACTORY_ID, "2026-12-01", "2026-12-20",
                Collections.emptyList(), Collections.emptyList())).thenReturn(List.of(bill));
        when(moldFeeService.queryUnsettledByFactory(FACTORY_ID, START, END)).thenReturn(List.of(mold));
        when(settlementMapper.selectOne(any())).thenReturn(currentDraft);
        when(itemMapper.selectOtherActiveSettlementIdsByBillIds(List.of(11L), 7L)).thenReturn(Collections.emptyList());
        when(itemMapper.selectOtherActiveSettlementIdsByMoldFeeIds(List.of(22L), 7L)).thenReturn(Collections.emptyList());
        when(settlementMapper.updateById(currentDraft)).thenReturn(1);

        FactoryBillExportSnapshot result = service.generateSettlementOnExport(
                FACTORY_ID, START, END, Collections.emptyList(), Collections.emptyList());

        assertSame(currentDraft, result.getSettlement());
        assertEquals(List.of(bill), result.getBills());
        assertEquals(List.of(mold), result.getMoldFees());
        assertEquals(0, new BigDecimal("120.00").compareTo(currentDraft.getTotalAmount()));
        assertEquals(1, currentDraft.getBillCount());
        assertEquals(10, currentDraft.getTotalQuantity());
        assertEquals("测试成衣厂", currentDraft.getFactoryName());
        verify(settlementMapper).updateById(currentDraft);
        verify(settlementMapper, never()).insert(any(FactoryBillSettlement.class));
        verify(itemMapper).delete(any());
        ArgumentCaptor<FactoryBillSettlementItem> inserted = ArgumentCaptor.forClass(FactoryBillSettlementItem.class);
        verify(itemMapper, org.mockito.Mockito.times(2)).insert(inserted.capture());
        List<FactoryBillSettlementItem> items = inserted.getAllValues();
        assertEquals(0, items.get(0).getFeeType());
        assertEquals(11L, items.get(0).getBillId());
        assertEquals(LocalDate.of(2026, 12, 5), items.get(0).getItemDate());
        assertEquals(0, new BigDecimal("100.00").compareTo(items.get(0).getAmount()));
        assertEquals(1, items.get(1).getFeeType());
        assertEquals(22L, items.get(1).getMoldFeeId());
        assertEquals(LocalDate.of(2026, 12, 10), items.get(1).getItemDate());
        assertEquals(0, new BigDecimal("20.00").compareTo(items.get(1).getAmount()));
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldReturnSettlementItemsOrderedByItemDateThenNaturalBedNumber() {
        FactoryBillSettlementItem later = item(1, LocalDate.of(2026, 12, 12), 0, "3");
        FactoryBillSettlementItem earlierBed10 = item(2, LocalDate.of(2026, 12, 10), 0, "10");
        FactoryBillSettlementItem earlierBed2 = item(3, LocalDate.of(2026, 12, 10), 0, "2");
        FactoryBillSettlementItem earlierBed10Range = item(4, LocalDate.of(2026, 12, 10), 0, "10、12");
        FactoryBillSettlementItem earlierMold = item(5, LocalDate.of(2026, 12, 10), 1, FactoryMoldFee.ROW_LABEL);
        FactoryBillSettlementItem earlierBed100 = item(6, LocalDate.of(2026, 12, 10), 0, "100");
        when(itemMapper.selectList(any())).thenReturn(new ArrayList<>(List.of(
                later, earlierBed100, earlierMold, earlierBed10, earlierBed2, earlierBed10Range)));

        List<FactoryBillSettlementItem> ordered = (List<FactoryBillSettlementItem>) service
                .querySettlementItems(7).getData();

        assertEquals(List.of(3, 2, 4, 6, 5, 1), ordered.stream().map(FactoryBillSettlementItem::getId).toList());
        assertEquals(LocalDate.of(2026, 12, 10), ordered.get(0).getItemDate());
    }

    @Test
    void shouldReturnEmptyResultWithoutSnapshotWhenNothingUnsettled() {
        when(billMapper.lockFactoryForUpdate(FACTORY_ID)).thenReturn(FACTORY_ID);
        when(billService.exportFactoryBillExcelByCondition(FACTORY_ID, null, null,
                Collections.emptyList(), Collections.emptyList())).thenReturn(Collections.emptyList());
        when(moldFeeService.queryUnsettledByFactory(FACTORY_ID, null, null)).thenReturn(Collections.emptyList());

        FactoryBillExportSnapshot result = service.generateSettlementOnExport(
                FACTORY_ID, null, null, Collections.emptyList(), Collections.emptyList());

        assertTrue(result.getBills().isEmpty());
        assertTrue(result.getMoldFees().isEmpty());
        assertNull(result.getSettlement());
        verify(settlementMapper, never()).selectOne(any());
        verify(settlementMapper, never()).insert(any(FactoryBillSettlement.class));
        verify(settlementMapper, never()).updateById(any(FactoryBillSettlement.class));
        verify(itemMapper, never()).insert(any(FactoryBillSettlementItem.class));
    }

    private FactoryBillDto bill(int id, String amount, int quantity) {
        FactoryBillDto dto = new FactoryBillDto();
        dto.setId(id);
        dto.setFactoryName("测试成衣厂");
        dto.setNumber("A-01");
        dto.setStyleNumber("ST-01");
        dto.setCategory("小花");
        dto.setQuantity(quantity);
        dto.setPrice(new BigDecimal("10.00"));
        dto.setBill(new BigDecimal(amount));
        dto.setCreatedDate(LocalDate.of(2026, 12, 5));
        return dto;
    }

    private FactoryBillSettlementItem item(int id, LocalDate itemDate, int feeType, String number) {
        FactoryBillSettlementItem item = new FactoryBillSettlementItem();
        item.setId(id);
        item.setItemDate(itemDate);
        item.setFeeType(feeType);
        item.setNumber(number);
        return item;
    }

    private FactoryMoldFee mold(int id, String fee) {
        FactoryMoldFee moldFee = new FactoryMoldFee();
        moldFee.setId(id);
        moldFee.setMoldName("测试模具");
        moldFee.setStyleNumber("ST-01");
        moldFee.setFee(new BigDecimal(fee));
        moldFee.setMoldDate(LocalDate.of(2026, 12, 10));
        return moldFee;
    }

    private FactoryBillSettlement settlement(int id) {
        FactoryBillSettlement settlement = new FactoryBillSettlement();
        settlement.setId(id);
        settlement.setFactoryId(FACTORY_ID);
        settlement.setStatus(FactoryBillSettlement.STATUS_UNPAID);
        return settlement;
    }
}
