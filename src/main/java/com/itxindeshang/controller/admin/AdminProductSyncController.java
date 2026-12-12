package com.itxindeshang.controller.admin;

import com.itxindeshang.common.constant.RoleConstant;
import com.itxindeshang.common.result.Result;
import com.itxindeshang.pojo.vo.EsRebuildResultVO;
import com.itxindeshang.service.ProductEsSyncService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.apache.shiro.authz.annotation.RequiresRoles;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 商品索引运维接口
 * <p>
 * 路径放在 /api/admin 下，走 Shiro 的 /** = jwt 规则（/api/product/** 是 anon）。
 * 角色：类上 @RequiresRoles 限制只有 ROLE_ADMIN 能调用。
 */
@RestController
@RequestMapping("/api/admin/product-sync")
@RequiresRoles(RoleConstant.ADMIN)
@Tag(name = "商品ES运维")
public class AdminProductSyncController {

    @Resource
    private ProductEsSyncService productEsSyncService;

    /**
     * 以数据库为准全量重建商品索引（幂等，可重复调用）
     */
    @PostMapping("/rebuild/es")
    @Operation(summary = "全量重建商品索引", description = "按商品 id 覆盖写入，返回 DB 与 ES 的条数核对结果")
    public Result<EsRebuildResultVO> rebuildEsIndex() {
        return Result.success(productEsSyncService.rebuildAll());
    }
}
