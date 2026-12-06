package com.lab.backend.hello;

import java.time.OffsetDateTime;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class HelloController {

    public record HelloResponse(String message, OffsetDateTime time) {}

    @GetMapping("/hello")
    public HelloResponse hello(@RequestParam(defaultValue = "world") String name) {
        return new HelloResponse("Hello, " + name + "!", OffsetDateTime.now());
    }
}
