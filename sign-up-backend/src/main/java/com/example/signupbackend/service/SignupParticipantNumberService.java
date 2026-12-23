package com.example.signupbackend.service;

import com.zaxxer.hikari.HikariDataSource;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class SignupParticipantNumberService {
    private final HikariDataSource numberDataSource;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;

    public SignupParticipantNumberService(
            @Value("${spring.datasource.url}") String url,
            @Value("${spring.datasource.username}") String username,
            @Value("${spring.datasource.password:}") String password) {
        // A separate, small pool avoids pool starvation when every registration
        // connection is occupied and needs a short independent number allocation.
        numberDataSource = new HikariDataSource();
        numberDataSource.setJdbcUrl(url);
        numberDataSource.setUsername(username);
        numberDataSource.setPassword(password);
        numberDataSource.setMaximumPoolSize(2);
        numberDataSource.setMinimumIdle(0);
        numberDataSource.setPoolName("signup-numbers");
        jdbc = new JdbcTemplate(numberDataSource);
        transaction = new TransactionTemplate(new DataSourceTransactionManager(numberDataSource));
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    // Commit the counter immediately instead of holding its event-wide lock during signup.
    // Failed signups may leave gaps, but numbers are never reissued after rollback.
    public String nextNumber(Long eventId) {
        if (eventId == null) {
            throw new IllegalArgumentException("赛事不能为空");
        }
        Long number = transaction.execute(status -> {
            jdbc.update("INSERT INTO signup_participant_sequence (event_id, last_number) "
                    + "VALUES (?, LAST_INSERT_ID(1)) "
                    + "ON DUPLICATE KEY UPDATE last_number = LAST_INSERT_ID(last_number + 1)", eventId);
            return jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        });
        return String.format(java.util.Locale.ROOT, "%03d", number);
    }

    @PreDestroy
    public void close() {
        numberDataSource.close();
    }
}
