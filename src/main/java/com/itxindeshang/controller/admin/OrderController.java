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
}
