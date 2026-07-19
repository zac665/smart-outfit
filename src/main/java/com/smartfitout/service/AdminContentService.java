package com.smartfitout.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.smartfitout.common.result.Result;
import com.smartfitout.pojo.dto.ContentDTO;
import com.smartfitout.pojo.entity.Content;

public interface AdminContentService extends IService<Content> {
    Result getAdminContentList(ContentDTO contentDTO);

    Result createContent(ContentDTO contentDTO);

    Result updateContent(ContentDTO contentDTO);

    Result deleteContent(Long id);

    Result publishContent(Long id);

    Result unpublishContent(Long id);
}
