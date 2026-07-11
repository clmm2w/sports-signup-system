package com.example.signupbackend.service;

import com.example.signupbackend.entity.Event;
import com.example.signupbackend.mapper.EventMapper;
import com.example.signupbackend.service.impl.EventServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EventServiceRegulationCleanupTest {
    @Mock
    private EventMapper eventMapper;
    @Mock
    private UserService userService;
    @Mock
    private EventRegulationStorageService storageService;

    @InjectMocks
    private EventServiceImpl eventService;

    @Test
    void deletingEventRemovesDatabaseRecordBeforeOssObject() {
        Event event = event(7L, "object-7");
        when(eventMapper.findById(7L)).thenReturn(event);

        eventService.deleteEvent(7L);

        var ordered = inOrder(eventMapper, storageService);
        ordered.verify(eventMapper).delete(7L);
        ordered.verify(storageService).deleteQuietly("object-7");
    }

    @Test
    void batchDeleteCleansEveryStoredRegulation() {
        when(eventMapper.findById(7L)).thenReturn(event(7L, "object-7"));
        when(eventMapper.findById(8L)).thenReturn(event(8L, "object-8"));

        eventService.deleteBatch(List.of(7L, 8L));

        verify(eventMapper).deleteBatch(List.of(7L, 8L));
        verify(storageService).deleteQuietly("object-7");
        verify(storageService).deleteQuietly("object-8");
    }

    private Event event(Long id, String objectKey) {
        Event event = new Event();
        event.setId(id);
        event.setRegulationObjectKey(objectKey);
        return event;
    }
}
