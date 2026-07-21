package com.smartfitout.service.function;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.context.annotation.Description;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.util.function.BiFunction;

/**
 * Function Calling：查询指定城市的实时天气信息
 * 使用 wttr.in 免费天气 API，无需 API Key
 */
@Component("weatherFunction")
@Description("查询指定城市的实时天气信息，包括温度、湿度、天气状况、风力等。当需要了解某地天气以给出穿搭建议时调用此函数。")
@RequiredArgsConstructor
@Slf4j
public class WeatherFunction implements BiFunction<WeatherFunction.Request, ToolContext, String> {

    public record Request(String city) {}

    @Override
    public String apply(Request request, ToolContext toolContext) {
        String city = request.city();
        if (city == null || city.isEmpty()) {
            return "请提供要查询天气的城市名称。";
        }

        log.info("[Function Calling] 查询天气, city={}", city);

        try {
            RestTemplate restTemplate = new RestTemplate();
            // wttr.in 免费 API，format=j1 返回 JSON
            String url = "https://wttr.in/" + city + "?format=j1&lang=zh";
            String response = restTemplate.getForObject(url, String.class);

            if (response == null || response.isEmpty()) {
                return "无法获取「" + city + "」的天气信息，请检查城市名称是否正确。";
            }

            // 简单解析 JSON 关键字段（避免引入额外依赖）
            return parseWeatherJson(response, city);
        } catch (Exception e) {
            log.warn("[Function Calling] 天气查询失败: city={}, error={}", city, e.getMessage());
            return "查询「" + city + "」天气失败：" + e.getMessage();
        }
    }

    /**
     * 简单解析 wttr.in JSON 响应，提取关键天气信息
     */
    private String parseWeatherJson(String json, String city) {
        try {
            // 使用简单的字符串解析提取关键信息
            StringBuilder sb = new StringBuilder();
            sb.append("「").append(city).append("」实时天气：\n");

            // 提取当前天气描述
            String weatherDesc = extractJsonValue(json, "weatherDesc");
            if (weatherDesc != null) {
                sb.append("- 天气状况: ").append(weatherDesc).append("\n");
            }

            // 提取温度（摄氏度）
            String tempC = extractJsonValue(json, "temp_C");
            if (tempC != null) {
                sb.append("- 当前温度: ").append(tempC).append("°C\n");
            }

            // 提取体感温度
            String feelsLike = extractJsonValue(json, "FeelsLikeC");
            if (feelsLike != null) {
                sb.append("- 体感温度: ").append(feelsLike).append("°C\n");
            }

            // 提取湿度
            String humidity = extractJsonValue(json, "humidity");
            if (humidity != null) {
                sb.append("- 湿度: ").append(humidity).append("%\n");
            }

            // 提取风速
            String windSpeed = extractJsonValue(json, "windspeedKmph");
            if (windSpeed != null) {
                sb.append("- 风速: ").append(windSpeed).append(" km/h\n");
            }

            // 提取风向
            String windDir = extractJsonValue(json, "winddir16Point");
            if (windDir != null) {
                sb.append("- 风向: ").append(windDir).append("\n");
            }

            // 提取能见度
            String visibility = extractJsonValue(json, "visibility");
            if (visibility != null) {
                sb.append("- 能见度: ").append(visibility).append(" km\n");
            }

            return sb.toString();
        } catch (Exception e) {
            log.warn("天气 JSON 解析失败: {}", e.getMessage());
            return "获取到「" + city + "」的天气数据，但解析失败。";
        }
    }

    /**
     * 从 JSON 字符串中简单提取第一个匹配的 key 值
     */
    private String extractJsonValue(String json, String key) {
        String pattern = "\"" + key + "\"";
        int idx = json.indexOf(pattern);
        if (idx < 0) return null;

        int colonIdx = json.indexOf(":", idx + pattern.length());
        if (colonIdx < 0) return null;

        // 找到下一个引号
        int startQuote = json.indexOf("\"", colonIdx + 1);
        if (startQuote < 0) return null;
        int endQuote = json.indexOf("\"", startQuote + 1);
        if (endQuote < 0) return null;

        return json.substring(startQuote + 1, endQuote).trim();
    }
}
