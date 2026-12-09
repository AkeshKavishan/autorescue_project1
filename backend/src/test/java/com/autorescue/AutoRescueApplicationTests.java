package com.autorescue;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import com.autorescue.support.PostgisTestcontainersConfiguration;

/**
 * Smoke test: starts the whole Spring application in memory and passes
 * if it starts without errors. It uses a temporary PostGIS database (never the local one).
 */
@SpringBootTest
@Import(PostgisTestcontainersConfiguration.class)
class AutoRescueApplicationTests {

	@Test
	void contextLoads() {
	}

}
