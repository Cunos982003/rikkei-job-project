package com.example.ai_career_service;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class AICareerServiceApplication {

	public static void main(String[] args) {
		SpringApplication.run(AICareerServiceApplication.class, args);
	}

}
