package com.mindshelf;

import com.mindshelf.support.MockAiServices;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

// Verifies that the application context starts with test dependencies.
@SpringBootTest
@ActiveProfiles("test")
@MockAiServices
class MindShelfApplicationTests {

	// Verifies that the required application beans initialize successfully.
	@Test
	void contextLoads() {
	}
}