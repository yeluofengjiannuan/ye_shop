package com.itxindeshang.service.impl;


import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.CollectionUtils;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.itxindeshang.common.generator.SnowflakeIdGenerator;
import com.itxindeshang.common.mapstruct.CopyMapper;
import com.itxindeshang.common.result.PageResult;
import com.itxindeshang.common.result.Result;
import com.itxindeshang.common.result.ResultCode;
import com.itxindeshang.common.result.StockCheckResult;
import com.itxindeshang.context.BaseContext;
import com.itxindeshang.infrastructure.redis.connect.RedisConnector;
import com.itxindeshang.infrastructure.redis.generator.RedisKeyGenerator;
import com.itxindeshang.job.delay.CancelUnpaidOrderDelayJob;
import com.itxindeshang.mapper.CouponMapper;
import com.itxindeshang.mapper.CouponUserMapper;
import com.itxindeshang.mapper.OrderMapper;
import com.itxindeshang.mapper.ProductMapper;
import com.itxindeshang.pojo.dto.OrderDTO;
import com.itxindeshang.pojo.dto.OrderItemDTO;
import com.itxindeshang.pojo.entity.*;
import com.itxindeshang.pojo.enums.CouponStatusEnum;
import com.itxindeshang.pojo.enums.OrderPageEnum;
import com.itxindeshang.pojo.enums.OrderStatusEnum;
import com.itxindeshang.pojo.enums.PayTypeEnum;
import com.itxindeshang.pojo.vo.OrderAddressVO;
import com.itxindeshang.pojo.vo.OrderStatusCountVO;
import com.itxindeshang.pojo.vo.OrderWithItemVO;
import com.itxindeshang.pojo.vo.ProductSpecVO;
import com.itxindeshang.service.*;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@Slf4j
public class OrderServiceImpl extends ServiceImpl<OrderMapper, Order> implements OrderService {
    @Resource
    private CopyMapper copyMapper;

    @Resource
    private  SnowflakeIdGenerator snowflakeIdGenerator;

    @Resource
    private OrderItemService orderItemService;

    @Resource
    private AddressService addressService;

    @Resource
    private CouponUserService couponUserService;

    @Resource
    private CancelUnpaidOrderDelayJob cancelUnpaidOrderDelayJob;

    @Resource
    private ProductMapper productMapper;

    @Resource
    private CouponProductService couponProductService;

    @Resource
    private  CouponCategoryService couponCategoryService;

    @Resource
    private SyncTaskService syncTaskService;

    @Resource
    private CouponUserMapper couponUserMapper;

    @Resource
    private CouponMapper couponMapper;

    @Resource
    private OrderMapper orderMapper;

    /**
     * 订单号冲突最大重试次数（订单号由雪花算法生成，正常不会冲突，这里只做兜底）
     */
    private static final int ORDER_NO_MAX_RETRY = 3;

    /**
     * 订单列表每页最大条数，防止前端传 pageSize=100000 把整表捞出来
     */
    private static final int ORDER_PAGE_MAX_SIZE = 50;

    /**
     * 新增订单
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Result<OrderWithItemVO> insertOrder(OrderDTO orderDTO) {
        // 1. 基础校验
        if (Objects.isNull(orderDTO.getOrderItems()) || orderDTO.getOrderItems().isEmpty()) {
            throw ResultCode.ORDER_ITEMS_EMPTY.exception();
        }

        try {
            // 2. 准备数据 (查地址、查券、查商品)
            OrderContext context = prepareOrderData(orderDTO);

            // 3. 校验并锁定资源 (扣库存、锁优惠券)
            validateAndLockResources(context);
            // 4. 计算金额 (总价、分摊优惠)
            calculateOrderAmount(context);

            // 5. 落库 (保存订单、订单项)
            OrderWithItemVO resultVO = persistOrder(context);

            // 6. 后置动作 (发消息)
            cancelUnpaidOrderDelayJob.setUnpaidOrderNoToDelayQueue(context.getOrder().getOrderNo());
            String userId = BaseContext.getUserId();
            //下单锁了券，用户券列表里的可用/锁定数量变了，清掉列表缓存
            if (orderDTO.getCouponUserId() != null) {
                couponUserService.evictUserListCache(Long.valueOf(userId));
            }

            return Result.success(resultVO);

        } catch (Exception e) {
            // 如果有业务异常需要回滚特定操作（比如解锁优惠券），可以在这里处理
            // 但因为有 @Transactional，数据库操作会自动回滚
            throw e;
        }
    }

    /**
     * 主动取消订单
     * @param orderNo 订单号
     * @param cancelReason 取消原因
     */
    @Override
    public Result<?> cancelOrder(String orderNo, String cancelReason) {
        // 归属校验：只能取消自己的订单；越权与不存在统一返回 6001，避免枚举订单号
        Order order = lambdaQuery()
                .eq(Order::getOrderNo, orderNo)
                .eq(Order::getUserId, Long.valueOf(BaseContext.getUserId()))
                .one();
        if (order == null) {
            throw ResultCode.ORDER_NOT_EXIST.exception();
        }
        if (order.getStatus() != OrderStatusEnum.PENDING_PAYMENT) {
            throw ResultCode.ORDER_STATUS_INVALID.exception();
            // TODO: 支付成功后的取消/退款语义尚未实现，目前只有待支付状态允许取消
        }
        //这里加什么判断啊
        cancelUnpaidOrderDelayJob.cancelOrder(orderNo,cancelReason);
        //取消的情形需要多样考虑，根据订单情况考虑是取消，或者说取消要退钱，status==7是处理售后这里估计就可以是退款
        return Result.success();
    }

    /**
     * 支付成功
     * <p>
     * 状态流转、优惠券核销、销量累加、商品同步任务全部在同一个事务里完成。
     * 原先这些是发 MQ 让消费者做的，消息一丢就永久不一致。
     * @param orderNo 订单号
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Result<?> paySuccess(String orderNo) {
        Long userId = Long.valueOf(BaseContext.getUserId());
        // 1. 判断是否存在，且只允许当前用户支付自己的订单
        Order order = orderMapper.selectOne(Wrappers.<Order>lambdaQuery()
                .eq(Order::getOrderNo, orderNo)
                .eq(Order::getUserId, userId));
        if (order == null) {
            throw ResultCode.ORDER_NOT_EXIST.exception();
        }
        // 3. 记录支付时间；支付成功后进入待发货，后续由管理员发货、用户确认收货推进
        boolean updateSuccess = orderMapper.update(null, Wrappers.<Order>lambdaUpdate()
                .set(Order::getPayTime, LocalDateTime.now())
                .set(Order::getPayType, PayTypeEnum.WECHAT_PAY)//这里先写微信支付，后续再看怎么优化
                .set(Order::getStatus, OrderStatusEnum.PENDING_SHIPMENT)
                .eq(Order::getStatus, OrderStatusEnum.PENDING_PAYMENT) // 乐观锁思想：检查旧状态
                .eq(Order::getOrderNo, orderNo)
                .eq(Order::getUserId, userId)) > 0;
        if (!updateSuccess) {
            // 如果更新失败，说明订单可能已经支付过了，或者状态被修改了
            // 这里直接返回成功，告诉支付平台“我收到了”，避免平台一直重试回调
            log.warn("订单 {} 状态非未支付，可能是重复回调，当前状态：{}", orderNo, order.getStatus());
            return Result.success("订单已处理，无需重复支付");
        }
        // 同事务完成支付副作用：券核销、销量累加、商品同步任务
        applyPaySuccessSideEffects(order);
        cancelUnpaidOrderDelayJob.setPaidOrderNoToCancelDelayQueue(orderNo);
        return Result.success();
    }

    /**
     * 用户确认收货：待收货 -> 已完成，只能操作自己的订单
     */
    @Override
    public Result<?> confirmReceipt(String orderNo) {
        Long userId = Long.valueOf(BaseContext.getUserId());
        Order order = orderMapper.selectOne(Wrappers.<Order>lambdaQuery()
                .eq(Order::getOrderNo, orderNo)
                .eq(Order::getUserId, userId));
        if (order == null) {
            throw ResultCode.ORDER_NOT_EXIST.exception();
        }
        if (order.getStatus() != OrderStatusEnum.PENDING_RECEIPT) {
            throw ResultCode.ORDER_STATUS_INVALID.exception(
                    "当前订单状态不支持确认收货，仅待收货订单可确认收货");
        }
        int rows = orderMapper.update(null, Wrappers.<Order>lambdaUpdate()
                .set(Order::getStatus, OrderStatusEnum.COMPLETED)
                .set(Order::getReceiveTime, LocalDateTime.now())
                .eq(Order::getOrderNo, orderNo)
                .eq(Order::getUserId, userId)
                .eq(Order::getStatus, OrderStatusEnum.PENDING_RECEIPT));
        if (rows == 0) {
            // 查询后状态被并发修改
            throw ResultCode.ORDER_STATUS_INVALID.exception(
                    "当前订单状态不支持确认收货，仅待收货订单可确认收货");
        }
        return Result.success();
    }

    /**
     * 支付成功的落库动作（与状态更新同一个事务）
     *
     * @param order 订单
     */
    private void applyPaySuccessSideEffects(Order order) {
        String orderNo = order.getOrderNo();
        // 幂等闸门：重复回调时这里返回 0，直接跳过
        if (baseMapper.markSalesSynced(orderNo) == 0) {
            log.info("支付成功：销量已同步过或订单状态不匹配，跳过, orderNo={}", orderNo);
            return;
        }
        // 优惠券 locked -> used，同时清掉用户券列表缓存
        if (order.getCouponUserId() != null) {
            couponUserMapper.updatePaySuccess(orderNo);
            couponUserService.evictUserListCache(order.getUserId());
        }
        List<OrderItem> items = orderItemService.lambdaQuery().eq(OrderItem::getOrderNo, orderNo).list();
        if (CollectionUtils.isEmpty(items)) {
            log.warn("支付成功：订单商品为空, orderNo={}", orderNo);
            return;
        }
        Map<Long, Integer> productQuantityMap = items.stream()
                .collect(Collectors.toMap(OrderItem::getProductId, OrderItem::getQuantity, Integer::sum));
        productMapper.batchUpdateSalesCount(productQuantityMap);
        // 销量变了，通知 ES 重建这些商品的文档
        productQuantityMap.keySet().forEach(syncTaskService::recordProduct);
    }

    /**
     * 根据订单号查看订单详情
     * @param orderNo 订单号
     */
    @Override
    public Result<OrderWithItemVO> getOrderDesc(String orderNo) {
        // 归属校验：只能查看自己的订单
        Order order = lambdaQuery()
                .eq(Order::getOrderNo, orderNo)
                .eq(Order::getUserId, Long.valueOf(BaseContext.getUserId()))
                .one();
        if (order == null) {
            throw ResultCode.ORDER_NOT_EXIST.exception();
        }
        List<OrderItem> items = orderItemService.lambdaQuery().eq(OrderItem::getOrderNo, orderNo).list();
        order.setOrderItems(items);
        OrderWithItemVO result = copyMapper.orderToOrderWithItemVO(order);
        OrderAddressVO addressVO =copyMapper.orderToOrderAddressVO(order);
        result.setAddress(addressVO);
        return Result.success(result);
    }

    // --- 拆分出的私有方法 ---

    /**
     * 1. 准备数据：查地址、查优惠券、查商品信息
     */
    private OrderContext prepareOrderData(OrderDTO orderDTO) {
        OrderContext context = new OrderContext();
        context.setOrderDTO(orderDTO);

        // 1.1 处理地址
        Address address = addressService.getById(orderDTO.getAddressId());
        if (address == null || !address.getUserId().equals(Long.valueOf(BaseContext.getUserId()))) {
            throw ResultCode.ORDER_ADDRESS_INVALID.exception();
        }
        context.setAddress(address);

        // 1.3 处理商品信息 (批量查询)
        List<Long> specIds = orderDTO.getOrderItems().stream().map(OrderItemDTO::getSpecId).distinct().toList();
        List<ProductSpecVO> specList = productMapper.selectSpecsBatch(specIds);
        Map<Long, ProductSpecVO> specMap = specList.stream().collect(Collectors.toMap(ProductSpecVO::getSpecId, Function.identity()));
        context.setSpecMap(specMap);

        if (orderDTO.getCouponUserId()!=null) {
            // 1.2 处理优惠券
            CouponUser couponUser = couponUserService.getById(orderDTO.getCouponUserId());
            // 归属校验：不存在与不属于当前用户统一返回同一错误码，避免枚举他人券 ID
            if (couponUser == null
                    || !Objects.equals(couponUser.getUserId(), Long.valueOf(BaseContext.getUserId()))) {
                throw ResultCode.ORDER_COUPON_NOT_FOUND.exception();
            }
            if (couponUser.getUnusedCount().equals(0)) {
                throw ResultCode.ORDER_COUPON_UNAVAILABLE.exception();
            }
            // 用户券有效期：expireTime 为空视为不过期（历史数据），否则必须严格晚于当前时间
            if (couponUser.getExpireTime() != null
                    && !couponUser.getExpireTime().isAfter(LocalDateTime.now())) {
                throw ResultCode.COUPON_EXPIRED.exception();
            }
            // 这里只做读取，不做更新（更新放到 validate 阶段）
            context.setCouponUser(couponUser);
            Coupon coupon = RedisConnector.getHashObject(RedisKeyGenerator.couponDetail(couponUser.getCouponId()), Coupon.class);
            if (coupon == null) {
                // 缓存缺失时回读 DB：下架券的已发券仍可用，不能因为缓存被清就拒绝
                coupon = couponMapper.selectById(couponUser.getCouponId());
            }
            if (coupon == null) {
                throw ResultCode.ORDER_COUPON_UNAVAILABLE.exception();
            }
            // 下架只停止新领，已发券可用；草稿和已过期模板拒绝
            if (!CouponStatusEnum.ON_SHELF.equals(coupon.getStatus())
                    && !CouponStatusEnum.OFF_SHELF.equals(coupon.getStatus())) {
                throw ResultCode.ORDER_COUPON_UNAVAILABLE.exception();
            }
            // 活动窗口：固定时间券可能配置 validStart / validEnd
            LocalDateTime now = LocalDateTime.now();
            if (coupon.getValidStart() != null && now.isBefore(coupon.getValidStart())) {
                throw ResultCode.ACTIVITY_NOT_STARTED.exception();
            }
            if (coupon.getValidEnd() != null && now.isAfter(coupon.getValidEnd())) {
                throw ResultCode.ACTIVITY_ENDED.exception();
            }
            context.setCoupon(coupon);
            //1.4校验优惠券是否能覆盖商品
            List<Long> productIds = orderDTO.getOrderItems().stream().map(OrderItemDTO::getProductId).distinct().toList();
            List<OrderItemDTO> items = orderDTO.getOrderItems();
            if (coupon.getUseScope() == 1) {
                // 全场通用：所有商品都符合
                context.setApplicableProductIds(
                        items.stream().map(OrderItemDTO::getProductId).collect(Collectors.toSet())
                );
            } else if (coupon.getUseScope() == 2) {
                //指定商品
                List<CouponProduct> list = couponProductService.lambdaQuery().eq(CouponProduct::getCouponId, coupon.getId()).list();
                Set<Long> relatedProductIds = list.stream().map(CouponProduct::getProductId).collect(Collectors.toSet());
                // 取交集：订单商品中，哪些在优惠券关联的商品列表里
                Set<Long> applicableIds = items.stream()
                        .map(OrderItemDTO::getProductId)
                        .filter(relatedProductIds::contains)
                        .collect(Collectors.toSet());
                if (applicableIds.isEmpty()) {
                    throw ResultCode.ORDER_COUPON_SCOPE_MISMATCH.exception();
                }
                context.setApplicableProductIds(applicableIds);
            } else {
                // 指定分类：一条SQL直接查出符合条件的商品ID
                Set<Long> applicableIds = couponCategoryService
                        .selectApplicableProductIds(coupon.getId(), productIds)
                        .stream().collect(Collectors.toSet());

                if (applicableIds.isEmpty()) {
                    throw ResultCode.ORDER_COUPON_SCOPE_MISMATCH.exception();
                }
                context.setApplicableProductIds(applicableIds);
            }
        }

        return context;
    }

    /**
     * 2. 校验并锁定资源：校验商品状态、扣库存、锁优惠券
     */
    private void validateAndLockResources(OrderContext context) {
        OrderDTO orderDTO = context.getOrderDTO();

        // 2.1 校验商品信息 (价格、库存、上下架、归属)
        for (OrderItemDTO item : orderDTO.getOrderItems()) {
            ProductSpecVO dbSpec = context.getSpecMap().get(item.getSpecId());
            if (dbSpec == null) {
                throw ResultCode.ORDER_PRODUCT_SPEC_INVALID.exception(
                        "规格ID " + item.getSpecId() + " 不存在",
                        "specId=" + item.getSpecId()
                );
            }
            if (!dbSpec.getProductId().equals(item.getProductId())) {
                throw ResultCode.ORDER_PRODUCT_SPEC_NOT_MATCH.exception(
                        "商品【" + dbSpec.getProductName() + "】规格不匹配",
                        "productId=" + item.getProductId() + ", specId=" + item.getSpecId() + " 不属于该商品"
                );
            } else if (dbSpec.getProductStatus() != 1) {
                throw ResultCode.PRODUCT_OFF_SHELF.exception(
                        "商品【" + dbSpec.getProductName() + "】已下架",
                        "productId=" + item.getProductId() + " status != 1"
                );
            } else if (dbSpec.getPrice().compareTo(item.getPrice()) != 0) {
                throw ResultCode.ORDER_PRODUCT_PRICE_CHANGED.exception(
                        "商品【" + dbSpec.getProductName() + "】价格已变动",
                        "productId=" + item.getProductId() + " 前端价=" + item.getPrice() + " 后端价=" + dbSpec.getPrice()
                );
            } else if (dbSpec.getStock() < item.getQuantity()) {
                throw ResultCode.STOCK_NOT_ENOUGH.exception();
            }
        }



        // 2.2 扣减库存 (原子操作)
        StockCheckResult stockResult = deductStock(orderDTO.getOrderItems());
        if (!stockResult.isSuccess()) {
            List<String> messages = stockResult.getInsufficientItems().stream()
                    .map(i ->i.getProductName()+ "商品库存不足")
                    .toList();
            throw ResultCode.STOCK_NOT_ENOUGH.exception(
                    String.join("；", messages),
                    "扣库存失败，specIds=" + stockResult.getInsufficientItems().stream().map(StockInsufficientItem::getSpecId).toList()
            );
        }
        //扣除product的库存

        // 2.3 锁定优惠券 (更新数据库)
        CouponUser cu = context.getCouponUser();

        if (cu !=null) {
            if (cu.getUnusedCount() <= 0) {
                throw ResultCode.ORDER_COUPON_UNAVAILABLE.exception();
            }
            boolean updated = couponUserService.lambdaUpdate()
                    .setSql("unused_count = unused_count - 1")
                    .setSql("locked_count = locked_count + 1")
                    .eq(CouponUser::getId, cu.getId())
                    .gt(CouponUser::getUnusedCount, 0)   // 余量条件下推到 SQL，避免并发扣成负数
                    .update();
            if (!updated) {
                throw ResultCode.ORDER_COUPON_LOCK_FAILED.exception();
            }
        }
    }

    /**
     * 3. 计算金额
     */
    private void calculateOrderAmount(OrderContext context) {
        // 运费以服务端计算为准：缺失按 0 处理，负数直接拒绝
        BigDecimal freight = Optional.ofNullable(context.getOrderDTO().getFreight()).orElse(BigDecimal.ZERO);
        if (freight.signum() < 0) {
            throw ResultCode.PARAM_INVALID.exception("运费不能为负", "freight=" + freight);
        }

        List<OrderItemDTO> itemDTOs = context.getOrderDTO().getOrderItems();
        Map<Long, ProductSpecVO> specMap = context.getSpecMap();
        Long couponUserId = context.getOrderDTO().getCouponUserId();

        // 转成 OrderItem 实体并算小计；payAmount 先等于小计，有优惠的后面再覆盖
        List<OrderItem> orderItems = itemDTOs.stream().map(dto -> {
            OrderItem item = copyMapper.orderItemDTOToOrderItem(dto);
            ProductSpecVO spec = specMap.get(dto.getSpecId());
            item.setProductName(spec.getProductName());
            item.setPrice(spec.getPrice());
            item.setPayAmount(item.getSubtotal());
            item.setDiscountAmount(BigDecimal.ZERO);
            return item;
        }).collect(Collectors.toCollection(ArrayList::new)); // 显式转为可变集合

        BigDecimal totalGoodsAmount = orderItems.stream()
                .map(OrderItem::getSubtotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        // 没用券：直接按「商品总额 + 运费」下单
        if (couponUserId == null) {
            context.setOrder(buildOrder(context, orderItems, totalGoodsAmount, freight, BigDecimal.ZERO));
            return;
        }

        // 用券：先算适用商品金额，再算优惠并分摊到这些商品上
        Set<Long> applicableProductIds = context.getApplicableProductIds();
        BigDecimal applicableAmount = orderItems.stream()
                .filter(item -> applicableProductIds.contains(item.getProductId()))
                .map(OrderItem::getSubtotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        validateCouponThreshold(context.getCoupon(), applicableAmount);
        BigDecimal couponDiscount = calculateDiscount(context.getCoupon(), applicableAmount);
        // allocateDiscountToItems 改的就是 orderItems 里的同一批对象，不需要再回填一次
        allocateDiscountToItems(
                orderItems.stream().filter(item -> applicableProductIds.contains(item.getProductId())).toList(),
                couponDiscount);

        // 以明细实际分摊到的优惠为准，保证 sum(payAmount) + freight = totalAmount
        BigDecimal allocatedDiscount = orderItems.stream()
                .map(OrderItem::getDiscountAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        context.setOrder(buildOrder(context, orderItems, totalGoodsAmount, freight, allocatedDiscount));
    }

    /**
     * 组装订单主表：订单号、归属用户、商品总额、运费、券优惠与应付总额一次设齐。
     */
    private Order buildOrder(OrderContext context, List<OrderItem> orderItems,
                             BigDecimal totalGoodsAmount, BigDecimal freight,
                             BigDecimal couponDiscountAmount) {
        Order order = copyMapper.orderDTOAndAddressToOrder(context.getOrderDTO(), context.getAddress());
        order.setOrderItems(orderItems);
        order.setOrderNo(snowflakeIdGenerator.generateOrderNo());
        order.setUserId(Long.valueOf(BaseContext.getUserId()));
        order.setTotalGoodsAmount(totalGoodsAmount);
        order.setFreight(freight);
        order.setCouponDiscountAmount(couponDiscountAmount);
        order.setTotalAmount(totalGoodsAmount.add(freight).subtract(couponDiscountAmount));
        // Lombok Builder 不会带上实体字段初始值，这里显式补齐订单初始状态，保证创建响应也有状态
        order.setStatus(OrderStatusEnum.PENDING_PAYMENT);
        order.setPayType(PayTypeEnum.UNPAID);
        return order;
    }

    /**
     * 4. 落库
     */
    private OrderWithItemVO persistOrder(OrderContext context) {
        Order order = context.getOrder();
        if (context.getCoupon()!=null) {
            order.setCouponTemplateId(context.getCoupon().getId());
        }
        // 保存订单主表（order_no 有唯一索引，极端冲突时重新生成再试）
        saveOrderWithRetry(order);

        // 设置外键
        List<OrderItem> orderItems = order.getOrderItems();
        orderItems  = orderItems.stream()
                .map(item -> item.setOrderId(order.getId()))
                .map(item -> item.setOrderNo(order.getOrderNo()))
                .toList();
        // 保存订单项
        orderItemService.saveBatch(orderItems);
        OrderWithItemVO result = copyMapper.orderToOrderWithItemVO(order);
        OrderAddressVO addressVO = copyMapper.orderToOrderAddressVO(order);
        result.setAddress(addressVO);
        return result;
    }

    /**
     * 保存订单主表：order_no 上有唯一索引，万一撞号（workerId 配重、时钟异常等极端情况）
     * 就重新生成订单号再试，最多 ORDER_NO_MAX_RETRY 次
     */
    private void saveOrderWithRetry(Order order) {
        for (int attempt = 1; ; attempt++) {
            try {
                this.save(order);
                return;
            } catch (DuplicateKeyException e) {
                if (attempt >= ORDER_NO_MAX_RETRY) {
                    log.error("订单号连续冲突 {} 次，放弃，orderNo={}", attempt, order.getOrderNo());
                    throw e;
                }
                String oldOrderNo = order.getOrderNo();
                // 插入失败后主键可能已被回填，重试前要清掉，让数据库重新生成
                order.setId(null);
                order.setOrderNo(snowflakeIdGenerator.generateOrderNo());
                log.warn("订单号冲突，重新生成：{} -> {}，第 {} 次", oldOrderNo, order.getOrderNo(), attempt);
            }
        }
    }

    /**
     * 校验优惠券使用门槛：满减券和折扣券都受 conditionAmount 约束。
     * <p>
     * 门槛按「适用商品金额」计算（指定商品/分类券只算适用部分），不是商品总额。
     * 不满足时直接拒绝下单，不能按 0 元优惠继续锁定并消耗优惠券。
     */
    void validateCouponThreshold(Coupon coupon, BigDecimal applicableAmount) {
        if (coupon == null || coupon.getType() == null) {
            return;
        }
        if (coupon.getType() != 1 && coupon.getType() != 2) {
            return;
        }
        BigDecimal threshold = coupon.getConditionAmount();
        if (threshold != null && threshold.signum() > 0
                && applicableAmount.compareTo(threshold) < 0) {
            throw ResultCode.ORDER_COUPON_THRESHOLD_NOT_MET.exception(
                    "订单金额未达到优惠券使用门槛",
                    "couponId=" + coupon.getId()
                            + ", applicableAmount=" + applicableAmount
                            + ", threshold=" + threshold);
        }
    }

    /**
     * 计算折扣价格
     * @param coupon 优惠券
     * @param totalGoodsAmount 适用商品金额
     */
    public BigDecimal calculateDiscount(Coupon coupon, BigDecimal totalGoodsAmount) {
        BigDecimal discount = BigDecimal.ZERO;

        switch (coupon.getType()) {
            case 1: // 满减
                if (totalGoodsAmount.compareTo(coupon.getConditionAmount()) >= 0) {
                    discount = coupon.getDiscountAmount();
                }
                break;

            case 2: // 折扣
                // 折扣券同样受门槛约束，未达门槛不产生优惠
                if (coupon.getConditionAmount() != null
                        && totalGoodsAmount.compareTo(coupon.getConditionAmount()) < 0) {
                    break;
                }
                // discountAmount 存的是折扣率，如 0.8 表示 8 折
                discount = totalGoodsAmount.multiply(
                        BigDecimal.ONE.subtract(coupon.getDiscountAmount())
                        //策略舍去
                ).setScale(2, RoundingMode.HALF_UP);
                // 封顶
                if (coupon.getMaxDiscount() != null && discount.compareTo(coupon.getMaxDiscount()) > 0) {
                    discount = coupon.getMaxDiscount();
                }
                break;

            case 3: // 无门槛
                discount = coupon.getDiscountAmount();
                break;
        }

        // 兜底：优惠不能超过商品总价
        if (discount.compareTo(totalGoodsAmount) > 0) {
            discount = totalGoodsAmount;
        }

        return discount;
    }
    public void allocateDiscountToItems(List<OrderItem> items, BigDecimal totalDiscount) {
        // 计算传入商品的总金额（调用方已保证只传入适用优惠券的商品）
        BigDecimal totalGoodsAmount = items.stream()
                .map(OrderItem::getSubtotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        if (totalGoodsAmount.compareTo(BigDecimal.ZERO) == 0) {
            return;
        }

        // 1. 先按比例向下取整到分
        List<BigDecimal> shares = new ArrayList<>(items.size());
        BigDecimal allocatedSum = BigDecimal.ZERO;
        for (OrderItem item : items) {
            BigDecimal share = totalDiscount
                    .multiply(item.getSubtotal())
                    .divide(totalGoodsAmount, 2, RoundingMode.DOWN);
            shares.add(share);
            allocatedSum = allocatedSum.add(share);
        }
        // 2. 把取整剩下的零头补回去，每项最多补到自己的小计为止
        //    这样 sum(shares) 恒等于 totalDiscount，且不会出现负的 payAmount
        BigDecimal remainder = totalDiscount.subtract(allocatedSum);
        for (int i = 0; i < items.size() && remainder.signum() > 0; i++) {
            BigDecimal room = items.get(i).getSubtotal().subtract(shares.get(i));
            if (room.signum() <= 0) {
                continue;
            }
            BigDecimal add = room.min(remainder);
            shares.set(i, shares.get(i).add(add));
            remainder = remainder.subtract(add);
        }

        // 3. 写回明细
        for (int i = 0; i < items.size(); i++) {
            OrderItem item = items.get(i);
            item.setDiscountAmount(shares.get(i));
            item.setPayAmount(item.getSubtotal().subtract(shares.get(i)));
        }
    }


    /**
     * 库存原子减少
     */
    private StockCheckResult deductStock(List<OrderItemDTO> orderItems) {
        List<StockInsufficientItem> insufficientItems = orderItems.stream()
                .filter(item -> {
                    int affected = productMapper.deductProductAndSpecStock(
                            item.getProductId(),
                            item.getSpecId(),
                            item.getQuantity()
                    );
                    return affected == 0; // 扣减失败的留下来
                })
                .map(item -> {
                    // 扣减失败，查一下当前库存用于提示
                    return StockInsufficientItem.builder()
                            .productId(item.getProductId())
                            .specId(item.getSpecId())
                            .productName(item.getProductName())
                            .requiredQuantity(item.getQuantity())
                            .build();
                })
                .toList();

        return StockCheckResult.builder()
                .success(insufficientItems.isEmpty())
                .insufficientItems(insufficientItems)
                .build();

    }

    /**
     * 查询指定页面订单（分页）
     * <p>
     * 状态条件、分页、排序全部下推给数据库。原先是一次查出该用户全部订单再在内存里过滤，
     * 订单越多越慢，整包列表还要缓存 30 分钟，状态一变就得在 4 个地方删缓存，漏一处就脏。
     *
     * @param pageName 订单类型参数
     * @param pageNum  页码（从 1 开始）
     * @param pageSize 每页数量
     */
    @Override
    public Result<PageResult<OrderWithItemVO>> getOrderListByPage(String pageName, int pageNum, int pageSize) {
        OrderPageEnum orderPageEnum = parsePage(pageName);
        int safePageNum = Math.max(pageNum, 1);
        int safePageSize = Math.min(Math.max(pageSize, 1), ORDER_PAGE_MAX_SIZE);

        LambdaQueryWrapper<Order> query = Wrappers.<Order>lambdaQuery()
                .eq(Order::getUserId, Long.valueOf(BaseContext.getUserId()))
                // create_time 可能相同（同一秒下单），用 id 兜底保证翻页稳定、不重不漏
                .orderByDesc(Order::getCreateTime)
                .orderByDesc(Order::getId);
        List<Integer> statusCodes = statusesOf(orderPageEnum).stream()
                .map(OrderStatusEnum::getCode)
                .toList();
        if (!statusCodes.isEmpty()) {
            query.in(Order::getStatus, statusCodes);
        }

        Page<Order> pagedOrders = page(new Page<>(safePageNum, safePageSize), query);
        List<OrderWithItemVO> list = pagedOrders.getRecords().stream()
                .map(copyMapper::orderToOrderWithItemVO)
                .toList();
        return Result.success(PageResult.<OrderWithItemVO>builder()
                .list(list)
                .total(pagedOrders.getTotal())
                .pageNum(safePageNum)
                .pageSize(safePageSize)
                .build());
    }

    /**
     * 解析页面标识，非法值转成 1001 参数错误（而不是 500）
     */
    private OrderPageEnum parsePage(String pageName) {
        try {
            return OrderPageEnum.getByPageKey(pageName);
        } catch (IllegalArgumentException e) {
            throw ResultCode.PARAM_INVALID.exception("无效的订单页面: " + pageName);
        }
    }

    /**
     * 页面枚举映射到订单状态
     * <p>
     * ALL 单独处理：它的 pageCode 与"待确认/已取消"等状态相同，不能按 pageCode 反查。
     *
     * @return 空集合表示不加状态条件（全部订单）
     */
    private List<OrderStatusEnum> statusesOf(OrderPageEnum orderPageEnum) {
        if (OrderPageEnum.ALL == orderPageEnum) {
            return List.of();
        }
        // 评论/点赞不做，待评价页只按“已完成”统计；售后状态作为预留字段不混入该页
        if (OrderPageEnum.PENDING_EVALUATION == orderPageEnum) {
            return List.of(OrderStatusEnum.COMPLETED);
        }
        return Arrays.stream(OrderStatusEnum.values())
                .filter(status -> status.getPageCode() == orderPageEnum.getPageCode())
                .toList();
    }

    /**
     * 统计各订单页面的订单数（列表页 tab 角标）
     * <p>
     * 分页改造后前端拿不到全量列表，角标数字改由这里提供：一条 GROUP BY 拿到该用户各状态的数量，
     * 再按页面枚举把状态汇总，避免 5 个 tab 各发一条 COUNT。
     */
    @Override
    public Result<Map<String, Long>> countOrderListByPage() {
        List<OrderStatusCountVO> rows = baseMapper.countByStatus(Long.valueOf(BaseContext.getUserId()));
        Map<Integer, Long> countByStatus = rows.stream()
                .filter(row -> row.getStatus() != null)
                .collect(Collectors.toMap(OrderStatusCountVO::getStatus, OrderStatusCountVO::getCnt, Long::sum));

        Map<String, Long> result = new LinkedHashMap<>();
        // 全部页不加状态条件，数量就是该用户订单总数
        result.put(OrderPageEnum.ALL.getPageKey(),
                countByStatus.values().stream().mapToLong(Long::longValue).sum());
        for (OrderPageEnum page : OrderPageEnum.values()) {
            if (OrderPageEnum.ALL == page) {
                continue;
            }
            long count = statusesOf(page).stream()
                    .mapToLong(status -> countByStatus.getOrDefault(status.getCode(), 0L))
                    .sum();
            result.put(page.getPageKey(), count);
        }
        return Result.success(result);
    }
}
