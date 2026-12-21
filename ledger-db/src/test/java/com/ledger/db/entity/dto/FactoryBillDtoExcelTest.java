package com.ledger.db.entity.dto;

import cn.idev.excel.FastExcel;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * 账单导出使用共享 DTO，但内部版本号只供列表编辑回传，绝不能出现在导出的 Excel 中。
 */
class FactoryBillDtoExcelTest {

    @Test
    void shouldExportOnlyBusinessColumnsWithoutOptimisticLockVersion() throws IOException {
        FactoryBillDto bill = new FactoryBillDto();
        bill.setFactoryName("测试成衣厂");
        bill.setNumber("12");
        bill.setStyleNumber("TEST-STYLE");
        bill.setCategory("小花");
        bill.setPrice(new BigDecimal("1.2500"));
        bill.setQuantity(10);
        bill.setBill(new BigDecimal("12.50"));
        bill.setCreatedDate(LocalDate.of(2026, 12, 21));
        bill.setVersion(7);

        FactoryBillDto summary = new FactoryBillDto();
        summary.setFactoryName("账单总计");
        summary.setBill(new BigDecimal("12.50"));

        ByteArrayOutputStream output = new ByteArrayOutputStream();
        FastExcel.write(output, FactoryBillDto.class).sheet("账单").doWrite(Arrays.asList(bill, new FactoryBillDto(), summary));

        try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(output.toByteArray()))) {
            Sheet sheet = workbook.getSheetAt(0);
            DataFormatter formatter = new DataFormatter();
            List<String> headers = new ArrayList<>();
            for (Cell cell : sheet.getRow(0)) {
                headers.add(formatter.formatCellValue(cell));
            }

            assertEquals(Arrays.asList("成衣厂名称", "床号", "款式编号", "类型", "单价", "数量", "账单", "日期"), headers);
            assertFalse(headers.stream().anyMatch(header -> "version".equalsIgnoreCase(header.trim())));

            Row firstRow = sheet.getRow(1);
            assertEquals("测试成衣厂", formatter.formatCellValue(firstRow.getCell(0)));
            assertEquals("12", formatter.formatCellValue(firstRow.getCell(1)));
            assertEquals("TEST-STYLE", formatter.formatCellValue(firstRow.getCell(2)));
            assertEquals("小花", formatter.formatCellValue(firstRow.getCell(3)));
            assertEquals(8, firstRow.getLastCellNum());
            assertEquals("账单总计", formatter.formatCellValue(sheet.getRow(3).getCell(0)));
        }

        // 仅排除 Excel 列，不改变列表/编辑并发校验仍使用的版本号。
        assertEquals(7, bill.getVersion());
    }
}
