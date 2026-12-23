package com.example.signupbackend.sportsmeet;

import org.boyue.exchange.MeetExchange;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MeetExchangeFactoryTest {
    @Test void payloadKeepsSourceAndVersionAndMatchesFileContents() throws Exception {
        var view = MeetReviewExportTest.fixture();
        var payload = MeetExchangeFactory.fromApprovedView(view);
        assertEquals("source", payload.sourceId());
        assertEquals(8, payload.revision());
        assertEquals(List.of("a", "b", "c", "d", "f"), payload.students().stream().map(MeetExchange.Student::id).toList());
        assertEquals("000123", payload.students().get(0).studentNo());
        assertEquals(List.of("a", "b", "c", "d"), payload.relays().get(0).members());
        var file = MeetExchange.read(new ByteArrayInputStream(payload.write(List.of("10", "20"))));
        assertEquals(payload, file);
    }
}
