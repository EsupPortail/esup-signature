package org.esupportail.esupsignature.web.controller.user;

import java.util.Map;
import java.util.LinkedHashMap;
import org.esupportail.esupsignature.exception.EsupSignatureUserException;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.config.certificat.SealCertificatProperties;
import org.esupportail.esupsignature.dto.page.user.signbook.SignBookDateFilters;
import org.esupportail.esupsignature.dto.page.user.signbook.SignBookFullDto;
import org.esupportail.esupsignature.dto.ui.global.UiMessageDto;
import org.esupportail.esupsignature.dto.ws.RecipientWsDto;
import org.esupportail.esupsignature.dto.ws.WorkflowStepDto;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.enums.SignLevel;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.entity.enums.SignType;
import org.esupportail.esupsignature.entity.enums.SignWith;
import org.esupportail.esupsignature.exception.EsupSignatureException;
import org.esupportail.esupsignature.exception.EsupSignatureMailException;
import org.esupportail.esupsignature.exception.EsupSignatureRuntimeException;
import org.esupportail.esupsignature.service.*;
import org.esupportail.esupsignature.service.security.PreAuthorizeService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.SortDefault;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.context.MessageSource;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.stream.Collectors;

@Controller
@RequestMapping("/user/signbooks")
public class SignBookController {

    private static final Logger logger = LoggerFactory.getLogger(SignBookController.class);
    private final GlobalProperties globalProperties;

    @GetMapping("/participant-search")
    public String searchParticipants(@ModelAttribute("userEppn") String userEppn,
                                     @RequestParam(defaultValue = "") String searchString,
                                     @RequestParam(required = false) String recipientsFilter, Model model) {
        model.addAttribute("participants", signBookService.searchParticipants(userEppn, false, null, searchString, recipientsFilter));
        model.addAttribute("recipientsFilter", recipientsFilter);
        return "user/signbooks/includes/participant-filter :: options";
    }

    @GetMapping("/creator-search")
    public String searchCreators(@ModelAttribute("userEppn") String userEppn,
                                 @RequestParam(defaultValue = "") String searchString,
                                 @RequestParam(required = false) String creatorFilter, Model model) {
        model.addAttribute("creators", signBookService.searchCreators(userEppn, false, null, searchString, creatorFilter));
        model.addAttribute("creatorFilter", creatorFilter);
        return "user/signbooks/includes/creator-filter :: options";
    }

    @ModelAttribute("activeMenu")
    public String getActiveMenu() {
        return "signbooks";
    }

    private final CertificatService certificatService;
    private final RecipientService recipientService;
    private final SignWithService signWithService;
    private final LiveWorkflowStepService liveWorkflowStepService;
    private final PreAuthorizeService preAuthorizeService;
    private final WorkflowService workflowService;
    private final SignBookService signBookService;
    private final SignBookSigningService signBookSigningService;
    private final SignRequestService signRequestService;
    private final FormService formService;
    private final MessageSource messageSource;
    private final ReportService reportService;
    private final TagService tagService;

    public SignBookController(RecipientService recipientService, SignWithService signWithService, LiveWorkflowStepService liveWorkflowStepService, PreAuthorizeService preAuthorizeService, WorkflowService workflowService, SignBookService signBookService, SignBookSigningService signBookSigningService, SignRequestService signRequestService, FormService formService, CertificatService certificatService, GlobalProperties globalProperties, MessageSource messageSource, ReportService reportService, TagService tagService) {
        this.recipientService = recipientService;
        this.signWithService = signWithService;
        this.liveWorkflowStepService = liveWorkflowStepService;
        this.preAuthorizeService = preAuthorizeService;
        this.workflowService = workflowService;
        this.signBookService = signBookService;
        this.signBookSigningService = signBookSigningService;
        this.signRequestService = signRequestService;
        this.formService = formService;
        this.certificatService = certificatService;
        this.globalProperties = globalProperties;
        this.messageSource = messageSource;
        this.reportService = reportService;
        this.tagService = tagService;
    }

    @GetMapping(value = {"", "/list-ws"}, produces = "text/html")
    @PreAuthorize("@preAuthorizeService.notInShare(#userEppn, #authUserEppn)")
    public String list(@ModelAttribute("userEppn") String userEppn, @ModelAttribute("authUserEppn") String authUserEppn,
                       @RequestParam(value = "statusFilter", required = false) String statusFilter,
                       @RequestParam(value = "recipientsFilter", required = false) String recipientsFilter,
                       @RequestParam(value = "workflowFilter", required = false) String workflowFilter,
                       @RequestParam(value = "docTitleFilter", required = false) String docTitleFilter,
                       @RequestParam(value = "creatorFilter", required = false) String creatorFilter,
                       @RequestParam(value = "dateFilter", required = false) String dateFilter,
                       @RequestParam(value = "dateOperator", defaultValue = "equal") String dateOperator,
                       @RequestParam(value = "infiniteScrolling", required = false) Boolean infiniteScrolling,
                       @RequestParam(value = "mobileInfiniteScrolling", required = false) Boolean mobileInfiniteScrolling,
                       @PageableDefault(size = 10)
                           @SortDefault.SortDefaults({
                                   @SortDefault(sort = "createDate", direction = Sort.Direction.DESC)
                           })
                           Pageable pageable, @RequestParam Map<String, String> requestParams, HttpServletRequest request, Model model) {
        Map<Long, Long> tagFilters = tagService.getColumnFilters(requestParams);
        model.addAttribute("tagColumns", tagService.getSignBookTagColumns(tagFilters));
        boolean effectiveInfiniteScrolling = Boolean.TRUE.equals(mobileInfiniteScrolling);
        if (!effectiveInfiniteScrolling) {
            if (infiniteScrolling != null) {
                effectiveInfiniteScrolling = infiniteScrolling;
            } else {
                effectiveInfiniteScrolling = Boolean.TRUE.equals(globalProperties.getInfiniteScrolling());
            }
        }
        if(statusFilter == null || statusFilter.equals("all")) statusFilter = "";
        if(workflowFilter != null && (workflowFilter.isEmpty() || workflowFilter.equals("all"))) {
            workflowFilter = null;
        }
        if(creatorFilter != null && (creatorFilter.isEmpty() || creatorFilter.equals("all"))) {
            creatorFilter = null;
        }
        if(docTitleFilter != null && (docTitleFilter.isEmpty() || docTitleFilter.equals("all"))) {
            docTitleFilter = null;
        }
        if(recipientsFilter != null && (recipientsFilter.isEmpty() || recipientsFilter.equals("all"))) {
            recipientsFilter = null;
        }
        model.addAttribute("statusFilter", statusFilter);
        model.addAttribute("infiniteScrolling", effectiveInfiniteScrolling);
        Page<SignBookFullDto> signBooks;
        boolean rowsOnly = request.getServletPath().endsWith("/list-ws");
        if(effectiveInfiniteScrolling && !rowsOnly) {
            signBooks = new PageImpl<>(new ArrayList<>(), pageable, 1);
        } else {
            signBooks = signBookService.getSignBookListItems(userEppn, authUserEppn, statusFilter, recipientsFilter, workflowFilter, docTitleFilter, creatorFilter, dateFilter, dateOperator, SignBookDateFilters.fromRequest(requestParams), pageable, tagService.getTagFilterBranches(tagFilters));
        }
        model.addAttribute("signBooks", signBooks);
        if (rowsOnly) {
            return "user/signbooks/includes/list-elem";
        }
        model.addAttribute("reportNumber", reportService.countByUser(authUserEppn));
        model.addAttribute("nbEmpty", signBookService.countEmpty(userEppn));
        model.addAttribute("nbDeleted", signBookService.nbDeleted(userEppn));
        model.addAttribute("statuses", SignRequestStatus.activeValues());
        model.addAttribute("forms", formService.getFormsByUser(userEppn, authUserEppn));
        model.addAttribute("workflows", workflowService.getWorkflowsByUser(userEppn, authUserEppn));
        List<SealCertificatProperties> sealCertificatPropertieses = certificatService.getAvailableAuthorizedSealCertificatProperties(userEppn);
        List<SignWith> signWiths = signWithService.getAuthorizedSignWiths(userEppn, false);
        model.addAttribute("signWiths", signWiths);
        model.addAttribute("signWithLevels", signWithService.getSignWithLevels(userEppn, signWiths, sealCertificatPropertieses));
        model.addAttribute("expiredSignWiths", signWithService.getExpiredSignWiths(userEppn, signWiths, sealCertificatPropertieses));
        model.addAttribute("sealCertOK", !sealCertificatPropertieses.isEmpty());
        model.addAttribute("workflowFilter", workflowFilter);
        model.addAttribute("docTitleFilter", docTitleFilter);
        model.addAttribute("creatorFilter", creatorFilter);
        model.addAttribute("dateFilter", dateFilter);
        model.addAttribute("dateOperator", dateOperator);
        model.addAttribute("dateFilterParams", requestParams);
        model.addAttribute("recipientsFilter", recipientsFilter);
        model.addAttribute("sealCertificatPropertieses", sealCertificatPropertieses);
        model.addAttribute("signable", true);
        model.addAttribute("currentSignType", SignType.signature);
        LinkedHashSet<String> workflowNames = new LinkedHashSet<>();
        if(statusFilter.isEmpty() && (workflowFilter == null || workflowFilter.equals("Hors circuit"))) {
            workflowNames.addAll(signBookService.getWorkflowNames(userEppn));
        } else if(StringUtils.hasText(workflowFilter)) {
            workflowNames.add(workflowFilter);
        }
        model.addAttribute("creators", signBookService.searchCreators(userEppn, false, null, null, creatorFilter));
        model.addAttribute("participants", signBookService.searchParticipants(userEppn, false, null, null, recipientsFilter));
        model.addAttribute("participantSearchPath", "/user/signbooks/participant-search");
        model.addAttribute("creatorSearchPath", "/user/signbooks/creator-search");
        model.addAttribute("workflowNames", workflowNames);
        model.addAttribute("nbFollowByMe", signRequestService.nbFollowedByMe(userEppn));
        model.addAttribute("nbDraft", signRequestService.getNbDraftSignRequests(userEppn));
        return "user/signbooks/list";
    }

    @GetMapping(value = "/search-doc-titles")
    @PreAuthorize("@preAuthorizeService.notInShare(#userEppn, #authUserEppn)")
    @ResponseBody
    public List<String> searchDocTitles(@ModelAttribute("userEppn") String userEppn, @ModelAttribute("authUserEppn") String authUserEppn,
                       @RequestParam(value = "searchString", required = false) String searchString) {
        return signBookService.getAllDocTitles(userEppn, searchString);
    }

    @GetMapping(value = "/{id}")
    public String show(@ModelAttribute("userEppn") String userEppn, @ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id, HttpServletRequest httpServletRequest, RedirectAttributes redirectAttributes, Model model) {
        Long signRequestId = signBookService.getRedirectSignRequestId(id);
        if(signRequestId != null) {
            if(model.getAttribute("message") != null) {
                redirectAttributes.addFlashAttribute("message", model.getAttribute("message"));
            }
            return "redirect:/user/signrequests/" + signRequestId;
        } else {
            redirectAttributes.addFlashAttribute("message", new UiMessageDto("error", "Cette demande de signature n'est pas conforme car elle est vide, elle peut être supprimée"));
            return "redirect:" + httpServletRequest.getHeader(HttpHeaders.REFERER);
        }
    }

    @PreAuthorize("@preAuthorizeService.signBookView(#id, #userEppn, #authUserEppn)")
    @GetMapping(value = "/{id}/mail")
    public String showMail(@ModelAttribute("userEppn") String userEppn, @ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id, Model model) {
        SignBook signBook = signBookService.getById(id);
        model.addAttribute("signBook", signBook);
        return "mail/email-otp-download";
    }

    @PreAuthorize("@preAuthorizeService.signBookRestore(#id, #authUserEppn)")
    @PostMapping(value = "/restore/{id}", produces = "text/html")
    public String restore(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id, HttpServletRequest httpServletRequest, RedirectAttributes redirectAttributes) {
        signBookService.restore(id, authUserEppn);
        redirectAttributes.addFlashAttribute("message", new UiMessageDto("info", "Restauration effectuée"));
        String referer = httpServletRequest.getHeader(HttpHeaders.REFERER);
        if (StringUtils.hasText(referer)) {
            return "redirect:" + referer;
        }
        return "redirect:/user/signbooks/" + id;
    }

    @PreAuthorize("@preAuthorizeService.signBookDelete(#id, #authUserEppn)")
    @DeleteMapping(value = "/{id}", produces = "text/html")
    public String delete(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id, HttpServletRequest httpServletRequest, RedirectAttributes redirectAttributes) {
        Boolean isDefinitive = signBookService.delete(id, authUserEppn);
        if(isDefinitive != null) {
            if (isDefinitive) {
                redirectAttributes.addFlashAttribute("message", new UiMessageDto("info", "Le document a été supprimé définitivement"));
                if (httpServletRequest.getHeader(HttpHeaders.REFERER).contains("signrequests")) {
                    return "redirect:/user/signbooks";
                } else {
                    return "redirect:" + httpServletRequest.getHeader(HttpHeaders.REFERER);
                }
            } else {
                redirectAttributes.addFlashAttribute("message", new UiMessageDto("info", "Le document a été placé dans la corbeille"));
                return "redirect:" + httpServletRequest.getHeader(HttpHeaders.REFERER);
            }
        } else {
            redirectAttributes.addFlashAttribute("message", new UiMessageDto("warn", "Ce document ne pas être supprimé de la corbeille"));
            return "redirect:" + httpServletRequest.getHeader(HttpHeaders.REFERER);
        }
    }

    @PreAuthorize("@preAuthorizeService.signBookDelete(#id, #authUserEppn)")
    @DeleteMapping(value = "/force-delete/{id}", produces = "text/html")
    public String forceDelete(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id, HttpServletRequest httpServletRequest, RedirectAttributes redirectAttributes) {
        if(signBookService.deleteDefinitive(id, authUserEppn)) {
            redirectAttributes.addFlashAttribute("message", new UiMessageDto("info", "Le document a été supprimé définitivement"));
            return "redirect:/user/signbooks";

        } else {
            redirectAttributes.addFlashAttribute("message", new UiMessageDto("warn", "Le document ne peut pas être supprimé définitivement"));
            return "redirect:" + httpServletRequest.getHeader(HttpHeaders.REFERER);

        }
    }

    @DeleteMapping(value = "/empty-trash", produces = "text/html")
    public String emptyTrash(@ModelAttribute("authUserEppn") String authUserEppn, RedirectAttributes redirectAttributes) {
        signBookService.emptyTrash(authUserEppn);
        redirectAttributes.addFlashAttribute("message", new UiMessageDto("info", "La corbeille a été vidée"));
        return "redirect:/user/signbooks?statusFilter=deleted";
    }

    @PreAuthorize("@preAuthorizeService.signBookUpdate(#id, #authUserEppn)")
    @PutMapping(value = "/update/{id}")
    public String update(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id,
                         @RequestParam String subject,
                         @RequestParam String description,
                         @RequestParam(required = false) List<String> viewers,
                         @RequestParam(defaultValue = "false") boolean updateTags,
                         @RequestParam(required = false) List<Long> tagIds,
                         HttpServletRequest httpServletRequest,
                         RedirectAttributes redirectAttributes) {
        try {
            signBookService.updateSignBook(id, subject, description, viewers, updateTags, tagIds);
        } catch (IllegalArgumentException exception) {
            redirectAttributes.addFlashAttribute("message", new UiMessageDto("danger", messageSource.getMessage(exception.getMessage(), null, LocaleContextHolder.getLocale())));
            return "redirect:/user/signbooks/update/" + id;
        }
        redirectAttributes.addFlashAttribute("message", new UiMessageDto("success", "Modifications enregistrées"));
        String referer = httpServletRequest.getHeader(HttpHeaders.REFERER);
        if (StringUtils.hasText(referer)) {
            return "redirect:" + referer;
        }
        return "redirect:/user/signbooks/update/" + id;
    }

    @PreAuthorize("@preAuthorizeService.signBookUpdate(#id, #authUserEppn)")
    @PostMapping(value = "/add-live-step/{id}")
    public String addStep(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id,
                          @RequestParam(value = "recipientsEmails", required = false) List<String> recipientsEmails,
                          @RequestParam(value = "names", required = false) List<String> names,
                          @RequestParam(value = "firstnames", required = false) List<String> firstnames,
                          @RequestParam(value = "phones", required = false) List<String> phones,
                          @RequestParam(value = "forcesmses", required = false) List<String> forcesmses,
                          @RequestParam("stepNumber") int stepNumber,
                          @RequestParam(name="allSignToComplete", required = false) Boolean allSignToComplete,
                          @RequestParam(name="autoSign", required = false) Boolean autoSign,
                          @RequestParam("signType") SignType signType,
                          @RequestParam("minSignLevel") SignLevel minSignLevel,
                          @RequestParam("maxSignLevel") SignLevel maxSignLevel,
                          HttpServletRequest httpServletRequest,
                          RedirectAttributes redirectAttributes) {
        try {
            List<RecipientWsDto> recipientWsDtos = new ArrayList<>();
            WorkflowStepDto workflowStepDto;
            if(recipientsEmails != null) {
                for (String recipientsEmail : recipientsEmails) {
                    RecipientWsDto recipientWsDto = new RecipientWsDto(recipientsEmail);
                    int index = recipientsEmails.indexOf(recipientsEmail);
                    if (names != null && names.size() > index) {
                        recipientWsDto.setName(names.get(index));
                    }
                    if (firstnames != null && firstnames.size() > index) {
                        recipientWsDto.setFirstName(firstnames.get(index));
                    }
                    if (phones != null && phones.size() > index) {
                        recipientWsDto.setPhone(phones.get(index));
                    }
                    if (forcesmses != null && forcesmses.size() > index) {
                        recipientWsDto.setForceSms(Boolean.parseBoolean(forcesmses.get(index)));
                    }
                    recipientWsDtos.add(recipientWsDto);
                }
                workflowStepDto = recipientService.getWorkflowStepDtos(recipientWsDtos).get(0);
            } else {
                workflowStepDto = new WorkflowStepDto();
            }
            workflowStepDto.setAutoSign(autoSign);
            workflowStepDto.setAllSignToComplete(allSignToComplete);
            workflowStepDto.setSignType(signType);
            workflowStepDto.setMinSignLevel(minSignLevel);
            workflowStepDto.setMaxSignLevel(maxSignLevel);
            signBookService.addLiveStep(id, workflowStepDto , stepNumber, authUserEppn);
            redirectAttributes.addFlashAttribute("message", new UiMessageDto("success", "Étape ajoutée"));
        } catch (Exception e) {
            logger.debug(e.getMessage(), e);
            redirectAttributes.addFlashAttribute("message", new UiMessageDto("error", e.getMessage()));
        }

        String referer = httpServletRequest.getHeader(HttpHeaders.REFERER);
        if (StringUtils.hasText(referer)) {
            return "redirect:" + referer;
        }

        Long signRequestId = signBookService.getRedirectSignRequestId(id);
        if (signRequestId != null) {
            return "redirect:/user/signrequests/" + signRequestId;
        }

        return "redirect:/user/signbooks/update/" + id;
    }

    @PreAuthorize("@preAuthorizeService.signBookUpdate(#id, #authUserEppn)")
    @DeleteMapping(value = "/remove-live-step/{id}/{step}")
    public String removeStep(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id, @PathVariable("step") Integer step, HttpServletRequest httpServletRequest, RedirectAttributes redirectAttributes) {
        String result = signBookService.removeStep(id, step, authUserEppn);
        if (result == null) {
            redirectAttributes.addFlashAttribute("message", new UiMessageDto("info", "L'étape a été supprimés"));
        } else {
            redirectAttributes.addFlashAttribute("message", new UiMessageDto("warn", result));
        }

        String referer = httpServletRequest.getHeader(HttpHeaders.REFERER);
        if (StringUtils.hasText(referer)) {
            return "redirect:" + referer;
        }

        Long signRequestId = signBookService.getRedirectSignRequestId(id);
        if (signRequestId != null) {
            return "redirect:/user/signrequests/" + signRequestId;
        }

        return "redirect:/user/signbooks/update/" + id;
    }

    @PreAuthorize("@preAuthorizeService.signBookManage(#id, #authUserEppn)")
    @PostMapping(value = "/add-workflow/{id}")
    public String addWorkflow(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id,
                          @RequestParam(value = "workflowSignBookId") Long workflowSignBookId) throws EsupSignatureRuntimeException, EsupSignatureException {
        SignBook signBook = signBookService.getById(id);
        signBookService.addWorkflowToSignBook(signBook, authUserEppn, workflowSignBookId);
        Long signRequestId = signBookService.getRedirectSignRequestId(id);
        if (signRequestId == null) {
            return "redirect:/user/signbooks/" + id;
        }
        return "redirect:/user/signrequests/" + signRequestId + "?form";
    }

    @PreAuthorize("@preAuthorizeService.signBookManage(#id, #authUserEppn)")
    @PostMapping(value = "/add-docs/{id}")
    public String addDocumentToNewSignRequest(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id,
                                              @RequestParam("multipartFiles") MultipartFile[] multipartFiles,
                                              @RequestParam(value = "unzip", defaultValue = "false") boolean unzip,
                                              RedirectAttributes redirectAttributes) {
        try {
            signBookService.addDocumentsToSignBook(id, multipartFiles, authUserEppn, null, false, unzip);
            redirectAttributes.addFlashAttribute("message", new UiMessageDto("info", "Ajout effectuée"));
        } catch(Exception e) {
            redirectAttributes.addFlashAttribute("message", new UiMessageDto("error", e.getMessage()));
        }
        Long signRequestId = signBookService.getRedirectSignRequestId(id);
        if (signRequestId == null) {
            return "redirect:/user/signbooks/" + id;
        }
        return "redirect:/user/signrequests/" + signRequestId + "?form";
    }

    @PreAuthorize("@preAuthorizeService.signBookManage(#id, #authUserEppn)")
    @PostMapping(value = "/pending/{id}")
    public String pending(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id,
                          HttpServletRequest request, RedirectAttributes redirectAttributes) throws EsupSignatureRuntimeException {
        Map<String, String> selections = new LinkedHashMap<>();
        request.getParameterMap().forEach((key, values) -> {
            if (key.startsWith("allowedExternalAuths-")) {
                selections.put(key, String.join(",", values));
            }
        });
        try {
            signBookService.pendingSignBook(authUserEppn, id, selections);
        } catch (EsupSignatureUserException exception) {
            redirectAttributes.addFlashAttribute("message", new UiMessageDto("error", exception.getMessage()));
        }
        return "redirect:/user/signbooks/" + id;
    }

    @PostMapping("/{signBookId}/resume")
    @PreAuthorize("@preAuthorizeService.notInShare(#userEppn, #authUserEppn)")
    public String resume(@PathVariable Long signBookId, @RequestParam int numStep,
                         @RequestParam(required = false) String comment,
                         @RequestParam(required = false) Long signRequestId,
                         @ModelAttribute("userEppn") String userEppn,
                         @ModelAttribute("authUserEppn") String authUserEppn,
                         RedirectAttributes redirectAttributes) {
        try {
            Long destination = signBookService.resumeSignBook(signBookId, numStep, comment, authUserEppn, signRequestId);
            redirectAttributes.addFlashAttribute("message", new UiMessageDto("success",
                    messageSource.getMessage("signbook.resume.success", null, LocaleContextHolder.getLocale())));
            return "redirect:/user/signrequests/" + destination;
        } catch (EsupSignatureMailException e) {
            redirectAttributes.addFlashAttribute("message", new UiMessageDto("warning", e.getMessage()));
        } catch (EsupSignatureRuntimeException e) {
            redirectAttributes.addFlashAttribute("message", new UiMessageDto("error", e.getMessage()));
        } catch (org.springframework.security.access.AccessDeniedException e) {
            throw e;
        } catch (RuntimeException e) {
            logger.error("Unable to resume signbook {}", signBookId, e);
            redirectAttributes.addFlashAttribute("message", new UiMessageDto("error",
                    messageSource.getMessage("signbook.resume.failed", null, LocaleContextHolder.getLocale())));
        }
        return "redirect:/user/signbooks/" + signBookId;
    }

    @PreAuthorize("@preAuthorizeService.signBookManage(#id, #authUserEppn)")
    @PostMapping(value = "/{id}/auto-sign/{liveWorkflowStepId}/reset")
    public String resetAutoSignStatus(@ModelAttribute("authUserEppn") String authUserEppn,
                                      @PathVariable("id") Long id,
                                      @PathVariable("liveWorkflowStepId") Long liveWorkflowStepId,
                                      HttpServletRequest httpServletRequest,
                                      RedirectAttributes redirectAttributes) {
        try {
            boolean success = signBookService.resetAutoSignStatus(id, liveWorkflowStepId, authUserEppn);
            String messageKey = success ? "autosign.reset.success" : "autosign.reset.failed";
            String messageType = success ? "success" : "error";
            redirectAttributes.addFlashAttribute("message", new UiMessageDto(messageType, messageSource.getMessage(messageKey, null, LocaleContextHolder.getLocale())));
        } catch (RuntimeException e) {
            logger.error("Unable to reset automatic signature for step {}", liveWorkflowStepId, e);
            redirectAttributes.addFlashAttribute("message", new UiMessageDto("error", messageSource.getMessage("autosign.reset.failed", null, LocaleContextHolder.getLocale())));
        }
        String referer = httpServletRequest.getHeader(HttpHeaders.REFERER);
        return StringUtils.hasText(referer) ? "redirect:" + referer : "redirect:/user/signbooks/" + id;
    }

    @PreAuthorize("@preAuthorizeService.signBookView(#id, #authUserEppn, #authUserEppn)")
    @PostMapping(value = "/toggle/{id}", produces = "text/html")
    public String toggle(@ModelAttribute("authUserEppn") String authUserEppn,
                         @PathVariable("id") Long id, HttpServletRequest httpServletRequest, RedirectAttributes redirectAttributes) {
        if(signBookService.toggleHideSignBook(id, authUserEppn)) {
            redirectAttributes.addFlashAttribute("message", new UiMessageDto("info", "La demande à été masquée"));
        } else {
            redirectAttributes.addFlashAttribute("message", new UiMessageDto("info", "La demande est de nouveau visible"));
        }
        return "redirect:" + httpServletRequest.getHeader(HttpHeaders.REFERER);
    }

    @GetMapping(value = "/download-multiple", produces = "application/zip")
    @ResponseBody
    public ResponseEntity<?> downloadMultiple(
            @ModelAttribute("authUserEppn") String authUserEppn, @RequestParam List<Long> ids, HttpServletResponse httpServletResponse) {
        try {
            for(Long id : ids) {
                if(!preAuthorizeService.signBookView(id, authUserEppn, authUserEppn)) {
                    throw new EsupSignatureException("access denied");
                }
            }
            signBookService.getMultipleSignedDocuments(ids, httpServletResponse);
            return ResponseEntity.ok().build();

        } catch (Exception e) {
            logger.debug("error while downloading multiple documents " + ids.stream().map(String::valueOf).collect(Collectors.joining(",")), e);
            return ResponseEntity
                    .status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new UiMessageDto("error", e.getMessage()));
        }
    }

    @PostMapping(value = "/mass-sign-preview", produces = "text/html")
    public String previewMassSign(@ModelAttribute("userEppn") String userEppn,
                                  @ModelAttribute("authUserEppn") String authUserEppn,
                                  @RequestParam String ids, @RequestParam(defaultValue = "") String signWith, Model model) throws IOException {
        model.addAttribute("pendingSignWith", signWith.isBlank());
        model.addAttribute("preview", signBookService.previewMassSign(userEppn, authUserEppn, ids, signWith));
        return "user/signbooks/mass-sign-preview :: content";
    }

    @PostMapping(value = "/mass-sign")
    public ResponseEntity<String> massSign(@ModelAttribute("userEppn") String userEppn,
                                           @ModelAttribute("authUserEppn") String authUserEppn,
                                           @RequestParam String ids,
                                           @RequestParam(value = "password", required = false) String password,
                                           @RequestParam(value = "signWith", required = false) String signWith,
                                           @RequestParam(value = "sealCertificat", required = false) String sealCertificat,
                                           HttpSession httpSession) throws EsupSignatureRuntimeException, IOException {
        String error = signBookSigningService.initMassSign(userEppn, authUserEppn, ids, httpSession, password, signWith, sealCertificat);
        if(error == null) {
            return new ResponseEntity<>(HttpStatus.OK);
        } else {
            return new ResponseEntity<>(error, HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }

    @GetMapping(value = "/download-multiple-with-report", produces = "application/zip")
    @ResponseBody
    public void downloadMultipleWithReport(@ModelAttribute("authUserEppn") String authUserEppn, @RequestParam List<Long> ids, HttpServletRequest httpServletRequest, HttpServletResponse httpServletResponse) throws IOException {
        for (Long id : ids) {
            if (!preAuthorizeService.signBookView(id, authUserEppn, authUserEppn)) {
                throw new AccessDeniedException("signBookId");
            }
        }
        httpServletResponse.setContentType("application/zip");
        httpServletResponse.setStatus(HttpServletResponse.SC_OK);
        httpServletResponse.setHeader("Content-Disposition", "attachment; filename=\"download.zip\"");
        try {
            signBookService.getMultipleSignedDocumentsWithReport(ids, httpServletRequest, httpServletResponse);
        } catch (Exception e) {
            logger.error("error while downloading multiple documents " + ids.stream().map(String::valueOf).collect(Collectors.joining(",")) , e);
        }
        httpServletResponse.flushBuffer();
    }

    @PostMapping(value = "/delete-multiple", consumes = {"application/json"})
    @ResponseBody
    public ResponseEntity<Boolean> deleteMultiple(@ModelAttribute("authUserEppn") String authUserEppn, @RequestBody List<Long> ids, RedirectAttributes redirectAttributes) {
        boolean failed = false;
        for(Long id : ids) {
            if(preAuthorizeService.signBookDelete(id, authUserEppn)) {
                try {
                    signBookService.delete(id, authUserEppn);
                } catch (EsupSignatureRuntimeException e) {
                    failed = true;
                    logger.warn("error while deleting signBookLight : " + id, e);
                }

            }
        }
        if (failed) {
            return new ResponseEntity<>(false, HttpStatus.INTERNAL_SERVER_ERROR);
        }
        redirectAttributes.addFlashAttribute("message", new UiMessageDto("info", "Suppression effectuée"));
        return new ResponseEntity<>(true, HttpStatus.OK);
    }

    @PostMapping(value = "/restore-multiple", consumes = {"application/json"})
    @ResponseBody
    public ResponseEntity<Boolean> restoreMultiple(@ModelAttribute("authUserEppn") String authUserEppn, @RequestBody List<Long> ids, RedirectAttributes redirectAttributes) {
        boolean failed = false;
        for(Long id : ids) {
            if(preAuthorizeService.signBookRestore(id, authUserEppn)) {
                try {
                    signBookService.restore(id, authUserEppn);
                } catch (EsupSignatureRuntimeException e) {
                    failed = true;
                    logger.warn("error while restoring signBook : " + id, e);
                }
            }
        }
        if (failed) {
            return new ResponseEntity<>(false, HttpStatus.INTERNAL_SERVER_ERROR);
        }
        redirectAttributes.addFlashAttribute("message", new UiMessageDto("info", "Restauration effectuée"));
        return new ResponseEntity<>(true, HttpStatus.OK);
    }

    @PostMapping(value = "/update-recipients/{id}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(security = @SecurityRequirement(name = "x-api-key"), description = "Modifier les destinataires d'une étape de demande de signature")
    @PreAuthorize("@preAuthorizeService.signBookUpdate(#id, #authUserEppn)")
    public String updateRecipients(@PathVariable Long id,
                                   @ModelAttribute("authUserEppn") String authUserEppn,
                                   @ModelAttribute("xApiKey") @Parameter(hidden = true) String xApiKey,
                                   @RequestParam(value = "recipientsEmails", defaultValue = "") List<String> recipientsEmails,
                                   @RequestParam(value = "names", required = false) List<String> names,
                                   @RequestParam(value = "firstnames", required = false) List<String> firstnames,
                                   @RequestParam(value = "phones", required = false) List<String> phones,
                                   @RequestParam(value = "forcesmses", required = false) List<String> forcesmses,
                                   @RequestParam Integer stepNumber,
                                   @RequestParam(required = false) SignLevel minSignLevel,
                                   @RequestParam(required = false) SignLevel maxSignLevel,
                                   @RequestParam(defaultValue = "false") boolean allSignToComplete,
                                   HttpServletRequest httpServletRequest,
                                   RedirectAttributes redirectAttributes) {
        List<RecipientWsDto> recipientWsDtos = new ArrayList<>();
        for(String recipientsEmail: recipientsEmails) {
            RecipientWsDto recipientWsDto = new RecipientWsDto(recipientsEmail);
            int index = recipientsEmails.indexOf(recipientsEmail);
            if (names != null && names.size() > index) {
                recipientWsDto.setName(names.get(index));
            }
            if(firstnames != null && firstnames.size() > index) {
                recipientWsDto.setFirstName(firstnames.get(index));
            }
            if(phones != null && phones.size() > index) {
                recipientWsDto.setPhone(phones.get(index));
            }
            if(forcesmses != null && forcesmses.size() > index) {
                recipientWsDto.setForceSms(Boolean.parseBoolean(forcesmses.get(index)));
            }
            recipientWsDtos.add(recipientWsDto);
        }
        try {
            liveWorkflowStepService.replaceRecipientsToWorkflowStep(id, stepNumber, recipientWsDtos, authUserEppn, minSignLevel, maxSignLevel, allSignToComplete);
        } catch (EsupSignatureException | EsupSignatureRuntimeException e) {
            redirectAttributes.addFlashAttribute("message", new UiMessageDto("error", e.getMessage()));
        }

        String referer = httpServletRequest.getHeader(HttpHeaders.REFERER);
        if (StringUtils.hasText(referer)) {
            return "redirect:" + referer;
        }

        Long signRequestId = signBookService.getRedirectSignRequestId(id);
        if (signRequestId != null) {
            return "redirect:/user/signrequests/" + signRequestId;
        }

        return "redirect:/user/signbooks/update/" + id;
    }

    @PreAuthorize("@preAuthorizeService.signBookManage(#id, #authUserEppn)")
    @PostMapping(value = "/add-viewers/{id}")
    public String addViewers(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id,
                             @RequestParam(required = false) List<String> viewers,
                             RedirectAttributes redirectAttributes) {
        signBookService.addViewers(id, viewers, true);
        redirectAttributes.addFlashAttribute("message", new UiMessageDto("success", "Observateurs ajoutés"));
        return "redirect:/user/signbooks/" + id;
    }
}
