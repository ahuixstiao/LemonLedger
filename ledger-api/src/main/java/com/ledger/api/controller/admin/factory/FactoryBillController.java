package com.ledger.api.controller.admin.factory;

import com.ledger.common.result.Result;
import com.ledger.db.entity.FactoryBillSettlement;
import com.ledger.db.entity.dto.FactoryBillExportSnapshot;
import com.ledger.db.entity.dto.FactoryBillSaveDto;
import com.ledger.db.service.factory.IFactoryBillService;
import com.ledger.db.service.settlement.IFactoryBillSettlementService;

import lombok.RequiredArgsConstructor;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import javax.validation.constraints.NotNull;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

import static org.springframework.util.StringUtils.hasText;

/**
 * @Author: ahui
 * @Description: 成衣厂账单控制器
 * @DateTime: 2025/10/16 - 11:33
 **/
@RestController
@RequiredArgsConstructor(onConstructor_ = @Autowired)
@RequestMapping("/admin/factoryBill")
@Validated
public class FactoryBillController {

    private final IFactoryBillService factoryBillService;

    private final IFactoryBillSettlementService factoryBillSettlementService;

    /**
     * 按条件查询成衣厂账单列表  如果不传递参数则默认查询全部成衣厂账单列表
     *
     * @param factoryId   工厂ID
     * @param number      床号
     * @param styleNumber 款式编号（计件单价表）
     * @param flag        删除状态 0否 1是
     * @return result
     */
    @GetMapping
    public Result<Object> queryFactoryBillListByCondition(
            @RequestParam(required = false) Integer factoryId,
            @RequestParam(required = false) String number,
            @RequestParam(required = false) String styleNumber,
            @RequestParam(required = false) String category,
            @RequestParam(required = false, defaultValue = "0") Integer flag,
            @RequestParam(required = false) Integer settlementStatus,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false, defaultValue = "1") Integer currentPage,
            @RequestParam(required = false, defaultValue = "5") Integer pageSize

    ) {
        return factoryBillService.queryFactoryBillListByCondition(
                factoryId, number, styleNumber, category, flag,
                settlementStatus,
                startDate, endDate, currentPage, pageSize);
    }

    /**
     * 统计成衣厂账单。
     * 后续导出明细时，日期排序按月份聚合，不再按具体日期排序。
     *
     * @param factoryId 成衣厂ID
     * @param startDate 起止日期
     * @param endDate   起止日期
     * @param flag      状态
     * @return result
     */
    @GetMapping("/bill/{factoryId}")
    public Result<Object> statisticalFactoryBill(
            @PathVariable @NotNull String factoryId,
            @RequestParam(required = false) String startDate, @RequestParam(required = false) String endDate,
            @RequestParam(required = false, defaultValue = "0") String flag) {

        Integer parsedFactoryId = parseIntegerParam(factoryId);
        Integer parsedFlag = parseIntegerParam(flag, 0);

        if (parsedFactoryId == null) {
            return Result.fail("工厂ID格式错误");
        }

        return factoryBillService.statisticalBill(parsedFactoryId, startDate, endDate, parsedFlag);
    }

    /**
     * 按成衣厂和计算区间统计未结费用，生成或刷新未结清结算单快照。
     *
     * <p>这里只返回结算结果，不再直接写 Excel 响应；Excel 导出统一由货款结算按快照完成。</p>
     *
     * @param factoryId  成衣厂ID
     * @param startDate  统计起始日期，可为空
     * @param endDate    统计截止日期，可为空
     * @param sortFields 明细排序字段，可为空
     * @param sortOrders 明细排序方向，可为空
     * @return 已生成或刷新的结算单
     */
    @PostMapping("/settlement/{factoryId}")
    public Result<Object> generateFactoryBillSettlement(
            @PathVariable @NotNull String factoryId,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) String sortFields,
            @RequestParam(required = false) String sortOrders
    ) {
        Integer parsedFactoryId = parseIntegerParam(factoryId);
        if (parsedFactoryId == null) {
            return Result.fail("工厂ID格式错误");
        }

        List<String> parsedSortFields = splitCsv(sortFields);
        List<String> parsedSortOrders = splitCsv(sortOrders);
        LocalDate parsedStartDate = parseOptionalDate(startDate);
        LocalDate parsedEndDate = parseOptionalDate(endDate);

        // 锁厂、读取最新未结费用、校验占用并落快照都在同一事务内完成。
        FactoryBillExportSnapshot snapshot = factoryBillSettlementService.generateSettlementOnExport(
                parsedFactoryId, parsedStartDate, parsedEndDate, parsedSortFields, parsedSortOrders);
        if (snapshot == null || snapshot.getSettlement() == null) {
            return Result.fail("这个区间没有可生成结算单的账单，可能已经全部结清；已结清的请到「货款结算」页面点击「Excel」导出");
        }

        FactoryBillSettlement settlement = snapshot.getSettlement();
        String amount = settlement.getTotalAmount() == null ? "0.00" : settlement.getTotalAmount().toPlainString();
        return Result.ok("结算单已生成（结算金额 ¥" + amount + "），可到「货款结算」页面点击「Excel」导出账单", settlement);
    }

    /**
     * 保存成衣厂账单信息
     *
     * @param bill 成衣厂账单实体
     * @return result
     */
    @PostMapping
    public Result<Object> saveFactoryBillInfo(
            @RequestBody FactoryBillSaveDto bill,
            @RequestParam(required = false, defaultValue = "false") boolean confirmDuplicate) {
        return factoryBillService.saveFactoryBillInfo(bill, confirmDuplicate);
    }

    /**
     * 更新成衣厂账单信息
     *
     * @param bill 成衣厂账单实体
     * @return result
     */
    @PutMapping("/{id}")
    public Result<Object> updateFactoryBillInfo(
            @PathVariable Integer id,
            @RequestBody FactoryBillSaveDto bill,
            @RequestParam(required = false, defaultValue = "false") boolean confirmDuplicate) {
        bill.setId(id);
        return factoryBillService.updateFactoryBillInfo(bill, confirmDuplicate);
    }

    /**
     * 删除成衣厂账单信息
     *
     * @param id 账单ID
     * @return result
     */
    @DeleteMapping("/{id}")
    public Result<Object> deleteFactoryBillInfo(@PathVariable @NotNull Integer id) {
        return factoryBillService.deleteFactoryBillInfo(id);
    }

    /**
     * 按成衣厂统计毛利（账单收入 - 工资支出）。
     *
     * <p>两个日期都不传时按「本月 1 号到今天」。
     * 结果按毛利从高到低排，前端直接渲染成一张表。</p>
     *
     * @param startDate 起始日期 yyyy-MM-dd，可为空
     * @param endDate   结束日期 yyyy-MM-dd，可为空
     * @return result
     */
    @GetMapping("/gross")
    public Result<Object> queryGrossProfit(
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate) {
        return factoryBillService.queryGrossProfit(startDate, endDate);
    }

    /**
     * 毛利趋势：按天返回区间内的账单收入、工资支出与毛利。
     *
     * <p>不传日期时按最近 30 天；指定成衣厂时只算这一家。
     * 前端用这些点画折线图，总量也一并返回。</p>
     *
     * @param factoryId 成衣厂ID，可为空
     * @param startDate 起始日期 yyyy-MM-dd，可为空
     * @param endDate   结束日期 yyyy-MM-dd，可为空
     * @return result
     */
    @GetMapping("/gross/trend")
    public Result<Object> queryGrossTrend(
            @RequestParam(required = false) String factoryId,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate) {
        return factoryBillService.queryGrossTrend(parseIntegerParam(factoryId), startDate, endDate);
    }

    /**
     * 将请求参数解析为 Integer，解析失败时返回 null。
     *
     * @param value 原始参数
     * @return 解析后的整数
     */
    private LocalDate parseOptionalDate(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(value.trim());
        } catch (Exception e) {
            return null;
        }
    }

    private Integer parseIntegerParam(String value) {
        return parseIntegerParam(value, null);
    }

    /**
     * 将请求参数解析为 Integer，空值或非法值时返回默认值。
     *
     * @param value        原始参数
     * @param defaultValue 默认值
     * @return 解析后的整数
     */
    private Integer parseIntegerParam(String value, Integer defaultValue) {
        if (!hasText(value)) {
            return defaultValue;
        }
        try {
            return Integer.valueOf(value.trim());
        } catch (NumberFormatException exception) {
            return defaultValue;
        }
    }

    /**
     * 将逗号分隔字符串拆分为去空白后的列表。
     *
     * @param csv 逗号分隔字符串
     * @return 拆分后的列表
     */
    private List<String> splitCsv(String csv) {
        if (!hasText(csv)) {
            return Collections.emptyList();
        }
        return Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(item -> !item.isEmpty())
                .collect(Collectors.toList());
    }


    /**
     * 账单与认领对账：按床列出区间内的账单数量/金额、认领数量/工资与差额。
     *
     * @param factoryId 成衣厂ID，可为空
     * @param startDate 起始日期 yyyy-MM-dd，可为空
     * @param endDate   结束日期 yyyy-MM-dd，可为空
     * @return result
     */
    @GetMapping("/reconcile")
    public Result<Object> queryReconcile(
            @RequestParam(required = false) String factoryId,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate) {
        return factoryBillService.queryReconcile(parseIntegerParam(factoryId), startDate, endDate);
    }
}
