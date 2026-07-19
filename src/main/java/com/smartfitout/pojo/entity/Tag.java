package com.smartfitout.pojo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.util.Date;
import lombok.Data;

/**
 * 标签表
 * @TableName tag
 */
@TableName(value ="tag")
@Data
public class Tag implements Serializable {
    /**
     * 标签ID
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 标签名称
     */
    private String name;

    /**
     * 所属分组：color-颜色 / style-风格 / occasion-场合 / season-季节 / material-材质 / brand-品牌
     */
    private String groupName;

    /**
     * 标签颜色（十六进制）
     */
    private String color;

    /**
     * 排序值
     */
    private Integer sort;

    /**
     * 标签描述
     */
    private String description;

    /**
     * 状态：active-启用 / disabled-禁用
     */
    private String status;

    /**
     * 使用次数
     */
    private Integer useCount;

    /**
     * 创建时间
     */
    private Date createdAt;

    /**
     * 更新时间
     */
    private Date updatedAt;

    @TableField(exist = false)
    private static final long serialVersionUID = 1L;

}