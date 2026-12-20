package com.ledger.api.controller.admin.factory;

import com.ledger.common.result.Result;
import com.ledger.db.entity.FactoryMoldFee;
import com.ledger.db.impl.factory.ImageStorage;
import com.ledger.db.service.factory.IFactoryMoldFeeService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.MediaTypeFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import javax.servlet.http.HttpServletRequest;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.springframework.util.StringUtils.hasText;

/**
 * <p>
 * 成衣厂模具费控制器：按「成衣厂 + 开模日期」记录开模垫付的费用，
 * 结算和导出账单时自动带上；模具图片存在这里方便回看
 * </p>
 *
 * @author ahui
 * @since 2026-12-06
 */
@RestController
@RequiredArgsConstructor(onConstructor_ = @Autowired)
@RequestMapping("/admin/moldFee")
public class AdminMoldFeeController {

    private final IFactoryMoldFeeService moldFeeService;
    private final ImageStorage imageStorage;

    /**
     * 分页查询成衣厂模具费
     *
     * @param factoryId   成衣厂ID
     * @param startDate   开模日期起
     * @param endDate     开模日期止
     * @param status      结算状态 0未结算 1已结算
     * @param currentPage 当前页
     * @param pageSize    每页条数
     * @return result
     */
    @GetMapping
    public Result<Object> queryMoldFeeList(
            @RequestParam(required = false) String factoryId,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) String status,
            @RequestParam(required = false, defaultValue = "1") String currentPage,
            @RequestParam(required = false, defaultValue = "10") String pageSize) {

        return moldFeeService.queryMoldFeeList(
                parseIntegerParam(factoryId),
                startDate,
                endDate,
                parseIntegerParam(status),
                parseIntegerParam(currentPage, 1),
                parseIntegerParam(pageSize, 10));
    }

    /**
     * 新增模具费
     *
     * @param moldFee 模具费实体
     * @return result
     */
    @PostMapping
    public Result<Object> saveMoldFee(@RequestBody FactoryMoldFee moldFee) {
        return moldFeeService.saveMoldFee(moldFee);
    }

    /**
     * 修改模具费
     *
     * @param id      模具费ID
     * @param moldFee 模具费实体
     * @return result
     */
    @PutMapping("/{id}")
    public Result<Object> updateMoldFee(@PathVariable Integer id, @RequestBody FactoryMoldFee moldFee) {
        moldFee.setId(id);
        return moldFeeService.updateMoldFee(moldFee);
    }

    /**
     * 删除模具费（软删除）
     *
     * @param id 模具费ID
     * @return result
     */
    @DeleteMapping("/{id}")
    public Result<Object> deleteMoldFee(@PathVariable Integer id) {
        return moldFeeService.deleteMoldFee(id);
    }

    /**
     * 上传模具图片
     *
     * @param id   模具费ID
     * @param file 图片文件
     * @return result，data 为新访问路径
     */
    @PostMapping("/{id}/image")
    public Result<Object> uploadMoldFeeImage(@PathVariable Integer id,
                                             @RequestParam("file") MultipartFile file) {
        return moldFeeService.uploadMoldFeeImage(id, file);
    }

    /**
     * 删除模具图片
     *
     * @param id 模具费ID
     * @return result
     */
    @DeleteMapping("/{id}/image")
    public Result<Object> deleteMoldFeeImage(@PathVariable Integer id) {
        return moldFeeService.deleteMoldFeeImage(id);
    }

    /**
     * 读取模具图片文件（静态资源映射失效时的兜底）
     *
     * @param request 请求对象
     * @return 图片响应
     */
    @GetMapping("/imageView/**")
    public ResponseEntity<Resource> viewMoldFeeImage(HttpServletRequest request) {
        String uri = request.getRequestURI();
        String prefix = "/admin/moldFee/imageView/";
        int prefixIndex = uri.indexOf(prefix);
        if (prefixIndex < 0) {
            return ResponseEntity.notFound().build();
        }

        String relativePath = uri.substring(prefixIndex + prefix.length());
        Path targetPath = imageStorage.resolveImageForRead(relativePath);
        if (targetPath == null) {
            return ResponseEntity.notFound().build();
        }

        try {
            Resource resource = new UrlResource(targetPath.toUri());
            if (!resource.exists() || !resource.isReadable()) {
                return ResponseEntity.notFound().build();
            }

            MediaType mediaType = MediaType.parseMediaType(imageStorage.mediaTypeFor(targetPath));

            return ResponseEntity.ok()
                    .contentType(mediaType)
                    .header(HttpHeaders.CACHE_CONTROL, "private, max-age=86400")
                    .header("X-Content-Type-Options", "nosniff")
                    .header("Content-Security-Policy", "default-src 'none'; sandbox")
                    .header("Cross-Origin-Resource-Policy", "same-origin")
                    .body(resource);
        } catch (Exception exception) {
            return ResponseEntity.notFound().build();
        }
    }

    private Integer parseIntegerParam(String value) {
        return parseIntegerParam(value, null);
    }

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
}
