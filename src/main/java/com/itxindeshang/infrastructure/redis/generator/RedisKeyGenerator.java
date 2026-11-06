package com.itxindeshang.infrastructure.redis.generator;

import com.itxindeshang.infrastructure.redis.constant.key.RedisConstant;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

/**
 * Redis key 拼接器
 */
public class RedisKeyGenerator {


    /**
     * 用户登录信息
     * login:user: + userId
     * @param userId 用户id
     */
    public static String loginUser(long userId) {
        return RedisConstant.PREFIX_LOGIN + RedisConstant.USER + userId;
    }


    /**
     *刷新 Token
     * login:refresh:token + UUID
     */
    public static String loginRefreshToken(String UUID) {
        return RedisConstant.PREFIX_LOGIN + RedisConstant.REFRESH + RedisConstant.TOKEN + UUID;
    }

    /**
     *  productDetail
     *  product: + detail: + productId
     */
    public static String productDetail(Long productId) {
        return RedisConstant.PREFIX_PRODUCT+ RedisConstant.DETAIL + productId;
    }

    /**
     * productCollection
     *  product: +collection: + productId
     */
    public static String productCollection(Long productId) {
        return RedisConstant.PREFIX_PRODUCT + RedisConstant.COLLECTION +productId;
    }

    /**
     * productView
     * product: +view: + productId + today
     */
    public static String productView(Long productId,Long userId) {
        String date = LocalDate.now().toString();
        return RedisConstant.PREFIX_PRODUCT +RedisConstant.VIEW + date +":" +productId+":"+ userId;
    }

    /**
     * productViewViewCount
     * product +view+ count: +productId
     */
    public static String productViewCount(Long productId) {
        return RedisConstant.PREFIX_PRODUCT +RedisConstant.VIEW +RedisConstant.COUNT + productId;
    }
    //lock:product:detail
    public static String lockProductDetail(Long productId) {
        return RedisConstant.LOCK+ RedisConstant.PREFIX_PRODUCT + productId;
    }


    /**
     * cartKey
     * cart:+user: + userId
     * @param userId 用户id
     */
    public static String cartKey(String userId) {
        return RedisConstant.CART+RedisConstant.USER +userId;
    }

    /**
     * cartHashKey
     * product: + productId+, +spec: +specId
     * @param productId 商品id
     * @param specId 规格id
     */
    public static String cartHashKey(Long productId, Long specId) {
        return RedisConstant.PREFIX_PRODUCT+ productId + ","+RedisConstant.PREFIX_SPEC + specId;
    }

    /**
     * lockCart
     * lock: +cart: +userId+:+ specId
     * @param userId 用户id
     * @param specId 商品规格id
     */
    public static String lockCart(String userId, Long specId) {
        return RedisConstant.LOCK +RedisConstant.CART +userId +":"+ specId;
    }

    /**
     * couponStockKey
     * coupon: + stock: + "{" +couponId+ "}"
     * 注意：里面存的是「总发行量」这个固定基数（来自 coupon.total_qty），不是剩余量。
     * 剩余量 = 本值 - coupon:receiveQty:{couponId}，由 lua/coupon.lua 现算。
     * @param couponId 优惠券id
     */
    public static String couponStockKey(Long couponId) {
        return RedisConstant.PREFIX_COUPON + RedisConstant.STOCK + "{" + couponId + "}";
    }

    /**
     * couponStockKey
     * coupon: + received: + "{" +couponId+ "}"
     * @param couponId 优惠券id
     */
    public static String couponReceivedKey(Long couponId) {
        return RedisConstant.PREFIX_COUPON + RedisConstant.RECEIVED + "{" + couponId + "}";
    }

    /**
     * couponStockKey
     * coupon: + receiveQty: + "{" +couponId+ "}"
     * @param couponId 优惠券id
     */
    public static String couponReceiveQtyKey(Long couponId) {
        return RedisConstant.PREFIX_COUPON + RedisConstant.RECEIVE_QTY + "{" + couponId + "}";
    }

    /**
     * couponStockKey
     * coupon: + pending: + "{" +couponId+ "}"
     * @param couponId 优惠券id
     */
    public static String couponPendingKey(Long couponId) {
        return RedisConstant.PREFIX_COUPON + RedisConstant.PENDING + "{" + couponId + "}";
    }

    /**
     * couponStockKey
     * coupon: + unablePending: + "{" +couponId+ "}"
     * @param couponId 优惠券id
     */
    public static String couponUnablePendingKey(Long couponId) {
        return RedisConstant.PREFIX_COUPON + RedisConstant.UNABLE_PENDING + "{" + couponId + "}";
    }

    public static String couponLock(Long couponId) {
        return RedisConstant.PREFIX_COUPON+RedisConstant.LOCK+couponId;
    }

    /**
     * couponDetail
     * coupon: +  detail: +couponId
     * @param couponId 优惠券id
     */
    public static String couponDetail(Long couponId) {
        return RedisConstant.PREFIX_COUPON +RedisConstant.DETAIL +couponId;
    }

    /**
     * couponFixedTimeUnBeginZSet
     * coupon: + couponFixedTimeUnBegin
     */
    public static String couponFixedTimeUnBeginZSet() {
        return RedisConstant.PREFIX_COUPON + RedisConstant.COUPON_FIXED_TIME_UN_BEGIN;
    }

    /**
     * couponFixedTimeInProgressZSet
     * coupon: + couponFixedTimeInProgress
     */
    public static String couponFixedTimeInProgressZSet() {
        return RedisConstant.PREFIX_COUPON + RedisConstant.COUPON_FIXED_TIME_IN_PROGRESS;
    }

    /**
     * couponAfterReceiveTimeInProgressZSet
     * coupon: + couponAfterReceiveTimeInProgress
     */
    public static String couponAfterReceiveTimeInProgressZSet() {
        return RedisConstant.PREFIX_COUPON + RedisConstant.AFTER_RECEIVE_TIME_IN_PROGRESS;
    }

    /**
     * couponActivityUnBegin
     * coupon: + activityUnBegin
     */
    public static String couponActivityUnBeginZSet() {
        return RedisConstant.PREFIX_COUPON  +RedisConstant.ACTIVITY_UN_BEGIN;
    }

    /**
     * couponTaskRetryKey
     * coupon: + delay:task:retry (hash: zSetKey|taskId -> 重试次数)
     */
    public static String couponTaskRetryKey() {
        return RedisConstant.PREFIX_COUPON + "delay:task:retry";
    }

    /**
     * couponTaskDeadLetterZSet
     * coupon: + delay:task:dead (zSet: zSetKey|taskId -> 失败时间)
     */
    public static String couponTaskDeadLetterZSet() {
        return RedisConstant.PREFIX_COUPON + "delay:task:dead";
    }

    /**
     * couponUserList
     * coupon:+user:+list:+{userId}
     */
    public static String couponUserList(Long userId) {
        return RedisConstant.PREFIX_COUPON + RedisConstant.USER + RedisConstant.LIST + "{" + userId + "}";
    }

    /**
     * couponActivityList
     * coupon:+activity+list
     */
    public static String couponActivity() {
        return RedisConstant.PREFIX_COUPON+RedisConstant.ACTIVITY;
    }

    /**
     * couponActivityLock
     * lock:+coupon:+activity
     */
    public static String couponActivityLock() {
        return RedisConstant.LOCK+RedisConstant.PREFIX_COUPON+RedisConstant.ACTIVITY;
    }

    /**
     * orderKey
     * order: + detail: + orderNo: + orderNo
     * @param orderNo 订单号
     */
    public static String orderKey(String orderNo) {
        return RedisConstant.PREFIX_ORDER + RedisConstant.DETAIL+RedisConstant.ORDERNO +orderNo;
    }

    /**
     * BucketSign
     *  bucket:sign: +product:+ hot
     */
    public static String BucketSign() {
        return  RedisConstant.BUCKET_SIGN_PREFIX + RedisConstant.PREFIX_PRODUCT + RedisConstant.HOT;
    }

    /**
     * BucketSignCopy
     *  bucket:sign:+copy: +product:+ hot
     */
    public static String BucketSignCopy() {
        return  RedisConstant.BUCKET_SIGN_PREFIX + RedisConstant.PREFIX_COPY + RedisConstant.PREFIX_PRODUCT + RedisConstant.HOT;
    }

    /**
     * 热门商品 hash 里存放 id 列表的字段，值为逗号分隔的 id，和文档放在同一个 key 里
     * 这样读侧一次 HGETALL 就能拿到完整快照，配合写侧 RENAME 切换，天然原子
     */
    public static final String HOT_PRODUCT_IDS_FIELD = "__ids";

    /**
     * hotProduct
     * product:+hot
     * @return
     */
    public static String hotProductKey() {
        return RedisConstant.PREFIX_PRODUCT + RedisConstant.HOT;
    }
    /**
     * copyHotProduct
     * copy:+  product:+hot
     */
    public static String copyHotProductKey() {
        return RedisConstant.PREFIX_COPY +RedisConstant.PREFIX_PRODUCT +RedisConstant.HOT;
    }

    /**
     * idSignKey
     * bucket:sign: +product + hot +: +idList
     */
    public static String idSignKey() {
        return RedisConstant.BUCKET_SIGN_PREFIX + RedisConstant.PREFIX_PRODUCT + RedisConstant.HOT + ":" + RedisConstant.ID_LIST;
    }

    /**
     * idListKey
     * product: + hot +idList
     */
    public static String idListKey() {
        return RedisConstant.PREFIX_PRODUCT + RedisConstant.HOT + ":" + RedisConstant.ID_LIST;
    }

    /**
     * idSignCopyKey
     * bucket:sign: +copy: +product + hot +: +idList
     */
    public static String idSignCopyKey() {
        return RedisConstant.BUCKET_SIGN_PREFIX +RedisConstant.PREFIX_COPY+ RedisConstant.PREFIX_PRODUCT + RedisConstant.HOT + ":" + RedisConstant.ID_LIST;
    }

    /**
     * idListCopyKey
     * copy:+ product: + hot +idList
     */
    public static String idListCopyKey() {
        return RedisConstant.PREFIX_COPY + RedisConstant.PREFIX_PRODUCT + RedisConstant.HOT + ":" + RedisConstant.ID_LIST;
    }

    /**
     * copyDocumentIdKey
     * copy: + id: + productDocument
     * @param productDocumentId 文档id
     * @return
     */
    public static String copyDocumentIdKey(Long productDocumentId) {
        return RedisConstant.PREFIX_COPY + RedisConstant.ID + productDocumentId ;
    }

    /**
     * documentIdKey
     * id: + productDocument
     * @param productDocumentId 文档id
     */
    public static String documentIdKey(Long productDocumentId) {
        return RedisConstant.ID + productDocumentId ;
    }

    /**
     * updateBucketKey
     * bucket: + key
     */
    public static String updateBucketKey(String key) {
        return RedisConstant.BUCKET_PREFIX + key;
    }

    /**
     * es最大商品id缓存
     * product: + maxProductId
     * @return
     */
    public static String maxProductId() {
        return RedisConstant.PREFIX_PRODUCT + RedisConstant.MAX_PRODUCT_ID;
    }

    /**
     * categoryTreeKey
     * category: + tree
     * @return
     */
    public static String categoryTreeKey() {
        return RedisConstant.PREFIX_CATEGORY + RedisConstant.TREE;
    }
    /**
     * categoryTreeHashKey
     * firstCategory: + firstCategoryId;
     * @param firstCategoryId
     * @return
     */
    public static String categoryTreeHashKey(Long firstCategoryId) {
        return RedisConstant.FIRST_CATEGORY + firstCategoryId;
    }

    /**
     * banner 轮播图
     * banner:all
     * @return
     */
    public static String banner() {
        return RedisConstant.PREFIX_BANNER + RedisConstant.ALL;
    }

    /**
     * userOrderKey
     * order: +all +: + userId
     */
    public static String userOrderKey(String userId) {
        return RedisConstant.PREFIX_ORDER +RedisConstant.ALL +":" +userId;
    }
}
