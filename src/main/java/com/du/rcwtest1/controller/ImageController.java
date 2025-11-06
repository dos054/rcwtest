package com.du.rcwtest1.controller;

import com.du.rcwtest1.service.ImageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/api/images")
@RequiredArgsConstructor
public class ImageController {

    private final ImageService imageService;


    @GetMapping("/health")
    public ResponseEntity<String> health() {
        return ResponseEntity.ok("Image Service is running!");
    }


    // ✅ consumes 추가!
    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Map<String, String>> uploadImage(
            @RequestPart("file") MultipartFile file,  // @RequestParam → @RequestPart
            @RequestPart(value = "description", required = false) String description) {
        try {
            String uuid = imageService.processAndStore(file, description != null ? description : "");

            Map<String, String> response = new HashMap<>();
            response.put("uuid", uuid);
            response.put("status", "success");

            return ResponseEntity.ok(response);
        } catch (Exception e) {
            Map<String, String> error = new HashMap<>();
            error.put("error", e.getMessage());
            return ResponseEntity.internalServerError().body(error);
        }
    }

    @GetMapping("/search")
    public ResponseEntity<Map<String, Object>> searchImages(
            @RequestParam("query") String query,
            @RequestParam(value = "limit", defaultValue = "5") int limit) {
        try {
            List<Map<String, Object>> results = imageService.search(query, limit);

            Map<String, Object> response = new HashMap<>();
            response.put("results", results);

            return ResponseEntity.ok(response);
        } catch (Exception e) {
            Map<String, Object> error = new HashMap<>();
            error.put("error", e.getMessage());
            return ResponseEntity.internalServerError().body(error);
        }
    }

    @GetMapping("/list")
    public ResponseEntity<Map<String, Object>> listImages(
            @RequestParam(value = "limit", defaultValue = "10") int limit,
            @RequestParam(value = "offset", defaultValue = "0") int offset) {
        try {
            List<Map<String, Object>> results = imageService.listAll(limit, offset);

            Map<String, Object> response = new HashMap<>();
            response.put("total", results.size());
            response.put("images", results);

            return ResponseEntity.ok(response);
        } catch (Exception e) {
            Map<String, Object> error = new HashMap<>();
            error.put("error", e.getMessage());
            return ResponseEntity.internalServerError().body(error);
        }
    }

    @GetMapping("/{uuid}")
    public ResponseEntity<Map<String, Object>> getImageByUuid(@PathVariable String uuid) {
        try {
            log.info("Received UUID request: {}", uuid);
            Map<String, Object> result = imageService.getByUuid(uuid);

            if (result == null) {
                Map<String, Object> error = new HashMap<>();
                error.put("error", "Image not found with UUID: " + uuid);
                return ResponseEntity.status(404).body(error);
            }

            return ResponseEntity.ok(result);
        } catch (Exception e) {
            Map<String, Object> error = new HashMap<>();
            error.put("error", e.getMessage());
            log.error("Error getting image by UUID", e);
            return ResponseEntity.internalServerError().body(error);
        }
    }
}