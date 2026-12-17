package com.ledger.api.controller.employee.factory;

import com.ledger.common.result.Result;
import com.ledger.db.service.factory.IFactoryPieceRateService;
import com.ledger.db.service.factory.IFactoryStyleService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * @Author: ahui
 * @Description: 员工端成衣厂样板查询控制器
 * @DateTime: 2026/3/7
 **/
@RestController
@RequiredArgsConstructor(onConstructor_ = @Autowired)
@RequestMapping("/emp/factoryPieceRate")
public class EmpFactoryPieceRateController {

    private final IFactoryStyleService factoryStyleService;

    private final IFactoryPieceRateService factoryPieceRateService;

    /**
     * 员工端：选择成衣厂后，带出该厂仍在使用的计件项（款式、工作类型、单价）。
     * 工单的款式、工作类型和单价均以这里返回的计件项为准，不能由前端自行指定。
     */
    @GetMapping("/options")
    public Result<Object> queryPieceRateOptions(@RequestParam Integer factoryId) {
        if (factoryId == null || factoryId <= 0) {
            return Result.fail("请选择成衣厂");
        }
        return factoryPieceRateService.queryPieceRateOptionsByFactoryId(factoryId, 0);
    }

    /**
     * 员工端：按款式编号查询样板图片列表，仅返回款式编号和图片路径。
     * 款式与图片现在统一存在 factory_style，所以这里直接查款式服务。
     *
     * @param styleNumber 款式编号（可为空，支持模糊匹配）
     * @param flag        删除状态，默认0（仅正常数据）
     * @return result
     */
    @GetMapping("/sampleList")
    public Result<Object> querySampleListByStyleNumber(
            @RequestParam(required = false) String styleNumber,
            @RequestParam(required = false, defaultValue = "0") String flag) {

        Integer parsedFlag = parseIntegerParam(flag, 0);
        String normalizedStyleNumber = StringUtils.hasText(styleNumber) ? styleNumber.trim() : null;
        return factoryStyleService.querySampleListByStyleNumber(normalizedStyleNumber, parsedFlag);
    }

    /**
     * 将字符串参数解析为整数，解析失败时返回默认值。
     *
     * @param value        参数值
     * @param defaultValue 默认值
     * @return 解析后的整数
     */
    private Integer parseIntegerParam(String value, Integer defaultValue) {
        if (!StringUtils.hasText(value)) {
            return defaultValue;
        }
        try {
            return Integer.valueOf(value.trim());
        } catch (NumberFormatException exception) {
            return defaultValue;
        }
    }
}
