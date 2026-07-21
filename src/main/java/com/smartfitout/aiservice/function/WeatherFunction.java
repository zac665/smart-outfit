package com.smartfitout.aiservice.function;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.context.annotation.Description;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.function.BiFunction;

/**
 * Function Calling：查询指定城市的实时天气信息
 * 使用 wttr.in 免费天气 API，无需 API Key
 * <p>
 * 重构要点：
 * 1. 注入单例 RestTemplate（复用连接池，替代每次 new RestTemplate）
 * 2. 用 ObjectMapper 解析 JSON（替代手动字符串匹配，避免解析崩溃）
 * 3. URL 编码 city 参数，防止注入
 */
@Component("weatherFunction")
@Description("查询指定城市的实时天气信息，包括温度、湿度、天气状况、风力等。当需要了解某地天气以给出穿搭建议时调用此函数。")
@RequiredArgsConstructor
@Slf4j
public class WeatherFunction implements BiFunction<WeatherFunction.Request, ToolContext, String> {

    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;

    public record Request(String city) {}

    @Override
    public String apply(Request request, ToolContext toolContext) {
        String city = request.city();
        if (city == null || city.isEmpty()) {
            return "请提供要查询天气的城市名称。";
        }

        log.info("[Function Calling] 查询天气, city={}", city);

        try {
            // URL 编码，防止特殊字符注入
            String encodedCity = URLEncoder.encode(city, StandardCharsets.UTF_8);
            String url = "https://wttr.in/" + encodedCity + "?format=j1&lang=zh";
            String response = restTemplate.getForObject(url, String.class);

            if (response == null || response.isEmpty()) {
                return "无法获取「" + city + "」的天气信息，请检查城市名称是否正确。";
            }

            return parseWeatherJson(response, city);
        } catch (Exception e) {
            log.warn("[Function Calling] 天气查询失败: city={}, error={}", city, e.getMessage());
            return "查询「" + city + "」天气失败：" + e.getMessage();
        }
    }

    /**
     * 使用 ObjectMapper 解析 wttr.in JSON 响应
     */
    private String parseWeatherJson(String json, String city) {
        try {
            JsonNode root = objectMapper.readTree(json);
            JsonNode current = root.path("current_condition").get(0);

            if (current == null || current.isMissingNode()) {
                return "获取到「" + city + "」的天气数据，但未找到当前天气信息。";
            }

            StringBuilder sb = new StringBuilder();
            sb.append("「").append(city).append("」实时天气：\n");

            // 天气状况：优先中文描述，fallback 英文
            JsonNode langZh = current.path("lang_zh");
            if (langZh.isArray() && langZh.size() > 0) {
                sb.append("- 天气状况: ").append(langZh.get(0).path("value").asText()).append("\n");
            } else {
                JsonNode weatherDesc = current.path("weatherDesc");
                if (weatherDesc.isArray() && weatherDesc.size() > 0) {
                    sb.append("- 天气状况: ").append(weatherDesc.get(0).path("value").asText()).append("\n");
                }
            }

            sb.append("- 当前温度: ").append(current.path("temp_C").asText()).append("°C\n");
            sb.append("- 体感温度: ").append(current.path("FeelsLikeC").asText()).append("°C\n");
            sb.append("- 湿度: ").append(current.path("humidity").asText()).append("%\n");
            sb.append("- 风速: ").append(current.path("windspeedKmph").asText()).append(" km/h\n");
            sb.append("- 风向: ").append(current.path("winddir16Point").asText()).append("\n");

            String visibility = current.path("visibility").asText("");
            if (!visibility.isEmpty()) {
                sb.append("- 能见度: ").append(visibility).append(" km\n");
            }

            return sb.toString();
        } catch (Exception e) {
            log.warn("天气 JSON 解析失败: {}", e.getMessage());
            return "获取到「" + city + "」的天气数据，但解析失败。";
        }
    }
}
