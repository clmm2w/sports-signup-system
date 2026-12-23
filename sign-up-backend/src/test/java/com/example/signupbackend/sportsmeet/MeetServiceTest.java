package com.example.signupbackend.sportsmeet;
import com.example.signupbackend.entity.*;
import com.example.signupbackend.mapper.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import java.time.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class MeetServiceTest {
    EventMapper events=mock(EventMapper.class);UnitMapper units=mock(UnitMapper.class);MeetStore store=mock(MeetStore.class);
    MeetService service=new MeetService(events,units,store);Event event;User organizer;
    @BeforeEach void setup()throws Exception{event=new Event();event.setId(1L);event.setOrganizerId(2L);event.setRegistrationMode("SPORTS_MEET");event.setSignupEnd(LocalDateTime.now(MeetService.ZONE).plusDays(1));organizer=new User();organizer.setId(2L);organizer.setRole("organizer");when(events.findByIdForUpdate(1L)).thenReturn(event);var snapshot=new MeetStore.Snapshot();snapshot.setEventId(1L);snapshot.setRevision(3);snapshot.setConfigRevision(3);snapshot.setRosterJson(new ObjectMapper().writeValueAsString(MeetRoster.university()));when(store.find(1L)).thenReturn(snapshot);}
    @Test void wrongOwnerAndLegacyEntryRejected(){var other=new User();other.setId(3L);other.setRole("organizer");assertThrows(IllegalArgumentException.class,()->service.read(1L,other));assertThrows(IllegalArgumentException.class,()->MeetService.rejectLegacy(event));event.setRegistrationMode(null);assertDoesNotThrow(()->MeetService.rejectLegacy(event));}
    @Test void staleRevisionDoesNotWrite(){assertThrows(IllegalArgumentException.class,()->service.save(1L,organizer,new MeetService.Save(2,MeetRoster.university(),"")));verify(store,never()).save(any(),anyLong(),any(),anyInt(),anyInt(),anyInt());}
    @Test void deadlineAppliesToOrganizerAndAdminMustExplain(){event.setSignupEnd(LocalDateTime.now(MeetService.ZONE).minusSeconds(1));assertThrows(IllegalArgumentException.class,()->service.save(1L,organizer,new MeetService.Save(3,MeetRoster.university(),"")));organizer.setRole("admin");assertThrows(IllegalArgumentException.class,()->service.save(1L,organizer,new MeetService.Save(3,MeetRoster.university(),"")));when(store.save(any(),anyLong(),any(),anyInt(),anyInt(),anyInt())).thenReturn(1);service.save(1L,organizer,new MeetService.Save(3,MeetRoster.university(),"修正录入"));verify(store).audit(eq(1L),eq(4L),eq(2L),eq("修正录入"),anyString());}
}
