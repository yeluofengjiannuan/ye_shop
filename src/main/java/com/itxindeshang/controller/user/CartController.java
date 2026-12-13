package com.itxindeshang.controller.user;

import com.itxindeshang.common.result.Result;
import com.itxindeshang.pojo.dto.CartProductDTO;
import com.itxindeshang.pojo.dto.UpdateCartQuantityDTO;
import com.itxindeshang.pojo.entity.Cart;
import com.itxindeshang.pojo.entity.CartItem;
import com.itxindeshang.service.CartService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;


/**
 * 购物车管理
 */
@RestController
@RequestMapping("/api/cart")
@Tag(name = "购物车管理")
public class CartController {
    @Resource
    private CartService cartService;

    /**
     * 添加商品到购物车
     */
    @PostMapping("/add")
    public Result<?> addCart(@RequestBody CartProductDTO cartProductDTO) {
        return cartService.addCart(cartProductDTO);
    }

    /**
     * 获取购物车列表
     */
    @GetMapping("/list")
    public Result<List<CartItem>> getCartList() {
        return cartService.getCartList();
    }

    /**
     * 清空购物车
     */
    @DeleteMapping("/clear")
    public Result<Void> clearCart() {
        return cartService.clearCart();
    }

    /**
     * 修改购物车商品数量
     */
    @PutMapping("/updateQuantity")
    public Result<Void> updateQuantity(@ParameterObject @Validated UpdateCartQuantityDTO updateCartQuantityDTO) {
        return cartService.updateCartQuantity(updateCartQuantityDTO);
    }

    /**
     * 批量删除购物车商品
     * @param ids 购物车id
     * @return
     */
    @DeleteMapping("/deleteBatch")
    public Result<?> batchDeleteCart(@RequestParam("ids") List<Long> ids) {
        return cartService.batchDelete(ids);
    }
}
