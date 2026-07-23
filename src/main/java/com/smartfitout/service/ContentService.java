package com.smartfitout.service;

import com.smartfitout.common.result.Result;
import com.smartfitout.pojo.entity.Content;
import com.baomidou.mybatisplus.extension.service.IService;
import com.smartfitout.pojo.dto.ContentDTO;
import org.springframework.web.multipart.MultipartFile;

/**
* @author 沈浩冬
* @description 针对表【content(内容管理表)】的数据库操作Service
* @createDate 2026-07-16 15:56:58
*/
public interface ContentService extends IService<Content> {

    Result getOutfitSquareList(ContentDTO contentDTO);

    Result publishContent(ContentDTO contentDTO);

    Result uploadContentCover(MultipartFile file);

    Result likeContent(Long id);

    Result getMyContentList(ContentDTO contentDTO);

    Result deleteMyContent(Long id);

    Result batchDeleteMyContent(java.util.List<Long> ids);

    Result updateMyContent(ContentDTO contentDTO);

    Result getContentDetail(Long id);
}
