package com.smartfitout.service.impl;

import cn.hutool.core.util.StrUtil;
import cn.hutool.crypto.digest.BCrypt;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.smartfitout.common.constant.AccountConstant;
import com.smartfitout.common.result.Result;
import com.smartfitout.common.util.RegexUtils;
import com.smartfitout.mapper.AccountMapper;
import com.smartfitout.pojo.dto.AccountDTO;
import com.smartfitout.pojo.dto.PageDTO;
import com.smartfitout.pojo.entity.User;
import com.smartfitout.pojo.vo.AccountDetailVO;
import com.smartfitout.pojo.vo.UserVO;
import com.smartfitout.service.AccountService;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

@Service
public class AccountServiceImpl extends ServiceImpl<AccountMapper, User> implements AccountService {

    @Override
    public Result getAccountList(AccountDTO dto) {
        Page<User> page = dto.toMPPage();
        // 构建查询条件，keyword 使用嵌套 OR 避免条件污染
        lambdaQuery()
                .and(StrUtil.isNotBlank(dto.getKeyword()), w -> w
                        .like(User::getUsername, dto.getKeyword())
                        .or().like(User::getNickname, dto.getKeyword())
                        .or().like(User::getPhone, dto.getKeyword())
                        .or().like(User::getEmail, dto.getKeyword()))
                .eq(StrUtil.isNotBlank(dto.getRole()), User::getRole, dto.getRole())
                .eq(dto.getStatus() != null, User::getStatus, dto.getStatus())
                .eq(StrUtil.isNotBlank(dto.getGender()), User::getGender, dto.getGender())
                .orderByDesc(User::getCreatedAt)
                .page(page);
        return Result.ok(PageDTO.of(page, UserVO.class));
    }

    @Override
    public Result getAccountDetail(Long id) {
        User user = getById(id);
        if (user == null) {
            return Result.fail("用户不存在");
        }
        AccountDetailVO vo = new AccountDetailVO();
        BeanUtils.copyProperties(user, vo);
        return Result.ok(vo);
    }

    @Override
    public Result updateAccount(AccountDTO dto) {
        if (dto.getId() == null) {
            return Result.fail("用户ID不能为空");
        }
        User user = getById(dto.getId());
        if (user == null) {
            return Result.fail("用户不存在");
        }
        if (StrUtil.isNotBlank(dto.getNickname())) {
            user.setNickname(dto.getNickname());
        }
        if (dto.getEmail() != null ) {
            if(RegexUtils.isEmailInvalid(dto.getEmail())){
                return Result.fail("邮箱格式无效");
            }
            if(query().eq("email", dto.getEmail()).one() != null){
                return Result.fail("邮箱已存在");
            }
            user.setEmail(dto.getEmail());
        }
        if (StrUtil.isNotBlank(dto.getPhone())) {
            if(RegexUtils.isPhoneInvalid(dto.getPhone())){
                return Result.fail("手机号格式无效");
            }
            user.setPhone(dto.getPhone());
        }
        if (StrUtil.isNotBlank(dto.getGender())) {
            user.setGender(dto.getGender());
        }
        if (dto.getAge() != null) {
            user.setAge(dto.getAge());
        }
        if (StrUtil.isNotBlank(dto.getRole())) {
            user.setRole(dto.getRole());
        }
        user.setUpdatedAt(LocalDateTime.now());
        updateById(user);
        return Result.ok();
    }

    @Override
    public Result toggleAccountStatus(Long id, Integer status) {
        User user = getById(id);
        if (user == null) {
            return Result.fail("用户不存在");
        }
        user.setStatus(status);
        user.setUpdatedAt(LocalDateTime.now());
        updateById(user);
        return Result.ok();
    }

    @Override
    public Result resetAccountPassword(Long id) {
        User user = getById(id);
        if (user == null) {
            return Result.fail("用户不存在");
        }
        user.setPassword(BCrypt.hashpw(AccountConstant.DEFAULT_PASSWORD));
        user.setUpdatedAt(LocalDateTime.now());
        updateById(user);
        return Result.ok();
    }

    @Override
    public Result deleteAccount(Long id) {
        User user = getById(id);
        if (user == null) {
            return Result.fail("用户不存在");
        }
        removeById(id);
        return Result.ok();
    }
}
