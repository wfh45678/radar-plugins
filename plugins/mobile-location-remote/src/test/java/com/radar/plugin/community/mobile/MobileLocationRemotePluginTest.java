package com.radar.plugin.community.mobile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.radar.plugin.api.FeatureException;
import com.radar.plugin.api.FeatureProcessor;
import com.radar.plugin.api.FeatureResponse;
import com.radar.plugin.testkit.FeatureRequestBuilder;
import com.radar.plugin.testkit.MockHttpTool;
import com.radar.plugin.testkit.RecordingCache;
import com.radar.plugin.testkit.TestContexts;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * testkit 单测：MockHttpTool 桩外呼、RecordingCache 断言缓存——
 * 覆盖正常映射、缓存、号段未收录隔离、非法号零外呼、+86 归一化、服务故障隔离。
 */
class MobileLocationRemotePluginTest {

    private static final String OK_BODY =
            "{\"code\":\"200\",\"msg\":\"success\",\"phone\":\"13800138000\","
                    + "\"province\":\"北京市\",\"city\":\"北京市\","
                    + "\"isp\":\"移动全球通卡\",\"regionCode\":\"10\"}";

    private static final String NOT_FOUND_BODY =
            "{\"code\":\"404\",\"msg\":\"prefix not found\",\"phone\":\"19316742768\"}";

    private static FeatureRequestBuilder request(String phone) {
        return FeatureRequestBuilder.create()
                .modelId(99L)
                .destField("mobileLoc")
                .sourceField("phone", phone);
    }

    @Test
    void shouldMapLocationColumns() throws FeatureException {
        MockHttpTool http = new MockHttpTool()
                .stub(MobileLocationRemotePlugin.DEFAULT_BASE_URL, 200, OK_BODY);
        FeatureProcessor processor = new MobileLocationRemotePlugin();

        FeatureResponse result = processor.execute(
                request("13800138000").arg("apiKey", "test-key").build(),
                TestContexts.context(http, new RecordingCache()));

        @SuppressWarnings("unchecked")
        Map<String, Object> payload = (Map<String, Object>) result.getPayload();
        assertEquals("北京市", payload.get("PROVINCE"));
        assertEquals("北京市", payload.get("CITY"));
        assertEquals("移动全球通卡", payload.get("ISP"));
        assertEquals("10", payload.get("REGION_CODE"));
        assertEquals(1, http.calls().size());
        // apiKey 已填 → key 参数随请求携带
        assertEquals(MobileLocationRemotePlugin.buildUrl(
                MobileLocationRemotePlugin.DEFAULT_BASE_URL, "13800138000", "test-key"),
                http.calls().get(0).url());
    }

    @Test
    void shouldOmitKeyParamWhenApiKeyBlank() throws FeatureException {
        MockHttpTool http = new MockHttpTool()
                .stub(MobileLocationRemotePlugin.DEFAULT_BASE_URL, 200, OK_BODY);
        FeatureProcessor processor = new MobileLocationRemotePlugin();

        // apiKey 未填（自建服务不校验）→ URL 不带 key 参数
        processor.execute(request("13800138000").build(),
                TestContexts.context(http, new RecordingCache()));

        assertEquals(MobileLocationRemotePlugin.buildUrl(
                MobileLocationRemotePlugin.DEFAULT_BASE_URL, "13800138000", ""),
                http.calls().get(0).url());
    }

    @Test
    void shouldHitLongCacheOnSecondCall() throws FeatureException {
        MockHttpTool http = new MockHttpTool()
                .stub(MobileLocationRemotePlugin.DEFAULT_BASE_URL, 200, OK_BODY);
        RecordingCache cache = new RecordingCache();
        FeatureProcessor processor = new MobileLocationRemotePlugin();
        var context = TestContexts.context(http, cache);
        var req = request("13800138000").build();

        processor.execute(req, context);
        processor.execute(req, context);

        assertEquals(1, http.calls().size());
        assertEquals(1, cache.loads().size());
    }

    @Test
    void shouldIsolateWhenPrefixNotFound() {
        MockHttpTool http = new MockHttpTool()
                .stub(MobileLocationRemotePlugin.DEFAULT_BASE_URL, 200, NOT_FOUND_BODY);
        FeatureProcessor processor = new MobileLocationRemotePlugin();

        // 号段未收录（如 193/197 新放号段）→ FeatureException 隔离，只带前缀不带完整号码
        FeatureException e = assertThrows(FeatureException.class, () -> processor.execute(
                request("19316742768").build(),
                TestContexts.context(http)));
        assertTrue(e.getMessage().contains("号段未收录"));
        assertTrue(e.getMessage().contains("193167"));
    }

    @Test
    void shouldRejectInvalidPhoneBeforeCall() {
        FeatureProcessor processor = new MobileLocationRemotePlugin();

        MockHttpTool http = new MockHttpTool();
        FeatureException e = assertThrows(FeatureException.class, () -> processor.execute(
                request("12345").build(),
                TestContexts.context(http)));
        assertTrue(e.getMessage().contains("手机号格式非法"));
        assertEquals(0, http.calls().size());
    }

    @Test
    void shouldNormalizePhoneWithCountryPrefix() throws FeatureException {
        MockHttpTool http = new MockHttpTool()
                .stub(MobileLocationRemotePlugin.DEFAULT_BASE_URL, 200, OK_BODY);
        FeatureProcessor processor = new MobileLocationRemotePlugin();

        processor.execute(request("+86 138-0013-8000").build(),
                TestContexts.context(http, new RecordingCache()));

        assertEquals(MobileLocationRemotePlugin.buildUrl(
                MobileLocationRemotePlugin.DEFAULT_BASE_URL, "13800138000", ""),
                http.calls().get(0).url());
    }

    @Test
    void shouldFailIsolatedWhenServiceDown() {
        MockHttpTool http = new MockHttpTool()
                .stub(MobileLocationRemotePlugin.DEFAULT_BASE_URL, 503, "service unavailable");
        FeatureProcessor processor = new MobileLocationRemotePlugin();

        FeatureException e = assertThrows(FeatureException.class, () -> processor.execute(
                request("13800138000").build(),
                TestContexts.context(http)));
        assertTrue(e.getMessage().contains("归属地服务调用失败"));
    }
}
