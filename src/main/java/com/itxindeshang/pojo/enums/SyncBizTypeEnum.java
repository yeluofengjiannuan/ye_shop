package com.itxindeshang.pojo.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 派生数据同步任务类型
 */
@Getter
@AllArgsConstructor
public enum SyncBizTypeEnum {

    PRODUCT("PRODUCT", "商品索引");

    private final String code;

    private final String desc;

    public static SyncBizTypeEnum getByCode(String code) {
        for (SyncBizTypeEnum type : values()) {
            if (type.code.equals(code)) {
                return type;
            }
        }
        throw new IllegalArgumentException("无效的同步任务类型: " + code);
    }
}
