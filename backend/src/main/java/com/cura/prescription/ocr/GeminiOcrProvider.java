package com.cura.prescription.ocr;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;

/**
 * OCR via the Gemini {@code generateContent} REST API with a JSON response schema
 * ({@code cura.ai.provider=gemini}).
 *
 * <p>Images are sent to Google; only synthetic data may be used (educational prototype). Per-item confidence is the
 * model's own estimate and is not calibrated. Neither the image, the extracted text nor the API key is logged.
 */
@Component
@ConditionalOnProperty(name = "cura.ai.provider", havingValue = "gemini")
public class GeminiOcrProvider implements OcrProvider {

    private static final Logger log = LoggerFactory.getLogger(GeminiOcrProvider.class);
    static final String BASE_URL = "https://generativelanguage.googleapis.com";

    static final String PROMPT = """
            You are reading a photo or scan of a medical prescription for an educational prototype.
            Transcribe the full visible text into rawText. Then list every prescribed medicine as an item with
            medicineName (exactly as written), dosage, frequency, duration and instructions (null when absent).
            Set confidence between 0 and 1 for how sure you are that the item was read correctly; use a low value
            when handwriting is unclear. Do not invent medicines that are not on the image. If no prescription is
            visible, return an empty items list.
            """;

    private final RestClient client;
    private final ObjectMapper mapper;
    private final String apiKey;
    private final String model;

    @Autowired
    public GeminiOcrProvider(RestClient.Builder builder,
                             ObjectMapper mapper,
                             @Value("${cura.ai.gemini.api-key:}") String apiKey,
                             @Value("${cura.ai.gemini.model:gemini-2.5-flash}") String model) {
        this(builder.baseUrl(BASE_URL).requestFactory(timeouts()).build(), mapper, apiKey, model);
    }

    /** For tests: uses a pre-built client (e.g. bound to {@code MockRestServiceServer}). */
    GeminiOcrProvider(RestClient client, ObjectMapper mapper, String apiKey, String model) {
        this.client = client;
        this.mapper = mapper;
        this.apiKey = apiKey;
        this.model = model;
        if (apiKey == null || apiKey.isBlank()) {
            log.warn("cura.ai.provider=gemini but GEMINI_API_KEY is empty; OCR requests will fail until it is set");
        }
    }

    private static SimpleClientHttpRequestFactory timeouts() {
        SimpleClientHttpRequestFactory rf = new SimpleClientHttpRequestFactory();
        rf.setConnectTimeout(10_000);
        rf.setReadTimeout(60_000);
        return rf;
    }

    @Override
    public OcrResult extract(byte[] image, String contentType) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new OcrException("Gemini OCR is not configured (GEMINI_API_KEY is empty)");
        }
        String body;
        try {
            body = client.post()
                    .uri("/v1beta/models/{model}:generateContent", model)
                    .header("x-goog-api-key", apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(requestBody(image, contentType))
                    .retrieve()
                    .body(String.class);
        } catch (RestClientResponseException e) {
            log.warn("Gemini OCR call failed with HTTP {}", e.getStatusCode().value());
            throw new OcrException("Gemini OCR request failed (HTTP " + e.getStatusCode().value() + ")", e);
        } catch (RestClientException e) {
            log.warn("Gemini OCR call failed: {}", e.getClass().getSimpleName());
            throw new OcrException("Gemini OCR service is unreachable", e);
        }
        return parse(body);
    }

    @Override
    public String name() {
        return "gemini:" + model;
    }

    Map<String, Object> requestBody(byte[] image, String contentType) {
        Map<String, Object> itemSchema = Map.of(
                "type", "OBJECT",
                "properties", Map.of(
                        "medicineName", Map.of("type", "STRING"),
                        "dosage", Map.of("type", "STRING", "nullable", true),
                        "frequency", Map.of("type", "STRING", "nullable", true),
                        "duration", Map.of("type", "STRING", "nullable", true),
                        "instructions", Map.of("type", "STRING", "nullable", true),
                        "confidence", Map.of("type", "NUMBER")),
                "required", List.of("medicineName", "confidence"));
        Map<String, Object> schema = Map.of(
                "type", "OBJECT",
                "properties", Map.of(
                        "rawText", Map.of("type", "STRING"),
                        "items", Map.of("type", "ARRAY", "items", itemSchema)),
                "required", List.of("rawText", "items"));
        return Map.of(
                "contents", List.of(Map.of("parts", List.of(
                        Map.of("inline_data", Map.of(
                                "mime_type", contentType,
                                "data", Base64.getEncoder().encodeToString(image))),
                        Map.of("text", PROMPT)))),
                "generationConfig", Map.of(
                        "temperature", 0,
                        "responseMimeType", "application/json",
                        "responseSchema", schema));
    }

    /** Parses a {@code generateContent} response whose first text part is the JSON described by the schema. */
    OcrResult parse(String responseBody) {
        try {
            JsonNode root = mapper.readTree(responseBody);
            JsonNode text = root.path("candidates").path(0).path("content").path("parts").path(0).path("text");
            if (!text.isTextual()) {
                String reason = root.path("candidates").path(0).path("finishReason").asText("no candidates");
                throw new OcrException("Gemini returned no readable result (" + reason + ")");
            }
            JsonNode json = mapper.readTree(text.asText());
            List<OcrResult.ExtractedItem> items = new ArrayList<>();
            for (JsonNode it : json.path("items")) {
                String name = textOrNull(it, "medicineName");
                if (name == null) {
                    continue;
                }
                double confidence = Math.max(0, Math.min(1, it.path("confidence").asDouble(0)));
                items.add(new OcrResult.ExtractedItem(name, textOrNull(it, "dosage"), textOrNull(it, "frequency"),
                        textOrNull(it, "duration"), textOrNull(it, "instructions"), confidence));
            }
            return new OcrResult(json.path("rawText").asText(""), items);
        } catch (OcrException e) {
            throw e;
        } catch (Exception e) {
            throw new OcrException("Gemini returned a response that could not be parsed", e);
        }
    }

    private static String textOrNull(JsonNode node, String field) {
        JsonNode v = node.path(field);
        if (v.isMissingNode() || v.isNull()) {
            return null;
        }
        String s = v.asText().trim();
        return s.isEmpty() ? null : s;
    }
}
