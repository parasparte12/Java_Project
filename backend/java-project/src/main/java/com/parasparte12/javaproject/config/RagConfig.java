package com.parasparte12.javaproject.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import com.parasparte12.javaproject.services.ai.RagProperties;

/** Makes the {@code app.rag.*} settings available as a {@link RagProperties} bean. */
@Configuration
@EnableConfigurationProperties(RagProperties.class)
public class RagConfig {
}
