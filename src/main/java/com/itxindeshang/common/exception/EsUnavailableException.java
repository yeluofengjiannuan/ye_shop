package com.itxindeshang.common.exception;

/**
 * Elasticsearch 不可用（连接拒绝 / 超时 / 集群异常）
 * <p>
 * 和业务异常区分开：业务错误是 200 + 业务码，这是**依赖故障**，
 * 对外返回 503 + 9002「系统繁忙，请稍后重试」，让前端或网关知道可以重试 / 降级，
 * 而不是混进 500「服务器异常」里被当成代码 bug。
 * <p>
 * 抛出处：infrastructure/es 下所有包住 ES 客户端异常的 catch 块。
 */
public class EsUnavailableException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public EsUnavailableException(String message) {
        super(message);
    }

    public EsUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
