package org.esupportail.esupsignature.web.ws;

import org.esupportail.esupsignature.ExpectedErrorLogsExtension;
import org.esupportail.esupsignature.entity.LiveWorkflow;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.SignRequest;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.esupportail.esupsignature.repository.SignRequestRepository;
import org.esupportail.esupsignature.service.SignRequestService;
import org.esupportail.esupsignature.service.WsAccessTokenService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Answers.CALLS_REAL_METHODS;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringJUnitConfig(SignRequestWsControllerTest.TestConfiguration.class)
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
class SignRequestWsControllerTest {

    @RegisterExtension
    final ExpectedErrorLogsExtension expectedLogs = new ExpectedErrorLogsExtension(
            SignRequestWsController.class);

    private final SignRequestWsController controller;
    private final SignRequestService service;
    private final WsAccessTokenService access;

    SignRequestWsControllerTest(SignRequestWsController controller,
                                SignRequestService service,
                                WsAccessTokenService access) {
        this.controller = controller;
        this.service = service;
        this.access = access;
    }

    @BeforeEach
    void setUp() {
        reset(service, access);
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated("api-client", null, List.of()));
    }

    @AfterEach
    void cleanUp() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void requestCreationPassesTheTagIdListToTheTransactionalService() throws Exception {
        org.esupportail.esupsignature.service.RecipientService recipients = mock(org.esupportail.esupsignature.service.RecipientService.class);
        org.esupportail.esupsignature.service.SignBookService books = mock(org.esupportail.esupsignature.service.SignBookService.class);
        org.esupportail.esupsignature.dto.ws.WorkflowStepDto step = new org.esupportail.esupsignature.dto.ws.WorkflowStepDto();
        when(recipients.convertStepsJsonStringToWorkflowStepDtos("[]")).thenReturn(List.of(step));
        org.esupportail.esupsignature.entity.SignBook book = new org.esupportail.esupsignature.entity.SignBook();
        org.esupportail.esupsignature.entity.SignRequest request = new org.esupportail.esupsignature.entity.SignRequest();
        request.setId(42L);
        book.getSignRequests().add(request);
        when(books.createAndSendSignBook(any(), any(), any(), any(), any(), anyBoolean(), any(), any(), any(), anyBoolean(), any()))
                .thenReturn(java.util.Map.of(book, ""));
        SignRequestWsController target = new SignRequestWsController(service, recipients, books, null, null, null);
        MockMvcBuilders.standaloneSetup(target).build().perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart("/ws/signrequests/new")
                        .file(new org.springframework.mock.web.MockMultipartFile("multipartFiles", "test.pdf", "application/pdf", new byte[]{1}))
                        .param("stepsJsonString", "[]").param("createByEppn", "owner").param("tagIds", "2", "999"))
                .andExpect(status().isOk());
        verify(books).createAndSendSignBook(isNull(), any(), isNull(), eq(List.of(step)), eq("owner"), eq(true), isNull(), isNull(), isNull(), eq(false), eq(List.of(2L, 999L)));
    }

    @Test
    void servesTheProofPdfWithTheSameExportModeAsTheZip() throws Exception {
        when(access.readWorkflowAccess(42L, "api-key")).thenReturn(true);
        MockHttpServletResponse response = new MockHttpServletResponse();
        byte[] pdf = "%PDF-proof".getBytes(StandardCharsets.UTF_8);
        doAnswer(invocation -> {
            response.setContentType("application/pdf");
            response.getOutputStream().write(pdf);
            return null;
        }).when(service).getProofDossierResponse(42L, response, true);

        assertThat(controller.getLastReport(42L, "api-key", response).getStatusCode().value()).isEqualTo(200);
        assertThat(response.getContentType()).isEqualTo("application/pdf");
        assertThat(response.getContentAsByteArray()).isEqualTo(pdf);
        verify(access).readWorkflowAccess(42L, "api-key");
        verify(service).getProofDossierResponse(42L, response, true);
        verify(service, never()).getSignedFileAndReportResponse(anyLong(), any(), anyBoolean());
    }

    @Test
    void keepsTheDocumentAndProofZipEndpoint() throws Exception {
        when(access.readWorkflowAccess(42L, "api-key")).thenReturn(true);
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThat(controller.getLastFileAndReport(42L, "api-key", new MockHttpServletRequest(), response)
                .getStatusCode().value()).isEqualTo(200);
        verify(service).getSignedFileAndReportResponse(42L, response, true);
        verify(service, never()).getProofDossierResponse(anyLong(), any(), anyBoolean());
    }

    @Test
    void deniesBothExportsWhenTheKeyCannotReadTheWorkflow() {
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThatThrownBy(() -> controller.getLastReport(42L, "denied-key", response))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> controller.getLastFileAndReport(42L, "denied-key", new MockHttpServletRequest(), response))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(service);
    }

    @Test
    void returnsNotFoundWhenTheProofCannotBeExported() throws Exception {
        when(access.readWorkflowAccess(42L, "api-key")).thenReturn(true);
        MockHttpServletResponse response = new MockHttpServletResponse();
        doThrow(new IOException("unavailable")).when(service).getProofDossierResponse(42L, response, true);

        assertThat(controller.getLastReport(42L, "api-key", response).getStatusCode().value()).isEqualTo(404);
    }

    @Test
    void lastFileReturnsNotFoundWhenSignRequestDoesNotExist() throws Exception {
        SignRequestRepository repository = mock(SignRequestRepository.class);
        when(repository.findById(1311953L)).thenReturn(Optional.empty());
        SignRequestService downloadService = mock(SignRequestService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(downloadService, "signRequestRepository", repository);
        SignRequestWsController downloadController = new SignRequestWsController(
                downloadService, null, null, null, null, null);
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(downloadController).build();

        mockMvc.perform(get("/ws/signrequests/get-last-file/1311953"))
                .andExpect(status().isNotFound());
    }

    @Test
    void stepsReturnsNotFoundForBothRoutesWhenSignRequestDoesNotExist() throws Exception {
        SignRequestRepository repository = mock(SignRequestRepository.class);
        when(repository.findById(1311953L)).thenReturn(Optional.empty());
        SignRequestService stepsService = mock(SignRequestService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(stepsService, "signRequestRepository", repository);
        SignRequestWsController stepsController = new SignRequestWsController(
                stepsService, null, null, null, null, null);
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(stepsController).build();

        mockMvc.perform(get("/ws/signrequests/1311953/steps"))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/ws/signrequests/steps/1311953"))
                .andExpect(status().isNotFound());
    }

    @Test
    void stepsStillReturnsTheWorkflowStepsWhenSignRequestExists() throws Exception {
        SignRequest request = new SignRequest();
        SignBook book = new SignBook();
        book.setLiveWorkflow(new LiveWorkflow());
        request.setParentSignBook(book);
        SignRequestService stepsService = mock(SignRequestService.class, CALLS_REAL_METHODS);
        doReturn(request).when(stepsService).getById(42L);
        SignRequestWsController stepsController = new SignRequestWsController(
                stepsService, null, null, null, null, null);
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(stepsController).build();

        mockMvc.perform(get("/ws/signrequests/42/steps"))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content().json("[]"));
    }

    @Configuration
    @EnableMethodSecurity
    static class TestConfiguration {
        @Bean
        SignRequestService signRequestService() {
            return mock(SignRequestService.class);
        }

        @Bean
        WsAccessTokenService wsAccessTokenService() {
            return mock(WsAccessTokenService.class);
        }

        @Bean
        SignRequestWsController signRequestWsController(SignRequestService service) {
            return new SignRequestWsController(service, null, null, null, null, null);
        }
    }
}
