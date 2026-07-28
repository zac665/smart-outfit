package com.smartfitout.controller;


import com.smartfitout.common.result.Result;
import com.smartfitout.pojo.dto.ContentDTO;
import com.smartfitout.service.ContentService;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/content")
@Slf4j
public class ContentController {

    @Autowired
    private ContentService contentService;

    /**
     * 获取穿搭广场内容列表
     */
    @GetMapping("/square")
    public Result getOutfitSquareList(ContentDTO contentDTO){
        return contentService.getOutfitSquareList(contentDTO);
    }
    /**
     * 发布穿搭内容
     */
    @PostMapping("/publish")
    public Result publishContent(@RequestBody @Valid ContentDTO contentDTO){
        return contentService.publishContent(contentDTO);
    }
    /**
     * 上传穿搭内容封面
     */
    @PostMapping("/cover")
    public Result uploadContentCover(@RequestParam MultipartFile file){
        return contentService.uploadContentCover(file);
    }
    /**
     * 穿搭内容点赞
     */
    @PostMapping("/like/{id}")
    public Result likeContent(@PathVariable Long id){
        return contentService.likeContent(id);
    }
    /**
     * 获取用户发布的内容列表
     */
    @GetMapping("/my")
    public Result getMyContentList(ContentDTO contentDTO){
        return contentService.getMyContentList(contentDTO);
    }
    /**
     * 删除用户发布的内容
     */
    @DeleteMapping("/my/{id}")
    public Result deleteMyContent(@PathVariable Long id){
        return contentService.deleteMyContent(id);
    }
    /**
     * 批量删除用户发布的内容
     */
    @DeleteMapping("/my/batch")
    public Result batchDeleteMyContent(@RequestBody List<Long> ids){
        return contentService.batchDeleteMyContent(ids);
    }
    /**
     * 编辑用户发布的内容
     */
    @PutMapping("/my")
    public Result updateMyContent(@RequestBody @Valid ContentDTO contentDTO){
        return contentService.updateMyContent(contentDTO);
    }
    /**
     * 获取内容详情
     */
    @GetMapping("/detail/{id}")
    public Result getContentDetail(@PathVariable Long id){
        return contentService.getContentDetail(id);
    }

}
