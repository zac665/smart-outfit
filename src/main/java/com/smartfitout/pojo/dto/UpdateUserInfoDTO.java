package com.smartfitout.pojo.dto;

import lombok.Data;

@Data
public class UpdateUserInfoDTO {
    // 账号信息
    private String username;
    private String nickname;
    private String email;
    private String phone;
    // 身材档案
    private Integer age;
    private String gender;
    private String height;
    private String weight;
    private String bodyType;
    private String skinTone;
    private String outfitPreferences;
    private String tempPreference;
}
