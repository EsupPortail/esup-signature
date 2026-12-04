package org.esupportail.esupsignature.service;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.esupportail.esupsignature.exception.EsupSignatureRuntimeException;
import org.esupportail.esupsignature.service.utils.pdf.PdfService;
import org.esupportail.esupsignature.service.utils.file.FileService;
import org.esupportail.esupsignature.entity.Document;
import org.esupportail.esupsignature.entity.LiveWorkflow;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.repository.SignBookRepository;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.ByteArrayOutputStream;
import java.util.Locale;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class PdfUploadPermissionsTest {

    @ParameterizedTest
    @CsvSource({
            "fr, Ce PDF est protégé par un mot de passe. Supprimez cette protection puis téléversez à nouveau le document.",
            "en, This PDF is password protected. Remove the password protection and upload the document again.",
            "es, Este PDF está protegido con una contraseña. Elimine esta protección y vuelva a subir el documento."
    })
    void translatesPasswordProtectedPdfErrors(String language, String message) throws Exception {
        byte[] bytes;
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            document.addPage(new PDPage());
            document.protect(new StandardProtectionPolicy("owner-password", "user-password", new AccessPermission()));
            document.save(output);
            bytes = output.toByteArray();
        }
        Locale previousLocale = LocaleContextHolder.getLocale();
        LocaleContextHolder.setLocale(Locale.forLanguageTag(language));
        try {
            PdfService service = new PdfService(null, null, null, null, null);
            MockMultipartFile file = new MockMultipartFile("multipartFiles", "locked.pdf", "application/pdf", bytes);
            assertThatThrownBy(() -> service.checkPdfPermitions(file))
                    .isInstanceOf(EsupSignatureRuntimeException.class)
                    .hasMessage(message);
        } finally {
            LocaleContextHolder.setLocale(previousLocale);
        }
    }

    @Test
    void detectsAndAutomaticallyRemovesOwnerProtectionWithoutAnOpeningPassword() throws Exception {
        PdfService service = new PdfService(null, null, null, null, null);
        byte[] original = protectedPdf("");
        MockMultipartFile file = new MockMultipartFile("multipartFiles", "restricted.pdf", "application/pdf", original);
        assertThat(service.isPdfProtected(original)).isTrue();
        try (PDDocument document = Loader.loadPDF(original)) {
            assertThat(document.getCurrentAccessPermission().canFillInForm()).isFalse();
        }

        MultipartFile unlocked = service.removePdfProtectionIfNeeded(file);

        assertThat(unlocked.getName()).isEqualTo(file.getName());
        assertThat(unlocked.getOriginalFilename()).isEqualTo(file.getOriginalFilename());
        assertThat(unlocked.getContentType()).isEqualTo(file.getContentType());
        assertThat(service.isPdfProtected(unlocked.getBytes())).isFalse();
        assertThat(file.getBytes()).isEqualTo(original);
        service.checkPdfPermitions(unlocked);
        try (PDDocument document = Loader.loadPDF(unlocked.getBytes())) {
            assertThat(document.getNumberOfPages()).isEqualTo(1);
            assertThat(document.getCurrentAccessPermission().canFillInForm()).isTrue();
        }
    }

    @Test
    void detectsOpeningPasswordAndRequiresItToRemoveEncryption() throws Exception {
        PdfService service = new PdfService(null, null, null, null, null);
        byte[] original = protectedPdf("secret");
        assertThat(service.isPdfProtected(original)).isTrue();
        MockMultipartFile file = new MockMultipartFile("multipartFiles", "locked.pdf", "application/pdf", original);
        assertThatThrownBy(() -> service.removePdfProtectionIfNeeded(file))
                .isInstanceOf(EsupSignatureRuntimeException.class)
                .hasCauseInstanceOf(org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException.class);
        assertThat(file.getBytes()).isEqualTo(original);
        byte[] unlocked = service.removePdfProtection(original, "secret");
        assertThat(service.isPdfProtected(unlocked)).isFalse();
        MultipartFile imported = service.removePdfProtectionIfNeeded(file, "secret");
        assertThat(service.isPdfProtected(imported.getBytes())).isFalse();
        service.checkPdfPermitions(imported);
        assertThatThrownBy(() -> service.removePdfProtectionIfNeeded(file, "wrong"))
                .hasCauseInstanceOf(org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException.class);
        MultipartFile restricted = new MockMultipartFile("multipartFiles", "restricted.pdf", "application/pdf", protectedPdf(""));
        assertThat(service.isPdfProtected(service.removePdfProtectionIfNeeded(restricted, "secret").getBytes())).isFalse();
    }

    @Test
    void leavesUnprotectedPdfsAndOtherFilesUnchanged() throws Exception {
        PdfService service = new PdfService(null, null, null, null, null);
        byte[] bytes;
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            document.addPage(new PDPage());
            document.save(output);
            bytes = output.toByteArray();
        }
        MockMultipartFile pdf = new MockMultipartFile("multipartFiles", "plain.pdf", "application/pdf", bytes);
        MockMultipartFile other = new MockMultipartFile("multipartFiles", "data.txt", "text/plain", new byte[]{1});
        assertThat(service.isPdfProtected(bytes)).isFalse();
        assertThat(service.removePdfProtection(bytes, "")).isSameAs(bytes);
        assertThat(service.removePdfProtectionIfNeeded(pdf)).isSameAs(pdf);
        assertThat(service.removePdfProtectionIfNeeded(other)).isSameAs(other);
    }

    private byte[] protectedPdf(String openingPassword) throws Exception {
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            document.addPage(new PDPage());
            AccessPermission permission = new AccessPermission();
            permission.setCanModify(false);
            permission.setCanFillInForm(false);
            permission.setCanPrint(false);
            document.protect(new StandardProtectionPolicy("owner-password", openingPassword, permission));
            document.save(output);
            return output.toByteArray();
        }
    }

    @Test
    void unlocksAllFilesBeforePassingThemToPersistenceAndAvoidsPartialImportsOnPasswordFailure() throws Exception {
        PdfService pdfService = new PdfService(null, null, null, null, null);
        SignBookService books = mock(SignBookService.class, CALLS_REAL_METHODS);
        SignBookRepository repository = mock(SignBookRepository.class);
        SignRequestService requests = mock(SignRequestService.class);
        FileService fileService = mock(FileService.class);
        ReflectionTestUtils.setField(books, "signBookRepository", repository);
        ReflectionTestUtils.setField(books, "pdfService", pdfService);
        ReflectionTestUtils.setField(books, "signRequestService", requests);
        ReflectionTestUtils.setField(books, "fileService", fileService);
        SignBook book = new SignBook();
        LiveWorkflow workflow = new LiveWorkflow();
        book.setLiveWorkflow(workflow);
        book.setStatus(SignRequestStatus.draft);
        book.setSubject("PDF upload test");
        when(repository.findByIdForUpdate(1L)).thenReturn(Optional.of(book));
        MultipartFile[] files = {
                new MockMultipartFile("multipartFiles", "restricted.pdf", "application/pdf", protectedPdf("")),
                new MockMultipartFile("multipartFiles", "locked.pdf", "application/pdf", protectedPdf("secret"))
        };
        assertThatThrownBy(() -> books.addDocumentsToSignBook(1L, files, "user", null, false, false, null))
                .isInstanceOf(EsupSignatureRuntimeException.class);
        verifyNoInteractions(requests);

        when(fileService.getNameOnly(anyString())).thenReturn("test");
        when(requests.createSignRequest(anyString(), eq(book), eq("user"), eq("user"))).thenReturn(new SignRequest());
        when(requests.addDocsToSignRequest(any(), eq(true), eq(false), anyInt(), anyList(), isNull(), eq(false), any(MultipartFile.class)))
                .thenAnswer(invocation -> {
                    MultipartFile prepared = invocation.getArgument(7);
                    assertThat(pdfService.isPdfProtected(prepared.getBytes())).isFalse();
                    return List.of(new Document());
                });
        assertThat(books.addDocumentsToSignBook(1L, files, "user", null, false, false, "secret")).hasSize(2);
    }
}
