package com.smartfitout.pojo.dto;

import lombok.Data;

@Data
public class AccountDTO extends PageQuery {
    private Long id;
    private String keyword;
    private String role;
    private Integer status;
    private String gender;
    private String nickname;
    private String email;
    private String phone;
    private Integer age;
}
