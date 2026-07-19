package com.smartfitout.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.smartfitout.common.result.Result;
import com.smartfitout.pojo.dto.AccountDTO;
import com.smartfitout.pojo.entity.User;

public interface AccountService extends IService<User> {
    Result getAccountList(AccountDTO dto);

    Result getAccountDetail(Long id);

    Result updateAccount(AccountDTO dto);

    Result toggleAccountStatus(Long id, Integer status);

    Result resetAccountPassword(Long id);

    Result deleteAccount(Long id);
}
