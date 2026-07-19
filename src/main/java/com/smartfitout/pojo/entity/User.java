package com.smartfitout.pojo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * 用户表
 * @TableName user
 */
@TableName(value ="user")
@Data
public class User implements Serializable {
    /**
     * 用户ID
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 用户名
     */
    private String username;

    /**
     * 邮箱
     */
    private String email;

    /**
     * 手机号
     */
    private String phone;

    /**
     * 密码（BCrypt加密）
     */
    private String password;

    /**
     * 昵称
     */
    private String nickname;

    /**
     * 头像URL
     */
    private String avatar;

    /**
     * 性别：male-男 / female-女
     */
    private String gender;

    /**
     * 年龄
     */
    private Integer age;

    /**
     * 角色：user-普通用户 / admin-管理员
     */
    private String role;

    /**
     * 账号状态：0-禁用 / 1-正常
     */
    private Integer status;

    /**
     * 创建时间
     */
    private LocalDateTime createdAt;

    /**
     * 更新时间
     */
    private LocalDateTime updatedAt;
    /**
     * 身高
     */
    private String height;
    /**
     * 体重
     */
    private String weight;
    //衣着偏好：休闲, 正式, 活泼, 稳重, 运动, 时尚,约会
    private String outfitPreferences;
    //温度偏好：偏冷, 适中, 偏热
    private String tempPreference;
    //体型：瘦削，偏瘦, 适中, 丰满, 偏胖, 肥胖
    private String bodyType;
    //肤色：白皙，偏白, 偏黄, 适中, 偏黑，黝黑
    private String skinTone;

    @TableField(exist = false)
    private static final long serialVersionUID = 1L;

}