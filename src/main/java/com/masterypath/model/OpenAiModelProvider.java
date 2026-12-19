package com.masterypath.model;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.http.client.spring.restclient.SpringRestClientBuilder;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.chat.response.StreamingChatResponseHandler;
import dev.langchain4j.model.openai.OpenAiChatModel;
import dev.langchain4j.model.openai.OpenAiEmbeddingModel;
import dev.langchain4j.model.openai.OpenAiStreamingChatModel;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.http.client.ClientHttpRequestFactorySettings;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Component
@RequiredArgsConstructor
class OpenAiModelProvider {

    record Target(String baseUrl, String apiKey, String model, boolean legacy) {
    }

    private static final Duration CHECK_TIMEOUT = Duration.ofSeconds(15);
    private static final int MAX_DIRECTORY_BYTES = 2 * 1024 * 1024;
    private final ObjectMapper objectMapper;

    List<String> discover(String baseUrl, String apiKey) {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) URI.create(baseUrl + "/models").toURL().openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(5000);
            connection.setReadTimeout((int) CHECK_TIMEOUT.toMillis());
            connection.setRequestProperty("Accept", "application/json");
            if (!apiKey.isEmpty()) {
                connection.setRequestProperty("Authorization", "Bearer " + apiKey);
            }
            int status = connection.getResponseCode();
            if (status == 401 || status == 403) {
                throw unavailable("模型列表认证失败，请检查 API Key。");
            }
            if (status != 200) {
                throw unavailable("模型列表请求返回 HTTP " + status + "，可以手动输入模型 ID。");
            }
            try (InputStream body = connection.getInputStream()) {
                byte[] json = body.readNBytes(MAX_DIRECTORY_BYTES + 1);
                if (json.length > MAX_DIRECTORY_BYTES) {
                    throw unavailable("模型列表过大，请手动输入模型 ID。");
                }
                JsonNode root = objectMapper.readTree(json);
                JsonNode data = root == null ? null : root.get("data");
                if (data == null || !data.isArray()) {
                    throw unavailable("模型列表格式不兼容，请手动输入模型 ID。");
                }
                List<String> models = new ArrayList<>();
                for (JsonNode entry : data) {
                    JsonNode id = entry.path("id");
                    if (id.isTextual() && !id.asText().isBlank()) {
                        models.add(id.asText());
                    }
                }
                return models.stream().distinct().sorted().toList();
            }
        } catch (IOException e) {
            throw unavailable("无法读取模型列表，请检查 Base URL 或手动输入模型 ID。");
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    Integer test(ModelSettings.Kind kind, Target target) {
        try {
            if (kind == ModelSettings.Kind.EMBEDDING) {
                int dimension = embedding(target).timeout(CHECK_TIMEOUT).maxRetries(0).build()
                        .embed("MasteryPath embedding test").content().dimension();
                if (dimension < 1) {
                    throw unavailable("Embedding 返回了空向量。");
                }
                return dimension;
            }

            String prompt = "Reply with OK.";
            String reply = chat(target).timeout(CHECK_TIMEOUT).maxRetries(0).build().chat(prompt);
            if (reply == null || reply.isBlank()) {
                throw unavailable("对话模型返回了空内容。");
            }
            CompletableFuture<ChatResponse> stream = new CompletableFuture<>();
            ChatRequest request = ChatRequest.builder()
                    .messages(UserMessage.from("Reply with OK without calling any tool."))
                    .toolSpecifications(ToolSpecification.builder().name("test_connection")
                            .description("A placeholder tool for testing model compatibility.").build())
                    .build();
            streaming(target).timeout(CHECK_TIMEOUT).build().chat(request,
                    new StreamingChatResponseHandler() {
                        @Override public void onCompleteResponse(ChatResponse response) {
                            stream.complete(response);
                        }

                        @Override public void onError(Throwable error) {
                            stream.completeExceptionally(error);
                        }
                    });
            ChatResponse response = stream.get(CHECK_TIMEOUT.toSeconds(), TimeUnit.SECONDS);
            if (response == null || response.aiMessage().text() == null
                    || response.aiMessage().text().isBlank()) {
                throw unavailable("对话模型的流式响应为空。");
            }
            return null;
        } catch (ResponseStatusException e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw unavailable("模型测试已中断。");
        } catch (ExecutionException | TimeoutException | RuntimeException e) {
            throw unavailable(kind == ModelSettings.Kind.CHAT
                    ? "对话调用失败，请检查 API Key、模型 ID，以及模型是否支持流式输出和工具调用。"
                    : "Embedding 调用失败，请检查 API Key、模型 ID 和服务商支持。");
        }
    }

    OpenAiChatModel.OpenAiChatModelBuilder chat(Target target) {
        var builder = OpenAiChatModel.builder().httpClientBuilder(http()).baseUrl(target.baseUrl())
                .apiKey(key(target)).modelName(target.model());
        return target.legacy() ? builder.temperature(0.2) : builder;
    }

    OpenAiStreamingChatModel.OpenAiStreamingChatModelBuilder streaming(Target target) {
        var builder = OpenAiStreamingChatModel.builder().httpClientBuilder(http()).baseUrl(target.baseUrl())
                .apiKey(key(target)).modelName(target.model());
        return target.legacy() ? builder.temperature(0.4) : builder;
    }

    OpenAiEmbeddingModel.OpenAiEmbeddingModelBuilder embedding(Target target) {
        return OpenAiEmbeddingModel.builder().httpClientBuilder(http()).baseUrl(target.baseUrl())
                .apiKey(key(target)).modelName(target.model());
    }

    private static SpringRestClientBuilder http() {
        return new SpringRestClientBuilder().clientHttpRequestFactorySettings(
                ClientHttpRequestFactorySettings.defaults()
                        .withRedirects(ClientHttpRequestFactorySettings.Redirects.DONT_FOLLOW));
    }

    private static String key(Target target) {
        return target.apiKey().isEmpty() ? "none" : target.apiKey();
    }

    private static ResponseStatusException unavailable(String message) {
        return new ResponseStatusException(HttpStatus.BAD_GATEWAY, message);
    }
}
