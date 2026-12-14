package com.itxindeshang.pojo.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;
import lombok.Getter;

@Getter
public enum CouponStatusEnum {
    DRAFT(0,"草稿"),        // 刚创建，未上架
    ON_SHELF(1, "已上架"),   // 可被用户领取
    OFF_SHELF(2, "已下架"),  // 不再允许领取，已发券继续有效
    EXPIRED(3, "已过期");    // 固定时间券有效期结束

    @EnumValue
    private final Integer code;


    private final String desc;

    CouponStatusEnum(Integer code, String desc) {
        this.code = code;
        this.desc = desc;
    }

    public static CouponStatusEnum getByNumber(Integer number) {
        for (CouponStatusEnum status : values()) {
            if (status.getCode().equals(number)) {
                return status;
            }
        }
        return null;
    }
}
