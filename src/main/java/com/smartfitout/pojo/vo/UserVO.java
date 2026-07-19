package com.smartfitout.pojo.vo;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class UserVO {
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
    private String height;
    private String weight;
    private String outfitPreferences;
    private String tempPreference;
    private String bodyType;
    private String skinTone;
}
