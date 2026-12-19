package com.masterypath.model;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.masterypath.learning.dto.LibraryView;
import com.masterypath.learning.entity.KnowledgeDocument;
import com.masterypath.learning.repository.KnowledgeDocumentRepository;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import dev.langchain4j.model.chat.ChatModel;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ModelSettingsApiTest {

    private static final String SETTINGS = "/api/model-settings";
    private static final String KEY = "fake-model-settings-key";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final AtomicReference<String> FOREIGN_AUTH = new AtomicReference<>();
    private static final HttpServer PROVIDER = startProvider();

    @Autowired TestRestTemplate rest;
    @Autowired ModelSettings settings;
    @Autowired ModelSettingsStore store;
    @Autowired OpenAiModelProvider openAi;
    @Autowired KnowledgeDocumentRepository documents;
    @Autowired RuntimeModels models;
    @Autowired @Qualifier("outlineChatModel") ChatModel chat;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url",
                () -> "jdbc:sqlite:file:model-settings-test?mode=memory&cache=shared");
        registry.add("langchain4j.open-ai.streaming-chat-model.base-url", () -> "https://api.openai.com/v1");
        registry.add("langchain4j.open-ai.streaming-chat-model.api-key", () -> "");
    }

    @AfterAll
    static void stopProvider() {
        PROVIDER.stop(0);
    }

    @Test
    void discoversTestsAndAppliesModelsWhileKeepingExistingLibraryBindings() {
        String baseUrl = "http://127.0.0.1:" + PROVIDER.getAddress().getPort() + "/v1";
        assertThat(rest.getForObject(SETTINGS, JsonNode.class).path("chat").isNull()).isTrue();
        assertThat(rest.getForObject("/", String.class)).contains("模型设置", "/model-settings.js");
        assertThat(rest.getForEntity("/model-settings.js", String.class).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(rest.postForObject(SETTINGS + "/discover",
                Map.of("baseUrl", baseUrl + "/", "apiKey", KEY), String[].class))
                .containsExactly("chat-a", "chat-b", "embed-a", "embed-b");

        JsonNode provider = rest.postForObject(SETTINGS + "/providers",
                Map.of("name", "Local provider", "baseUrl", baseUrl, "apiKey", KEY), JsonNode.class);
        assertThat(provider.path("hasApiKey").asBoolean()).isTrue();
        assertThat(provider.toString()).doesNotContain(KEY);
        String id = provider.path("id").asText();
        assertThat(rest.postForObject(SETTINGS + "/discover",
                Map.of("providerId", id, "baseUrl", baseUrl), String[].class)).hasSize(4);
        rest.postForObject(SETTINGS + "/discover",
                Map.of("providerId", id, "baseUrl", baseUrl + "/other"), String[].class);
        assertThat(FOREIGN_AUTH.get()).isNull();

        apply("CHAT", id, "chat-a");
        assertThat(chat.chat("hello")).isEqualTo("chat-a");
        assertThat(rest.postForEntity(SETTINGS + "/apply",
                selection("CHAT", id, "missing"), JsonNode.class).getStatusCode())
                .isEqualTo(HttpStatus.BAD_GATEWAY);
        assertThat(chat.chat("hello")).isEqualTo("chat-a");
        apply("CHAT", id, "chat-b");
        assertThat(chat.chat("hello")).isEqualTo("chat-b");

        apply("EMBEDDING", id, "embed-a");
        String firstLibrary = library("First");
        var oldIndex = settings.indexForUpload(firstLibrary);
        assertThat(oldIndex.dimension()).isEqualTo(3);
        String secondLibrary = library("Second");
        apply("EMBEDDING", id, "embed-b");
        var newIndex = settings.indexForUpload(secondLibrary);
        assertThat(newIndex.collection()).isNotEqualTo(oldIndex.collection());
        assertThat(settings.indexForRead(firstLibrary)).isEqualTo(oldIndex);
        assertThat(models.embedding(oldIndex).embed("document").content().dimension()).isEqualTo(3);
        assertThat(models.embedding(newIndex).embed("document").content().dimension()).isEqualTo(4);
        assertThat(settings.indexForRead(secondLibrary)).isEqualTo(newIndex);
        assertThat(rest.getForObject(SETTINGS, String.class)).contains("chat-b", "embed-b")
                .doesNotContain(KEY, "apiKey");

        String oldLibrary = library("Legacy");
        documents.save(KnowledgeDocument.create(oldLibrary, "Old", "old.txt", "txt"));
        var previousSettings = new ModelSettings(store, openAi, documents, baseUrl, KEY,
                "chat-a", "embed-a", 3, "legacy_chunks");
        assertThat(previousSettings.indexForRead(oldLibrary).providerId()).isNull();
        previousSettings.apply(new ModelSettings.ModelInput(ModelSettings.Kind.EMBEDDING, id, "embed-a"));
        assertThat(settings.indexForRead(oldLibrary))
                .isEqualTo(new ModelSettings.LibraryIndex(id, "embed-a", 3, "legacy_chunks"));
        assertThat(settings.indexForRead(firstLibrary)).isEqualTo(oldIndex);
    }

    private String library(String name) {
        return rest.postForObject("/api/libraries", Map.of("name", name), LibraryView.class).id();
    }

    private void apply(String kind, String provider, String model) {
        var response = rest.postForEntity(SETTINGS + "/apply", selection(kind, provider, model), JsonNode.class);
        assertThat(response.getStatusCode()).describedAs("%s", response.getBody()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().path("model").asText()).isEqualTo(model);
    }

    private static Map<String, String> selection(String kind, String provider, String model) {
        return Map.of("kind", kind, "providerId", provider, "model", model);
    }

    private static HttpServer startProvider() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/v1/models", exchange -> {
                if (!("Bearer " + KEY).equals(exchange.getRequestHeaders().getFirst("Authorization"))) {
                    reply(exchange, 401, "application/json", "{}");
                    return;
                }
                reply(exchange, 200, "application/json", """
                        {"data":[{"id":"chat-a"},{"id":"chat-b"},{"id":"embed-a"},{"id":"embed-b"}]}
                        """);
            });
            server.createContext("/v1/other/models", exchange -> {
                FOREIGN_AUTH.set(exchange.getRequestHeaders().getFirst("Authorization"));
                reply(exchange, 200, "application/json", "{\"data\":[]}");
            });
            server.createContext("/v1/chat/completions", ModelSettingsApiTest::respondToChat);
            server.createContext("/v1/embeddings", ModelSettingsApiTest::respondToEmbedding);
            server.start();
            return server;
        } catch (IOException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private static void respondToChat(HttpExchange exchange) throws IOException {
        JsonNode request = JSON.readTree(exchange.getRequestBody());
        String model = request.path("model").asText();
        if (!model.equals("chat-a") && !model.equals("chat-b")) {
            reply(exchange, 404, "application/json", "{\"error\":{\"message\":\"Unknown model\"}}");
            return;
        }
        if (request.path("stream").asBoolean()) {
            reply(exchange, 200, "text/event-stream", """
                    data: {"id":"test","object":"chat.completion.chunk","created":0,"model":"%s","choices":[{"index":0,"delta":{"role":"assistant","content":"%s"},"finish_reason":null}]}

                    data: {"id":"test","object":"chat.completion.chunk","created":0,"model":"%s","choices":[{"index":0,"delta":{},"finish_reason":"stop"}]}

                    data: [DONE]

                    """.formatted(model, model, model));
        } else {
            reply(exchange, 200, "application/json", """
                    {"id":"test","object":"chat.completion","created":0,"model":"%s","choices":[{"index":0,"message":{"role":"assistant","content":"%s"},"finish_reason":"stop"}]}
                    """.formatted(model, model));
        }
    }

    private static void respondToEmbedding(HttpExchange exchange) throws IOException {
        String model = JSON.readTree(exchange.getRequestBody()).path("model").asText();
        String vector = model.equals("embed-a") ? "[1,2,3]" : "[1,2,3,4]";
        reply(exchange, 200, "application/json", """
                {"object":"list","data":[{"object":"embedding","embedding":%s,"index":0}],"model":"%s","usage":{"prompt_tokens":1,"total_tokens":1}}
                """.formatted(vector, model));
    }

    private static void reply(HttpExchange exchange, int status, String type, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", type);
        exchange.sendResponseHeaders(status, bytes.length);
        try (var output = exchange.getResponseBody()) {
            output.write(bytes);
        }
    }
}
