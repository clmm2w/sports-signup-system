package com.example.signupbackend.controller;

import com.example.signupbackend.service.impl.EventCodeService;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class EventCodeController {
    private final EventCodeService codes;

    public EventCodeController(EventCodeService codes) {
        this.codes = codes;
    }

    @GetMapping("/event/{id}/miniprogram-code")
    public ResponseEntity<byte[]> get(@PathVariable("id") long id) {
        try {
            byte[] image = codes.get(id);
            if (image == null) return ResponseEntity.notFound().build();
            return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                    .contentType(image[0] == (byte) 0xff ? MediaType.IMAGE_JPEG : MediaType.IMAGE_PNG)
                    .body(image);
        } catch (EventCodeService.Busy busy) {
            return ResponseEntity.status(429).header("Retry-After", "5").build();
        } catch (IllegalArgumentException unavailable) {
            return ResponseEntity.status(503).build();
        }
    }
}
