package com.itxindeshang.controller.admin;

import com.itxindeshang.common.constant.RoleConstant;
import com.itxindeshang.common.result.PageResult;
import com.itxindeshang.common.result.Result;
import com.itxindeshang.pojo.vo.OrderWithItemVO;
import com.itxindeshang.service.AdminOrderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.apache.shiro.authz.annotation.RequiresRoles;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 订单管理后台接口，独立于用户端 /api/order/**。
 */
@RestController
@RequestMapping("/api/admin/order")
@RequiresRoles(RoleConstant.ADMIN)
@Tag(name = "订单管理（后台）")
public class AdminOrderController {

    @Resource
    private AdminOrderService adminOrderService;

    /**
     * 全站订单分页列表，可按状态、订单号、下单用户筛选。
     */
    @GetMapping("/page/list")
    @Operation(summary = "管理端全站订单分页列表",
            description = "不按当前管理员过滤；status 传 OrderStatusEnum.value，如 pendingPayment")
    public Result<PageResult<OrderWithItemVO>> getOrderListByPage(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "10") int pageSize,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String orderNo,
            @RequestParam(required = false) Long userId) {
        return adminOrderService.getOrderListByPage(pageNum, pageSize, status, orderNo, userId);
    }

    /**
     * 管理员取消待支付订单，不受用户归属限制。
     */
    @PutMapping("/cancel")
    @Operation(summary = "管理员取消订单", description = "只允许取消待支付订单")
    public Result<?> cancelOrder(@RequestParam String orderNo,
                                 @RequestParam(required = false) String cancelReason) {
        return adminOrderService.cancelOrder(orderNo, cancelReason);
    }

    /**
     * 管理员发货：待发货 -> 待收货，不做物流。
     */
    @PutMapping("/ship")
    @Operation(summary = "管理员发货", description = "仅待发货订单可发货，状态推进到待收货")
    public Result<?> shipOrder(@RequestParam String orderNo) {
        return adminOrderService.shipOrder(orderNo);
    }
}
