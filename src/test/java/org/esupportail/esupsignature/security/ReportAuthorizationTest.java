package org.esupportail.esupsignature.security;

import org.esupportail.esupsignature.entity.Report;
import org.esupportail.esupsignature.entity.enums.ReportStatus;
import org.esupportail.esupsignature.repository.ReportRepository;
import org.esupportail.esupsignature.service.ReportService;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ReportAuthorizationTest {

    private final ReportRepository repository = mock(ReportRepository.class);
    private final ReportService service = new ReportService(repository, null, null);

    @Test
    void optionalReportCanBeOmitted() {
        service.checkReportOwner(null, "signer");
        verifyNoInteractions(repository);
    }

    @Test
    void reportCanBeUpdatedOnlyByItsOwner() {
        Report report = new Report();
        when(repository.findByIdAndUserEppn(7L, "owner")).thenReturn(Optional.of(report));

        assertThatThrownBy(() -> service.checkReportOwner(7L, "other"))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.addSignRequestToReport(7L, 42L, ReportStatus.nexuError, "other"))
                .isInstanceOf(AccessDeniedException.class);
        assertThat(report.getSignRequestReportStatusMap()).isEmpty();

        service.checkReportOwner(7L, "owner");
        service.addSignRequestToReport(7L, 42L, ReportStatus.signed, "owner");
        assertThat(report.getSignRequestReportStatusMap()).containsEntry(42L, ReportStatus.signed);
    }
}
