package com.itxindeshang.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.itxindeshang.common.result.CursorCommonEntity;
import com.itxindeshang.common.result.CursorCommonResult;
import com.itxindeshang.common.result.Result;
import com.itxindeshang.common.result.SimpleCursorCommonResult;
import com.itxindeshang.pojo.dto.ProductDTO;
import com.itxindeshang.pojo.dto.ProductUpdateDTO;
import com.itxindeshang.pojo.entity.Product;
import com.itxindeshang.pojo.vo.SimpleProductVO;
import jakarta.validation.Valid;

import java.util.List;

public interface ProductService extends IService<Product> {
    Result<Long> addProduct(ProductDTO productDTO);

    Result<CursorCommonResult> getCategoryProductList(@Valid CursorCommonEntity cursorCommonEntity, Long categoryId,boolean isFirstCategoryId);

    Result<CursorCommonResult> searchProductList(@Valid CursorCommonEntity cursorCommonEntity, String keyword);

    Result<Product> getProductDetail(Long productId,boolean isLogin);


    Result<Void> offShelfProduct(Long productId);

    Result<Void> onShelfProduct(Long productId);

    Result<?> updateProduct(ProductUpdateDTO productUpdateDTO);

    int countByIds(List<Long> productIds);

    Result<List<SimpleProductVO>> getHotProduct(Integer limit);

    Result<?> getProductSpecPrice(Long productId, Long specId);

    Result<List<SimpleProductVO>> getProductRelated(String productName, Integer limit);

    Result<SimpleCursorCommonResult> getSimpleProductByScrollQuery(Long beginId, Integer querySize);

    /**
     * 获取es最大商品id
     * @return 最大商品id
     */
    Long getMaxProductId();

    /**
     * 初始化最大商品id es -> redis
     */
    void initMaxProductId();

    Result<List<SimpleProductVO>> getBriefProduct(List<Long> productIds);
}
