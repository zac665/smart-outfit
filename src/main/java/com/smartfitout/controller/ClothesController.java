package com.smartfitout.controller;

import com.smartfitout.common.result.Result;
import com.smartfitout.pojo.dto.ClothesDTO;
import com.smartfitout.pojo.dto.ClothesSaveDTO;
import com.smartfitout.service.ClothesService;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/clothes")
@Slf4j
public class ClothesController {

    @Autowired
    private ClothesService clothesService;

    /**
     * 获取衣物分页列表
     */
    @GetMapping("/page")
    public Result getClothesPage(ClothesDTO clothesDTO){
        return clothesService.getClothesPage(clothesDTO);
    }

    /**
     * 新增衣物
     */
    @PostMapping
    public Result addClothes(@RequestBody @Valid ClothesSaveDTO dto){
        return clothesService.addClothes(dto);
    }

    /**
     * 修改衣物
     */
    @PutMapping
    public Result updateClothes(@RequestBody @Valid ClothesSaveDTO dto){
        return clothesService.updateClothes(dto);
    }

    /**
     * 删除单件衣物
     */
    @DeleteMapping("/{id}")
    public Result deleteClothes(@PathVariable Long id){
        return clothesService.deleteClothes(id);
    }

    /**
     * 批量删除衣物
     */
    @DeleteMapping("/batch")
    public Result batchDeleteClothes(@RequestBody List<Long> ids){
        return clothesService.batchDeleteClothes(ids);
    }

    /**
     * 衣物图片上传
     */
    @PostMapping("/upload")
    public Result uploadClothesImage(@RequestParam("file") MultipartFile file){
        return clothesService.uploadClothesImage(file);
    }
}
