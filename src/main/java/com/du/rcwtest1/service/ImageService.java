package com.du.rcwtest1.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.weaviate.client.WeaviateClient;
import io.weaviate.client.base.Result;
import io.weaviate.client.v1.data.model.WeaviateObject;
import io.weaviate.client.v1.graphql.model.GraphQLResponse;
import io.weaviate.client.v1.graphql.query.fields.Field;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.exec.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class ImageService {

    private final WeaviateClient weaviateClient;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Value("${app.python.script-path}")
    private String scriptPath;

    // 1. 배경 제거
    public Path removeBackground(MultipartFile file) throws Exception {
        Path tempInput = Files.createTempFile("input_", ".png");
        Path tempOutput = Files.createTempFile("output_", ".png");

        file.transferTo(tempInput.toFile());

        String command = String.format("python \"%s/remove_bg.py\" \"%s\" \"%s\"",
                scriptPath, tempInput, tempOutput);

        log.info("Executing command: {}", command);
        executeCommand(command);

        return tempOutput;
    }

    // 2. 이미지 임베딩
    public List<Float> encodeImage(Path imagePath) throws Exception {
        String command = String.format("python \"%s/clip_encode.py\" image \"%s\"",
                scriptPath, imagePath);

        log.info("Executing command: {}", command);
        String output = executeCommand(command);
        return objectMapper.readValue(output, objectMapper.getTypeFactory()
                .constructCollectionType(List.class, Float.class));
    }

    // 3. 텍스트 임베딩
    public List<Float> encodeText(String text) throws Exception {
        String command = String.format("python \"%s/clip_encode.py\" text \"%s\"",
                scriptPath, text);

        log.info("Executing command: {}", command);
        String output = executeCommand(command);
        return objectMapper.readValue(output, objectMapper.getTypeFactory()
                .constructCollectionType(List.class, Float.class));
    }

    // 4. Weaviate에 저장
    public String saveToWeaviate(String filename, String description, List<Float> vector) {
        Map<String, Object> properties = new HashMap<>();
        properties.put("filename", filename);
        properties.put("description", description);

        Result<WeaviateObject> result = weaviateClient.data().creator()
                .withClassName("Images")
                .withProperties(properties)
                .withVector(vector.toArray(new Float[0]))
                .run();

        return result.getResult().getId();
    }

    // 5. 통합 프로세스
    public String processAndStore(MultipartFile file, String description) throws Exception {
        log.info("Starting image processing for file: {}", file.getOriginalFilename());

        // 배경 제거
        Path processedImage = removeBackground(file);
        log.info("Background removed successfully");

        // 임베딩
        List<Float> vector = encodeImage(processedImage);
        log.info("Image encoded successfully, vector size: {}", vector.size());

        // 저장
        String uuid = saveToWeaviate(file.getOriginalFilename(), description, vector);
        log.info("Saved to Weaviate with UUID: {}", uuid);

        // 임시 파일 삭제
        Files.deleteIfExists(processedImage);

        return uuid;
    }

    // 6. 검색 - ✅ 이 부분을 완전히 구현!
    public List<Map<String, Object>> search(String query, int limit) throws Exception {
        log.info("Searching for: {}", query);

        // 1. 텍스트를 벡터로 변환
        List<Float> queryVector = encodeText(query);
        log.info("Query vector generated, size: {}", queryVector.size());

        // 2. Weaviate에서 유사 벡터 검색
        Float[] vectorArray = queryVector.toArray(new Float[0]);

        Result<GraphQLResponse> result = weaviateClient.graphQL().get()
                .withClassName("Images")
                .withFields(
                        Field.builder().name("filename").build(),
                        Field.builder().name("description").build(),
                        Field.builder().name("_additional { id distance }").build()
                )
                .withNearVector(weaviateClient.graphQL().arguments().nearVectorArgBuilder()
                        .vector(vectorArray)
                        .build())
                .withLimit(limit)
                .run();

        // 3. 결과 파싱
        List<Map<String, Object>> results = new ArrayList<>();

        if (result.hasErrors()) {
            log.error("Weaviate search error: {}", result.getError());
            return results;
        }

        GraphQLResponse response = result.getResult();
        Map<String, Object> data = (Map<String, Object>) response.getData();

        if (data != null && data.containsKey("Get")) {
            Map<String, Object> get = (Map<String, Object>) data.get("Get");
            if (get != null && get.containsKey("Images")) {
                List<Map<String, Object>> images = (List<Map<String, Object>>) get.get("Images");

                for (Map<String, Object> image : images) {
                    Map<String, Object> resultItem = new HashMap<>();
                    resultItem.put("filename", image.get("filename"));
                    resultItem.put("description", image.get("description"));

                    // _additional 정보 추출
                    if (image.containsKey("_additional")) {
                        Map<String, Object> additional = (Map<String, Object>) image.get("_additional");
                        resultItem.put("uuid", additional.get("id"));
                        resultItem.put("distance", additional.get("distance"));
                    }

                    results.add(resultItem);
                }
            }
        }

        log.info("Found {} results", results.size());
        return results;
    }

    // 7. 전체 목록 조회
    public List<Map<String, Object>> listAll(int limit, int offset) {
        log.info("Listing all images with limit: {}, offset: {}", limit, offset);

        Result<GraphQLResponse> result = weaviateClient.graphQL().get()
                .withClassName("Images")
                .withFields(
                        Field.builder().name("filename").build(),
                        Field.builder().name("description").build(),
                        Field.builder().name("_additional { id vector }").build()
                )
                .withLimit(limit)
                .withOffset(offset)
                .run();

        List<Map<String, Object>> results = new ArrayList<>();

        if (result.hasErrors()) {
            log.error("Weaviate list error: {}", result.getError());
            return results;
        }

        GraphQLResponse response = result.getResult();
        Map<String, Object> data = (Map<String, Object>) response.getData();

        if (data != null && data.containsKey("Get")) {
            Map<String, Object> get = (Map<String, Object>) data.get("Get");
            if (get != null && get.containsKey("Images")) {
                List<Map<String, Object>> images = (List<Map<String, Object>>) get.get("Images");

                for (Map<String, Object> image : images) {
                    Map<String, Object> resultItem = new HashMap<>();
                    resultItem.put("filename", image.get("filename"));
                    resultItem.put("description", image.get("description"));

                    if (image.containsKey("_additional")) {
                        Map<String, Object> additional = (Map<String, Object>) image.get("_additional");
                        resultItem.put("uuid", additional.get("id"));
                        resultItem.put("vector", additional.get("vector"));
                    }

                    results.add(resultItem);
                }
            }
        }

        log.info("Found {} total images", results.size());
        return results;
    }

    // 8. UUID로 특정 이미지 조회
    public Map<String, Object> getByUuid(String uuid) {
        log.info("Getting image by UUID: {}", uuid);

        // GraphQL 쿼리로 직접 조회 (벡터 포함)
        String query = String.format(
            "{ Get { Images(where: { path: [\"id\"], operator: Equal, valueText: \"%s\" }) { filename description _additional { id vector } } } }",
            uuid
        );

        Result<GraphQLResponse> result = weaviateClient.graphQL().raw()
                .withQuery(query)
                .run();

        if (result.hasErrors()) {
            log.error("Weaviate get error: {}", result.getError());
            return null;
        }

        GraphQLResponse response = result.getResult();
        Map<String, Object> data = (Map<String, Object>) response.getData();

        if (data != null && data.containsKey("Get")) {
            Map<String, Object> get = (Map<String, Object>) data.get("Get");
            if (get != null && get.containsKey("Images")) {
                List<Map<String, Object>> images = (List<Map<String, Object>>) get.get("Images");
                if (!images.isEmpty()) {
                    Map<String, Object> image = images.get(0);
                    Map<String, Object> resultItem = new HashMap<>();
                    resultItem.put("filename", image.get("filename"));
                    resultItem.put("description", image.get("description"));

                    if (image.containsKey("_additional")) {
                        Map<String, Object> additional = (Map<String, Object>) image.get("_additional");
                        resultItem.put("uuid", additional.get("id"));
                        resultItem.put("vector", additional.get("vector"));
                    }

                    return resultItem;
                }
            }
        }

        return null;
    }

    // Python 명령어 실행 헬퍼
    private String executeCommand(String command) throws Exception {
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        ByteArrayOutputStream errorStream = new ByteArrayOutputStream();

        CommandLine cmdLine = CommandLine.parse(command);
        DefaultExecutor executor = new DefaultExecutor();

        // 타임아웃 설정 (5분)
        ExecuteWatchdog watchdog = new ExecuteWatchdog(300000);
        executor.setWatchdog(watchdog);

        PumpStreamHandler streamHandler = new PumpStreamHandler(outputStream, errorStream);
        executor.setStreamHandler(streamHandler);

        try {
            log.info("Executing: {}", command);
            int exitValue = executor.execute(cmdLine);

            if (exitValue != 0) {
                String error = errorStream.toString();
                log.error("Command failed with exit code {}: {}", exitValue, error);
                throw new RuntimeException("Command execution failed: " + error);
            }

            String output = outputStream.toString().trim();
            log.info("Command output length: {}", output.length());
            return output;
        } catch (Exception e) {
            String error = errorStream.toString();
            log.error("Error executing command: {}", error, e);

            if (watchdog.killedProcess()) {
                throw new RuntimeException("Command timed out after 5 minutes");
            }

            throw new RuntimeException("Process exited with error: " + e.getMessage() + "\nDetails: " + error, e);
        }
    }
}