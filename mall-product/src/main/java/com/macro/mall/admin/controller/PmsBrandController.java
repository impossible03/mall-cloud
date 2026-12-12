package com.macro.mall.admin.controller;

import com.macro.mall.common.api.CommonPage;
import com.macro.mall.common.api.CommonResult;
import com.macro.mall.common.log.OperationLog;
import com.macro.mall.admin.dto.PmsBrandParam;
import com.macro.mall.model.PmsBrand;
import com.macro.mall.admin.service.PmsBrandService;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;

import lombok.RequiredArgsConstructor;
/**
 * 商品品牌管理Controller
 * Created by macro on 2018/4/26.
 */
@RestController
@Tag(name = "PmsBrandController", description = "商品品牌管理")
@RequestMapping("/brand")
@RequiredArgsConstructor
public class PmsBrandController {
    private final PmsBrandService brandService;

    @Operation(summary = "获取全部品牌列表")
    @GetMapping("/listAll")
    public CommonResult<List<PmsBrand>> getList() {
        return CommonResult.success(brandService.listAllBrand());
    }

    @Operation(summary = "添加品牌")
    @OperationLog("添加品牌")
    @PostMapping("/create")
    public CommonResult create(@Validated @RequestBody PmsBrandParam pmsBrand) {
        int count = brandService.createBrand(pmsBrand);
        return count == 1 ? CommonResult.success(count) : CommonResult.failed();
    }

    @Operation(summary = "更新品牌")
    @OperationLog("更新品牌")
    @PostMapping("/update/{id}")
    public CommonResult update(@PathVariable Long id,
                               @Validated @RequestBody PmsBrandParam pmsBrandParam) {
        int count = brandService.updateBrand(id, pmsBrandParam);
        return count == 1 ? CommonResult.success(count) : CommonResult.failed();
    }

    @Operation(summary = "删除品牌")
    @OperationLog("删除品牌")
    @GetMapping("/delete/{id}")
    public CommonResult delete(@PathVariable Long id) {
        int count = brandService.deleteBrand(id);
        return count == 1 ? CommonResult.success(count) : CommonResult.failed();
    }

    @Operation(summary = "根据品牌名称分页获取品牌列表")
    @GetMapping("/list")
    public CommonResult<CommonPage<PmsBrand>> getList(@RequestParam(required = false) String keyword,
                                                      @RequestParam(required = false) Integer showStatus,
                                                      @RequestParam(defaultValue = "1") Integer pageNum,
                                                      @RequestParam(defaultValue = "5") Integer pageSize) {
        List<PmsBrand> brandList = brandService.listBrand(keyword,showStatus,pageNum, pageSize);
        return CommonResult.success(CommonPage.restPage(brandList));
    }

    @Operation(summary = "根据编号查询品牌信息")
    @GetMapping("/{id}")
    public CommonResult<PmsBrand> getItem(@PathVariable Long id) {
        return CommonResult.success(brandService.getBrand(id));
    }

    @Operation(summary = "批量删除品牌")
    @OperationLog("批量删除品牌")
    @PostMapping("/delete/batch")
    public CommonResult deleteBatch(@RequestParam List<Long> ids) {
        int count = brandService.deleteBrand(ids);
        if (count > 0) {
            return CommonResult.success(count);
        } else {
            return CommonResult.failed();
        }
    }

    @Operation(summary = "批量更新显示状态")
    @OperationLog("批量更新品牌显示状态")
    @PostMapping("/update/showStatus")
    public CommonResult updateShowStatus(@RequestParam List<Long> ids,
                                   @RequestParam Integer showStatus) {
        int count = brandService.updateShowStatus(ids, showStatus);
        if (count > 0) {
            return CommonResult.success(count);
        } else {
            return CommonResult.failed();
        }
    }

    @Operation(summary = "批量更新厂家制造商状态")
    @OperationLog("批量更新品牌厂家状态")
    @PostMapping("/update/factoryStatus")
    public CommonResult updateFactoryStatus(@RequestParam List<Long> ids,
                                      @RequestParam Integer factoryStatus) {
        int count = brandService.updateFactoryStatus(ids, factoryStatus);
        if (count > 0) {
            return CommonResult.success(count);
        } else {
            return CommonResult.failed();
        }
    }
}
