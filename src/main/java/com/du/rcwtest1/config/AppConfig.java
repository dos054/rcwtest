package com.du.rcwtest1.config;

import io.weaviate.client.WeaviateClient;
import io.weaviate.client.Config;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AppConfig {

    @Bean
    public WeaviateClient weaviateClient() {
        // Weaviate 1.30.20에 맞는 Client 4.8.3 방식
        Config config = new Config("http", "localhost:8080");
        return new WeaviateClient(config);
    }
}