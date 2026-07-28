package com.smartfitout.controller;

import com.smartfitout.common.result.Result;
import com.smartfitout.pojo.dto.LoginDTO;
import com.smartfitout.pojo.dto.RefreshTokenDTO;
import com.smartfitout.pojo.dto.RegisterDTO;
import com.smartfitout.pojo.dto.UpdatePasswordDTO;
import com.smartfitout.pojo.dto.UpdateUserInfoDTO;
import com.smartfitout.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;


@RestController
@Slf4j
@RequestMapping("/user")
public class UserController {

    @Autowired
    private UserService userService;

    /**
     * 登录
     */
    @PostMapping("/login")
    public Result login(@RequestBody @Valid LoginDTO loginDTO) {
        return userService.login(loginDTO);
    }
    /**
     * 刷新token
     */
    @PostMapping("/refresh")
    public Result refresh(@RequestBody RefreshTokenDTO refreshTokenDTO) {
        return userService.refreshToken(refreshTokenDTO.getRefreshToken());
    }
    /**
     * 注册
     */
    @PostMapping("/register")
    public Result register(@RequestBody @Valid RegisterDTO registerDTO) {
        return userService.register(registerDTO);
    }
    /**
     * 登出
     */
    @PostMapping("/logout")
    public Result logout(HttpServletRequest request) {
        return userService.logout(request);
    }
    /**
     * 获取用户信息
     */
    @GetMapping("/info")
    public Result getUserInfo(){
        return userService.getUserInfo();
    }
    /**
     * 修改密码
     */
    @PutMapping("/password")
    public Result updatePassword(@RequestBody @Valid UpdatePasswordDTO dto) {
        return userService.updatePassword(dto);
    }
    /**
     * 上传头像
     */
    @PostMapping("/avatar")
    public Result uploadAvatar(@RequestParam("file") MultipartFile file) {
        return userService.uploadAvatar(file);
    }
    /**
     * 修改用户信息（用户名、昵称、邮箱、手机号）
     */
    @PutMapping("/info")
    public Result updateUserInfo(@RequestBody @Valid UpdateUserInfoDTO dto) {
        return userService.updateUserInfo(dto);
    }

}
