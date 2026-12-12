package com.incidentcopilot.config;

import com.incidentcopilot.rag.Bm25Index;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RagConfig {

    @Bean
    public Bm25Index bm25Index() {
        return new Bm25Index();
    }
}
