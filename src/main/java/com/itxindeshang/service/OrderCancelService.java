package com.itxindeshang.service;

/**
 * 订单取消的落库动作
 * <p>
 * 单独抽出来是为了让「改状态 + 恢复库存 + 恢复优惠券 + 记同步任务」在同一个事务里，
 * 不再依赖 MQ 转一手（消息丢了库存就永远回不来）。
 */
public interface OrderCancelService {

    /**
     * 取消订单并恢复资源，整个过程在一个事务内完成。
     *
     * @param orderNo      订单号
     * @param cancelReason 取消原因
     * @return true 表示本次确实取消了；false 表示订单不存在或状态已不是待付款
     */
    boolean cancelAndRestore(String orderNo, String cancelReason);
}
