package com.itxindeshang.controller.admin;

import com.itxindeshang.common.constant.RoleConstant;
import com.itxindeshang.common.exception.BusinessException;
import com.itxindeshang.common.result.Result;
import com.itxindeshang.common.result.ResultCode;
import com.itxindeshang.pojo.enums.SyncBizTypeEnum;
import com.itxindeshang.service.SyncTaskService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.apache.shiro.authz.annotation.RequiresRoles;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 同步任务运维接口
 * <p>
 * 路径放在 /api/admin 下，走 Shiro 的 /** = jwt 规则（/api/product/** 是 anon）。
 * 角色：类上 @RequiresRoles 限制只有 ROLE_ADMIN 能调用。
 */
@RestController
@RequestMapping("/api/admin/sync-task")
@RequiresRoles(RoleConstant.ADMIN)
@Tag(name = "同步任务运维")
public class AdminSyncTaskController {

    @Resource
    private SyncTaskService syncTaskService;

    /**
     * 重投重试耗尽的任务：status=2 -> 待执行，worker 下一轮（5 秒内）会重新处理。
     * <p>
     * ES 挂太久导致任务退避耗尽后，修好 ES 调一次即可，不必手工写 SQL。
     */
    @PostMapping("/retry")
    @Operation(summary = "重投失败的同步任务", description = "把 status=2 的任务重置为待执行；可按 bizType 过滤，不传则全部重投")
    public Result<Integer> retryFailed(@RequestParam(required = false) String bizType) {
        return Result.success(syncTaskService.requeueFailed(parseBizType(bizType)));
    }

    /**
     * 空表示不过滤；非法值转成业务码 1001，而不是让它掉进 500。
     */
    private static SyncBizTypeEnum parseBizType(String bizType) {
        if (bizType == null || bizType.isBlank()) {
            return null;
        }
        try {
            return SyncBizTypeEnum.getByCode(bizType);
        } catch (IllegalArgumentException e) {
            throw new BusinessException(ResultCode.PARAM_INVALID.getCode(), "无效的同步任务类型: " + bizType);
        }
    }
}
