package com.smartfitout.common.util;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

public class TagUtil {
    public static List<String> cleanTags(List<String> tags) {
        return Optional.ofNullable(tags)
                .orElse(List.of())
                .stream()
                .map(String::trim)// 去除空格
                .filter(s -> !s.isEmpty())// 过滤空字符串
                .distinct()// 去重
                .collect(Collectors.toList());
    }
}
