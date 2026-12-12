package com.macro.mall.admin.controller;

import com.macro.mall.common.api.CommonPage;
import com.macro.mall.common.api.CommonResult;
import com.macro.mall.common.log.OperationLog;
import com.macro.mall.common.web.annotation.RepeatSubmit;
import com.macro.mall.admin.dto.*;
import com.macro.mall.model.OmsOrder;
import com.macro.mall.admin.service.OmsOrderService;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.web.bind.annotation.*;

import java.util.List;

import lombok.RequiredArgsConstructor;
/**
 * 订单管理Controller
 * Created by macro on 2018/10/11.
 */
@RestController
@Tag(name = "OmsOrderController", description = "订单管理")
@RequestMapping("/order")
@RequiredArgsConstructor
public class OmsOrderController {
    private final OmsOrderService orderService;

    @Operation(summary = "查询订单")
    @GetMapping("/list")
    public CommonResult<CommonPage<OmsOrder>> list(OmsOrderQueryParam queryParam,
                                                   @RequestParam(defaultValue = "5") Integer pageSize,
                                                   @RequestParam(defaultValue = "1") Integer pageNum) {
        List<OmsOrder> orderList = orderService.list(queryParam, pageSize, pageNum);
        return CommonResult.success(CommonPage.restPage(orderList));
    }

    @Operation(summary = "批量发货")
    @OperationLog("批量发货")
    @RepeatSubmit(interval = 3)
    @PostMapping("/update/delivery")
    public CommonResult delivery(@RequestBody List<OmsOrderDeliveryParam> deliveryParamList) {
        int count = orderService.delivery(deliveryParamList);
        if (count > 0) {
            return CommonResult.success(count);
        }
        return CommonResult.failed();
    }

    @Operation(summary = "批量关闭订单")
    @OperationLog("批量关闭订单")
    @RepeatSubmit(interval = 3)
    @PostMapping("/update/close")
    public CommonResult close(@RequestParam List<Long> ids, @RequestParam String note) {
        int count = orderService.close(ids, note);
        if (count > 0) {
            return CommonResult.success(count);
        }
        return CommonResult.failed();
    }

    @Operation(summary = "批量删除订单")
    @OperationLog("批量删除订单")
    @RepeatSubmit(interval = 3)
    @PostMapping("/delete")
    public CommonResult delete(@RequestParam List<Long> ids) {
        int count = orderService.delete(ids);
        if (count > 0) {
            return CommonResult.success(count);
        }
        return CommonResult.failed();
    }

    @Operation(summary = "获取订单详情：订单信息、商品信息、操作记录")
    @GetMapping("/{id}")
    public CommonResult<OmsOrderDetail> detail(@PathVariable Long id) {
        OmsOrderDetail orderDetailResult = orderService.detail(id);
        return CommonResult.success(orderDetailResult);
    }

    @Operation(summary = "修改收货人信息")
    @OperationLog("修改收货人信息")
    @RepeatSubmit(interval = 3)
    @PostMapping("/update/receiverInfo")
    public CommonResult updateReceiverInfo(@RequestBody OmsReceiverInfoParam receiverInfoParam) {
        int count = orderService.updateReceiverInfo(receiverInfoParam);
        if (count > 0) {
            return CommonResult.success(count);
        }
        return CommonResult.failed();
    }

    @Operation(summary = "修改订单费用信息")
    @OperationLog("修改订单费用信息")
    @RepeatSubmit(interval = 3)
    @PostMapping("/update/moneyInfo")
    public CommonResult updateReceiverInfo(@RequestBody OmsMoneyInfoParam moneyInfoParam) {
        int count = orderService.updateMoneyInfo(moneyInfoParam);
        if (count > 0) {
            return CommonResult.success(count);
        }
        return CommonResult.failed();
    }

    @Operation(summary = "备注订单")
    @OperationLog("备注订单")
    @RepeatSubmit(interval = 3)
    @PostMapping("/update/note")
    public CommonResult updateNote(@RequestParam Long id,
                                   @RequestParam String note,
                                   @RequestParam Integer status) {
        int count = orderService.updateNote(id, note, status);
        if (count > 0) {
            return CommonResult.success(count);
        }
        return CommonResult.failed();
    }
}
