package com.smartfitout.pojo.dto;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.metadata.OrderItem;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.Data;

@Data
public class PageQuery {
    private int page;//当前页码
    private int limit;//每页大小
    private String sortBy;//排序字段
    private boolean isAsc;//排序方式

    public <T> Page<T> toMPPage(OrderItem...items) {
        Page<T> page=Page.of(this.page, this.limit);
        if(StrUtil.isNotBlank(this.sortBy)){
            page.addOrder(new OrderItem().setColumn(this.sortBy).setAsc(this.isAsc));
        }else if(items!=null){
            page.addOrder(items);
        }
        return page;
    }
}
