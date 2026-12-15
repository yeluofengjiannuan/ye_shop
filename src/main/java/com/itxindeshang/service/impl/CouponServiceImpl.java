package com.itxindeshang.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.ArrayUtils;
import com.baomidou.mybatisplus.core.toolkit.CollectionUtils;
import com.baomidou.mybatisplus.core.toolkit.StringUtils;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.itxindeshang.common.exception.BusinessException;
import com.itxindeshang.common.generator.SnowflakeIdGenerator;
import com.itxindeshang.common.mapstruct.CopyMapper;
import com.itxindeshang.common.result.Result;
import com.itxindeshang.common.result.ResultCode;
import com.itxindeshang.context.BaseContext;
import com.itxindeshang.infrastructure.mq.utils.MqProducerUtils;
import com.itxindeshang.infrastructure.redis.connect.RedisConnector;
import com.itxindeshang.infrastructure.redis.connect.StringRedisConnector;
import com.itxindeshang.infrastructure.redis.generator.RedisKeyGenerator;
import com.itxindeshang.mapper.*;
import com.itxindeshang.pojo.UserInfo;
import com.itxindeshang.pojo.dto.CouponCreateDTO;
import com.itxindeshang.pojo.entity.*;
import com.itxindeshang.pojo.enums.CouponReceiveStateEnum;
import com.itxindeshang.pojo.enums.CouponStatusEnum;
import com.itxindeshang.pojo.enums.CouponValidModeEnum;
import com.itxindeshang.pojo.vo.CouponActivityVO;
import com.itxindeshang.pojo.vo.CouponUserVO;
import com.itxindeshang.service.*;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.RedisSystemException;
import org.springframework.data.redis.core.RedisOperations;
import org.springframework.data.redis.core.SessionCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.lang.Nullable;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import com.fasterxml.jackson.core.type.TypeReference;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

@Service
@Slf4j
public class CouponServiceImpl extends ServiceImpl<CouponMapper, Coupon> implements CouponService {
    // TODO: 管理员定向发券（指定用户/等级）尚未实现
    @Resource
    private CopyMapper copyMapper;

    @Resource
    private CouponMapper couponMapper;

    @Resource
    private SnowflakeIdGenerator snowflakeIdGenerator;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Resource
    private RedissonClient redissonClient;

    @Resource
    private CouponUserMapper couponUserMapper;

    @Resource
    private MqProducerUtils mqProducerUtils;

    @Resource
    private TransactionTemplate transactionTemplate;

    @Resource
    private CouponUserService couponUserService;

    @Resource
    private CategoryService categoryService;
    @Resource
    private ProductService productService;
    @Resource
    private CouponCategoryService couponCategoryService;

    @Resource
    private CouponProductService couponProductService;

    @Resource
    private ObjectMapper objectMapper;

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
        handleCouponScope(couponId,couponCreateDTO);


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
     * 这里往下就是用户领取的逻辑，key修改lua hash槽{}确保集群情况下lua可以正常使用
     */
    private static final DefaultRedisScript<Long> COUPON_LUA_SCRIPT;

    static {
        COUPON_LUA_SCRIPT = new DefaultRedisScript<>();
        COUPON_LUA_SCRIPT.setLocation(new ClassPathResource("lua/coupon.lua"));
        COUPON_LUA_SCRIPT.setResultType(Long.class);
    }

    /**
     * coupon.lua 的返回码，与 resources/lua/coupon.lua 一一对应
     */
    private static final long LUA_KEY_MISSING = -1L;        // 库存 key 不存在：券没预热或配置异常
    private static final long LUA_STOCK_INSUFFICIENT = 0L;  // 总库存不足以再领 quantity
    private static final long LUA_ALREADY_RECEIVED = -2L;   // 该用户已领过这张券
    private static final long LUA_SUCCESS = 1L;             // 校验通过，Redis 已预扣

    /**
     * 领券失败回滚脚本：用户出集合 + 已领数量减回去，两步原子完成
     */
    private static final DefaultRedisScript<Long> COUPON_ROLLBACK_SCRIPT = new DefaultRedisScript<>("""
            redis.call('srem', KEYS[1], ARGV[1])
            redis.call('decrby', KEYS[2], ARGV[2])
            return 1
            """, Long.class);

    /**
     * 用户领取优惠券
     * <p>
     * 流程：静态校验 → Redis Lua 原子预扣（Redis 不可用则降级 DB）→ 发 MQ 异步落库 → 返回处理中的记录。
     *
     * @param quantity 前端拿到 coupon 的 perUserQty 字段
     * @param couponId 优惠券 ID
     */
    @Override
    public Result<CouponUser> receiveCoupon(Long couponId, Integer quantity) {
        String userId = BaseContext.getUserId();
        UserInfo userInfo = BaseContext.getUserInfo();

        // 1. 校验券模板与领取条件
        Coupon coupon = validateReceivable(couponId, quantity, userInfo);
        Integer perUserQty = coupon.getPerUserQty();

        // 2. Redis 原子预扣：库存校验 + 判重 + 扣减都在同一个 Lua 里完成
        Long luaResult;
        try {
            luaResult = stringRedisTemplate.execute(
                    COUPON_LUA_SCRIPT,
                    Arrays.asList(
                            RedisKeyGenerator.couponStockKey(couponId),
                            RedisKeyGenerator.couponReceivedKey(couponId),
                            RedisKeyGenerator.couponReceiveQtyKey(couponId)),
                    userId,
                    String.valueOf(perUserQty)
            );
        } catch (RedisSystemException e) {
            log.warn("Redis不可用，降级到DB领取, couponId={},userId={}", couponId, userId, e);
            return deductByDb(coupon, Long.valueOf(userId));
        } catch (Exception e) {
            log.error("Redis领券异常，降级到DB领取, couponId={}, userId={}", couponId, userId, e);
            return deductByDb(coupon, Long.valueOf(userId));
        }
        // 返回 null 说明 Redis 没给出结果，同样走 DB 降级，避免拆箱 NPE
        if (luaResult == null) {
            log.error("Redis Lua脚本返回null，降级到DB领取, couponId={}, userId={}", couponId, userId);
            return deductByDb(coupon, Long.valueOf(userId));
        }
        assertReceiveSuccess(luaResult);

        // 3. 预扣成功：MQ 异步落库，返回处理中的领券记录
        return dispatchReceive(coupon, Long.valueOf(userId));
    }

    /**
     * 领取前的静态校验：券存在、用户等级、领取数量、上架状态、活动时间窗、perUserQty 配置。
     *
     * @return 通过校验的券模板
     */
    private Coupon validateReceivable(Long couponId, Integer quantity, UserInfo userInfo) {
        Coupon coupon = couponMapper.selectById(couponId);
        if (coupon == null) {
            throw ResultCode.COUPON_NOT_FOUND.exception();
        }
        if (!isUserLevelEligible(coupon, userInfo)) {
            throw ResultCode.USER_LEVEL_NOT_MATCH.exception();
        }
        if (!quantity.equals(coupon.getPerUserQty())) {
            throw ResultCode.COUPON_RECEIVE_LIMIT_EXCEEDED.exception();
        }
        if (coupon.getStatus() != CouponStatusEnum.ON_SHELF) {
            throw ResultCode.COUPON_NOT_ON_SHELF.exception();
        }
        LocalDateTime now = LocalDateTime.now();
        if (coupon.getReleaseTime() != null && now.isBefore(coupon.getReleaseTime())) {
            throw ResultCode.ACTIVITY_NOT_STARTED.exception();
        }
        if (coupon.getValidStart() != null && now.isBefore(coupon.getValidStart())) {
            throw ResultCode.ACTIVITY_NOT_STARTED.exception();
        }
        if (coupon.getValidEnd() != null && now.isAfter(coupon.getValidEnd())) {
            throw ResultCode.ACTIVITY_ENDED.exception();
        }
        Integer perUserQty = coupon.getPerUserQty();
        if (perUserQty == null || perUserQty <= 0) {
            throw ResultCode.COUPON_CONFIG_ERROR.exception();
        }
        return coupon;
    }

    /**
     * 用户等级是否满足券的领取限制。activity 资格展示和 receive 校验共用。
     */
    private boolean isUserLevelEligible(Coupon coupon, UserInfo userInfo) {
        if (coupon.getUserLimitType() == null || coupon.getUserLimitType() == 1) {
            return true;
        }
        return userInfo != null && userInfo.getLevel() != null
                && coupon.getUserLimitType().equals(userInfo.getLevel());
    }

    /**
     * 判断 coupon.lua 的返回码，非成功直接抛业务异常。
     */
    private void assertReceiveSuccess(Long luaResult) {
        if (luaResult == LUA_SUCCESS) {
            return;
        }
        if (luaResult == LUA_KEY_MISSING) {
            throw ResultCode.COUPON_CONFIG_ERROR.exception();
        }
        if (luaResult == LUA_STOCK_INSUFFICIENT) {
            throw ResultCode.COUPON_STOCK_INSUFFICIENT.exception();
        }
        if (luaResult == LUA_ALREADY_RECEIVED) {
            throw ResultCode.COUPON_ALREADY_RECEIVED.exception();
        }
        // 脚本只有上面四种返回，走到这里说明常量表和 lua 文件对不上
        log.error("coupon.lua 返回未知结果 {}，按系统繁忙处理", luaResult);
        throw ResultCode.SYSTEM_BUSY.exception();
    }

    /**
     * 用户券的过期时间：固定时间券取活动结束时间，领取后 N 天券取「领取时刻 + validDays」。
     * <p>
     * 「领取后 N 天」的券 valid_end 本身是 NULL，不能直接拿来当过期时间。
     */
    private LocalDateTime resolveExpireTime(Coupon coupon) {
        if (CouponValidModeEnum.FIXED_TIME.getCode().equals(coupon.getValidMode())) {
            return coupon.getValidEnd();
        }
        return LocalDateTime.now().plusDays(coupon.getValidDays());
    }

    /**
     * Redis 预扣成功：发 MQ 异步落库；发送失败必须回滚预扣，否则库存与判重集合会永久多算。
     */
    private Result<CouponUser> dispatchReceive(Coupon coupon, Long userId) {
        Long couponId = coupon.getId();
        Integer perUserQty = coupon.getPerUserQty();
        LocalDateTime expireTime = resolveExpireTime(coupon);
        try {
            mqProducerUtils.sendCouponReceiveMessage(couponId, userId, perUserQty);
        } catch (Exception e) {
            log.error("发送领券MQ消息失败, couponId={}, userId={}", couponId, userId, e);
            rollbackRedis(couponId, userId, perUserQty);
            throw ResultCode.SYSTEM_BUSY.exception();
        }
        CouponUser couponUser = CouponUser.builder()
                .userId(userId)
                .couponId(couponId)
                .quantity(perUserQty)
                .unusedCount(perUserQty)
                .lockedCount(0)
                .usedCount(0)
                .expiredCount(0)
                .expireTime(expireTime)
                .createTime(LocalDateTime.now())
                .build();
        // 用户券列表缓存在 MQ 消费落库并提交后再清，避免旧列表被重新缓存
        return Result.success(couponUser);
    }

    /**
     * 消费用户领取优惠券异步存库
     * @param message 消息体
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void syncSave(CouponReceiveMessage message) {

        Long couponId = message.getCouponId();
        Long userId = message.getUserId();
        Integer quantity = message.getQuantity();

        Coupon coupon = getById(couponId);
        if (coupon == null) {
            throw ResultCode.COUPON_NOT_FOUND.exception();
        }
        LocalDateTime expireTime = resolveExpireTime(coupon);
        CouponUser couponUser = CouponUser.builder()
                .userId(userId)
                .couponId(couponId)
                .quantity(quantity)
                .unusedCount(quantity)
                .lockedCount(0)
                .usedCount(0)
                .expiredCount(0)
                .expireTime(expireTime) //补全过期时间
                .build();

        // 1. 先落用户领券记录：唯一索引 uk_user_coupon 就是幂等闸门
        try {
            couponUserMapper.insert(couponUser);
        } catch (DuplicateKeyException e) {
            // 重复投递说明已经处理过，不能再累加 receive_qty
            log.info("领券消息重复，已跳过, couponId={}, userId={}", couponId, userId);
            return;
        }

        // 2. 插入成功后再累加已领取数量（与 insert 同一事务，失败一起回滚）
        boolean isSuccess = lambdaUpdate()
                .setSql("receive_qty = receive_qty + " + quantity)
                .eq(Coupon::getId, couponId)
                .update();
        if (!isSuccess) {
            throw ResultCode.ASYNC_SAVE_FAILED.exception();
        }
        // 3. 过期加入 redis 维护
        if (CouponValidModeEnum.AFTER_RECEIVE.getCode().equals(coupon.getValidMode())) {
            updateCouponUserRedisCache(couponUser);
        }
    }

    /**
     * Redis不可用时，降级到数据库领取。
     * <p>
     * Redisson 锁包在事务外面（先锁住同一张券，再开事务），事务里做
     * 「查重 + 扣名额 + 落用户券」；这三步必须同进同退，否则会出现「名额扣了、券没发」。
     */
    private Result<CouponUser> deductByDb(Coupon coupon, Long userId) {
        Long couponId = coupon.getId();
        Integer perUserQty = coupon.getPerUserQty();
        RLock lock = redissonClient.getLock(RedisKeyGenerator.couponLock(couponId));
        try {
            boolean locked = lock.tryLock(3, 10, TimeUnit.SECONDS);
            if (!locked) {
                throw ResultCode.SYSTEM_BUSY.exception();
            }

            CouponUser couponUser = transactionTemplate.execute(status -> {
                Long count = couponUserMapper.selectCount(
                        new LambdaQueryWrapper<CouponUser>()
                                .eq(CouponUser::getUserId, userId)
                                .eq(CouponUser::getCouponId, couponId)
                );
                if (count != null && count > 0) {
                    throw ResultCode.COUPON_ALREADY_RECEIVED.exception();
                }
                // 名额推进与用户券落库在同一个事务里，任何一步失败一起回滚
                int rows = couponMapper.deductStock(couponId, perUserQty);
                if (rows == 0) {
                    throw ResultCode.COUPON_STOCK_INSUFFICIENT.exception();
                }
                CouponUser cu = CouponUser.builder()
                        .userId(userId)
                        .couponId(couponId)
                        .quantity(perUserQty)
                        .unusedCount(perUserQty)
                        .lockedCount(0)
                        .usedCount(0)
                        .expiredCount(0)
                        .expireTime(resolveExpireTime(coupon))
                        .createTime(LocalDateTime.now())
                        .build();
                couponUserMapper.insert(cu);
                return cu;
            });

            // 缓存清理失败不应该影响已经成功的领券
            try {
                RedisConnector.delete(RedisKeyGenerator.couponUserList(userId));
            } catch (Exception e) {
                log.warn("清理用户券列表缓存失败, userId={}", userId, e);
            }
            return Result.success(couponUser);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.error("DB降级领取被中断, couponId={}, userId={}", couponId, userId, e);
            throw ResultCode.SYSTEM_BUSY.exception();
        } finally {
            if (lock.isHeldByCurrentThread()) {
                lock.unlock();
            }
        }
    }

    /**
     * MQ发送失败时回滚Redis：把预扣的领取数量、已领取用户一起退回去
     */
    private void rollbackRedis(Long couponId, Long userId, Integer perUserQty) {
        String receivedKey = RedisKeyGenerator.couponReceivedKey(couponId);
        String receiveQtyKey = RedisKeyGenerator.couponReceiveQtyKey(couponId);
        try {
            // 用一段脚本保证两步同进同退：receivedKey 是 Set，不能对它做 INCR
            stringRedisTemplate.execute(
                    COUPON_ROLLBACK_SCRIPT,
                    Arrays.asList(receivedKey, receiveQtyKey),
                    String.valueOf(userId),
                    String.valueOf(perUserQty)
            );
        } catch (Exception e) {
            log.error("Redis回滚失败, couponId={}, userId={}", couponId, userId, e);
        }
    }

    // =============================================
    // 定时恢复对账
    // =============================================
    @Scheduled(fixedDelay = 300000)
    public void checkRedisAndRecover() {
        try {
            //探测是否存活
            stringRedisTemplate.opsForValue().get("health:check");
        } catch (Exception e) {
            log.warn("Redis不可用，跳过恢复");
            return;
        }

        List<Coupon> activeCoupons = couponMapper.selectActiveCoupons();
        for (Coupon coupon : activeCoupons) {
            try {
                recoverCouponCounter(coupon.getId());
            } catch (Exception e) {
                log.error("恢复优惠券失败, couponId={}", coupon.getId(), e);
            }
        }

        // 下架券的已发券仍会过期，到期 ZSet 和模板详情不能只恢复在架券
        List<Coupon> shelfCoupons = couponMapper.selectShelfCoupons();
        try {
            warmCouponDetailCache(shelfCoupons);
            updateCouponExpiryCaches(shelfCoupons);
        } catch (Exception e) {
            log.error("恢复优惠券模板/过期缓存失败", e);
        }
    }

    // =============================================
    // 恢复单个优惠券（对账修正 / 上架预热）
    // =============================================
    @Override
    public void recoverCouponCounter(Long couponId) {
        Coupon coupon = couponMapper.selectById(couponId);
        if (coupon == null) {
            return;
        }
        String stockKey = RedisKeyGenerator.couponStockKey(couponId);
        String receivedKey = RedisKeyGenerator.couponReceivedKey(couponId);
        String receiveQtyKey = RedisKeyGenerator.couponReceiveQtyKey(couponId);

        int dbReceiveQty = coupon.getReceiveQty() == null ? 0 : coupon.getReceiveQty();

        // ===== 第二步：读 Redis 当前值，只升不降 =====
        // Redis 的 receiveQty 可能包含尚未落库的在途 MQ 预扣；不能直接降回 DB 值，
        // 否则会多放名额。失败消息按约定人工清理，不在这里自动回退。
        String currentReceiveQtyStr = stringRedisTemplate.opsForValue().get(receiveQtyKey);
        int redisReceiveQty = currentReceiveQtyStr != null ? Integer.parseInt(currentReceiveQtyStr) : 0;
        int recoveredReceiveQty = Math.max(redisReceiveQty, dbReceiveQty);
        if (currentReceiveQtyStr == null || redisReceiveQty != recoveredReceiveQty) {
            log.warn("库存receiveQty偏差修正, couponId={}, redis当前={}, DB={}, 恢复为={}",
                    couponId, currentReceiveQtyStr, dbReceiveQty, recoveredReceiveQty);
            stringRedisTemplate.opsForValue().set(receiveQtyKey, String.valueOf(recoveredReceiveQty));
        }
        // ===== 第三步：重建已领取用户集合
        List<CouponUser> receivedUsers = couponUserMapper.selectList(
                new LambdaQueryWrapper<CouponUser>()
                        .eq(CouponUser::getCouponId, couponId)
                        .select(CouponUser::getUserId)
        );
        Set<String> members = stringRedisTemplate.opsForSet().members(receivedKey);
        if (!CollectionUtils.isEmpty(members)) {
            String[] userIds = receivedUsers.stream()
                    .map(CouponUser::getUserId)
                    .map(String::valueOf)
                    .filter(receivedUser -> !members.contains(receivedUser))
                    .toArray(String[]::new);
            if (ArrayUtils.isNotEmpty(userIds)) {
                stringRedisTemplate.opsForSet().add(receivedKey, userIds);
            }
        } else {
            if (receivedUsers != null && !receivedUsers.isEmpty()) {
                // TODO: 数据量大时改为分批查询写入
                String[] userIds = receivedUsers.stream()
                        .map(CouponUser::getUserId)
                        .map(String::valueOf)
                        .toArray(String[]::new);
                if (ArrayUtils.isNotEmpty(userIds)) {
                    stringRedisTemplate.opsForSet().add(receivedKey, userIds);
                }
            }
        }
        // ===== 第四步：设置 TTL =====
        long ttl =0;
        if (coupon.getValidMode()==1) {
            ttl = calculateTtl(coupon);
        }
        if (ttl > 0) {
            stringRedisTemplate.expire(stockKey, ttl, TimeUnit.SECONDS);
            stringRedisTemplate.expire(receivedKey, ttl, TimeUnit.SECONDS);
        }
        stringRedisTemplate.opsForValue().setIfAbsent(stockKey, String.valueOf(coupon.getTotalQty()));
        log.info("Redis恢复完成, couponId={}, dbReceiveQty={}, recoveredReceiveQty={}",
                couponId, dbReceiveQty, recoveredReceiveQty);
    }

    // =============================================
    // 计算优惠券剩余有效时间（秒）
    // =============================================
    private long calculateTtl(Coupon coupon) {
        long endTimestamp = coupon.getValidEnd().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        long now = System.currentTimeMillis();
        return Math.max((endTimestamp - now) / 1000, 0);
    }

    /**
     * 初始化更新购物券缓存
     */
    @Override
    public void updateCouponRedisCache() {
        // 下架券的已发券仍可用/仍需过期，模板详情和过期 ZSet 要覆盖上架 + 下架
        List<Coupon> couponList = lambdaQuery()
                .in(Coupon::getStatus, CouponStatusEnum.ON_SHELF.getCode(), CouponStatusEnum.OFF_SHELF.getCode())
                .list();
        warmCouponDetailCache(couponList);
        updateCouponExpiryCaches(couponList);
    }

    /**
     * 批量写模板详情缓存（上架 + 下架券都写，下架券的已发券仍要能下单）
     */
    private void warmCouponDetailCache(List<Coupon> couponList) {
        if (CollectionUtils.isEmpty(couponList)) {
            return;
        }
        RedisConnector.executePipelined(new SessionCallback<>() {
            @Override
            public <K, V> Object execute(@Nullable RedisOperations<K, V> operations) throws DataAccessException {
                for (Coupon coupon : couponList) {
                    RedisConnector.setHashObject(RedisKeyGenerator.couponDetail(coupon.getId()), coupon);
                }
                return null;
            }
        });
    }

    /**
     * 重建模板级/用户券级过期 ZSet；上架和下架券都要覆盖
     */
    private void updateCouponExpiryCaches(List<Coupon> couponList) {
        if (CollectionUtils.isEmpty(couponList)) {
            return;
        }
        List<Coupon> couponFixedTimeList = couponList.stream()
                .filter(coupon -> Objects.equals(coupon.getValidMode(), CouponValidModeEnum.FIXED_TIME.getCode()))
                .toList();
        updateCouponFixedTimeListCache(couponFixedTimeList);

        List<Coupon> couponAfterReceiveList = couponList.stream()
                .filter(coupon -> Objects.equals(coupon.getValidMode(), CouponValidModeEnum.AFTER_RECEIVE.getCode()))
                .toList();
        updateAfterReceiveListCache(couponAfterReceiveList);
    }

    /**
     * 更新固定时间优惠券缓存
     * 维护 ZSet 存储优惠券id 监控状态变化 , 维护 Set存储用户 id
     * @param couponList 固定时间优惠券列表
     */
    private void updateCouponFixedTimeListCache(List<Coupon> couponList) {
        if (couponList == null || couponList.isEmpty()) {
            return;
        }
        for (Coupon coupon : couponList) {
            LocalDateTime validStart = coupon.getValidStart();
            LocalDateTime validEnd = coupon.getValidEnd();
            if (validStart == null || validEnd == null) {
                continue;
            }
            LocalDateTime now = LocalDateTime.now();
            Long couponId = coupon.getId();
            if (now.isBefore(validStart)) {
                long timestamp = validStart.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
                String key = RedisKeyGenerator.couponFixedTimeUnBeginZSet();
                RedisConnector.opsForZSet().add(key, couponId, timestamp);
            } else if (!now.isBefore(validStart) && now.isBefore(validEnd)) {
                long timestamp = validEnd.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
                String key = RedisKeyGenerator.couponFixedTimeInProgressZSet();
                RedisConnector.opsForZSet().add(key, couponId, timestamp);
            }
        }
    }

    /**
     * 更新领劵后 N 天 优惠券缓存
     * 维护 ZSet (其中存储 couponUserId)监控状态变化 和 Set 存储用户 id
     * @param couponList 领券后 N 天优惠券列表
     */
    private void updateAfterReceiveListCache(List<Coupon> couponList) {
        List<Long> couponIdList = couponList.stream().map(Coupon::getId).collect(Collectors.toList());
        if (CollectionUtils.isEmpty(couponIdList)) {
            return;
        }
        Map<Long, List<CouponUser>> couponUserMap = couponUserService.lambdaQuery()
                .in(CouponUser::getCouponId, couponIdList).list()
                .stream().collect(Collectors.groupingBy(CouponUser::getCouponId));

        RedisConnector.executePipelined(new SessionCallback<>() {
            @Override
            public <K, V> Object execute(@Nullable RedisOperations<K, V> operations) throws DataAccessException {
                for (Coupon coupon : couponList) {
                    List<CouponUser> couponUserList = couponUserMap.get(coupon.getId());
                    if (couponUserList == null) {
                        continue;
                    }
                    couponUserList.forEach(couponUser -> {
                        Long couponUserId = couponUser.getId();
                        LocalDateTime now = LocalDateTime.now();
                        LocalDateTime end = couponUser.getExpireTime();
                        if (now.isBefore(end)) {
                            String key = RedisKeyGenerator.couponAfterReceiveTimeInProgressZSet();
                            long timestamp = end.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
                            RedisConnector.opsForZSet().add(key, couponUserId, timestamp);
                        }
                    });
                }
                return null;
            }
        });
    }
    /**
     * 更新 N 天后过期的优惠券的 ZSet 缓存 其中存储couponUserId
     * @param couponUser 用户持有的优惠券
     */
    private void updateCouponUserRedisCache(CouponUser couponUser) {
        Long couponUserId = couponUser.getId();
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime end = couponUser.getExpireTime();
        if (now.isBefore(end)) {
            String key = RedisKeyGenerator.couponAfterReceiveTimeInProgressZSet();
            long timestamp = end.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
            RedisConnector.opsForZSet().add(key, couponUserId, timestamp);
        }
    }

    /**
     * 上架优惠券活动
     * @param couponId 优惠券id
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Result<?> onShlef(Long couponId) {
        Coupon coupon = getById(couponId);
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
            lambdaUpdate().set(Coupon::getStatus, CouponStatusEnum.EXPIRED.getCode())
                    .eq(Coupon::getId, couponId).update();
            throw ResultCode.COUPON_EXPIRED.exception();
        }

        lambdaUpdate().set(Coupon::getStatus, CouponStatusEnum.ON_SHELF.getCode())
                .eq(Coupon::getId, couponId).update();
        coupon.setStatus(CouponStatusEnum.ON_SHELF);
        // 下架券重新上架时不能把已发出的券恢复成未使用（该字段已删除），只刷新模板自身状态
        RedisConnector.setHashObject(RedisKeyGenerator.couponDetail(couponId), coupon);

        if (coupon.getReleaseTime() == null || !coupon.getReleaseTime().isAfter(now)) {
            // 计数只补不降，避免覆盖 Redis 里尚未落库的在途预扣
            recoverCouponCounter(couponId);
        } else {
            String couponActivityUnBeginZSetKey = RedisKeyGenerator.couponActivityUnBeginZSet();
            long releaseTimestamp = coupon.getReleaseTime()
                    .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
            RedisConnector.opsForZSet().add(couponActivityUnBeginZSetKey, couponId, releaseTimestamp);
        }
        RedisConnector.delete(RedisKeyGenerator.couponActivity());
        // 上架、下架都影响 myList 中的 couponStatus
        updateCouponExpiryCaches(List.of(coupon));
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
        Coupon coupon = getById(couponId);
        if (coupon == null) {
            throw ResultCode.COUPON_NOT_FOUND.exception();
        }
        if (!CouponStatusEnum.ON_SHELF.equals(coupon.getStatus())) {
            throw ResultCode.ACTIVITY_OFF_SHELF.exception();
        }

        lambdaUpdate().set(Coupon::getStatus, CouponStatusEnum.OFF_SHELF.getCode())
                .eq(Coupon::getId, couponId).update();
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
     * 查看用户优惠券列表
     */
    @Override
    public Result<List<CouponUserVO>> showCouponUserList() {
        String userId = BaseContext.getUserId();
        //查缓存
        String couponUserListKey = RedisKeyGenerator.couponUserList(Long.valueOf(userId));
        String jsonStr = StringRedisConnector.opsForValue().get(couponUserListKey);
        List<CouponUserVO> couponUserList = new ArrayList<>();
        if (StringUtils.isNotBlank(jsonStr)) {
            // TypeReference解决泛型List反序列化
            try {
                couponUserList = objectMapper.readValue(jsonStr, new TypeReference<List<CouponUserVO>>() {});
            } catch (JsonProcessingException e) {
                log.error("解析用户优惠券缓存异常,key={}", couponUserListKey, e);
                // 解析失败，置空，让程序走查库刷新缓存
                couponUserList = null;
            }
        }
        // 2. 缓存未命中，查库拼装
        if (CollectionUtils.isEmpty(couponUserList)) {
            //查库拼装(所有优惠券
            List<CouponUser> list = couponUserService.lambdaQuery().eq(CouponUser::getUserId, userId).list();
            if (CollectionUtils.isEmpty(list)) {
                return Result.success();
            }
            list = list.stream().filter(couponUser -> couponUser.getUnusedCount() > 0 || couponUser.getLockedCount() > 0).toList();
            if (CollectionUtils.isEmpty(list)) {
                return Result.success();
            }
            List<Long> couponIds = list.stream().map(CouponUser::getCouponId).distinct().toList();
            List<Coupon> couponList = lambdaQuery().in(Coupon::getId, couponIds).list();
            Map<Long, Coupon> couponMap = couponList.stream().collect(Collectors.toMap(Coupon::getId, coupon -> coupon));
            couponUserList = list.stream().map(couponUser -> {
                Coupon coupon = couponMap.get(couponUser.getCouponId());
                CouponUserVO vo = copyMapper.toCouponUserVO(coupon, couponUser);
                // 模板缺失时仍保留原始 couponId，便于前端和排障展示
                if (vo.getCouponId() == null) {
                    vo.setCouponId(couponUser.getCouponId());
                }
                return vo;
            }).toList();
            // 写入缓存
            try {
                String json = objectMapper.writeValueAsString(couponUserList);
                // 设置过期时间，30分钟示例
                StringRedisConnector.opsForValue().set(couponUserListKey, json, 30, TimeUnit.MINUTES);
            } catch (JsonProcessingException e) {
                log.error("写入用户优惠券缓存序列化异常,key={}", couponUserListKey, e);
            }
        }
        // usable 依赖当前时间，缓存命中后也要按当前时间重算
        enrichUsability(couponUserList);
        return Result.success(couponUserList);
    }

    /**
     * 按当前时间计算用户券是否还能用于新订单。
     * 下架券只要用户券自身未过期、还有未使用数量，就仍然可用。
     */
    void enrichUsability(List<CouponUserVO> couponUserList) {
        if (CollectionUtils.isEmpty(couponUserList)) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        for (CouponUserVO vo : couponUserList) {
            vo.setUsable(false);
            vo.setUnusableReason(null);
            if (vo.getCouponId() == null || vo.getCouponStatus() == null) {
                vo.setUnusableReason("券模板不存在");
                continue;
            }
            if (vo.getExpireTime() != null && !vo.getExpireTime().isAfter(now)) {
                vo.setUnusableReason("已过期");
                continue;
            }
            if (vo.getUnusedCount() == null || vo.getUnusedCount() <= 0) {
                vo.setUnusableReason(vo.getLockedCount() != null && vo.getLockedCount() > 0 ? "使用中" : "已用完");
                continue;
            }
            if (CouponStatusEnum.DRAFT.equals(vo.getCouponStatus())) {
                vo.setUnusableReason("未上架");
                continue;
            }
            if (CouponStatusEnum.EXPIRED.equals(vo.getCouponStatus())) {
                vo.setUnusableReason("已过期");
                continue;
            }
            vo.setUsable(true);
        }
    }

    /**
     * 管理端全量优惠券列表：按创建时间倒序，直查数据库，保证草稿/下架/过期状态实时
     */
    @Override
    public Result<List<Coupon>> showCouponAdminList() {
        List<Coupon> coupons = lambdaQuery()
                .orderByDesc(Coupon::getCreateTime)
                .orderByDesc(Coupon::getId)
                .list();
        return Result.success(coupons);
    }

    /**
     * 查看领券中心活动：模板列表走全局缓存，当前用户状态和实时数量每次请求计算
     */
    @Override
    public Result<List<CouponActivityVO>> showCouponActivityList() {
        String couponActivityKey = RedisKeyGenerator.couponActivity();
        List<Coupon> coupons = (List<Coupon>) RedisConnector.opsForValue().get(couponActivityKey);
        // 注意：空列表也是有效缓存，不能再用 isEmpty 判定缓存未命中
        if (coupons != null) {
            return Result.success(buildCouponActivityVOs(coupons));
        }

        String couponActivityLockKey = RedisKeyGenerator.couponActivityLock();
        RLock lock = redissonClient.getLock(couponActivityLockKey);
        try {
            boolean isLocked = lock.tryLock(5, 30, TimeUnit.SECONDS);
            if (isLocked) {
                coupons = (List<Coupon>) RedisConnector.opsForValue().get(couponActivityKey);
                if (coupons != null) {
                    return Result.success(buildCouponActivityVOs(coupons));
                }
                coupons = lambdaQuery()
                        .eq(Coupon::getStatus, CouponStatusEnum.ON_SHELF)
                        .le(Coupon::getReleaseTime, LocalDateTime.now())
                        .list();
                if (CollectionUtils.isEmpty(coupons)) {
                    RedisConnector.opsForValue().set(couponActivityKey, Collections.emptyList(), 5, TimeUnit.MINUTES);
                    return Result.success(Collections.emptyList());
                }
                RedisConnector.opsForValue().set(couponActivityKey, coupons, 30, TimeUnit.MINUTES);
                return Result.success(buildCouponActivityVOs(coupons));
            }
            Thread.sleep(50);
            coupons = (List<Coupon>) RedisConnector.opsForValue().get(couponActivityKey);
            if (coupons != null) {
                return Result.success(buildCouponActivityVOs(coupons));
            }
            // 没抢到缓存重建锁，但缓存仍为空：让前端重试，不把 5012 配置错误抛给用户
            throw ResultCode.SYSTEM_BUSY.exception();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BusinessException(
                    ResultCode.LOCK_ERROR.getCode(),
                    ResultCode.LOCK_ERROR.getMessage(),
                    ResultCode.LOCK_ERROR.getDetail(),
                    e
            );
        } finally {
            if (lock.isHeldByCurrentThread()) {
                lock.unlock();
            }
        }
    }

    /**
     * 把缓存中的券模板组装成当前用户的领券中心视图。
     */
    private List<CouponActivityVO> buildCouponActivityVOs(List<Coupon> coupons) {
        if (CollectionUtils.isEmpty(coupons)) {
            return Collections.emptyList();
        }
        LocalDateTime now = LocalDateTime.now();
        UserInfo userInfo = BaseContext.getUserInfo();
        String userId = userInfo == null ? null : userInfo.getId();
        Long userIdLong = null;
        if (StringUtils.isNotBlank(userId)) {
            try {
                userIdLong = Long.valueOf(userId);
            } catch (NumberFormatException e) {
                log.warn("领券中心用户ID非法, userId={}", userId);
            }
        }

        // 以缓存里的券为准，但仍过滤掉下架/过期状态和未到发行时间的脏缓存
        List<Coupon> visible = coupons.stream()
                .filter(coupon -> CouponStatusEnum.ON_SHELF.equals(coupon.getStatus()))
                .filter(coupon -> coupon.getReleaseTime() == null || !now.isBefore(coupon.getReleaseTime()))
                .toList();
        if (visible.isEmpty()) {
            return Collections.emptyList();
        }

        List<Long> couponIds = visible.stream().map(Coupon::getId).toList();
        Set<Long> claimedIds = Collections.emptySet();
        // 查询当前用户已领取的券ID
        if (userIdLong != null) {
            claimedIds = couponUserService.lambdaQuery()
                    .eq(CouponUser::getUserId, userIdLong)
                    .in(CouponUser::getCouponId, couponIds)
                    .select(CouponUser::getCouponId)
                    .list()
                    .stream()
                    .map(CouponUser::getCouponId)
                    .collect(Collectors.toSet());
        }
        //
        List<String> receiveQtyKeys = visible.stream()
                .map(coupon -> RedisKeyGenerator.couponReceiveQtyKey(coupon.getId()))
                .toList();
        List<String> redisReceiveQtyValues = null;
        try {
            // 从 Redis 中批量获取领取计数
            redisReceiveQtyValues = stringRedisTemplate.opsForValue().multiGet(receiveQtyKeys);
        } catch (Exception e) {
            log.warn("查询领券中心 Redis 领取计数失败，回退数据库计数", e);
        }
        // 组装视图
        List<CouponActivityVO> result = new ArrayList<>(visible.size());
        for (int i = 0; i < visible.size(); i++) {
            Coupon coupon = visible.get(i);
            int dbReceiveQty = coupon.getReceiveQty() == null ? 0 : coupon.getReceiveQty();
            int redisReceiveQty = dbReceiveQty;
            // 从 Redis 中获取领取计数
            if (redisReceiveQtyValues != null && i < redisReceiveQtyValues.size()) {
                String value = redisReceiveQtyValues.get(i);
                if (StringUtils.isNotBlank(value)) {
                    try {
                        redisReceiveQty = Math.max(dbReceiveQty, Integer.parseInt(value));
                    } catch (NumberFormatException e) {
                        log.warn("领券中心 Redis 领取计数非法, couponId={}, value={}", coupon.getId(), value);
                    }
                }
            }
            int totalQty = coupon.getTotalQty() == null ? 0 : coupon.getTotalQty();
            int remainingQty = Math.max(totalQty - redisReceiveQty, 0);

            boolean claimed = claimedIds.contains(coupon.getId());
            boolean processing = false;
            // 查询是否正在处理领取该券
            if (!claimed && StringUtils.isNotBlank(userId)) {
                try {
                    processing = Boolean.TRUE.equals(stringRedisTemplate.opsForSet()
                            .isMember(RedisKeyGenerator.couponReceivedKey(coupon.getId()), userId));
                } catch (Exception e) {
                    log.warn("查询领券中心 Redis 已领取集合失败, couponId={}, userId={}", coupon.getId(), userId, e);
                }
            }

            CouponReceiveStateEnum state = resolveReceiveState(
                    coupon, userInfo, claimed, processing, remainingQty, now);
            CouponActivityVO vo = copyMapper.couponToCouponActivityVO(coupon);
            vo.setReceiveQty(redisReceiveQty);
            vo.setRemainingQty(remainingQty);
            vo.setReceiveState(state);
            vo.setCanReceive(CouponReceiveStateEnum.AVAILABLE == state);
            result.add(vo);
        }
        return result;
    }

    /**
     * 计算当前用户的领取状态。拆出来方便单元测试状态优先级。
     */
    CouponReceiveStateEnum resolveReceiveState(Coupon coupon, UserInfo userInfo,
                                               boolean claimed, boolean processing,
                                               int remainingQty, LocalDateTime now) {
        if (claimed) {
            return CouponReceiveStateEnum.CLAIMED;
        }
        if (processing) {
            return CouponReceiveStateEnum.PROCESSING;
        }
        if (!isUserLevelEligible(coupon, userInfo)) {
            return CouponReceiveStateEnum.LEVEL_MISMATCH;
        }
        if ((coupon.getReleaseTime() != null && now.isBefore(coupon.getReleaseTime()))
                || (coupon.getValidStart() != null && now.isBefore(coupon.getValidStart()))) {
            return CouponReceiveStateEnum.NOT_STARTED;
        }
        if (coupon.getValidEnd() != null && !now.isBefore(coupon.getValidEnd())) {
            return CouponReceiveStateEnum.ENDED;
        }
        Integer perUserQty = coupon.getPerUserQty();
        if (perUserQty == null || perUserQty <= 0 || remainingQty < perUserQty) {
            return CouponReceiveStateEnum.SOLD_OUT;
        }
        return CouponReceiveStateEnum.AVAILABLE;
    }
}
