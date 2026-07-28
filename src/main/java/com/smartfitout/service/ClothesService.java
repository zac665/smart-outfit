package com.smartfitout.service;

import com.smartfitout.common.result.Result;
import com.smartfitout.pojo.dto.ClothesDTO;
import com.smartfitout.pojo.dto.ClothesSaveDTO;
import com.smartfitout.pojo.entity.Clothes;
import com.baomidou.mybatisplus.extension.service.IService;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
* @author 沈浩冬
* @description 针对表【clothes(衣物表)】的数据库操作Service
* @createDate 2026-07-16 15:56:58
*/
public interface ClothesService extends IService<Clothes> {

    Result getClothesPage(ClothesDTO clothesDTO);

    Result addClothes(ClothesSaveDTO dto);

    Result updateClothes(ClothesSaveDTO dto);

    Result deleteClothes(Long id);

    Result batchDeleteClothes(List<Long> ids);

    Result uploadClothesImage(MultipartFile file);
}
