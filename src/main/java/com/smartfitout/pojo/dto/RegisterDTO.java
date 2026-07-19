package com.smartfitout.pojo.dto;

import lombok.Data;

@Data
public class RegisterDTO {
    private String username;
    private String phone;
    private String email;
    private String password;
}
