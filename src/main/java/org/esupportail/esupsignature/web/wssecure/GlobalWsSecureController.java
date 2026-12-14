package org.esupportail.esupsignature.web.wssecure;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.apache.commons.io.IOUtils;
import org.apache.catalina.connector.ClientAbortException;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.dto.ui.global.UiMessageDto;
import org.esupportail.esupsignature.entity.Document;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.exception.EsupSignatureException;
import org.esupportail.esupsignature.exception.EsupSignatureFsException;
import org.esupportail.esupsignature.exception.EsupSignatureIOException;
import org.esupportail.esupsignature.exception.EsupSignatureRuntimeException;
import org.esupportail.esupsignature.service.*;
import org.esupportail.esupsignature.service.export.SedaExportService;
import org.esupportail.esupsignature.service.utils.StepStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.io.IOException;
import java.io.InputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/ws-secure/global")
@SessionAttributes("signBookId")
public class GlobalWsSecureController {

    private static final Logger logger = LoggerFactory.getLogger(GlobalWsSecureController.class);

    private final GlobalProperties globalProperties;
    private final SignRequestService signRequestService;
    private final SignBookService signBookService;
    private final SignBookSigningService signBookSigningService;
    private final DocumentService documentService;
    private final SedaExportService sedaExportService;
    private final CommentService commentService;
    private final WorkflowService workflowService;

    public GlobalWsSecureController(GlobalProperties globalProperties, SignRequestService signRequestService, SignBookService signBookService, SignBookSigningService signBookSigningService, DocumentService documentService, SedaExportService sedaExportService, CommentService commentService, WorkflowService workflowService) {
        this.globalProperties = globalProperties;
        this.signRequestService = signRequestService;
        this.signBookService = signBookService;
        this.signBookSigningService = signBookSigningService;
        this.documentService = documentService;
        this.sedaExportService = sedaExportService;
        this.commentService = commentService;
        this.workflowService = workflowService;
    }

    @PreAuthorize("@preAuthorizeService.signRequestSign(#signRequestId, #userEppn, #authUserEppn)")
    @PostMapping(value = "/sign/{signRequestId}")
    public ResponseEntity<String> sign(@ModelAttribute("userEppn") String userEppn, @ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("signRequestId") Long signRequestId,
                                       @RequestParam(value = "signRequestParams") String signRequestParamsJsonString,
                                       @RequestParam(value = "comment", required = false) String comment,
                                       @RequestParam(value = "formData", required = false) String formData,
                                       @RequestParam(value = "password", required = false) String password,
                                       @RequestParam(value = "certType", required = false) String certType,
                                       @RequestParam(value = "signAll", required = false) Boolean signAll,
                                       @RequestParam(value = "sealCertificat", required = false) String sealCertificat,
                                       HttpSession httpSession) throws IOException {
        Object userShareString = httpSession.getAttribute("userShareId");
        Long userShareId = null;
        if(userShareString != null) userShareId = Long.valueOf(userShareString.toString());
        try {
            List<Long> nexuSignRequestIds = new ArrayList<>();
            if(signAll == null || !signAll) {
                StepStatus stepStatus = signBookSigningService.initSign(signRequestId, signRequestParamsJsonString, comment, formData, password, certType, sealCertificat, userShareId, userEppn, authUserEppn, false);
                if(stepStatus.equals(StepStatus.nexu_redirect)) {
                    nexuSignRequestIds.add(signRequestId);
                }
            } else {
                List<SignRequest> signRequests = signRequestService.getSignRequests(signRequestId);
                for(SignRequest signRequest : signRequests) {
                    String documentFormData = "{}";
                    if (signRequestId.equals(signRequest.getId())) {
                        documentFormData = formData;
                    }
                    StepStatus stepStatus = signBookSigningService.initSign(signRequest.getId(), signRequestParamsJsonString, comment, documentFormData, password, certType, sealCertificat, userShareId, userEppn, authUserEppn, false);
                    if(stepStatus.equals(StepStatus.nexu_redirect)) {
                        nexuSignRequestIds.add(signRequest.getId());
                    }
                }
            }
            if (!nexuSignRequestIds.isEmpty()) {
                if (nexuSignRequestIds.size() == 1) {
                    return ResponseEntity.ok("initNexu");
                }
                String ids = nexuSignRequestIds.stream().map(String::valueOf).collect(Collectors.joining(","));
                return ResponseEntity.ok("initNexu:" + ids);
            }
        } catch (Exception e) {
            logger.warn(e.getMessage());
            return ResponseEntity.internalServerError().body(e.getMessage());
        }
        return ResponseEntity.ok().build();
    }

    @PreAuthorize("@preAuthorizeService.signRequestView(#signRequestId, #userEppn, #authUserEppn)")
    @PostMapping(value = "/viewed/{signRequestId}")
    public ResponseEntity<Void> viewedBy(@ModelAttribute("userEppn") String userEppn, @ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("signRequestId") Long signRequestId) {
        signRequestService.viewedBy(signRequestId, userEppn);
        return ResponseEntity.ok().build();
    }

    @PreAuthorize("@preAuthorizeService.signRequestView(#id, #userEppn, #authUserEppn)")
    @GetMapping(value = "/get-last-file/{id}")
    public ResponseEntity<Void> getLastFile(@ModelAttribute("userEppn") String userEppn, @ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id, HttpServletResponse httpServletResponse) {
        try {
            signRequestService.getToSignFileResponse(id, "attachment", httpServletResponse, false);
            return ResponseEntity.ok().build();
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            logger.error("get file error", e);
        }
        return ResponseEntity.notFound().build();
    }

    @PreAuthorize("@preAuthorizeService.signRequestManager(#id, #authUserEppn)")
    @GetMapping(value = "/get-original-file/{id}")
    public ResponseEntity<Void> getOriginalFile(@ModelAttribute("userEppn") String userEppn, @ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id, HttpServletResponse httpServletResponse) {
        try {
            signRequestService.getOriginalFileResponse(id, httpServletResponse);
            return ResponseEntity.ok().build();
        } catch (Exception e) {
            logger.error("get file error", e);
        }
        return ResponseEntity.notFound().build();
    }

    @PreAuthorize("@preAuthorizeService.documentView(#documentId, #userEppn, #authUserEppn)")
    @GetMapping(value = "/get-file/{documentId}")
    public ResponseEntity<Void> getFile(@ModelAttribute("userEppn") String userEppn, @ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("documentId") Long documentId, HttpServletResponse httpServletResponse) throws IOException {
        try {
            signRequestService.getFileResponse(documentId, httpServletResponse);
        } catch (Exception e) {
            logger.warn(e.getMessage());
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return ResponseEntity.ok().build();
    }

    @PreAuthorize("@preAuthorizeService.documentView(#documentId, #userEppn, #authUserEppn)")
    @GetMapping(value = "/get-file-inline/{documentId}")
    public ResponseEntity<Void> getFileInline(@ModelAttribute("userEppn") String userEppn, @ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("documentId") Long documentId, HttpServletResponse httpServletResponse) throws IOException {
        try {
            signRequestService.getFileInlineResponse(documentId, httpServletResponse);
        } catch (Exception e) {
            logger.warn(e.getMessage());
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return ResponseEntity.ok().build();
    }

    @PreAuthorize("@preAuthorizeService.signRequestView(#id, #userEppn, #authUserEppn)")
    @GetMapping("/get-documents-history/{id}/documents/{version}")
    public ResponseEntity<byte[]> downloadDocumentVersion(
            @PathVariable Long id,
            @PathVariable int version, @ModelAttribute("userEppn") String userEppn, @ModelAttribute("authUserEppn") String authUserEppn
    ) throws IOException, InterruptedException {
        byte[] pdf = signRequestService.getDocumentFromArchive(id, version);

        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header("Content-Disposition", "attachment; filename=document_v" + version + ".pdf")
                .body(pdf);
    }

    @PreAuthorize("@preAuthorizeService.signRequestLayeredDownload(#id, #stepNumber, #userEppn, #authUserEppn)")
    @GetMapping("/get-layered-file/{id}/{stepNumber}")
    public ResponseEntity<byte[]> downloadLayeredDocumentAtStep(
            @PathVariable Long id,
            @PathVariable int stepNumber,
            @ModelAttribute("userEppn") String userEppn,
            @ModelAttribute("authUserEppn") String authUserEppn
    ) throws IOException, EsupSignatureException {
        byte[] pdf = signRequestService.getLayeredPdfAtStep(id, stepNumber);
        String safeFileName = "document_step_" + stepNumber + ".pdf";
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header("Content-Disposition", "attachment; filename=" + safeFileName)
                .body(pdf);
    }

    @PreAuthorize("@preAuthorizeService.signRequestView(#id, #userEppn, #authUserEppn)")
    @GetMapping(value = "/get-last-file-inline/{id}")
    public ResponseEntity<Void> getLastFileFromSignRequestInLine(@ModelAttribute("userEppn") String userEppn, @ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id, HttpServletResponse httpServletResponse) {
        try {
            signRequestService.getToSignFileResponse(id, "inline", httpServletResponse, false);
            return ResponseEntity.ok().build();
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            logger.error("get file error :" + e.getMessage());
        }
        return ResponseEntity.notFound().build();
    }

    @PreAuthorize("@preAuthorizeService.signRequestView(#id, #userEppn, #authUserEppn)")
    @GetMapping(value = "/get-last-file-pdf/{id}")
    public ResponseEntity<Void> getLastFileFromSignRequestPdf(@ModelAttribute("userEppn") String userEppn, @ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id, HttpServletResponse httpServletResponse) {
        try {
            signRequestService.getToSignFileResponse(id, "inline", httpServletResponse, true);
            return ResponseEntity.ok().build();
        } catch (Exception e) {
            logger.error("get file error :" + e.getMessage());
        }
        return ResponseEntity.notFound().build();
    }

    @PreAuthorize("@preAuthorizeService.signRequestView(#id, #userEppn, #authUserEppn)")
    @GetMapping(value = "/get-last-file-report/{id}", produces = "application/pdf")
    public ResponseEntity<Void> getLastFileReport(@ModelAttribute("userEppn") String userEppn, @ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id, HttpServletRequest httpServletRequest, HttpServletResponse httpServletResponse) {
        try {
            signRequestService.getProofDossierResponse(id, httpServletResponse, false);
            return ResponseEntity.ok().build();
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            logger.error("get file error :" + e.getMessage());
        }
        return ResponseEntity.notFound().build();
    }

    @PreAuthorize("@preAuthorizeService.signBookView(#id, #userEppn, #authUserEppn)")
    @GetMapping(value = "/get-last-files/{id}", produces = "application/zip")
    public ResponseEntity<Void> getLastFiles(@ModelAttribute("userEppn") String userEppn, @ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id, HttpServletResponse httpServletResponse) throws IOException, EsupSignatureFsException {
        httpServletResponse.setContentType("application/zip");
        httpServletResponse.setStatus(HttpServletResponse.SC_OK);
        httpServletResponse.setHeader("Content-Disposition", "attachment; filename=\"download.zip\"");
        signBookService.getMultipleSignedDocuments(Collections.singletonList(id), httpServletResponse);
        httpServletResponse.flushBuffer();
        return ResponseEntity.ok().build();
    }

    @PreAuthorize("@preAuthorizeService.documentCreator(#documentId, #authUserEppn)")
    @PostMapping(value = "/remove-doc/{documentId}", produces = MediaType.APPLICATION_JSON_VALUE)
    public String removeDocument(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("documentId") Long documentId) {
        logger.info("remove document " + documentId);
        signRequestService.deleteByOriginalDocument(documentId, authUserEppn);
        return "{}";
    }

    @PreAuthorize("@preAuthorizeService.draftDocumentCreator(#documentId, #userEppn)")
    @PostMapping(value = "/remove-draft-doc/{documentId}", produces = MediaType.APPLICATION_JSON_VALUE)
    public String removeDraftDocument(@ModelAttribute("userEppn") String userEppn,
                                      @ModelAttribute("authUserEppn") String authUserEppn,
                                      @PathVariable("documentId") Long documentId) {
        logger.info("remove draft document {}", documentId);
        signRequestService.deleteDraftByOriginalDocument(documentId, authUserEppn);
        return "{}";
    }

    @PreAuthorize("@preAuthorizeService.signRequestView(#id, #userEppn, #authUserEppn)")
    @GetMapping(value = "/get-seda/{id}")
    public ModelAndView getSeda(@ModelAttribute("userEppn") String userEppn,
                                @ModelAttribute("authUserEppn") String authUserEppn,
                                @PathVariable("id") Long id,
                                HttpServletRequest httpServletRequest,
                                HttpServletResponse httpServletResponse,
                                RedirectAttributes redirectAttributes) throws IOException {
        SignRequest signRequest = signRequestService.getById(id);
        try (InputStream inputStream = sedaExportService.generateSip(id)) {
            httpServletResponse.setHeader("Content-Disposition", "inline; filename="
                    + URLEncoder.encode(signRequest.getTitle() + ".zip", StandardCharsets.UTF_8));
            httpServletResponse.setContentType("application/zip");
            IOUtils.copy(inputStream, httpServletResponse.getOutputStream());
            return null;
        } catch (EsupSignatureRuntimeException e) {
            logger.warn("Export SEDA impossible pour la demande {} : {}", id, e.getMessage());
            redirectAttributes.addFlashAttribute("message", new UiMessageDto("error", e.getMessage()));
            String referer = httpServletRequest.getHeader("Referer");
            return new ModelAndView("redirect:" + (StringUtils.hasText(referer)
                    ? referer
                    : "/user/signrequests/" + id));
        }
    }

    @DeleteMapping("/delete-spot/{id}/{spotId}")
    @PreAuthorize("@preAuthorizeService.signRequestManager(#id, #authUserEppn)")
    public void deleteSpot(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("spotId") Long spotId,
                           @PathVariable("id") Long id,
                           RedirectAttributes redirectAttributes) {
        signRequestService.deleteSpot(id, spotId);
        redirectAttributes.addFlashAttribute("message", new UiMessageDto("info", "Champ signature supprimé"));
    }

    @PreAuthorize("@preAuthorizeService.signRequestCommentDelete(#id, #commentId, #authUserEppn)")
    @DeleteMapping(value = "/delete-comment/{id}/{commentId}")
    public ResponseEntity<Void> deleteComments(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id, @PathVariable("commentId") Long commentId,  RedirectAttributes redirectAttributes) {
        commentService.deleteComment(commentId, null);
        redirectAttributes.addFlashAttribute("message", new UiMessageDto("success", "Le commentaire a bien été supprimé"));
        return ResponseEntity.ok().build();
    }


    @PreAuthorize("@preAuthorizeService.signRequestView(#id, #userEppn, #authUserEppn)")
    @GetMapping(value = "/print-with-code/{id}")
    public ResponseEntity<Void> printWithCode(@ModelAttribute("userEppn") String userEppn, @ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id, HttpServletResponse httpServletResponse) {
        try {
            signRequestService.getToSignFileResponseWithCode(id, httpServletResponse);
            return ResponseEntity.ok().build();
        } catch (ClientAbortException | AsyncRequestNotUsableException e) {
            logger.warn(e.getMessage());
            return null;
        } catch (Exception e) {
            logger.error(e.getMessage(), e);
        }
        return ResponseEntity.notFound().build();
    }

    @PreAuthorize("@preAuthorizeService.signBookCreator(#signBookId, #userEppn)")
    @PostMapping(value = "/add-docs/{signBookId}", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> addDocumentToNewSignRequest(@PathVariable("signBookId") Long signBookId,  @ModelAttribute("userEppn") String userEppn, @ModelAttribute("authUserEppn") String authUserEppn, @RequestParam("multipartFiles") MultipartFile[] multipartFiles, @RequestParam(value = "unzip", defaultValue = "false") boolean unzip, @RequestParam(value = "pdfPassword", required = false) String pdfPassword) throws EsupSignatureIOException {
        logger.info("start add documents");
        if(globalProperties.getPdfOnly() && Arrays.stream(multipartFiles).anyMatch(m -> !isAuthorizedPdfOnlyUpload(m, unzip))) {
            return ResponseEntity.badRequest().body("Seul les fichiers PDF sont autorisés");
        }
        try {
            List<Document> documents = signBookService.addDocumentsToSignBook(signBookId, multipartFiles, authUserEppn, null, false, unzip, pdfPassword);
            return ResponseEntity.ok().body(documents.stream()
                    .map(document -> {
                        Map<String, Object> uploadedDocument = new LinkedHashMap<>();
                        uploadedDocument.put("id", document.getId());
                        uploadedDocument.put("fileName", document.getFileName());
                        uploadedDocument.put("size", document.getSize());
                        uploadedDocument.put("contentType", document.getContentType());
                        return uploadedDocument;
                    })
                    .collect(Collectors.toList()));
        } catch(Exception e) {
            if (NestedExceptionUtils.getMostSpecificCause(e) instanceof org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException) {
                logger.info("PDF opening password required or incorrect for signbook {}", signBookId);
                return ResponseEntity.badRequest().body(Map.of("code", "PDF_PASSWORD_REQUIRED", "message", e.getMessage()));
            }
            logger.warn("Failed to add documents to signbook {}", signBookId, e);
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    @PreAuthorize("@preAuthorizeService.signBookCreator(#signBookId, #userEppn)")
    @PostMapping(value = "/reorder-docs/{signBookId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Void> reorderDocuments(@PathVariable("signBookId") Long signBookId,
                                                  @ModelAttribute("userEppn") String userEppn,
                                                  @RequestBody List<Long> documentIds) {
        signBookService.reorderSignRequestsByDocumentIds(signBookId, documentIds);
        return ResponseEntity.ok().build();
    }

    private boolean isAuthorizedPdfOnlyUpload(MultipartFile multipartFile, boolean unzip) {
        if (Objects.equals(multipartFile.getContentType(), "application/pdf")) {
            return true;
        }
        if (!unzip) {
            return false;
        }
        String originalFilename = multipartFile.getOriginalFilename();
        return (multipartFile.getContentType() != null && multipartFile.getContentType().toLowerCase().contains("zip"))
                || (originalFilename != null && originalFilename.toLowerCase().endsWith(".zip"));
    }

    @PreAuthorize("@preAuthorizeService.signBookManage(#id, #authUserEppn)")
    @DeleteMapping(value = "/silent-delete-signbook/{id}", produces = "text/html")
    public void silentDeleteSignBook(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id) {
        signBookService.deleteDefinitive(id, authUserEppn);
    }

    @DeleteMapping(value = "/silent-delete-workflow/{id}", produces = "text/html")
    @PreAuthorize("@preAuthorizeService.workflowEdit(#id, #authUserEppn)")
    public void silentDeleteWorkflow(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id) throws EsupSignatureRuntimeException {
        workflowService.delete(id);
    }

}
