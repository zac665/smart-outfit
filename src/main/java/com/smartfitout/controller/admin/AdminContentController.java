package com.smartfitout.controller.admin;

import com.smartfitout.common.result.Result;
import com.smartfitout.pojo.dto.ContentDTO;
import com.smartfitout.service.AdminContentService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/admin/content")
@Slf4j
public class AdminContentController {

    @Autowired
    private AdminContentService adminContentService;

    /**
     * 获取内容列表
     */
    @GetMapping("/list")
    public Result getAdminContentList(ContentDTO contentDTO){
        return adminContentService.getAdminContentList(contentDTO);
    }
    /**
     * 创建内容
     */
    @PostMapping
    public Result createContent(@RequestBody ContentDTO contentDTO){
        return adminContentService.createContent(contentDTO);
    }
    /**
     * 更新内容
     */
    @PutMapping
    public Result updateContent(@RequestBody ContentDTO contentDTO){
        return adminContentService.updateContent(contentDTO);
    }
    /**
     * 删除内容
     */
    @DeleteMapping("/{id}")
    public Result deleteContent(@PathVariable Long id){
        return adminContentService.deleteContent(id);
    }
    /**
     * 发布内容
     */
    @PostMapping("/publish/{id}")
    public Result publishContent(@PathVariable Long id){
        return adminContentService.publishContent(id);
    }
    /**
     * 禁用内容
     */
    @PostMapping("/unpublish/{id}")
    public Result unpublishContent(@PathVariable Long id){
        return adminContentService.unpublishContent(id);
    }
}
