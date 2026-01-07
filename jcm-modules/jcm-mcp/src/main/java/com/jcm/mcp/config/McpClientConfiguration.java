package com.jcm.mcp.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.web.client.RestTemplate;

@Configuration
@EnableConfigurationProperties({DeepSeekProperties.class, McpProperties.class})
public class McpClientConfiguration {
    @Bean
    RestTemplate restTemplate() {
        return new RestTemplate();
    }
}
