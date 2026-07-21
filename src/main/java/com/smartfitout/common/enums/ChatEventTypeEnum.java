package com.smartfitout.common.enums;

import com.baomidou.mybatisplus.annotation.IEnum;
import lombok.Getter;

@Getter
public enum ChatEventTypeEnum implements IEnum<Integer> {
    DATA(1001,"数据事件"),
    STOP(1002,"停止事件"),
    PARAM(1003,"参数事件");

    private final Integer value;
    private final String description;

    ChatEventTypeEnum(Integer value, String description) {
        this.value = value;
        this.description = description;
    }

    @Override
    public String toString() {
        return this.name();
    }
}
