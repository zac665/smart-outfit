package com.smartfitout.service;

import com.smartfitout.common.result.Result;
import com.smartfitout.pojo.dto.TagDTO;
import com.smartfitout.pojo.entity.Tag;
import com.baomidou.mybatisplus.extension.service.IService;

import java.util.List;

/**
* @author 沈浩冬
* @description 针对表【tag(标签表)】的数据库操作Service
* @createDate 2026-07-16 15:56:58
*/
public interface TagService extends IService<Tag> {

    Result getTagList(TagDTO tagDTO);

    Result createTag(TagDTO tagDTO);

    Result updateTag(TagDTO tagDTO);

    Result deleteTag(Long id);

    Result deleteBatchTag(List<Long> ids);
}
