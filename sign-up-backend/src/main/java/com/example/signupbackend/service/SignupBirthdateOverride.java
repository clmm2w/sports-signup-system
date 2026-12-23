package com.example.signupbackend.service;

import com.example.signupbackend.entity.Athlete;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.Map;
import java.util.Objects;

@Component
@ConfigurationProperties(prefix = "app.signup.birthdate-override")
@Getter
@Setter
public class SignupBirthdateOverride {
    private Long eventId;
    private Map<Long, AthleteBirthdate> athletes = Map.of();

    public record AthleteBirthdate(Long unitId, LocalDate birthdate) {
    }

    public LocalDate find(Long eventId, Athlete athlete) {
        return eventId != null && eventId.equals(this.eventId)
                ? findForAthlete(athlete) : null;
    }

    public LocalDate findForAthlete(Athlete athlete) {
        if (eventId == null || athlete.getId() == null) return null;
        AthleteBirthdate entry = athletes.get(athlete.getId());
        return entry != null && entry.unitId() != null && Objects.equals(entry.unitId(), athlete.getUnitId())
                ? entry.birthdate() : null;
    }

    public LocalDate resolve(Long eventId, Athlete athlete) {
        LocalDate overriddenBirthdate = find(eventId, athlete);
        return overriddenBirthdate != null ? overriddenBirthdate : athlete.getBirthdate();
    }
}
