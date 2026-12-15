package com.itxindeshang.controller.admin;

import com.itxindeshang.common.result.PageResult;
import com.itxindeshang.common.result.Result;
import com.itxindeshang.pojo.dto.OrderDTO;
import com.itxindeshang.pojo.vo.OrderWithItemVO;
import com.itxindeshang.service.OrderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/order")
@Tag(name = "订单管理")
public class OrderController {

    @Resource
    private OrderService orderService;

    /**
     * 创建订单
     */
    @PostMapping("/create")
    public Result<OrderWithItemVO> insertOrder(@RequestBody @Validated OrderDTO orderDTO) {
        return orderService.insertOrder(orderDTO);
    }

    /**
     * 取消订单
     */
    @PutMapping("/cancel")
    public Result<?> cancelOrder(@RequestParam @NotBlank String orderNo, String cancelReason) {
        return orderService.cancelOrder(orderNo, cancelReason);
    }

    /**
     * 支付成功
     */
    @PutMapping("/pay/success")
    public Result<?> paySuccess(@NotBlank String orderNo) {
        return orderService.paySuccess(orderNo);
    }

    /**
     * 用户确认收货
     */
    @PutMapping("/confirmReceipt")
    public Result<?> confirmReceipt(@RequestParam @NotBlank String orderNo) {
        return orderService.confirmReceipt(orderNo);
    }

    /**
     * 查看订单详情
     */
    @GetMapping("/detail")
    public Result<OrderWithItemVO> getOrderDesc(@RequestParam @NotBlank String orderNo) {
        return orderService.getOrderDesc(orderNo);
    }

    /**
     * 查询指定页面订单列表（分页）
     * @param pageName 订单页面标识，如 allPage / pendingPayPage
     * @param pageNum  页码，从 1 开始
     * @param pageSize 每页数量，最大 50
     */
    @GetMapping("/page/list")
    @Operation(summary = "查询指定页面订单列表 ", description = "传入页面名、页码、每页数量，分页查询订单列表")
    public Result<PageResult<OrderWithItemVO>> getOrderListByPage(
            @RequestParam @NotBlank String pageName,
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "10") int pageSize) {
        return orderService.getOrderListByPage(pageName, pageNum, pageSize);
    }

    /**
     * 查询各订单页面的订单数（列表页 tab 角标）
     */
    @GetMapping("/page/count")
    @Operation(summary = "查询各订单页面的订单数 ", description = "一次返回全部/待付款/打包中/待收货/待评价各页面的订单数量")
    public Result<Map<String, Long>> countOrderListByPage() {
        return orderService.countOrderListByPage();
    }
}
