package org.esupportail.esupsignature.web.controller.admin;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import org.esupportail.esupsignature.service.utils.RgaaAuditService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.IOException;
import java.security.Principal;
import java.util.Map;
import java.util.List;
import java.util.LinkedHashMap;

@Controller
@RequestMapping("/admin/rgaa")
@PreAuthorize("hasRole('ROLE_ADMIN')")
public class RgaaAdminController {
    private final RgaaAuditService service;
    private final ObjectMapper mapper;

    public RgaaAdminController(RgaaAuditService service, ObjectMapper mapper) {
        this.service = service;
        this.mapper = mapper;
    }

    @ModelAttribute("adminMenu")
    public String adminMenu() {
        return "active";
    }

    @ModelAttribute("activeMenu")
    public String activeMenu() {
        return "rgaa";
    }

    @GetMapping
    public String dashboard(@RequestParam(required = false) String state,
                            @RequestParam(required = false) String criterion,
                            @RequestParam(defaultValue = "all") String filter,
                            @RequestParam(defaultValue = "") String theme,
                            @RequestParam(defaultValue = "false") boolean auditOnly, Model model) {
        String selectedTheme = theme;
        if (!selectedTheme.matches("(?:[1-9]|1[0-3])(?:\\.[1-9][0-9]*)?")) {
            selectedTheme = "1";
        }
        try {
            ObjectNode matrix = service.matrix(auditOnly);
            matrix.set("allCriteria", matrix.path("criteria"));
            if (selectedTheme.contains(".")) {
                boolean known = false;
                for (JsonNode row : matrix.path("allCriteria")) {
                    known |= selectedTheme.equals(row.path("id").asText());
                }
                if (!known) {
                    selectedTheme = "1";
                }
            }
            ArrayNode criteria = mapper.createArrayNode();
            for (JsonNode row : matrix.path("criteria")) {
                if (row.path("id").asText().equals(selectedTheme) || row.path("id").asText().startsWith(selectedTheme + ".")) {
                    criteria.add(row);
                }
            }
            matrix.set("criteria", criteria);
            model.addAttribute("audit", asMap(matrix));
        } catch (IOException e) {
            model.addAttribute("rgaaError", "rgaa.admin.error.storage");
        }
        model.addAttribute("auditOnly", auditOnly);
        model.addAttribute("filter", filter);
        model.addAttribute("theme", selectedTheme);
        return "admin/rgaa/update";
    }

    public String edit(@RequestParam(required = false) String state,
                       @RequestParam(required = false) String criterion, Model model) {
        try {
            model.addAttribute("audit", asMap(service.editor(state, criterion)));
            model.addAttribute("selectedCriterion", criterion);
            model.addAttribute("filter", "all");
            model.addAttribute("theme", "");
        } catch (IOException e) {
            model.addAttribute("rgaaError", "rgaa.admin.error.storage");
        } catch (IllegalArgumentException e) {
            model.addAttribute("rgaaError", e.getMessage());
        }
        return "admin/rgaa/update";
    }

    @GetMapping("/criterion")
    public String criterion(@RequestParam(required = false) String state, @RequestParam String criterion, Model model) {
        edit(state, criterion, model);
        return "admin/rgaa/criterion :: editor";
    }

    @GetMapping("/referentiel")
    public String reference(@RequestParam(defaultValue = "") String theme,
                            @RequestParam(defaultValue = "all") String mode, Model model) {
        ObjectNode reference = service.reference();
        String selectedTheme = theme;
        if (!selectedTheme.matches("(?:[1-9]|1[0-3])(?:\\.[1-9][0-9]*)?")) {
            selectedTheme = "";
        }
        String selectedMode = mode;
        if (!List.of("all", "axe", "custom", "manual", "full", "planned").contains(selectedMode)) {
            selectedMode = "all";
        }
        ArrayNode tests = mapper.createArrayNode();
        for (JsonNode test : reference.path("tests")) {
            boolean matchesTheme = selectedTheme.isEmpty() || test.path("criterion").asText().equals(selectedTheme)
                    || test.path("criterion").asText().startsWith(selectedTheme + ".");
            boolean matchesMode = "all".equals(selectedMode) || test.path(selectedMode).asBoolean();
            if ("planned".equals(selectedMode)) {
                matchesMode = test.has("plannedKey");
            }
            if (matchesTheme && matchesMode) {
                tests.add(test);
            }
        }
        reference.set("tests", tests);
        reference.put("visible", tests.size());
        reference.put("theme", selectedTheme);
        reference.put("mode", selectedMode);
        model.addAttribute("reference", asMap(reference));
        return "admin/rgaa/reference";
    }

    @GetMapping("/cell")
    public String cell(@RequestParam String page, @RequestParam String test,
                       @RequestParam(defaultValue = "false") boolean auditOnly, Model model) throws IOException {
        model.addAttribute("cell", asMap(service.cell(page, test, auditOnly)));
        return "admin/rgaa/cell :: content";
    }

    @PostMapping("/cell")
    public String saveCell(@RequestParam String page, @RequestParam String test,
                           @RequestParam Map<String, String> values, Principal principal, Model model) throws IOException {
        try {
            service.saveCell(page, test, values, principal.getName());
            model.addAttribute("rgaaSaved", true);
            model.addAttribute("audit", Map.of("summary", asMap(service.assessment())));
        } catch (IllegalArgumentException e) {
            model.addAttribute("rgaaError", e.getMessage());
            model.addAttribute("submitted", values);
        }
        model.addAttribute("cell", asMap(service.cell(page, test)));
        return "admin/rgaa/cell-result";
    }

    @PostMapping
    public String submit(@RequestParam String state, @RequestParam String criterion,
                         @RequestParam String revision, @RequestParam Map<String, String> values,
                         @RequestParam(required = false) List<String> pages,
                         @RequestHeader(value = "HX-Request", defaultValue = "false") boolean partial,
                         Principal principal, Model model, RedirectAttributes redirect) {
        Map<String, String> submitted = new LinkedHashMap<>(values);
        if (pages != null) {
            submitted.put("selectedPages", mapper.valueToTree(pages).toString());
        }
        String view = save(state, criterion, revision, submitted, principal, model, redirect);
        if (partial) {
            if (view.startsWith("redirect:")) {
                edit(state, criterion, model);
                model.addAttribute("rgaaSaved", true);
            }
            model.addAttribute("rgaaInline", true);
            return "admin/rgaa/review-result";
        }
        return view;
    }

    public String save(@RequestParam String state, @RequestParam String criterion,
                       @RequestParam String revision, @RequestParam Map<String, String> values,
                       Principal principal, Model model, RedirectAttributes redirect) {
        try {
            service.save(state, criterion, revision, values, principal.getName());
        } catch (IOException | IllegalArgumentException e) {
            edit(state, criterion, model);
            if (e instanceof IOException) {
                model.addAttribute("rgaaError", "rgaa.admin.error.storage");
            } else {
                model.addAttribute("rgaaError", e.getMessage());
            }
            model.addAttribute("submitted", values);
            return "admin/rgaa/update";
        }
        redirect.addFlashAttribute("rgaaSaved", true);
        return "redirect:" + UriComponentsBuilder.fromPath("/admin/rgaa")
                .queryParam("state", state).queryParam("criterion", criterion).build().encode().toUriString();
    }

    @GetMapping("/export")
    public ResponseEntity<byte[]> export() throws IOException {
        return ResponseEntity.ok().contentType(MediaType.valueOf("application/ld+json"))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"rgaa-reviews.json\"")
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(mapper.writerWithDefaultPrettyPrinter().writeValueAsBytes(service.exportReviews()));
    }

    @GetMapping("/export-correction")
    public ResponseEntity<byte[]> exportCorrection() throws IOException {
        return ResponseEntity.ok().contentType(MediaType.valueOf("application/ld+json"))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"rgaa-correction.jsonld\"")
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(mapper.writeValueAsBytes(service.exportCorrectionCompact()));
    }

    @GetMapping("/export-correction-complete")
    public ResponseEntity<byte[]> exportCorrectionComplete() throws IOException {
        return ResponseEntity.ok().contentType(MediaType.valueOf("application/ld+json"))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"rgaa-correction-complete.jsonld\"")
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(mapper.writerWithDefaultPrettyPrinter().writeValueAsBytes(service.exportCorrection()));
    }

    private Map<String, Object> asMap(ObjectNode value) {
        return mapper.convertValue(value, new TypeReference<Map<String, Object>>() {});
    }
}
