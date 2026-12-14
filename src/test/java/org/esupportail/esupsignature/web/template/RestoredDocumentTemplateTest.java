package org.esupportail.esupsignature.web.template;

import org.esupportail.esupsignature.dto.page.user.signbook.SignBookLightDto;
import org.esupportail.esupsignature.dto.page.user.signrequest.ShowSignRequestDto;
import org.esupportail.esupsignature.entity.enums.ArchiveStatus;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class RestoredDocumentTemplateTest {
    @ParameterizedTest
    @CsvSource({"true,true", "false,true", "false,false"})
    void missingLocalDocumentsRetainTheArchiveLocationWhenAvailable(boolean deleted, boolean exported) {
        ShowSignRequestDto showSignRequestDto = new ShowSignRequestDto();
        SignBookLightDto signBookLightDto = new SignBookLightDto();
        signBookLightDto.setArchiveStatus(ArchiveStatus.archived);
        showSignRequestDto.setSignBookLight(signBookLightDto);
        showSignRequestDto.setOriginalDocuments(List.of());
        ShowSignRequestDto.SignRequestLightDto signRequestLightDto = new ShowSignRequestDto.SignRequestLightDto();
        signRequestLightDto.setId(42L);
        signRequestLightDto.setDeleted(deleted);
        if (exported) {
            showSignRequestDto.setExportedDocumentURI("smb://archive/signed.pdf");
        }
        ClassLoaderTemplateResolver classLoaderTemplateResolver = new ClassLoaderTemplateResolver();
        classLoaderTemplateResolver.setPrefix("templates/");
        classLoaderTemplateResolver.setSuffix(".html");
        SpringTemplateEngine springTemplateEngine = new SpringTemplateEngine();
        springTemplateEngine.setTemplateResolver(classLoaderTemplateResolver);
        Context context = new Context();
        context.setVariable("showSignRequest", showSignRequestDto);
        context.setVariable("signRequestLight", signRequestLightDto);

        String html = springTemplateEngine.process("user/signrequests/show", Set.of("document-availability"), context);

        if (exported) {
            assertThat(html).contains("smb://archive/signed.pdf").doesNotContain("id=\"es-id-signrequest-unavailable\"");
        } else {
            assertThat(html).contains("id=\"es-id-signrequest-unavailable\"");
        }
        if (deleted) {
            assertThat(html).contains("id=\"es-id-alert-signrequest-deleted\"")
                    .doesNotContain("id=\"es-id-signrequest-archive-download\"");
        } else if (exported) {
            assertThat(html).contains("id=\"es-id-alert-signrequest-documents-archived\"",
                    "id=\"es-id-signrequest-archive-download\"", "href=\"/ws-secure/global/get-last-file/42\"");
        } else {
            assertThat(html).doesNotContain("id=\"es-id-signrequest-archive-download\"");
        }
    }
}
