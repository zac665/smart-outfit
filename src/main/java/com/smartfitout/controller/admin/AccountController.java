package com.smartfitout.controller.admin;

import com.smartfitout.common.result.Result;
import com.smartfitout.pojo.dto.AccountDTO;
import com.smartfitout.service.AccountService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/admin/account")
@Slf4j
public class AccountController {

    @Autowired
    private AccountService accountService;

    /**
     * 分页查询账户列表（支持关键词/角色/状态/性别筛选）
     */
    @GetMapping("/list")
    public Result getAccountList(AccountDTO dto) {
        return accountService.getAccountList(dto);
    }

    /**
     * 获取账户详情
     */
    @GetMapping("/{id}")
    public Result getAccountDetail(@PathVariable Long id) {
        return accountService.getAccountDetail(id);
    }

    /**
     * 编辑账户信息
     */
    @PutMapping
    public Result updateAccount(@RequestBody AccountDTO dto) {
        return accountService.updateAccount(dto);
    }

    /**
     * 启用/禁用账户
     */
    @PutMapping("/status/{id}")
    public Result toggleAccountStatus(@PathVariable Long id, @RequestBody AccountDTO dto) {
        return accountService.toggleAccountStatus(id, dto.getStatus());
    }

    /**
     * 重置账户密码为 123456
     */
    @PostMapping("/reset-password/{id}")
    public Result resetAccountPassword(@PathVariable Long id) {
        return accountService.resetAccountPassword(id);
    }

    /**
     * 删除账户
     */
    @DeleteMapping("/{id}")
    public Result deleteAccount(@PathVariable Long id) {
        return accountService.deleteAccount(id);
    }
}
