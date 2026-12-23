package org.esupportail.esupsignature.web.controller.user;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.io.IOUtils;
import org.esupportail.esupsignature.dto.page.user.signbook.SignBookDateFilters;
import org.esupportail.esupsignature.dto.page.user.signbook.SignBookFullDto;
import org.esupportail.esupsignature.dto.projection.jpa.SignRequestWorkflowProjectionDto;
import org.esupportail.esupsignature.dto.ui.global.UiMessageDto;
import org.esupportail.esupsignature.entity.Data;
import org.esupportail.esupsignature.entity.Form;
import org.esupportail.esupsignature.entity.Tag;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.Workflow;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.exception.EsupSignatureException;
import org.esupportail.esupsignature.service.*;
import org.esupportail.esupsignature.service.export.DataExportService;
import org.esupportail.esupsignature.service.export.WorkflowExportService;
import org.esupportail.esupsignature.service.security.PreAuthorizeService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.SortDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.io.InputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.stream.Collectors;

@RequestMapping("user/manage")
@Controller
public class ManageController {

    private static final Logger logger = LoggerFactory.getLogger(ManageController.class);

    @ModelAttribute("activeMenu")
    public String getActiveMenu() {
        return "manage";
    }

    private static final byte[] EXCEL_UTF8_HACK = new byte[] { (byte)0xEF, (byte)0xBB, (byte)0xBF};

    private final DataExportService dataExportService;
    private final DataService dataService;
    private final SignBookService signBookService;
    private final FormService formService;
    private final UserService userService;
    private final WorkflowService workflowService;
    private final WorkflowExportService workflowExportService;
    private final SignRequestService signRequestService;
    private final ChartsService chartsService;
    private final PreAuthorizeService preAuthorizeService;
    private final TagService tagService;

    public ManageController(DataExportService dataExportService, DataService dataService, SignBookService signBookService, FormService formService, UserService userService, WorkflowService workflowService, WorkflowExportService workflowExportService, SignRequestService signRequestService, ChartsService chartsService, PreAuthorizeService preAuthorizeService, TagService tagService) {
        this.dataExportService = dataExportService;
        this.dataService = dataService;
        this.signBookService = signBookService;
        this.formService = formService;
        this.userService = userService;
        this.workflowService = workflowService;
        this.workflowExportService = workflowExportService;
        this.signRequestService = signRequestService;
        this.chartsService = chartsService;
        this.preAuthorizeService = preAuthorizeService;
        this.tagService = tagService;
    }


    @GetMapping
    public String index(@ModelAttribute("authUserEppn") String authUserEppn, Model model) {
        List<Form> managedForms = formService.getFormByManagersContains(authUserEppn);
        Set<Long> managedFormWorkflowIds = managedForms.stream()
                .map(Form::getWorkflow)
                .filter(Objects::nonNull)
                .map(Workflow::getId)
                .collect(Collectors.toSet());
        model.addAttribute("managedFormWorkflowIds", managedFormWorkflowIds);
        List<Workflow> workflows = workflowService.getWorkflowsForManagement(authUserEppn, managedFormWorkflowIds);
        model.addAttribute("managedWorkflows", workflows);
        model.addAttribute("managedTags", workflows.stream()
                .flatMap(workflow -> workflow.getTags().stream())
                .distinct()
                .sorted(Comparator.comparing(Tag::getName, String.CASE_INSENSITIVE_ORDER))
                .toList());
        Map<Long, Map<String, Integer>> workflowSignBooksCounts = new HashMap<>();
        for (Workflow workflow : workflows) {
            workflowSignBooksCounts.put(workflow.getId(), chartsService.getWorkflowSignBooksCounts(workflow.getId()));
        }
        model.addAttribute("workflowSignBooksCounts", workflowSignBooksCounts);
        return "user/manage/list";
    }

    @PreAuthorize("@preAuthorizeService.workflowManage(#id, #authUserEppn)")
    @GetMapping("/workflow/{id}/signbooks/participant-search")
    public String searchParticipants(@PathVariable Long id, @ModelAttribute("authUserEppn") String authUserEppn, @ModelAttribute("userEppn") String userEppn,
                                     @RequestParam(defaultValue = "") String searchString,
                                     @RequestParam(required = false) String recipientsFilter, Model model) {
        model.addAttribute("participants", signBookService.searchParticipants(userEppn, false, id, searchString, recipientsFilter));
        model.addAttribute("recipientsFilter", recipientsFilter);
        return "user/signbooks/includes/participant-filter :: options";
    }

    @PreAuthorize("@preAuthorizeService.workflowManage(#id, #authUserEppn)")
    @GetMapping("/workflow/{id}/signbooks/creator-search")
    public String searchCreators(@PathVariable Long id, @ModelAttribute("userEppn") String userEppn,
                                 @ModelAttribute("authUserEppn") String authUserEppn,
                                 @RequestParam(defaultValue = "") String searchString,
                                 @RequestParam(required = false) String creatorFilter, Model model) {
        model.addAttribute("creators", signBookService.searchCreators(userEppn, false, id, searchString, creatorFilter));
        model.addAttribute("creatorFilter", creatorFilter);
        model.addAttribute("creatorEmail", true);
        return "user/signbooks/includes/creator-filter :: options";
    }

    @PreAuthorize("@preAuthorizeService.workflowManage(#id, #authUserEppn)")
    @GetMapping(value = {"/workflow/{id}/signbooks", "/workflow/{id}/signbooks/list-ws"}, produces = "text/html")
    public String list(@ModelAttribute("userEppn") String userEppn, @ModelAttribute("authUserEppn") String authUserEppn,
                       @RequestParam(value = "statusFilter", required = false) String statusFilter,
                       @RequestParam(value = "recipientsFilter", required = false) String recipientsFilter,
                       @RequestParam(value = "docTitleFilter", required = false) String docTitleFilter,
                       @RequestParam(value = "creatorFilter", required = false) String creatorFilter,
                       @RequestParam(value = "dateFilter", required = false) String dateFilter,
                       @RequestParam(value = "dateOperator", defaultValue = "equal") String dateOperator,
                       @RequestParam(value = "infiniteScrolling", required = false) Boolean infiniteScrolling,
                       @RequestParam(value = "hided", required = false, defaultValue = "false") Boolean hided,
                       @SortDefault(value = "createDate", direction = Sort.Direction.DESC) @PageableDefault(size = 10) Pageable pageable, @PathVariable Long id,
                       @RequestParam Map<String, String> requestParams, HttpServletRequest request, Model model) {
        SignRequestStatus signRequestStatus = null;
        if(StringUtils.hasText(statusFilter) && !statusFilter.equals("all")) {
            signRequestStatus = SignRequestStatus.valueOf(statusFilter);
        }
        if(creatorFilter == null || creatorFilter.isEmpty() || creatorFilter.equals("all")) {
            creatorFilter = "%";
        }
        if(docTitleFilter != null && (docTitleFilter.isEmpty() || docTitleFilter.equals("all"))) {
            docTitleFilter = null;
        }
        if(recipientsFilter != null && (recipientsFilter.isEmpty() || recipientsFilter.equals("all"))) {
            recipientsFilter = null;
        }
        Workflow workflow = workflowService.getById(id);
        Map<Long, Long> tagFilters = tagService.getColumnFilters(requestParams);
        model.addAttribute("tagColumns", tagService.getSignBookTagColumns(tagFilters));
        boolean rowsOnly = request.getServletPath().endsWith("/list-ws");
        boolean effectiveInfiniteScrolling = Boolean.TRUE.equals(model.getAttribute("infiniteScrolling"));
        if (infiniteScrolling != null) {
            effectiveInfiniteScrolling = infiniteScrolling;
        }
        model.addAttribute("manageSignBooks", true);
        model.addAttribute("signbooksMode", "manage");
        model.addAttribute("signbooksPath", "/user/manage/workflow/" + id + "/signbooks");
        model.addAttribute("workflow", workflow);
        model.addAttribute("statusFilter", statusFilter);
        model.addAttribute("hided", hided);
        Page<SignBookFullDto> signBooks;
        if (rowsOnly || !effectiveInfiniteScrolling) {
            signBooks = signBookService.getSignBooksForManagersListItems(signRequestStatus, recipientsFilter,
                    workflow.getId(), docTitleFilter, creatorFilter, dateFilter, dateOperator, SignBookDateFilters.fromRequest(requestParams), pageable, authUserEppn, hided, tagService.getTagFilterBranches(tagFilters));
        } else {
            signBooks = new PageImpl<>(List.of(), pageable, 1);
        }
        model.addAttribute("signBooks", signBooks);
        if (rowsOnly) {
            return "user/signbooks/includes/list-elem";
        }
        model.addAttribute("infiniteScrolling", effectiveInfiniteScrolling);
        model.addAttribute("statuses", SignRequestStatus.activeValues());
        model.addAttribute("docTitleFilter", docTitleFilter);
        model.addAttribute("dateFilter", dateFilter);
        model.addAttribute("dateOperator", dateOperator);
        model.addAttribute("dateFilterParams", requestParams);
        model.addAttribute("recipientsFilter", recipientsFilter);
        model.addAttribute("creatorFilter", creatorFilter);
        model.addAttribute("creators", signBookService.searchCreators(userEppn, false, id, null, creatorFilter));
        model.addAttribute("participants", signBookService.searchParticipants(userEppn, false, id, null, recipientsFilter));
        model.addAttribute("participantSearchPath", "/user/manage/workflow/" + id + "/signbooks/participant-search");
        model.addAttribute("creatorSearchPath", "/user/manage/workflow/" + id + "/signbooks/creator-search");
        model.addAttribute("creatorEmail", true);
        model.addAttribute("chartWorkflowSignBooksStatus", chartsService.getWorkflowSignBooksStatus(id));
        model.addAttribute("form", formService.getActiveFormByWorkflowId(id));
        return "user/signbooks/list";
    }

    @GetMapping(value = "/workflow/{id}/search-doc-titles")
    @PreAuthorize("@preAuthorizeService.notInShare(#userEppn, #authUserEppn) and @preAuthorizeService.workflowManage(#id, #authUserEppn)")
    @ResponseBody
    public List<String> searchDocTitles(@ModelAttribute("userEppn") String userEppn, @ModelAttribute("authUserEppn") String authUserEppn,
                @PathVariable Long id, @RequestParam(value = "searchString", required = false) String searchString) {
        return signBookService.getSignBooksForManagersSubjects(id, searchString);
    }

    @GetMapping(value = "/form/{id}/datas/csv", produces="text/csv")
    public ResponseEntity<Void> getFormDatasCsv(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable Long id, HttpServletResponse response) {
        Form form;
        try {
            form = formService.getById(id);
        } catch (NoSuchElementException e) {
            return new ResponseEntity<>(HttpStatus.NOT_FOUND);
        }
        if(form.getWorkflow() == null || !preAuthorizeService.workflowManage(form.getWorkflow().getId(), authUserEppn)) {
            return new ResponseEntity<>(HttpStatus.UNAUTHORIZED);
        }
        try {
            response.setContentType("text/csv; charset=utf-8");
            response.setHeader("Content-Disposition", "inline; filename=" + URLEncoder.encode(form.getName().replace(" ", "-"), StandardCharsets.UTF_8.toString()) + ".csv");
            response.getOutputStream().write(EXCEL_UTF8_HACK);
            InputStream csvInputStream = dataExportService.getCsvDatasFromForm(form);
            IOUtils.copy(csvInputStream, response.getOutputStream());
            return new ResponseEntity<>(HttpStatus.OK);
        } catch (Exception e) {
            logger.error("get file error", e);
        }
        return new ResponseEntity<>(HttpStatus.INTERNAL_SERVER_ERROR);
    }

    @PreAuthorize("@preAuthorizeService.workflowManage(#id, #authUserEppn)")
    @GetMapping(value = "/workflow/{id}/datas/csv", produces="text/csv")
    public ResponseEntity<Void> getWorkflowDatasCsv(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable Long id, HttpServletResponse response) {
        Workflow workflow = workflowService.getById(id);
        try {
            response.setContentType("text/csv; charset=utf-8");
            response.setHeader("Content-Disposition", "inline; filename=" + URLEncoder.encode(workflow.getName().replace(" ", "-"), StandardCharsets.UTF_8.toString()) + ".csv");
            response.getOutputStream().write(EXCEL_UTF8_HACK);
            InputStream csvInputStream = workflowExportService.getCsvDatasFromWorkflow(Collections.singletonList(workflow));
            IOUtils.copy(csvInputStream, response.getOutputStream());
            return new ResponseEntity<>(HttpStatus.OK);
        } catch (Exception e) {
            logger.error("get file error", e);
        }
        return new ResponseEntity<>(HttpStatus.INTERNAL_SERVER_ERROR);
    }

    @GetMapping("/form/{id}/start")
    @PreAuthorize("@preAuthorizeService.formManager(#id, #authUserEppn)")
    public String show(@PathVariable("id") Long id, @ModelAttribute("authUserEppn") String authUserEppn, @RequestParam String createByEmail, RedirectAttributes redirectAttributes) {
        User creator = userService.getUserByEmail(createByEmail);
        Data data = dataService.addData(id, creator.getEppn());
        try {
            Map<String, String> datas = new HashMap<>();
            signBookService.sendForSign(data.getId(), null, null, null,  creator.getEppn(), creator.getEppn(), true, datas, null, null, true, true, null, false, null);
        } catch (EsupSignatureException e) {
            logger.error("error on create form instance", e);
        }
        redirectAttributes.addFlashAttribute("message", new UiMessageDto("info", "Nouveau formulaire envoyé"));
        return "redirect:/user/manage";
    }

    @PreAuthorize("@preAuthorizeService.workflowManage(#workflowId, #authUserEppn)")
    @GetMapping(value = "/workflow/{workflowId}/get-last-file/{signRequestId}")
    public ResponseEntity<Void> getLastFile(@ModelAttribute("userEppn") String userEppn, @ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("workflowId") Long workflowId, @PathVariable("signRequestId") Long signRequestId, HttpServletResponse httpServletResponse) {
        SignRequestWorkflowProjectionDto workflowContext = signRequestService.getWorkflowContext(signRequestId);
        if (workflowContext == null || !workflowId.equals(workflowContext.getWorkflowId())) {
            return ResponseEntity.notFound().build();
        }
        try {
            signRequestService.getToSignFileResponse(signRequestId, "attachment", httpServletResponse, true);
            return ResponseEntity.ok().build();
        } catch (Exception e) {
            logger.error("get file error", e);
        }
        return ResponseEntity.notFound().build();
    }

}
