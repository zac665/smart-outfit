package com.smartfitout.mapper;

import com.smartfitout.pojo.entity.Content;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

/**
* @author 沈浩冬
* @description 针对表【content(内容管理表)】的数据库操作Mapper
* @createDate 2026-07-16 15:56:58
* @Entity com.smartfitout.entity.Content
*/
public interface ContentMapper extends BaseMapper<Content> {

    /**
     * 原子更新点赞数：likes = likes + change，且不允许小于0
     */
    @Update("UPDATE content SET likes = GREATEST(likes + #{change}, 0) WHERE id = #{id}")
    int atomicUpdateLikes(@Param("id") Long id, @Param("change") int change);
}




