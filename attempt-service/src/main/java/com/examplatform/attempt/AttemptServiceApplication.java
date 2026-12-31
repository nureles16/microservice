package com.examplatform.attempt;

import java.time.Clock;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class AttemptServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(AttemptServiceApplication.class, args);
    }

    /** A Clock bean lets the tests move time forward. */
    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
