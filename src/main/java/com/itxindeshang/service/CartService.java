package com.itxindeshang.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.itxindeshang.common.result.Result;
import com.itxindeshang.pojo.dto.CartProductDTO;
import com.itxindeshang.pojo.dto.UpdateCartQuantityDTO;
import com.itxindeshang.pojo.entity.Cart;
import com.itxindeshang.pojo.entity.CartItem;

import java.util.List;

public interface CartService extends IService<Cart> {
    Result<?> addCart(CartProductDTO cartProductDTO);

    Result<List<CartItem>> getCartList();

    Result<Void> clearCart();

    Result<Void> updateCartQuantity(UpdateCartQuantityDTO updateCartQuantityDTO);

    Result<?> batchDelete(List<Long> ids);
}
