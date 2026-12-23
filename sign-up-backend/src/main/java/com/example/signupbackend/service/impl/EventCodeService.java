package com.example.signupbackend.service.impl;

import com.example.signupbackend.service.EventService;
import java.util.LinkedHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import org.springframework.stereotype.Service;

@Service
public class EventCodeService {
    private final EventService events;
    private final WechatClient wechat;
    private final LinkedHashMap<Long, byte[]> codes = new LinkedHashMap<>(64, 0.75f, true);
    private final ReentrantLock generation = new ReentrantLock();
    private long windowStart = System.nanoTime();
    private int requests;

    public EventCodeService(EventService events, WechatClient wechat) {
        this.events = events;
        this.wechat = wechat;
    }

    // Check visibility even on cache hits. Only cache successful WeChat responses.
    public byte[] get(long id) {
        var event = events.findById(id);
        if (event == null || !"approved".equals(event.getAuditStatus())) return null;
        synchronized (codes) {
            byte[] hit = codes.get(id);
            if (hit != null) return hit;
        }
        if (!generation.tryLock()) throw new Busy();
        try {
            synchronized (codes) {
                byte[] hit = codes.get(id);
                if (hit != null) return hit;
            }
            long now = System.nanoTime();
            if (now - windowStart >= TimeUnit.MINUTES.toNanos(1)) {
                requests = 0;
                windowStart = now;
            }
            if (++requests > 30) throw new Busy();
            byte[] image = wechat.eventCode(id);
            synchronized (codes) {
                if (codes.size() >= 256) codes.remove(codes.keySet().iterator().next());
                codes.put(id, image);
            }
            return image;
        } finally {
            generation.unlock();
        }
    }

    public static final class Busy extends RuntimeException {}
}
