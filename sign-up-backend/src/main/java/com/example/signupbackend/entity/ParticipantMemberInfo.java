package com.example.signupbackend.entity;

import lombok.Data;
import java.time.LocalDate;

@Data
public class ParticipantMemberInfo {
    private Long athleteId;
    private String name;
    private String gender;
    private LocalDate birthdate;
    private String idCard;
    private String phone;
    private String photoUrl;
    private Integer memberOrder;
}
