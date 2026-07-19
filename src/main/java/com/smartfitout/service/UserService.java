package com.smartfitout.service;

import com.smartfitout.common.result.Result;
import com.smartfitout.pojo.dto.LoginDTO;
import com.smartfitout.pojo.dto.RegisterDTO;
import com.smartfitout.pojo.dto.UpdatePasswordDTO;
import com.smartfitout.pojo.dto.UpdateUserInfoDTO;
import com.smartfitout.pojo.entity.User;
import com.baomidou.mybatisplus.extension.service.IService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.multipart.MultipartFile;

/**
* @author 沈浩冬
* @description 针对表【user(用户表)】的数据库操作Service
* @createDate 2026-07-16 15:56:58
*/
public interface UserService extends IService<User> {

    Result login(LoginDTO loginDTO);

    Result refreshToken(String refreshToken);

    Result register(RegisterDTO loginDTO);

    Result logout(HttpServletRequest request);

    Result getUserInfo();

    Result uploadAvatar(MultipartFile file);

    Result updateUserInfo(UpdateUserInfoDTO dto);

    Result updatePassword(UpdatePasswordDTO dto);
}
