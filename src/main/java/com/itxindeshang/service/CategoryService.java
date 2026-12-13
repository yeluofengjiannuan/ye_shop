package com.itxindeshang.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.itxindeshang.common.result.Result;
import com.itxindeshang.pojo.dto.CategoryDTO;
import com.itxindeshang.pojo.entity.Category;
import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.List;
import java.util.Map;

public interface CategoryService extends IService<Category> {
    Result<List<Category>> showCategorytree();

    Result<Category> addCategory(CategoryDTO categoryDTO);

    void refreshCategoryCache();

    Result<Void> deleteById(Long categoryId);

    Result<Category> updateCategory(Long categoryId, CategoryDTO categoryDTO);

    int countByIds(List<Long> categoryIds);


    List<Long> getsecondCategoryIdListByFirstCategoryId(Long categoryId);
}
