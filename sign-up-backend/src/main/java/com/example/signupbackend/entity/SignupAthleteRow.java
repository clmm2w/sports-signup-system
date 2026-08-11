package com.example.signupbackend.entity;

import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
public class SignupAthleteRow extends Athlete {
    private Long signupId;
}
