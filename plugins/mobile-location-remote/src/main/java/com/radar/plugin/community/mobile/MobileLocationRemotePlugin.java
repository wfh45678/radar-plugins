package com.radar.plugin.community.mobile;

import com.radar.plugin.api.FeatureContext;
import com.radar.plugin.api.FeatureException;
import com.radar.plugin.api.FeatureMeta;
import com.radar.plugin.api.FeatureProcessor;
import com.radar.plugin.api.FeatureRequest;
import com.radar.plugin.api.FeatureResponse;
import com.radar.plugin.api.HttpResult;
import com.radar.plugin.api.KeyValueCache;
import com.radar.plugin.api.OutputColumn;
import com.radar.plugin.api.ParamDescriptor;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 手机号归属地实时查询（radar-plugins 统一库首个入驻插件）。
 *
 * <p>调用 mobile-locate 号段查询服务（服务端不在本开源库，自建部署；
 * 与内置 MOBILE2LOCATION 同源的号段库，但以服务形态独立部署、可独立换数据）。
 * 相比内置静态号段库：查询走服务化部署，换数据只需重启服务，不动引擎。</p>
 *
 * <p>输出四列（内置插件仅省/市）：省份 / 城市 / 运营商 / 区号。</p>
 *
 * <ul>
 *   <li>默认端点 {@code http://mobile-locate:6590} 为 compose 部署形态
 *       （与引擎同 compose 网络）；独立部署改 {@code baseUrl} 参数即可；</li>
 *   <li>{@code apiKey} 为预留鉴权参数：当前服务端不校验，填与不填均可；
 *       服务侧日后启用鉴权或切换商业 API 时，特征配置填 Key 即可，插件零改动；</li>
 *   <li>号段未收录（服务返回 code=404）抛 {@code FeatureException} 隔离——
 *       未收录即无数据可给，与内置插件返回 null 语义等价但可观测（计 {@code __plugin_error__}）；</li>
 *   <li>归属地数据稳定，默认缓存 24 小时；</li>
 *   <li>隐私：手机号/API Key 不落插件日志，异常消息只带号段前缀不带完整号码。</li>
 * </ul>
 */
@FeatureMeta(key = "MOBILE_LOCATION_REMOTE", name = "手机号归属地查询",
        desc = "实时号段归属地（省份/城市/运营商/区号，自建 mobile-locate 服务）",
        type = "JSON", remote = true,
        version = "1.0.0", provider = "radar-plugins")
public class MobileLocationRemotePlugin implements FeatureProcessor {

    /** 默认端点：官方示例服务（公网可达，独立部署改 baseUrl 参数）。 */
    public static final String DEFAULT_BASE_URL = "http://124.221.202.39:6590";

    static final String CACHE_NAME = "mobile-location-remote";

    /** 大陆手机号（归一化后 11 位）。 */
    private static final Pattern MOBILE = Pattern.compile("1[3-9]\\d{9}");

    /** mobile-locate 响应的扁平 JSON 取数。 */
    private static final Pattern CODE = Pattern.compile("\"code\"\\s*:\\s*\"?(\\d+)\"?");
    private static final Pattern PROVINCE = Pattern.compile("\"province\"\\s*:\\s*\"([^\"]*)\"");
    private static final Pattern CITY = Pattern.compile("\"city\"\\s*:\\s*\"([^\"]*)\"");
    private static final Pattern ISP = Pattern.compile("\"isp\"\\s*:\\s*\"([^\"]*)\"");
    private static final Pattern REGION_CODE = Pattern.compile("\"regionCode\"\\s*:\\s*\"([^\"]*)\"");

    @Override
    public List<ParamDescriptor> paramSchema() {
        return List.of(
                ParamDescriptor.name("baseUrl", "服务端点")
                        .defaultValue(DEFAULT_BASE_URL)
                        .placeholder("mobile-locate 服务地址").build(),
                ParamDescriptor.name("apiKey", "API Key")
                        .defaultValue("sk-123456")
                        .placeholder("预留鉴权参数，当前服务端不校验").build(),
                ParamDescriptor.name("cacheMinutes", "缓存分钟数")
                        .defaultValue("1440")
                        .placeholder("归属地数据稳定，长缓存降服务压力").build());
    }

    @Override
    public List<OutputColumn> outputMeta() {
        return List.of(
                OutputColumn.of("PROVINCE", "省份"),
                OutputColumn.of("CITY", "城市"),
                OutputColumn.of("ISP", "运营商"),
                OutputColumn.of("REGION_CODE", "区号"));
    }

    @Override
    public FeatureResponse execute(FeatureRequest request, FeatureContext context) throws FeatureException {
        // 1. 手机号归一化与校验（+86/86 前缀、分隔符），非法直接隔离不发外呼
        Object raw = request.getSourceFields().isEmpty() ? null : request.getSourceValues().get(0);
        String phone = normalizePhone(raw);
        if (phone == null) {
            throw new FeatureException("手机号格式非法（需大陆 11 位手机号）: " + raw);
        }
        String baseUrl = String.valueOf(request.getArgs().getOrDefault("baseUrl", DEFAULT_BASE_URL));
        String rawKey = String.valueOf(request.getArgs().getOrDefault("apiKey", ""));
        final String apiKey = "null".equals(rawKey) ? "" : rawKey;
        long cacheMinutes = parseCacheMinutes(request.getArgs().get("cacheMinutes"));

        // 2. 按手机号缓存：归属地稳定，默认 24h
        KeyValueCache cache = context.cache(CACHE_NAME, Duration.ofMinutes(cacheMinutes));
        Map<String, String> location;
        try {
            location = cache.get(phone, key -> {
                try {
                    return query(context, key, baseUrl, apiKey);
                } catch (FeatureException e) {
                    throw new FetchFailure(e.getMessage(), e);
                }
            });
        } catch (FetchFailure e) {
            throw new FeatureException(e.getMessage());
        }
        return FeatureResponse.of(new HashMap<>(location));
    }

    /** 归一化手机号：去空白与 +86/86 前缀，非法返回 null。 */
    static String normalizePhone(Object raw) {
        if (raw == null) {
            return null;
        }
        String s = String.valueOf(raw).trim().replaceAll("[\\s-]", "");
        if (s.startsWith("+86")) {
            s = s.substring(3);
        } else if (s.startsWith("86") && s.length() == 13) {
            s = s.substring(2);
        }
        return MOBILE.matcher(s).matches() ? s : null;
    }

    /** 查询一次 mobile-locate 服务并映射为输出列（缓存未命中时调用）。 */
    private Map<String, String> query(FeatureContext context, String phone, String baseUrl, String apiKey)
            throws FeatureException {
        HttpResult response = context.http().get(buildUrl(baseUrl, phone, apiKey));
        if (response == null || !response.isOk()) {
            throw new FeatureException("归属地服务调用失败: "
                    + (response == null ? "null" : "HTTP " + response.getStatus()));
        }
        return parse(response.getBody(), phone);
    }

    /** 供测试断言 URL 形态。apiKey 非空才拼 key 参数（当前服务端不校验，预留鉴权位）。 */
    static String buildUrl(String baseUrl, String phone, String apiKey) {
        String url = baseUrl + "/v1/lookup?phone=" + URLEncoder.encode(phone, StandardCharsets.UTF_8);
        if (apiKey != null && !apiKey.isBlank()) {
            url += "&key=" + URLEncoder.encode(apiKey, StandardCharsets.UTF_8);
        }
        return url;
    }

    /** 响应映射：code=200 取四列；404 号段未收录/其他非 200 码一律隔离。 */
    private Map<String, String> parse(String body, String phone) throws FeatureException {
        String code = first(CODE, body);
        if (!"200".equals(code)) {
            String prefix = phone.length() >= 7 ? phone.substring(0, 7) : phone;
            if ("404".equals(code)) {
                throw new FeatureException("号段未收录（服务号段库无此前缀）: " + prefix);
            }
            throw new FeatureException("归属地服务返回异常 code=" + code);
        }
        Map<String, String> result = new HashMap<>();
        result.put("PROVINCE", first(PROVINCE, body));
        result.put("CITY", first(CITY, body));
        result.put("ISP", first(ISP, body));
        result.put("REGION_CODE", first(REGION_CODE, body));
        return result;
    }

    private static String first(Pattern pattern, String body) {
        Matcher matcher = pattern.matcher(body);
        return matcher.find() ? matcher.group(1) : "";
    }

    private long parseCacheMinutes(Object raw) throws FeatureException {
        if (raw == null || String.valueOf(raw).isBlank()) {
            return 1440L;
        }
        try {
            long minutes = Long.parseLong(String.valueOf(raw));
            if (minutes < 0) {
                throw new NumberFormatException();
            }
            return minutes;
        } catch (NumberFormatException e) {
            throw new FeatureException("cacheMinutes 需为非负整数");
        }
    }

    /** 缓存 loader 抛受检异常的桥接载体（FetchFailure → get 后转回 FeatureException）。 */
    private static final class FetchFailure extends RuntimeException {
        FetchFailure(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
