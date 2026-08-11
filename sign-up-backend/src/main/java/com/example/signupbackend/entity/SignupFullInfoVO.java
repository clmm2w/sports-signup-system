package com.example.signupbackend.entity;

import lombok.Data;

import java.time.LocalDate;
import java.util.List;

@Data
public class SignupFullInfoVO {
    private Long id;
    private Long eventId;
    private String eventName;
    private Long unitId;
    private String unitName;
    private String unitContact;
    private String unitContactPhone;
    private String unitArea;
    private String status;
    private boolean delegationEnabled;
    
    private List<CoachInfoVO> headCoaches;
    private List<CoachInfoVO> assistantCoaches;
    private List<CoachInfoVO> leaders;
    private List<CoachInfoVO> staff;
    
    private List<AthleteInfoVO> athletes;
    
    @Data
    public static class CoachInfoVO {
        private Long id;
        private String name;
        private String phone;
        private String idCard;
        private String role;
        private String photoUrl;
    }
    
    @Data
    public static class AthleteInfoVO {
        private Long id;
        private String name;
        private String gender;
        private LocalDate birthdate;
        private String idCard;
        private String phone;
        private String photoUrl;
        private Long participantId;
        private Integer delegationNo;
        private String delegationName;
        private String signupType;
        private String participantName;
        private String participantNumber;
        private List<ParticipantMemberInfo> members;
        private Integer projectCode;
        private String contestName;
        private String groupName;
        private String level;
        private String athleteNumber;
    }
}
