package com.autorescue;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Start button of the AutoRescue backend: one process that serves the REST API,
 * the admin website and the scheduled jobs (architecture ADR-01).
 *
 * Because this class sits in the root package com.autorescue, Spring scans every
 * module below it (com.autorescue.auth, com.autorescue.provider, ...).
 */
@SpringBootApplication
public class AutoRescueApplication {

	public static void main(String[] args) {
		SpringApplication.run(AutoRescueApplication.class, args);
	}

}
