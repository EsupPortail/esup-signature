package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.config.certificat.SealCertificatProperties;
import eu.europa.esig.dss.model.x509.CertificateToken;
import eu.europa.esig.dss.token.DSSPrivateKeyEntry;
import org.esupportail.esupsignature.entity.Certificat;
import org.esupportail.esupsignature.entity.Data;
import org.esupportail.esupsignature.entity.Field;
import org.esupportail.esupsignature.entity.Form;
import org.esupportail.esupsignature.entity.Workflow;
import org.esupportail.esupsignature.entity.WorkflowStep;
import org.esupportail.esupsignature.entity.LiveWorkflow;
import org.esupportail.esupsignature.entity.LiveWorkflowStep;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.entity.enums.SignLevel;
import org.esupportail.esupsignature.entity.enums.SignWith;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class SignWithServiceTest {

    private CertificatService certificatService;
    private SignWithService signWithService;

    @BeforeEach
    void setUp() {
        certificatService = mock(CertificatService.class);
        signWithService = spy(new SignWithService(mock(UserService.class), certificatService, mock(GlobalProperties.class)));
        doAnswer(invocation -> new ArrayList<>(List.of(SignWith.values())))
                .when(signWithService).getAuthorizedSignWiths("user", false);
        SealCertificatProperties qualifiedSeal = new SealCertificatProperties();
        qualifiedSeal.eIDasValidity = true;
        when(certificatService.getAvailableAuthorizedSealCertificatProperties("user", false)).thenReturn(List.of(qualifiedSeal));
    }

    @Test
    void simpleOnlyAllowsImageStamp() {
        List<SignWith> result = signWithService.getAuthorizedSignWiths(
                "user", signRequest(SignLevel.simple, SignLevel.simple), false);

        assertThat(result).containsExactly(SignWith.imageStamp);
    }

    @Test
    void formRestrictionRequiresAFieldAssociatedWithAllRemainingSteps() {
        SignRequest request = signRequest(SignLevel.simple, SignLevel.qualified);
        assertThat(signWithService.isFormInProgress(request)).isFalse();
        Data data = new Data();
        Form form = new Form();
        data.setForm(form);
        request.setData(data);
        LiveWorkflow liveWorkflow = spy(request.getParentSignBook().getLiveWorkflow());
        request.getParentSignBook().setLiveWorkflow(liveWorkflow);
        doReturn(1).when(liveWorkflow).getCurrentStepNumber();
        assertThat(signWithService.isFormInProgress(request)).isFalse();

        WorkflowStep first = new WorkflowStep();
        WorkflowStep second = new WorkflowStep();
        WorkflowStep third = new WorkflowStep();
        Workflow workflow = new Workflow();
        workflow.setWorkflowSteps(List.of(first, second, third));
        liveWorkflow.setWorkflow(workflow);
        Field field = new Field();
        form.setFields(List.of(field));
        field.setWorkflowSteps(List.of(second));
        assertThat(signWithService.isFormInProgress(request)).isFalse();
        assertThat(signWithService.getAuthorizedSignWiths("user", request, false)).contains(SignWith.userCert);

        field.setWorkflowSteps(List.of(second, third));
        assertThat(signWithService.isFormInProgress(request)).isTrue();
        assertThat(signWithService.getAuthorizedSignWiths("user", request, false)).containsExactly(SignWith.imageStamp);

        doReturn(3).when(liveWorkflow).getCurrentStepNumber();
        assertThat(signWithService.isFormInProgress(request)).isFalse();
        assertThat(signWithService.getAuthorizedSignWiths("user", request, false)).contains(SignWith.userCert);
    }

    @Test
    void advancedAllowsEveryCertificateIncludingQualifiedOnes() {
        List<SignWith> result = signWithService.getAuthorizedSignWiths(
                "user", signRequest(SignLevel.advanced, SignLevel.advanced), false);

        assertThat(result).doesNotContain(SignWith.imageStamp).contains(SignWith.userCert, SignWith.sealCert, SignWith.nexuCert);
    }

    @Test
    void qualifiedKeepsCertificateModesAndKnownQualifiedSeal() {
        List<SignWith> result = signWithService.getAuthorizedSignWiths(
                "user", signRequest(SignLevel.qualified, SignLevel.qualified), false);

        assertThat(result).doesNotContain(SignWith.imageStamp).contains(SignWith.userCert, SignWith.sealCert, SignWith.nexuCert);
    }

    @Test
    void qualifiedHidesSealWhenNoAuthorizedQualifiedSealExists() {
        when(certificatService.getAvailableAuthorizedSealCertificatProperties("user", false)).thenReturn(List.of(new SealCertificatProperties()));

        List<SignWith> result = signWithService.getAuthorizedSignWiths(
                "user", signRequest(SignLevel.qualified, SignLevel.qualified), false);

        assertThat(result).doesNotContain(SignWith.imageStamp, SignWith.sealCert)
                .contains(SignWith.userCert, SignWith.nexuCert);
    }

    @Test
    void modeLevelsGroupQualificationsAndKeepNexuAvailableForQualified() {
        SealCertificatProperties advancedSeal = new SealCertificatProperties();
        SealCertificatProperties qualifiedSeal = new SealCertificatProperties();
        qualifiedSeal.eIDasValidity = true;
        Map<SignWith, List<SignLevel>> levels = signWithService.getSignWithLevels("user",
                List.of(SignWith.imageStamp, SignWith.sealCert, SignWith.nexuCert),
                List.of(advancedSeal, qualifiedSeal, qualifiedSeal));

        assertThat(levels.get(SignWith.imageStamp)).containsExactly(SignLevel.simple);
        assertThat(levels.get(SignWith.sealCert)).containsExactly(SignLevel.advanced, SignLevel.qualified);
        assertThat(levels.get(SignWith.nexuCert)).containsExactly(SignLevel.advanced, SignLevel.qualified);
    }

    @Test
    void expiryInformationOnlyIncludesProposedModesWithExpiredCertificates() {
        Certificat expiredGroupCertificate = new Certificat();
        expiredGroupCertificate.setExpireDate(new Date(0));
        Certificat validGroupCertificate = new Certificat();
        validGroupCertificate.setExpireDate(new Date(System.currentTimeMillis() + 60000));
        when(certificatService.getAvailableGroupCertificates("user"))
                .thenReturn(List.of(validGroupCertificate, expiredGroupCertificate));
        CertificateToken certificate = mock(CertificateToken.class);
        when(certificate.getNotAfter()).thenReturn(new Date(0));
        DSSPrivateKeyEntry key = mock(DSSPrivateKeyEntry.class);
        when(key.getCertificate()).thenReturn(certificate);
        SealCertificatProperties seal = new SealCertificatProperties();
        seal.dssPrivateKeyEntry = key;

        assertThat(signWithService.getExpiredSignWiths("user", List.of(SignWith.values()), List.of(seal)))
                .containsExactlyInAnyOrder(SignWith.sealCert, SignWith.groupCert);
        assertThat(signWithService.getExpiredSignWiths("user", List.of(SignWith.nexuCert), List.of(seal))).isEmpty();
        when(certificatService.getAvailableGroupCertificates("user")).thenReturn(List.of(validGroupCertificate));
        when(certificate.getNotAfter()).thenReturn(new Date(System.currentTimeMillis() + 60000));
        assertThat(signWithService.getExpiredSignWiths("user", List.of(SignWith.values()), List.of(seal))).isEmpty();
    }

    private SignRequest signRequest(SignLevel minSignLevel, SignLevel maxSignLevel) {
        LiveWorkflowStep step = new LiveWorkflowStep();
        step.setMaxSignLevel(maxSignLevel);
        step.setMinSignLevel(minSignLevel);
        LiveWorkflow liveWorkflow = new LiveWorkflow();
        liveWorkflow.setCurrentStep(step);
        SignBook signBook = new SignBook();
        signBook.setLiveWorkflow(liveWorkflow);
        SignRequest signRequest = new SignRequest();
        signRequest.setParentSignBook(signBook);
        return signRequest;
    }
}
