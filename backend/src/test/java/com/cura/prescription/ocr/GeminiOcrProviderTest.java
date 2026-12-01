package com.cura.prescription.ocr;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.autoconfigure.web.client.RestClientAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** Exercises the Gemini provider against a mocked HTTP server — no network, no real key. */
class GeminiOcrProviderTest {

    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};

    private MockRestServiceServer server;
    private GeminiOcrProvider provider;
    private final ObjectMapper mapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl(GeminiOcrProvider.BASE_URL);
        server = MockRestServiceServer.bindTo(builder).build();
        provider = new GeminiOcrProvider(builder.build(), mapper, "test-key", "gemini-2.5-flash");
    }

    private static String geminiResponse(String innerJson) throws Exception {
        return new ObjectMapper().writeValueAsString(java.util.Map.of("candidates", java.util.List.of(
                java.util.Map.of("content", java.util.Map.of("parts", java.util.List.of(
                        java.util.Map.of("text", innerJson)))))));
    }

    @Test
    void sendsImageInlineWithKeyHeaderAndParsesItems() throws Exception {
        server.expect(requestTo(GeminiOcrProvider.BASE_URL + "/v1beta/models/gemini-2.5-flash:generateContent"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("x-goog-api-key", "test-key"))
                .andExpect(jsonPath("$.contents[0].parts[0].inline_data.mime_type").value("image/png"))
                .andExpect(jsonPath("$.contents[0].parts[0].inline_data.data").value("iVBORw0KGgo="))
                .andExpect(jsonPath("$.generationConfig.responseMimeType").value("application/json"))
                .andRespond(withSuccess(geminiResponse("""
                        {"rawText":"Dolo 650 TDS","items":[
                          {"medicineName":"Dolo 650","dosage":"650 mg","frequency":"TDS","duration":null,"instructions":"","confidence":0.92},
                          {"medicineName":"  ","confidence":0.9},
                          {"medicineName":"Pan 40","confidence":1.7}]}
                        """), MediaType.APPLICATION_JSON));

        OcrResult r = provider.extract(PNG, "image/png");

        server.verify();
        assertEquals("Dolo 650 TDS", r.rawText());
        assertEquals(2, r.items().size(), "blank names are dropped");
        assertEquals("TDS", r.items().get(0).frequency());
        assertNull(r.items().get(0).duration());
        assertNull(r.items().get(0).instructions(), "empty strings become null");
        assertEquals(1.0, r.items().get(1).confidence(), "confidence is clamped to [0,1]");
        assertEquals("gemini:gemini-2.5-flash", provider.name());
    }

    @Test
    void httpError_becomesOcrExceptionWithoutLeakingDetails() {
        server.expect(requestTo(GeminiOcrProvider.BASE_URL + "/v1beta/models/gemini-2.5-flash:generateContent"))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS).body("{\"error\":\"quota for key test-key\"}"));

        OcrException e = assertThrows(OcrException.class, () -> provider.extract(PNG, "image/png"));
        assertEquals("Gemini OCR request failed (HTTP 429)", e.getMessage());
        assertFalse(e.getMessage().contains("test-key"));
    }

    @Test
    void blockedOrEmptyResponse_becomesOcrException() {
        server.expect(requestTo(GeminiOcrProvider.BASE_URL + "/v1beta/models/gemini-2.5-flash:generateContent"))
                .andRespond(withSuccess("{\"candidates\":[{\"finishReason\":\"SAFETY\"}]}", MediaType.APPLICATION_JSON));

        OcrException e = assertThrows(OcrException.class, () -> provider.extract(PNG, "image/png"));
        assertTrue(e.getMessage().contains("SAFETY"));
    }

    @Test
    void malformedJson_becomesOcrException() throws Exception {
        server.expect(requestTo(GeminiOcrProvider.BASE_URL + "/v1beta/models/gemini-2.5-flash:generateContent"))
                .andRespond(withSuccess(geminiResponse("not json"), MediaType.APPLICATION_JSON));

        assertThrows(OcrException.class, () -> provider.extract(PNG, "image/png"));
    }

    @Test
    void missingApiKey_failsWithoutCallingGemini() {
        GeminiOcrProvider noKey = new GeminiOcrProvider(RestClient.builder().build(), mapper, "", "gemini-2.5-flash");
        OcrException e = assertThrows(OcrException.class, () -> noKey.extract(PNG, "image/png"));
        assertTrue(e.getMessage().contains("not configured"));
    }

    @Test
    void springCanCreateTheGeminiBeanWhenSelected() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(JacksonAutoConfiguration.class, RestClientAutoConfiguration.class))
                .withUserConfiguration(GeminiOcrProvider.class, MockOcrProvider.class)
                .withPropertyValues("cura.ai.provider=gemini", "cura.ai.gemini.api-key=test-key")
                .run(ctx -> {
                    assertNull(ctx.getStartupFailure(), () -> String.valueOf(ctx.getStartupFailure()));
                    assertEquals(1, ctx.getBeansOfType(OcrProvider.class).size(), "exactly one provider is active");
                    assertEquals("gemini:gemini-2.5-flash", ctx.getBean(OcrProvider.class).name());
                });
    }

    @Test
    void mockProvider_isDeterministicWithOneLowConfidenceLine() {
        OcrResult a = new MockOcrProvider().extract(PNG, "image/png");
        OcrResult b = new MockOcrProvider().extract(PNG, "image/png");
        assertEquals(a, b);
        assertEquals(3, a.items().size());
        assertEquals(1, a.items().stream().filter(i -> i.confidence() < 0.75).count());
        assertThrows(OcrException.class, () -> new MockOcrProvider().extract(new byte[0], "image/png"));
    }
}
