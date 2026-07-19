package com.smartfitout.controller.admin;

import com.smartfitout.common.result.Result;
import com.smartfitout.pojo.dto.TagDTO;
import com.smartfitout.service.TagService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/admin/tag")
@Slf4j
public class TagController {

    @Autowired
    private TagService tagService;

    /**
     * 获取标签列表
     */
    @GetMapping("/list")
    public Result getTagList(TagDTO tagDTO){
        return tagService.getTagList(tagDTO);
    }
    /**
     * 创建标签
     */
    @PostMapping
    public Result createTag(@RequestBody TagDTO tagDTO){
        return tagService.createTag(tagDTO);
    }
    /**
     * 更新标签
     */
    @PutMapping
    public Result updateTag(@RequestBody TagDTO tagDTO){
        return tagService.updateTag(tagDTO);
    }
    /**
     * 删除标签
     */
    @DeleteMapping("/{id}")
    public Result deleteTag(@PathVariable Long id){
        return tagService.deleteTag(id);
    }
    /**
     * 批量删除标签
     */
    @DeleteMapping("/batch")
    public Result deleteBatchTag(@RequestBody List<Long> ids){
        return tagService.deleteBatchTag(ids);
    }
}
