package com.example.signupbackend.service;

import com.example.signupbackend.entity.Signup;
import com.example.signupbackend.mapper.SignupMapper;
import com.example.signupbackend.service.impl.SignupServiceImpl;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.scripting.xmltags.XMLLanguageDriver;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SignupScopedPageTest {
    @Test void pageAndTotalUseTheSameOrganizerScope() {
        SignupMapper mapper = mock(SignupMapper.class);
        SignupServiceImpl service = new SignupServiceImpl();
        ReflectionTestUtils.setField(service, "signupMapper", mapper);
        Signup row = new Signup(); row.setId(1L);
        when(mapper.findScopedPage(10L, null, "pending", 7L, 10, 10)).thenReturn(List.of(row));
        when(mapper.countScoped(10L, null, "pending", 7L)).thenReturn(12);
        Map<String, Object> result = service.findScopedPage(10L, null, "pending", 2, 10, 7L);
        assertEquals(List.of(row), result.get("list"));
        assertEquals(12, result.get("total"));
        assertEquals(2, result.get("pages"));
        verify(mapper).countScoped(10L, null, "pending", 7L);
    }

    @Test void invalidOrOverflowingPaginationDoesNotQueryDatabase() {
        SignupMapper mapper = mock(SignupMapper.class);
        SignupServiceImpl service = new SignupServiceImpl();
        ReflectionTestUtils.setField(service, "signupMapper", mapper);
        assertThrows(IllegalArgumentException.class, () -> service.findScopedPage(null, null, null, 0, 10, null));
        assertThrows(IllegalArgumentException.class, () -> service.findScopedPage(null, null, null, Integer.MAX_VALUE, 100, null));
        verifyNoInteractions(mapper);
    }

    @Test void mapperBindsRoleScopeForBothRowsAndCount() throws Exception {
        Map<String, Object> parameters = Map.of("eventId", 10L, "unitId", 20L, "status", "pending",
                "organizerId", 7L, "offset", 0, "limit", 10);
        for (String name : List.of("findScopedPage", "countScoped")) {
            var method = java.util.Arrays.stream(SignupMapper.class.getMethods()).filter(m -> m.getName().equals(name)).findFirst().orElseThrow();
            String script = String.join(" ", method.getAnnotation(Select.class).value());
            BoundSql bound = new XMLLanguageDriver().createSqlSource(new Configuration(), script, Map.class).getBoundSql(parameters);
            String sql = bound.getSql();
            assertTrue(sql.contains("s.unit_id = ?"));
            assertTrue(sql.contains("e.organizer_id = ? OR e.creator_id = ?"));
            assertFalse(sql.contains("IS NULL"));
            assertEquals(2, bound.getParameterMappings().stream().filter(m -> m.getProperty().equals("organizerId")).count());
        }
    }
}
