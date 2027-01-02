package com.ledger.api.controller.admin.settlement;

import com.ledger.db.entity.FactoryBillSettlement;
import com.ledger.db.entity.FactoryBillSettlementItem;
import com.ledger.db.service.ISysUserService;
import com.ledger.db.service.settlement.IFactoryBillSettlementService;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 货款结算快照导出 Excel 回归测试。
 */
class AdminSettlementControllerTest {

    @Test
    @DisplayName("导出 Excel 的日期列使用账单实际日期，不是导出当天的明细创建日期")
    void exportUsesItemDateInsteadOfSnapshotCreatedDate() throws Exception {
        IFactoryBillSettlementService settlementService = mock(IFactoryBillSettlementService.class);
        ISysUserService sysUserService = mock(ISysUserService.class);

        LocalDate exportDate = LocalDate.of(2026, 12, 28);
        FactoryBillSettlement settlement = new FactoryBillSettlement();
        settlement.setId(141);
        settlement.setFactoryName("四季果");
        settlement.setStartDate(LocalDate.of(2026, 9, 1));
        settlement.setEndDate(exportDate);

        FactoryBillSettlementItem firstBill = billItem(1, "78", "A1", "压花",
                10, "2.50", "25.00", LocalDate.of(2026, 10, 12), exportDate);
        FactoryBillSettlementItem secondBill = billItem(2, "65-66", "B2", "刮胶",
                5, "5.00", "25.00", LocalDate.of(2026, 10, 8), exportDate);
        FactoryBillSettlementItem moldFee = new FactoryBillSettlementItem();
        moldFee.setId(3);
        moldFee.setNumber("模具费");
        moldFee.setStyleNumber("B2");
        moldFee.setCategory("开模费");
        moldFee.setQuantity(0);
        moldFee.setAmount(new BigDecimal("20.00"));
        moldFee.setFeeType(1);
        moldFee.setMoldDate(LocalDate.of(2026, 11, 5));
        moldFee.setItemDate(LocalDate.of(2026, 11, 5));
        moldFee.setCreatedDate(exportDate);

        when(settlementService.getSettlement(141)).thenReturn(settlement);
        when(settlementService.getSettlementItems(141)).thenReturn(List.of(firstBill, secondBill, moldFee));

        MockHttpServletResponse response = new MockHttpServletResponse();
        new AdminSettlementController(settlementService, sysUserService).exportSnapshot("141", response);

        try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(response.getContentAsByteArray()))) {
            Sheet sheet = workbook.getSheet("账单");
            assertNotNull(sheet);
            Row header = sheet.getRow(0);
            assertEquals("日期", header.getCell(7).getStringCellValue());
            assertEquals("78", sheet.getRow(1).getCell(1).getStringCellValue());
            assertEquals(LocalDate.of(2026, 10, 12), readDate(sheet.getRow(1).getCell(7)));
            assertEquals(LocalDate.of(2026, 10, 8), readDate(sheet.getRow(2).getCell(7)));
            // 模具费行仍取开模日期
            assertEquals(LocalDate.of(2026, 11, 5), readDate(sheet.getRow(7).getCell(7)));
        }
    }

    private FactoryBillSettlementItem billItem(int id, String number, String styleNumber, String category,
                                                int quantity, String price, String amount,
                                                LocalDate billDate, LocalDate createdDate) {
        FactoryBillSettlementItem item = new FactoryBillSettlementItem();
        item.setId(id);
        item.setNumber(number);
        item.setStyleNumber(styleNumber);
        item.setCategory(category);
        item.setQuantity(quantity);
        item.setPrice(new BigDecimal(price));
        item.setAmount(new BigDecimal(amount));
        item.setFeeType(0);
        item.setItemDate(billDate);
        item.setCreatedDate(createdDate);
        return item;
    }

    private LocalDate readDate(Cell cell) {
        if (DateUtil.isCellDateFormatted(cell) || cell.getCellType() == CellType.NUMERIC) {
            return cell.getLocalDateTimeCellValue().toLocalDate();
        }
        String text = cell.getStringCellValue().trim();
        return LocalDate.parse(text.length() >= 10 ? text.substring(0, 10) : text);
    }
}
