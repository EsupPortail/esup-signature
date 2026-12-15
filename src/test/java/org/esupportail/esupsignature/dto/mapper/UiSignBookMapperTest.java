package org.esupportail.esupsignature.dto.mapper;

import org.esupportail.esupsignature.dto.page.user.signbook.SignBookFullDto;
import org.esupportail.esupsignature.dto.projection.jpa.HomeSignRequestItemProjection;
import org.esupportail.esupsignature.dto.projection.jpa.SignBookListMetadataProjection;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.LiveWorkflow;
import org.esupportail.esupsignature.entity.LiveWorkflowStep;
import org.esupportail.esupsignature.entity.Recipient;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.util.List;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.junit.jupiter.api.Test;

import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class UiSignBookMapperTest {

    @ParameterizedTest
    @CsvSource({
            "refused,signed,true",
            "refused,signed,false",
            "refused,refused,false",
            "pending,refused,true"
    })
    void refusalOverridesRecipientSignedFlagOnlyOnTheCurrentStep(SignRequestStatus bookStatus,
                                                                 SignRequestStatus requestStatus,
                                                                 boolean signed) {
        SignBook book = new SignBook();
        book.setId(7L);
        book.setStatus(bookStatus);
        Recipient previousRecipient = new Recipient();
        previousRecipient.setSigned(true);
        Recipient currentRecipient = new Recipient();
        currentRecipient.setSigned(signed);
        LiveWorkflowStep previous = new LiveWorkflowStep();
        previous.setId(1L);
        previous.setAllSignToComplete(true);
        previous.setRecipients(List.of(previousRecipient));
        LiveWorkflowStep current = new LiveWorkflowStep();
        current.setId(2L);
        current.setAllSignToComplete(true);
        current.setRecipients(List.of(currentRecipient));
        LiveWorkflow workflow = new LiveWorkflow();
        workflow.setLiveWorkflowSteps(List.of(previous, current));
        workflow.setCurrentStep(current);
        book.setLiveWorkflow(workflow);
        SignBookListMetadataProjection metadata = mock(SignBookListMetadataProjection.class);
        when(metadata.getPrimarySignRequestId()).thenReturn(42L);
        when(metadata.getSignRequestCount()).thenReturn(1L);
        when(metadata.getPrimarySignRequestStatus()).thenReturn(requestStatus.name());

        UiSignBookMapper mapper = new UiSignBookMapper(mock(UiFetchSignRequestMapper.class));
        SignBookFullDto dto = mapper.toSignBookListItemDto(book, "user@example.org", metadata);

        assertThat(dto.getParticipantSteps().get(0).getStatusKey()).isEqualTo("signed");
        assertThat(dto.getParticipantSteps().get(1).getStatusKey()).isEqualTo("refused");
    }

    @Test
    void mapsTheOptionalDueDateForTheDashboard() {
        SignBook book = new SignBook();
        book.setStatus(SignRequestStatus.pending);
        UiSignBookMapper mapper = new UiSignBookMapper(mock(UiFetchSignRequestMapper.class));
        SignBookListMetadataProjection metadata = mock(SignBookListMetadataProjection.class);
        assertThat(mapper.toSignBookListItemDto(book, "owner", metadata).getExpireDateLabel()).isNull();
        book.setExpireDate(java.sql.Timestamp.valueOf("2026-12-15 18:00:00"));
        assertThat(mapper.toSignBookListItemDto(book, "owner", metadata).getExpireDateLabel())
                .isEqualTo("15/12/2026 18:00");
    }

    @Test
    void preservesCreatorForReplayEligibility() {
        HomeSignRequestItemProjection projection = mock(org.esupportail.esupsignature.dto.projection.jpa.HomeSignRequestItemProjection.class);
        when(projection.getSignRequestId()).thenReturn(42L);
        when(projection.getStatus()).thenReturn("pending");
        when(projection.getCreateByEppn()).thenReturn("creator");
        UiSignBookMapper mapper = new UiSignBookMapper(mock(UiFetchSignRequestMapper.class));
        SignBookFullDto.SignRequestDocumentDto request = mapper.toSignRequestDocumentDtosFromProjections(java.util.List.of(projection)).getFirst();
        assertThat(request.getId()).isEqualTo(42L);
        assertThat(request.getStatus()).isEqualTo("pending");
        assertThat(request.getCreateByEppn()).isEqualTo("creator");
    }

    @Test
    void listsAnActivityDateWhenTheSignBookHasNoRecordedUpdate() {
        Date createDate = new Date(1_725_186_600_000L);
        Date signedDate = new Date(1_725_190_200_000L);
        Date endDate = new Date(1_725_193_800_000L);
        Date updateDate = new Date(1_725_197_400_000L);
        SignBook book = new SignBook();
        book.setCreateDate(createDate);
        book.setStatus(SignRequestStatus.pending);
        SignBookListMetadataProjection metadata = mock(SignBookListMetadataProjection.class);
        when(metadata.getPrimarySignRequestId()).thenReturn(42L);
        when(metadata.getSignRequestCount()).thenReturn(1L);
        when(metadata.getPrimarySignRequestStatus()).thenReturn("pending");
        UiSignBookMapper mapper = new UiSignBookMapper(mock(UiFetchSignRequestMapper.class));
        java.text.SimpleDateFormat formatter = new java.text.SimpleDateFormat("dd/MM/yyyy HH:mm");

        assertThat(mapper.toSignBookListItemDto(book, "owner", metadata).getUpdateDateLabel())
                .isEqualTo(formatter.format(createDate));
        when(metadata.getPrimarySignRequestLastSignedDocumentDate()).thenReturn(signedDate);
        assertThat(mapper.toSignBookListItemDto(book, "owner", metadata).getUpdateDateLabel())
                .isEqualTo(formatter.format(signedDate));
        book.setEndDate(endDate);
        assertThat(mapper.toSignBookListItemDto(book, "owner", metadata).getUpdateDateLabel())
                .isEqualTo(formatter.format(endDate));
        book.setUpdateDate(updateDate);
        assertThat(mapper.toSignBookListItemDto(book, "owner", metadata).getUpdateDateLabel())
                .isEqualTo(formatter.format(updateDate));
    }

    @Test
    void mapsListPrimarySignRequestDirectlyFromProjection() {
        Date createDate = new Date(1_725_186_600_000L);
        Date lastSignedDocumentDate = new Date(1_725_190_200_000L);
        SignBookListMetadataProjection metadata = mock(SignBookListMetadataProjection.class);
        when(metadata.getPrimarySignRequestId()).thenReturn(42L);
        when(metadata.getSignRequestCount()).thenReturn(2L);
        when(metadata.getPrimarySignRequestTitle()).thenReturn("Document principal");
        when(metadata.getPrimarySignRequestStatus()).thenReturn(SignRequestStatus.completed.name());
        when(metadata.getPrimarySignRequestCreateDate()).thenReturn(createDate);
        when(metadata.getPrimarySignRequestViewedByCurrentUser()).thenReturn(true);
        when(metadata.getPrimarySignRequestHasAttachments()).thenReturn(true);
        when(metadata.getPrimarySignRequestFirstOriginalFileName()).thenReturn("document.pdf");
        when(metadata.getPrimarySignRequestLastSignedDocumentDate()).thenReturn(lastSignedDocumentDate);
        when(metadata.getPrimarySignRequestLastComment()).thenReturn("Dernier commentaire");

        SignBook signBook = new SignBook();
        signBook.setId(7L);
        signBook.setSubject("document.pdf");
        signBook.setStatus(SignRequestStatus.completed);

        UiSignBookMapper mapper = new UiSignBookMapper(mock(UiFetchSignRequestMapper.class));
        SignBookFullDto dto = mapper.toSignBookListItemDto(signBook, "user@example.org", metadata);

        assertThat(dto.getSignRequestCount()).isEqualTo(2);
        assertThat(dto.getRefusedCommentTitle()).isEqualTo("Dernier commentaire");
        assertThat(dto.getLastSignedDocumentDateLabel()).isNotBlank();
        assertThat(dto.getPrimarySignRequest().getId()).isEqualTo(42L);
        assertThat(dto.getPrimarySignRequest().getTitle()).isEqualTo("Document principal");
        assertThat(dto.getPrimarySignRequest().getStatus()).isEqualTo("completed");
        assertThat(dto.getPrimarySignRequest().isViewedByCurrentUser()).isTrue();
        assertThat(dto.getPrimarySignRequest().isHasAttachments()).isTrue();
        assertThat(dto.getPrimarySignRequest().getRowTitle()).isEqualTo("document.pdf, ...");
        assertThat(dto.getPrimarySignRequest().isCanDownload()).isTrue();
        assertThat(dto.getPrimarySignRequest().isCanDownloadAll()).isTrue();
    }
}
