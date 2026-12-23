package com.example.signupbackend.entity;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class UserJsonTest {
    private static final String INPUT = "{\"username\":\"athlete\",\"password\":\"private-credential\"}";

    @Test
    void jackson2AcceptsPasswordInputAndNeverReturnsIt() throws Exception {
        var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        User user = mapper.readValue(INPUT, User.class);
        assertEquals("private-credential", user.getPassword());
        var output = mapper.readTree(mapper.writeValueAsString(user));
        assertEquals("athlete", output.get("username").asText());
        assertFalse(output.has("password"));
    }

    @Test
    void jackson3AcceptsPasswordInputAndNeverReturnsIt() {
        var mapper = new tools.jackson.databind.ObjectMapper();
        User user = mapper.readValue(INPUT, User.class);
        assertEquals("private-credential", user.getPassword());
        var output = mapper.readTree(mapper.writeValueAsString(user));
        assertEquals("athlete", output.get("username").asText());
        assertFalse(output.has("password"));
    }
}
