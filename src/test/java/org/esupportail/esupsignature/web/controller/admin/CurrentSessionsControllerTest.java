package org.esupportail.esupsignature.web.controller.admin;

import org.esupportail.esupsignature.dto.page.admin.HttpSessionViewDto;
import org.esupportail.esupsignature.repository.custom.SessionRepositoryCustom;
import org.esupportail.esupsignature.service.security.SessionTrackingFilter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.session.Session;
import org.springframework.jdbc.core.JdbcOperations;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.session.jdbc.JdbcIndexedSessionRepository;
import org.springframework.ui.ExtendedModelMap;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.spy;

class CurrentSessionsControllerTest {
    private final JdbcIndexedSessionRepository sessionRepository = mock(JdbcIndexedSessionRepository.class);
    private final SessionRepositoryCustom sessionRepositoryCustom = mock(SessionRepositoryCustom.class);
    private final CurrentSessionsController controller = new CurrentSessionsController(mock(SessionRegistry.class),
            new SessionTrackingFilter(), sessionRepository, sessionRepositoryCustom);
    private Session anonymous;
    private Session identified;
    private Session other;

    @BeforeEach
    void sessions() {
        Instant now = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MILLIS);
        JdbcIndexedSessionRepository factory = new JdbcIndexedSessionRepository(mock(JdbcOperations.class), mock(TransactionOperations.class));
        anonymous = spy(factory.createSession());
        doReturn(now.minusSeconds(120)).when(anonymous).getCreationTime();
        anonymous.setLastAccessedTime(anonymous.getCreationTime());
        anonymous.setMaxInactiveInterval(Duration.ofMinutes(30));
        identified = spy(factory.createSession());
        doReturn(now.minusSeconds(300)).when(identified).getCreationTime();
        identified.setLastAccessedTime(now.minusSeconds(10));
        identified.setAttribute("userEppn", "user@example.org");
        other = factory.createSession();
        other.setAttribute("userEppn", "user@example.org");
        other.setMaxInactiveInterval(Duration.ofSeconds(-1));
        when(sessionRepositoryCustom.findAllSessionIds()).thenReturn(List.of("anonymous", "identified", "other", "deleted"));
        doReturn(anonymous).when(sessionRepository).findById("anonymous");
        doReturn(identified).when(sessionRepository).findById("identified");
        doReturn(other).when(sessionRepository).findById("other");
    }

    @Test
    void countsRemainGlobalAndFiltersCombine() {
        ExtendedModelMap model = new ExtendedModelMap();
        assertThat(controller.getCurrentSessions(model, "anonymous", "single")).isEqualTo("admin/currentsessions");
        assertThat(model.get("totalCount")).isEqualTo(3);
        assertThat(model.get("identifiedCount")).isEqualTo(2L);
        assertThat(model.get("anonymousCount")).isEqualTo(1L);
        assertThat(model.get("userCount")).isEqualTo(1L);
        assertThat(model.get("singleAccessCount")).isEqualTo(1L);
        assertThat((List<?>) model.get("httpSessionsAlive")).hasSize(2);
        assertThat(sessions(model)).extracting(HttpSessionViewDto::getSessionId).containsExactly(anonymous.getId());
        assertThat(sessions(model).getFirst().getExpiresAt().toInstant())
                .isEqualTo(anonymous.getLastAccessedTime().plus(Duration.ofMinutes(30)));
        assertThat(sessions(model).getFirst().isSingleAccess()).isTrue();

        controller.getCurrentSessions(model, "anonymous", "recent");
        assertThat(sessions(model)).isEmpty();
        controller.getCurrentSessions(model, "identified", "idle");
        assertThat(sessions(model)).isEmpty();
        controller.getCurrentSessions(model, "all", "recent");
        assertThat(sessions(model)).extracting(HttpSessionViewDto::getSessionId).containsExactlyInAnyOrder(identified.getId(), other.getId());
        assertThat(sessions(model).stream().filter(s -> s.getSessionId().equals(other.getId())).findFirst().orElseThrow().getExpiresAt()).isNull();
    }

    @SuppressWarnings("unchecked")
    private List<HttpSessionViewDto> sessions(ExtendedModelMap model) {
        return (List<HttpSessionViewDto>) model.get("httpSessions");
    }
}
