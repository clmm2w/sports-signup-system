package com.example.signupbackend;

import com.example.signupbackend.controller.UserController;
import com.example.signupbackend.service.BadgeExportTaskService;
import com.example.signupbackend.service.SignupParticipantNumberService;
import com.example.signupbackend.service.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import javax.sql.DataSource;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.mockingDetails;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/** A wiring smoke test: all database and startup/scheduled work stays inside mocks. */
@SpringBootTest(properties = {
        "spring.config.import=",
        "spring.flyway.enabled=false",
        "spring.sql.init.mode=never",
        "spring.datasource.url=jdbc:mysql://127.0.0.1:1/unused_context_test",
        "spring.datasource.username=unused",
        "spring.datasource.password=",
        "app.jwt.secret=AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=",
        "app.ai.api-key=",
        "aliyun.oss.access-key-id=",
        "aliyun.oss.access-key-secret=",
        "aliyun.sms.access-key-id=",
        "aliyun.sms.access-key-secret="
})
class SignUpBackendApplicationTests {

    @Autowired
    private org.springframework.context.ApplicationContext applicationContext;

    @Test
    void unfinishedBuilderIsDisabledWithoutDisablingExistingAssistant() {
        org.junit.jupiter.api.Assertions.assertFalse(applicationContext.containsBean("eventBuilderController"));
        org.junit.jupiter.api.Assertions.assertFalse(applicationContext.containsBean("agentBuilderController"));
        assertTrue(applicationContext.containsBean("aiAssistantController"));
    }

    @MockitoBean
    private DataSource dataSource;

    // This service owns a second, independent connection pool.
    @MockitoBean
    private SignupParticipantNumberService participantNumbers;

    // ApplicationReadyEvent must never recover or dispatch real export jobs in this test.
    @MockitoBean
    private BadgeExportTaskService badgeExportTasks;

    // Prevent every @Scheduled method from running, including cleanup of stored files.
    @MockitoBean(name = "taskScheduler")
    private TaskScheduler taskScheduler;

    @Autowired
    private UserController userController;

    @Autowired
    private UserService userService;

    @Test
    void contextLoadsWithoutOpeningDatabaseConnections() throws Exception {
        assertNotNull(userController);
        assertNotNull(userService);
        assertTrue(mockingDetails(dataSource).isMock());
        assertTrue(mockingDetails(participantNumbers).isMock());
        assertTrue(mockingDetails(badgeExportTasks).isMock());
        // Boot may inspect unwrap/isWrapperFor; opening either kind of connection is forbidden.
        verify(dataSource, never()).getConnection();
        verify(dataSource, never()).getConnection(any(), any());
        verifyNoInteractions(participantNumbers);
    }

}
