package com.smartfitout.pojo.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 衣物新增/修改 DTO（仅暴露可写字段，防止 Mass Assignment）
 */
@Data
public class ClothesSaveDTO {
    /** 修改时必传 */
    private Long id;
    @NotBlank(message = "衣物名称不能为空")
    private String name;
    @NotBlank(message = "类别不能为空")
    private String category;
    @NotBlank(message = "季节不能为空")
    private String season;
    @NotBlank(message = "状态不能为空")
    private String status;
    private String color;
    private String material;
    private String image;
}
