package com.parasparte12.javaproject;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * Starts the whole application. It needs a running Postgres, Ollama and the variables from .env,
 * so it only runs when REPOLENS_IT=true is set. A plain "mvnw test" skips it.
 */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "REPOLENS_IT", matches = "true")
class JavaProjectApplicationTests {

	@Test
	void contextLoads() {
	}

}
