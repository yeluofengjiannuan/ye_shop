package com.itxindeshang.controller.admin;

import com.itxindeshang.common.constant.RoleConstant;
import com.itxindeshang.common.result.CursorCommonEntity;
import com.itxindeshang.common.result.CursorCommonResult;
import com.itxindeshang.common.result.Result;
import com.itxindeshang.common.result.SimpleCursorCommonResult;
import com.itxindeshang.infrastructure.es.document.ProductDocument;
import com.itxindeshang.pojo.dto.ProductDTO;
import com.itxindeshang.pojo.dto.ProductUpdateDTO;
import com.itxindeshang.pojo.entity.Product;
import com.itxindeshang.pojo.entity.ProductSearchKeyword;
import com.itxindeshang.pojo.vo.SimpleProductVO;
import com.itxindeshang.service.ProductSearchKeywordService;
import com.itxindeshang.service.ProductService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.apache.shiro.authz.annotation.RequiresRoles;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springdoc.core.annotations.ParameterObject;

import java.util.List;

@RestController
@RequestMapping("/api/product")
@Tag(name = "商品管理")
public class ProductController {
    @Resource
    private ProductService productService;

    @Resource
    private ProductSearchKeywordService productSearchKeywordService;

    /**
     * 新增商品
     */
    @PostMapping("/add")
    @RequiresRoles(RoleConstant.ADMIN)
    public Result<Long> addProduct(@RequestBody @Validated ProductDTO productDTO) {
        return productService.addProduct(productDTO);
    }

    /**
     * 查询分类下所有商品
     */
    @GetMapping("/category/list")
    public Result<CursorCommonResult> getCategoryProductList(@Validated @ParameterObject CursorCommonEntity cursorCommonEntity
            , Long categoryId
            , boolean isFirstCategoryId) {
        return productService.getCategoryProductList(cursorCommonEntity, categoryId,isFirstCategoryId);
    }

    /**
     * 关键词查询商品
     */
    @GetMapping("/search")
    public Result<CursorCommonResult> searchProductList(@Validated @ParameterObject CursorCommonEntity cursorCommonEntity, String keyword) {
        return productService.searchProductList(cursorCommonEntity, keyword);
    }

    /**
     * 获取商品详情
     */
    @GetMapping("/detail")
    public Result<Product> getProductDetail(Long productId,@RequestParam(value = "isLogin" , defaultValue = "false")boolean isLogin) {
        return productService.getProductDetail(productId,  isLogin);
    }

    /**
     * 下架商品
     */
    @PutMapping("/offShelf")
    @RequiresRoles(RoleConstant.ADMIN)
    public Result<Void> offShelfProduct(Long productId) {
        return productService.offShelfProduct(productId);
    }

    /**
     * 上架商品
     */
    @PutMapping("/onShelf")
    @RequiresRoles(RoleConstant.ADMIN)
    public Result<Void> onShelfProduct(Long productId) {
        return productService.onShelfProduct(productId);
    }

    /**
     * 更新商品
     */
    @PutMapping("/update")
    @RequiresRoles(RoleConstant.ADMIN)
    public Result<?> updateProduct(@RequestBody  @Validated ProductUpdateDTO productUpdateDTO) {
        return productService.updateProduct(productUpdateDTO);
    }

    /**
     * 获取热门商品
     */
    @GetMapping("/hot")
    public Result<List<SimpleProductVO>> getHotProduct(@RequestParam(name = "limit", defaultValue = "10") Integer limit){
        return productService.getHotProduct(limit);
    }

    /**
     * 查询商品规格价格
     * @param productId 商品id
     * @param specId 规格id
     * @return
     */
    @GetMapping("/spec/price")
    public Result<?> getProductSpecPrice( Long productId,Long specId){
        return productService.getProductSpecPrice(productId,specId);
    }

    /**
     * 用户获取热门搜索关键词列表
     */
    @GetMapping("/user/keyword/list")
    public Result<List<String>> getProductSearchKeywordListUser() {
        return productSearchKeywordService.getProductSearchKeywordListUser();
    }

    /**
     * 管理员获取搜索关键词列表
     */
    @GetMapping("/admin/keyword/list")
    @RequiresRoles(RoleConstant.ADMIN)
    public Result<List<ProductSearchKeyword>> getProductSearchKeywordListAdmin() {
        return productSearchKeywordService.getProductSearchKeywordListAdmin();
    }

    /**
     * 管理员修改搜索关键词
     * @param productSearchKeywordList
     * @return
     */
    @PutMapping("/admin/keyword/update")
    @RequiresRoles(RoleConstant.ADMIN)
    public Result<?> updateProductSearchListAdmin(@RequestBody List<ProductSearchKeyword> productSearchKeywordList){
        return productSearchKeywordService.updateProductSearchListAdmin(productSearchKeywordList);
    }

    /**
     * 获取相关商品
     * @param productName 商品名
     * @param limit 查询数量
     * @return
     */
    @GetMapping("/related")
    public Result<List<SimpleProductVO>> getProductRelated(@RequestParam("productName") String productName,
                                                           @RequestParam(value = "limit" , defaultValue = "10") Integer limit ){
        return productService.getProductRelated(productName,limit);
    }

    /**
     * 滚动查询商品列表
     * @return
     */
    @GetMapping("/scroll/query/list")
    public Result<SimpleCursorCommonResult> getSimpleProductByScrollQuery(Long beginId, @RequestParam(defaultValue = "80") Integer querySize){
        return  productService.getSimpleProductByScrollQuery(beginId,querySize);
    }

    /**
     * 获取列表商品简单介绍
     *
     */
    @GetMapping("/brief/list")
    public Result<List<SimpleProductVO>> getBriefProduct(@RequestParam(value = "productIds") @Validated List<Long> productIds) {
        return productService.getBriefProduct(productIds);
    }
}
