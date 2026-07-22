package com.example.signupbackend;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class SignUpBackendApplication {

    public static void main(String[] args) {
        SpringApplication.run(SignUpBackendApplication.class, args);
    }

}
