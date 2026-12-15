package com.itxindeshang.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.itxindeshang.common.generator.SnowflakeIdGenerator;
import com.itxindeshang.common.mapstruct.CopyMapper;
import com.itxindeshang.common.result.Result;
import com.itxindeshang.common.result.ResultCode;
import com.itxindeshang.infrastructure.redis.connect.RedisConnector;
import com.itxindeshang.infrastructure.redis.generator.RedisKeyGenerator;
import com.itxindeshang.mapper.CouponMapper;
import com.itxindeshang.pojo.dto.CouponCreateDTO;
import com.itxindeshang.pojo.entity.Coupon;
import com.itxindeshang.pojo.entity.CouponCategory;
import com.itxindeshang.pojo.entity.CouponProduct;
import com.itxindeshang.pojo.enums.CouponStatusEnum;
import com.itxindeshang.service.CategoryService;
import com.itxindeshang.service.CouponCacheService;
import com.itxindeshang.service.CouponCategoryService;
import com.itxindeshang.service.CouponManageService;
import com.itxindeshang.service.CouponProductService;
import com.itxindeshang.service.CouponUserService;
import com.itxindeshang.service.ProductService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

/**
 * 优惠券模板管理：后台创建、全量列表和上下架。
 */
@Service
@Slf4j
public class CouponManageServiceImpl implements CouponManageService {

    @Resource
    private CopyMapper copyMapper;

    @Resource
    private CouponMapper couponMapper;

    @Resource
    private SnowflakeIdGenerator snowflakeIdGenerator;

    @Resource
    private CategoryService categoryService;

    @Resource
    private ProductService productService;

    @Resource
    private CouponCategoryService couponCategoryService;

    @Resource
    private CouponProductService couponProductService;

    @Resource
    private CouponCacheService couponCacheService;

    @Resource
    private CouponUserService couponUserService;

    /**
     * 管理员分发优惠券
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Result<Long> saveCouponAdmin(CouponCreateDTO couponCreateDTO) {

        // 1. 条件校验
        validateCouponCreateDTO(couponCreateDTO);

        // 2. DTO → Entity 转换
        Coupon coupon = copyMapper.couponCreateDTOToCoupon(couponCreateDTO);

        // 3. 生成优惠券编号
        coupon.setCouponNo(snowflakeIdGenerator.generateCouponNo());


        // 4. 填充初始化数量字段
        coupon.setReceiveQty(0);
        coupon.setStatus(CouponStatusEnum.DRAFT);

        // 5. 无门槛券强制门槛为0
        if (couponCreateDTO.getType() == 3) {
            coupon.setConditionAmount(BigDecimal.ZERO);
        }

        // 如果既不是指定商品(2)，也不是指定分类(3)，则默认为全平台通用(1)
        if (couponCreateDTO.getUseScope() != 2 && couponCreateDTO.getUseScope() != 3) {
            coupon.setUseScope(1);
        }

        // 6. 入库
        couponMapper.insert(coupon);

        Long couponId = coupon.getId();

        //7.条件判断前端传来的商品或分类是否正确
        handleCouponScope(couponId, couponCreateDTO);


        return Result.success(couponId);
    }

    /**
     * 条件校验
     */
    private void validateCouponCreateDTO(CouponCreateDTO dto) {
        // 1. 分发时间非空校验
        if (dto.getReleaseTime() == null) {
            throw ResultCode.RELEASE_TIME_INVALID.exception();
        }
        // 2. 分发时间不能早于当前时间（防止发“过期”的券）
        if (dto.getReleaseTime().isBefore(LocalDateTime.now())) {
            throw ResultCode.RELEASE_TIME_BEFORE_VALIDITY.exception();
        }
        // validMode = 1（固定时间）：validStart 和 validEnd 必填
        if (dto.getValidMode() == 1) {
            if (dto.getValidStart() == null || dto.getValidEnd() == null) {
                throw ResultCode.COUPON_FIXED_TIME_REQUIRED.exception();
            }
            if (dto.getValidEnd().isBefore(dto.getValidStart())) {
                throw ResultCode.COUPON_TIME_RANGE_INVALID.exception();
            }
        }

        // validMode = 2（领券后N天）：receiveValidDays 必填
        if (dto.getValidMode() == 2) {
            if (dto.getValidDays() == null || dto.getValidDays() <= 0) {
                throw ResultCode.COUPON_RECEIVE_DAYS_INVALID.exception();
            }
        }

        // type = 1（满减）：conditionAmount 必填且大于0
        if (dto.getType() == 1) {
            if (dto.getConditionAmount() == null || dto.getConditionAmount().compareTo(BigDecimal.ZERO) <= 0) {
                throw ResultCode.COUPON_FULL_THRESHOLD_INVALID.exception();
            }
        }

        // type = 2（折扣）：discountAmount 应在 0~1 之间
        if (dto.getType() == 2) {
            if (dto.getDiscountAmount() == null

                    || dto.getDiscountAmount().compareTo(BigDecimal.ZERO) <= 0
                    || dto.getDiscountAmount().compareTo(BigDecimal.ONE) >= 0) {
                throw ResultCode.COUPON_DISCOUNT_RATE_INVALID.exception();
            }
        }

        // type = 3（无门槛）：discountAmount 必须大于0
        if (dto.getType() == 3) {
            if (dto.getDiscountAmount() == null || dto.getDiscountAmount().compareTo(BigDecimal.ZERO) <= 0) {
                throw ResultCode.COUPON_NO_THRESHOLD_AMOUNT_INVALID.exception();
            }
        }
    }

    /**
     * 处理优惠券的使用范围关联
     */
    private void handleCouponScope(Long couponId, CouponCreateDTO dto) {
        // 场景1：指定商品
        if (dto.getUseScope() == 2) {
            List<Long> productIds = dto.getProductIds();
            if (productIds == null || productIds.isEmpty()) {
                throw ResultCode.COUPON_SPECIFIED_GOODS_EMPTY.exception();
            }

            // 校验商品是否存在
            int existCount = productService.countByIds(productIds);
            if (existCount != productIds.size()) {
                throw ResultCode.COUPON_GOODS_NOT_EXIST.exception();
            }

            // 批量插入关联表
            List<CouponProduct> relations = productIds.stream()
                    .map(productId -> CouponProduct.builder()
                            .couponId(couponId)
                            .productId(productId)
                            .build())
                    .toList();
            couponProductService.saveBatch(relations);
        }

        // 场景2：指定分类
        else if (dto.getUseScope() == 3) {
            List<Long> categoryIds = dto.getCategoryIds();
            if (categoryIds == null || categoryIds.isEmpty()) {
                throw ResultCode.COUPON_SPECIFIED_CATEGORY_EMPTY.exception();
            }

            // 校验分类是否存在
            int existCount = categoryService.countByIds(categoryIds);
            if (existCount != categoryIds.size()) {
                throw ResultCode.COUPON_CATEGORY_NOT_EXIST.exception();
            }

            // 批量插入关联表
            List<CouponCategory> relations = categoryIds.stream()
                    .map(categoryId -> CouponCategory.builder()
                            .couponId(couponId)
                            .categoryId(categoryId)
                            .build())
                    .toList();
            couponCategoryService.saveBatch(relations);
        }
    }

    /**
     * 上架优惠券活动
     * @param couponId 优惠券id
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Result<?> onShlef(Long couponId) {
        Coupon coupon = couponMapper.selectById(couponId);
        if (coupon == null) {
            throw ResultCode.COUPON_NOT_FOUND.exception();
        }
        if (CouponStatusEnum.ON_SHELF.equals(coupon.getStatus())) {
            throw ResultCode.ACTIVITY_ALREADY_ON_SHELF.exception();
        }
        if (CouponStatusEnum.EXPIRED.equals(coupon.getStatus())) {
            throw ResultCode.COUPON_EXPIRED.exception();
        }
        if (!CouponStatusEnum.DRAFT.equals(coupon.getStatus())
                && !CouponStatusEnum.OFF_SHELF.equals(coupon.getStatus())) {
            throw ResultCode.ON_SHELF_FAILED.exception();
        }

        LocalDateTime now = LocalDateTime.now();
        if (coupon.getValidEnd() != null && !coupon.getValidEnd().isAfter(now)) {
            couponMapper.update(null, new LambdaUpdateWrapper<Coupon>()
                    .set(Coupon::getStatus, CouponStatusEnum.EXPIRED.getCode())
                    .eq(Coupon::getId, couponId));
            throw ResultCode.COUPON_EXPIRED.exception();
        }

        couponMapper.update(null, new LambdaUpdateWrapper<Coupon>()
                .set(Coupon::getStatus, CouponStatusEnum.ON_SHELF.getCode())
                .eq(Coupon::getId, couponId));
        coupon.setStatus(CouponStatusEnum.ON_SHELF);
        // 下架券重新上架时不能把已发出的券恢复成未使用（该字段已删除），只刷新模板自身状态
        RedisConnector.setHashObject(RedisKeyGenerator.couponDetail(couponId), coupon);

        if (coupon.getReleaseTime() == null || !coupon.getReleaseTime().isAfter(now)) {
            // 计数只补不降，避免覆盖 Redis 里尚未落库的在途预扣
            couponCacheService.recoverCouponCounter(couponId);
        } else {
            String couponActivityUnBeginZSetKey = RedisKeyGenerator.couponActivityUnBeginZSet();
            long releaseTimestamp = coupon.getReleaseTime()
                    .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
            RedisConnector.opsForZSet().add(couponActivityUnBeginZSetKey, couponId, releaseTimestamp);
        }
        RedisConnector.delete(RedisKeyGenerator.couponActivity());
        // 上架、下架都影响 myList 中的 couponStatus
        couponCacheService.updateCouponExpiryCaches(List.of(coupon));
        evictUserListCacheAfterCommit(couponId);
        return Result.success();
    }

    /**
     * 优惠券活动下架：只停止新领取，已发出的券仍然可用、仍按原过期时间过期
     * @param couponId 活动id
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Result<?> offShelf(Long couponId) {
        Coupon coupon = couponMapper.selectById(couponId);
        if (coupon == null) {
            throw ResultCode.COUPON_NOT_FOUND.exception();
        }
        if (!CouponStatusEnum.ON_SHELF.equals(coupon.getStatus())) {
            throw ResultCode.ACTIVITY_OFF_SHELF.exception();
        }

        couponMapper.update(null, new LambdaUpdateWrapper<Coupon>()
                .set(Coupon::getStatus, CouponStatusEnum.OFF_SHELF.getCode())
                .eq(Coupon::getId, couponId));
        coupon.setStatus(CouponStatusEnum.OFF_SHELF);
        // 保留下架券的模板详情：用户已领取的券仍可能用于下单
        RedisConnector.setHashObject(RedisKeyGenerator.couponDetail(couponId), coupon);

        // 停止新领取，不再参与发行时间预热
        RedisConnector.opsForZSet().remove(RedisKeyGenerator.couponActivityUnBeginZSet(), couponId);
        RedisConnector.delete(RedisKeyGenerator.couponActivity());

        // 有效期 ZSet、用户券过期 ZSet、Redis 领取计数都保留：
        // 在途领取不能被冲掉，已发券仍要按原有效期过期
        evictUserListCacheAfterCommit(couponId);
        return Result.success();
    }

    /**
     * 上架/下架需要更新 myList 里的模板状态；缓存清理放到事务提交之后
     */
    private void evictUserListCacheAfterCommit(Long couponId) {
        Runnable action = () -> {
            try {
                couponUserService.evictUserListCacheByCouponId(couponId);
            } catch (Exception e) {
                log.warn("清理用户优惠券列表缓存失败, couponId={}", couponId, e);
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }

    /**
     * 管理端全量优惠券列表：按创建时间倒序，直查数据库，保证草稿/下架/过期状态实时
     */
    @Override
    public Result<List<Coupon>> showCouponAdminList() {
        List<Coupon> coupons = couponMapper.selectList(
                new LambdaQueryWrapper<Coupon>()
                        .orderByDesc(Coupon::getCreateTime)
                        .orderByDesc(Coupon::getId)
        );
        return Result.success(coupons);
    }
}
