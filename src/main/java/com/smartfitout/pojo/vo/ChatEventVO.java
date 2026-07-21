package com.smartfitout.pojo.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class ChatEventVO {

    //文本内容：JSON
    private Object eventData;
    //事件类型：1001数据事件，1002停止事件，1003参数事件
    private int eventType;
}
