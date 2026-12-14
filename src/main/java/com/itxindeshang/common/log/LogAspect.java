package com.itxindeshang.common.log;

import com.itxindeshang.common.exception.BusinessException;
import com.itxindeshang.common.result.Result;
import com.itxindeshang.context.BaseContext;
import lombok.extern.slf4j.Slf4j;
import org.apache.shiro.authz.UnauthenticatedException;
import org.apache.shiro.authz.UnauthorizedException;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Controller 层统一访问日志：谁（userId）、做了什么（类#方法）、耗时、业务码。
 * <p>
 * 刻意不打参数和返回值：登录/注册带密码、地址带手机号，打出来就是泄漏；
 * 商品/订单对象又太大，打出来刷屏还拖慢接口。需要细节时按业务单独加日志。
 */
@Slf4j
@Aspect
@Component
// 比 Shiro 的鉴权 Advisor 更外层（LOWEST_PRECEDENCE 是最大值），这样 403 也能记到
@Order(Ordered.LOWEST_PRECEDENCE - 100)
public class LogAspect {

    @Around("execution(public * com.itxindeshang.controller..*(..))")
    public Object logController(ProceedingJoinPoint pjp) throws Throwable {
        long start = System.nanoTime();
        String method = pjp.getSignature().getDeclaringType().getSimpleName()
                + "#" + pjp.getSignature().getName();
        String userId = currentUserId();
        try {
            Object result = pjp.proceed();
            log.info("{} userId={} cost={}ms code={}", method, userId, costMillis(start),
                    result instanceof Result<?> r ? r.getCode() : "-");
            return result;
        } catch (Throwable e) {
            long cost = costMillis(start);
            if (e instanceof BusinessException be) {
                // 业务异常是「用户操作不合规」，HTTP 200 + 业务码，不是系统故障，别记 ERROR
                log.warn("{} userId={} cost={}ms code={}", method, userId, cost, be.getCode());
            } else if (e instanceof UnauthenticatedException || e instanceof UnauthorizedException) {
                log.warn("{} userId={} cost={}ms 鉴权失败={}", method, userId, cost, e.getClass().getSimpleName());
            } else {
                // 真正的堆栈交给 GlobalExceptionHandler 打，这里只留一行方便按 traceId 找人
                log.error("{} userId={} cost={}ms 异常={}", method, userId, cost, e.getClass().getSimpleName());
            }
            throw e;
        }
    }

    private long costMillis(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000;
    }

    /**
     * 匿名接口没有登录态，BaseContext.getUserId() 会抛 UnauthenticatedException
     */
    private String currentUserId() {
        try {
            return BaseContext.getUserId();
        } catch (Exception e) {
            return "-";
        }
    }
}
