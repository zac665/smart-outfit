package com.smartfitout.pojo.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 管理端账户详情 VO（包含基本信息 + 身材档案）
 */
@Data
public class AccountDetailVO {
    private Long id;
    private String username;
    private String nickname;
    private String email;
    private String phone;
    private String avatar;
    private Integer age;
    private String gender;
    private String role;
    private Integer status;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    /** 身材档案 */
    private String height;
    private String weight;
    private String bodyType;
    private String skinTone;
    private String tempPreference;
    private String outfitPreferences;
}
