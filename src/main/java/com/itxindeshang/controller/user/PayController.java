package com.itxindeshang.controller.user;

import com.itxindeshang.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/pay")
@Slf4j
@Tag(name = "支付管理")
public class PayController {

    @PostMapping("/wxpay")
    public Result<?> wxPay(@RequestBody Map<String, String> params) {
        String orderNo = params.get("orderNo");
        log.info("微信支付预下单，订单编号: {}", orderNo);
        return Result.success();
    }
}
