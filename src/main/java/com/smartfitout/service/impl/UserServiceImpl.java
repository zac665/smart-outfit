package com.smartfitout.service.impl;

import cn.hutool.core.util.StrUtil;
import cn.hutool.crypto.digest.BCrypt;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.smartfitout.common.constant.RedisKeyConstant;
import com.smartfitout.common.constant.RedisTimeConstant;
import com.smartfitout.common.result.Result;
import com.smartfitout.common.util.JwtUtil;
import com.smartfitout.common.util.RegexUtils;
import com.smartfitout.common.util.UserContext;
import com.smartfitout.exception.BusinessException;
import com.smartfitout.pojo.dto.LoginDTO;
import com.smartfitout.pojo.dto.RegisterDTO;
import com.smartfitout.pojo.dto.UpdatePasswordDTO;
import com.smartfitout.pojo.dto.UpdateUserInfoDTO;
import com.smartfitout.pojo.entity.User;
import com.smartfitout.pojo.vo.LoginVO;
import com.smartfitout.pojo.vo.UserVO;
import com.smartfitout.service.UserService;
import com.smartfitout.mapper.UserMapper;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.io.IOException;
import java.time.LocalDateTime;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

/**
* @author 沈浩冬
* @description 针对表【user(用户表)】的数据库操作Service实现
* @createDate 2026-07-16 15:56:58
*/
@Service
public class UserServiceImpl extends ServiceImpl<UserMapper, User>
    implements UserService{

    @Autowired
    private JwtUtil jwtUtil;
    @Autowired
    private StringRedisTemplate stringRedisTemplate;
    private final ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());

    @Value("${upload.avatar-dir}")
    private String avatarDir;

    @Value("${upload.avatar-url-prefix}")
    private String avatarUrlPrefix;

    @Override
    public Result login(LoginDTO loginDTO) {
        String phone = loginDTO.getPhone();
        String password = loginDTO.getPassword();
        if(StrUtil.isBlank(phone)|| StrUtil.isBlank(password)){
            throw new BusinessException("手机号或密码不能为空");
        }
        if(RegexUtils.isPhoneInvalid(phone)) {
            throw new BusinessException("手机号格式无效");
        }
        if(password.length() < 6){
            throw new BusinessException("密码长度不能小于6");
        }
        User user = query().eq("phone", phone).one();
        if(user == null){
            throw new BusinessException("用户不存在");
        }
        if(!BCrypt.checkpw(password,user.getPassword())){
            System.out.println(user.getPassword());
            System.out.println(password);
            throw new BusinessException("密码错误");
        }
        if(user.getStatus() == 0){
            throw new BusinessException("用户已被封号");
        }
        LoginVO loginVO = new LoginVO();
        loginVO.setRole(user.getRole());
        String accessToken = jwtUtil.generateAccessToken(user.getId(), user.getPhone(), user.getRole());
        String refreshToken = jwtUtil.generateRefreshToken(user.getId());
        loginVO.setAccessToken(accessToken);
        loginVO.setRefreshToken(refreshToken);
        String refreshKey = RedisKeyConstant.REFRESH_TOKEN_KEY + user.getId();
        stringRedisTemplate.opsForValue().set(refreshKey, refreshToken,
                jwtUtil.getRefreshExpiration(), TimeUnit.MILLISECONDS);
        return Result.ok(loginVO);

    }

    @Override
    public Result refreshToken(String refreshToken) {
        // 校验 refreshToken 合法性
        if (!jwtUtil.validateToken(refreshToken)) {
            throw new BusinessException("RefreshToken已过期");
        }
        if (!"refresh".equals(jwtUtil.getTokenType(refreshToken))) {
            throw new BusinessException("非法的RefreshToken");
        }
        Long userId = jwtUtil.getUserId(refreshToken);
        // 对比 Redis 中存储的 refreshToken，防止已注销的token被重用
        String refreshKey = RedisKeyConstant.REFRESH_TOKEN_KEY + userId;
        String storedToken = stringRedisTemplate.opsForValue().get(refreshKey);
        if (storedToken == null || !storedToken.equals(refreshToken)) {
            throw new BusinessException("RefreshToken无效或已被注销");
        }
        // 生成新的 AccessToken
        User user = query().eq("id", userId).one();
        if (user == null) {
            throw new BusinessException("用户不存在");
        }
        String newAccessToken = jwtUtil.generateAccessToken(userId, user.getPhone(), user.getRole());
        String newRefreshToken = jwtUtil.generateRefreshToken(userId);
        LoginVO loginVO = new LoginVO();
        loginVO.setAccessToken(newAccessToken);
        loginVO.setRefreshToken(newRefreshToken);
        loginVO.setRole(user.getRole());
        stringRedisTemplate.opsForValue().set(refreshKey, newRefreshToken,
                jwtUtil.getRefreshExpiration(), TimeUnit.MILLISECONDS);
        return Result.ok(loginVO);
    }

    @Override
    public Result register(RegisterDTO registerDTO) {
        String username = registerDTO.getUsername();
        String password = registerDTO.getPassword();
        String email = registerDTO.getEmail();
        String phone = registerDTO.getPhone();
        if(StrUtil.isBlank(username) || StrUtil.isBlank(password)){
            throw new BusinessException("用户名或密码不能为空");
        }
        if(username.length()<2||username.length()>20){
            throw new BusinessException("用户名长度在2-20个字符之间");
        }
        User user = query().eq("username", username).one();
        if(user != null){
            throw new BusinessException("用户名已存在");
        }
        if(StrUtil.isBlank(phone)){
            throw new BusinessException("手机号不能为空");
        }
        if(RegexUtils.isPhoneInvalid(phone)){
            throw new BusinessException("手机号格式无效");
        }
        User phoneUser = query().eq("phone", phone).one();
        if(phoneUser != null){
            throw new BusinessException("该手机号已注册");
        }
        if(RegexUtils.isEmailInvalid(email)&&StrUtil.isNotBlank(email)) {
            throw new BusinessException("邮箱格式无效");
        }
        if(query().eq("email", email).one() != null) {
            throw new BusinessException("邮箱已存在");
        }
        if(password.length() < 6){
            throw new BusinessException("密码长度不能小于6");
        }

        user = new User();
        user.setUsername(username);
        user.setPassword(BCrypt.hashpw(password));
        user.setPhone(phone);
        user.setEmail(email);
        user.setRole("user");
        user.setStatus(1);
        user.setCreatedAt(LocalDateTime.now());
        user.setUpdatedAt(LocalDateTime.now());
        save(user);
        return Result.ok();

    }

    @Override
    public Result logout(HttpServletRequest request) {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw new BusinessException("用户未登录");
        }
        // 获取当前 accessToken
        String authHeader = request.getHeader("Authorization");
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            throw new BusinessException("非法的Token");
        }
        String accessToken = authHeader.substring(7);

        // 1. 删除 Redis 中的 refreshToken，使其无法再用于换取新 accessToken
        stringRedisTemplate.delete(RedisKeyConstant.REFRESH_TOKEN_KEY + userId);

        // 2. 将当前 accessToken 加入黑名单，TTL = token 剩余有效期
        //    这样在 token 自然过期前，即使被截获也无法使用
        long remainingTime = jwtUtil.getRemainingTime(accessToken);
        if (remainingTime > 0) {
            String blacklistKey = RedisKeyConstant.ACCESS_TOKEN_BLACKLIST + accessToken;
            stringRedisTemplate.opsForValue().set(blacklistKey, "1",
                    remainingTime, TimeUnit.MILLISECONDS);
        }

        return Result.ok();
    }

    @Override
    public Result getUserInfo() {
        Long userId = UserContext.getUserId();
        if (userId == null){
            throw new BusinessException("用户未登录");
        }
        String infoKey = RedisKeyConstant.USER_INFO_KEY + userId;
        String cacheInfo = stringRedisTemplate.opsForValue().get(infoKey);
        if (cacheInfo != null) {
            try {
                return Result.ok(objectMapper.readValue(cacheInfo, UserVO.class));
            } catch (Exception e) {
                throw new BusinessException("用户信息解析失败");
            }
        }
        User user = query().eq("id", userId).one();
        if (user == null) {
            throw new BusinessException("用户不存在");
        }
        UserVO userVO = new UserVO();
        BeanUtils.copyProperties(user, userVO);
        // 缓存到 Redis
        try {
            int ttl = RedisTimeConstant.USER_INFO_EXPIRE_TIME
                    + ThreadLocalRandom.current().nextInt(RedisTimeConstant.OFFSET_TIME );
            stringRedisTemplate.opsForValue().set(infoKey, objectMapper.writeValueAsString(userVO),
                    ttl, TimeUnit.SECONDS);
        } catch (Exception ignored) {}
        return Result.ok(userVO);
    }

    @Override
    public Result uploadAvatar(MultipartFile file) {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw new BusinessException("用户未登录");
        }
        if (file == null || file.isEmpty()) {
            throw new BusinessException("请选择头像文件");
        }
        // 校验文件类型
        String contentType = file.getContentType();
        if (contentType == null || !contentType.startsWith("image/")) {
            throw new BusinessException("仅支持图片文件");
        }
        // 校验文件大小（最大 5MB）
        if (file.getSize() > 5 * 1024 * 1024) {
            throw new BusinessException("图片大小不能超过5MB");
        }
        // 校验文件类型
        String originalFilename = file.getOriginalFilename();
        String ext = "";
        if (originalFilename != null && originalFilename.contains(".")) {
            ext = originalFilename.substring(originalFilename.lastIndexOf("."));
        }
        if (!ext.matches("\\.(?i)(jpg|jpeg|png|webp|gif)")) {
            throw new BusinessException("仅支持 JPG/PNG/WebP/GIF 格式");
        }
        // 生成唯一文件名
        String newFilename = userId + "_" + UUID.randomUUID().toString().substring(0, 8) + ext;
        File dir = new File(avatarDir);
        if (!dir.exists()) {
            dir.mkdirs();
        }
        File dest = new File(dir, newFilename);
        try {
            file.transferTo(dest.getAbsoluteFile().toPath());
        } catch (IOException e) {
            throw new BusinessException("头像保存失败");
        }
        // 拼接可访问的 URL
        String avatarUrl = avatarUrlPrefix + newFilename;
        // 更新数据库
        User user = query().eq("id", userId).one();
        if (user == null) {
            throw new BusinessException("用户不存在");
        }
        // 删除旧头像图片
        deleteAvatarImage(user.getAvatar());
        user.setAvatar(avatarUrl);
        user.setUpdatedAt(LocalDateTime.now());
        updateById(user);
        // 清除 Redis 缓存
        stringRedisTemplate.delete(RedisKeyConstant.USER_INFO_KEY + userId);
        return Result.ok(avatarUrl);
    }

    @Override
    public Result updateUserInfo(UpdateUserInfoDTO dto) {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw new BusinessException("用户未登录");
        }
        User user = query().eq("id", userId).one();
        if (user == null) {
            throw new BusinessException("用户不存在");
        }
        // 用户名
        if (StrUtil.isNotBlank(dto.getUsername())) {
            if (dto.getUsername().length() < 2 || dto.getUsername().length() > 20) {
                throw new BusinessException("用户名长度在2-20个字符之间");
            }
            User existUser = query().eq("username", dto.getUsername())
                    .ne("id", userId).one();
            if (existUser != null) {
                throw new BusinessException("用户名已被占用");
            }
            user.setUsername(dto.getUsername());
        }
        // 昵称
        if (dto.getNickname() != null) {
            if (dto.getNickname().length() > 20) {
                throw new BusinessException("昵称不能超过20个字符");
            }
            user.setNickname(dto.getNickname());
        }
        // 邮箱
        if (dto.getEmail() != null) {
            if (StrUtil.isNotBlank(dto.getEmail()) && RegexUtils.isEmailInvalid(dto.getEmail())) {
                throw new BusinessException("邮箱格式无效");
            }
            if(query().eq("email", dto.getEmail()).one() != null){
                throw new BusinessException("邮箱已存在");
            }
            user.setEmail(dto.getEmail());
        }
        // 手机号
        if (StrUtil.isNotBlank(dto.getPhone())) {
            if (RegexUtils.isPhoneInvalid(dto.getPhone())) {
                throw new BusinessException("手机号格式无效");
            }
            User phoneUser = query().eq("phone", dto.getPhone())
                    .ne("id", userId).one();
            if (phoneUser != null) {
                throw new BusinessException("该手机号已被注册");
            }
            user.setPhone(dto.getPhone());
        }
        // 年龄
        if (dto.getAge() != null) {
            if (dto.getAge() < 1 || dto.getAge() > 120) {
                throw new BusinessException("年龄范围应在1-120之间");
            }
            user.setAge(dto.getAge());
        }
        // 性别
        if (StrUtil.isNotBlank(dto.getGender())) {
            if (!"male".equals(dto.getGender()) && !"female".equals(dto.getGender())) {
                throw new BusinessException("性别值无效");
            }
            user.setGender(dto.getGender());
        }
        // 身高
        if (dto.getHeight() != null) {
            user.setHeight(dto.getHeight());
        }
        // 体重
        if (dto.getWeight() != null) {
            user.setWeight(dto.getWeight());
        }
        // 体型
        if (dto.getBodyType() != null) {
            user.setBodyType(dto.getBodyType());
        }
        // 肤色
        if (dto.getSkinTone() != null) {
            user.setSkinTone(dto.getSkinTone());
        }
        // 穿搭偏好
        if (dto.getOutfitPreferences() != null) {
            user.setOutfitPreferences(dto.getOutfitPreferences());
        }
        // 温度偏好
        if (dto.getTempPreference() != null) {
            user.setTempPreference(dto.getTempPreference());
        }
        user.setUpdatedAt(LocalDateTime.now());
        updateById(user);
        // 清除缓存
        stringRedisTemplate.delete(RedisKeyConstant.USER_INFO_KEY + userId);
        return Result.ok();
    }

    /**
     * 删除用户头像图片文件
     */
    private void deleteAvatarImage(String avatarUrl) {
        if (avatarUrl != null && avatarUrl.startsWith(avatarUrlPrefix)) {
            String filename = avatarUrl.substring(avatarUrlPrefix.length());
            File file = new File(avatarDir, filename);
            if (file.exists()) {
                file.delete();
            }
        }
    }

    @Override
    public Result updatePassword(UpdatePasswordDTO dto) {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw new BusinessException("用户未登录");
        }
        if (StrUtil.isBlank(dto.getOldPassword()) || StrUtil.isBlank(dto.getNewPassword())) {
            throw new BusinessException("请输入旧密码和新密码");
        }
        if (dto.getNewPassword().length() < 6) {
            throw new BusinessException("新密码长度不能小于6");
        }
        User user = query().eq("id", userId).one();
        if (user == null) {
            throw new BusinessException("用户不存在");
        }
        if (!BCrypt.checkpw(dto.getOldPassword(), user.getPassword())) {
            throw new BusinessException("旧密码错误");
        }
        user.setPassword(BCrypt.hashpw(dto.getNewPassword()));
        user.setUpdatedAt(LocalDateTime.now());
        updateById(user);
        return Result.ok();
    }
}




