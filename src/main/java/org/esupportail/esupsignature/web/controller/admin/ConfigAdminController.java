package org.esupportail.esupsignature.web.controller.admin;

import org.esupportail.esupsignature.service.ConfigService;
import org.esupportail.esupsignature.service.DocumentService;
import org.esupportail.esupsignature.service.SignBookService;
import org.springframework.context.MessageSource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.server.ResponseStatusException;

import java.util.Locale;
import java.util.Set;

@RequestMapping("/admin/configs")
@Controller
public class ConfigAdminController {

    private static final Set<String> DOCUMENT_SETTINGS = Set.of("applicationEmail", "namingTemplate", "namingTemplateArchive",
            "signedSuffix", "fileNameSpacesReplaceBy", "defaultFontSize", "signatureExtraLineHeightFactor",
            "archiveUri", "delayBeforeCleaning", "delayBeforeAnonymization", "trashKeepDelay", "documentsHistoryDelay",
            "sealAllDocs", "sealAuthorizedForSignedFiles", "smsRequired", "userCanChangePhone", "otpValidity");

    private final SignBookService signBookService;
    private final DocumentService documentService;
    private final MessageSource messageSource;

    public ConfigAdminController(ConfigService configService, SignBookService signBookService,
                                 DocumentService documentService, MessageSource messageSource) {
        this.configService = configService;
        this.signBookService = signBookService;
        this.documentService = documentService;
        this.messageSource = messageSource;
    }

    @ModelAttribute("adminMenu")
    String getCurrentMenu() {
        return "active";
    }

    @ModelAttribute("activeMenu")
    public String getActiveMenu() {
        return "configs";
    }

    private final ConfigService configService;

    @GetMapping
    public String list(Model model) {
        model.addAttribute("config", configService.getAdminConfigView());
        return "admin/configs/list";
    }

    @PostMapping("/mapping-filter-group")
    public String addMappingFilterGroup(@RequestParam String group, @RequestParam String filter) {
        configService.addMappingFiltersGroups(group, filter);
        return "redirect:/admin/configs";
    }

    @PutMapping("/mapping-filter-group")
    public String updateMappingFilterGroup(@RequestParam String originalGroup, @RequestParam String group,
                                          @RequestParam String filter, RedirectAttributes redirectAttributes) {
        return mappingUpdateResult(configService.updateMappingFiltersGroups(originalGroup, group, filter),
                redirectAttributes, "es-id-alert-filter-group-mapping-settings");
    }

    @DeleteMapping("/mapping-filter-group")
    public String deleteMappingFilterGroup(@RequestParam String group) {
        configService.deleteMappingFiltersGroups(group);
        return "redirect:/admin/configs";
    }

    @PostMapping("/mapping-group-role")
    public String addMappingGroupRole(@RequestParam String group, @RequestParam String role) {
        configService.addMappingGroupsRoles(group, role);
        return "redirect:/admin/configs";
    }

    @PutMapping("/mapping-group-role")
    public String updateMappingGroupRole(@RequestParam String originalGroup, @RequestParam String group,
                                          @RequestParam String role, RedirectAttributes redirectAttributes) {
        return mappingUpdateResult(configService.updateMappingGroupsRoles(originalGroup, group, role),
                redirectAttributes, "es-id-alert-group-role-mapping-settings");
    }

    @DeleteMapping("/mapping-group-role")
    public String deleteMappingGroupRole(@RequestParam String group) {
        configService.deleteMappingGroupsRoles(group);
        return "redirect:/admin/configs";
    }

    @PostMapping("/group-mapping-spel")
    public String addGroupMappingSpel(@RequestParam String group, @RequestParam String spel) {
        configService.addGroupMappingSpel(group, spel);
        return "redirect:/admin/configs";
    }

    @PutMapping("/group-mapping-spel")
    public String updateGroupMappingSpel(@RequestParam String originalGroup, @RequestParam String group,
                                          @RequestParam String spel, RedirectAttributes redirectAttributes) {
        return mappingUpdateResult(configService.updateGroupMappingSpel(originalGroup, group, spel),
                redirectAttributes, "es-id-alert-spel-role-mapping-settings");
    }

    @DeleteMapping("/group-mapping-spel")
    public String deleteGroupMappingSpel(@RequestParam String group) {
        configService.deleteGroupMappingSpel(group);
        return "redirect:/admin/configs";
    }

    private String mappingUpdateResult(boolean updated, RedirectAttributes redirectAttributes, String sectionId) {
        if(updated) {
            return "redirect:/admin/configs#" + sectionId;
        }
        redirectAttributes.addFlashAttribute("mappingEditRejected", true);
        return "redirect:/admin/configs#es-id-config-mapping-edit-error";
    }

    @PostMapping(path = "/update-hide-auto-sign", params = "hideAutoSign")
    public String updateHideAutoSign(@RequestParam(name = "hideAutoSign", required = false) Boolean hideAutoSign) {
        configService.updateHideAutoSign(hideAutoSign);
        return "redirect:/admin/configs";
    }

    @PostMapping(path = "/update-hide-wizard-workflow", params = "hideWizardWorkflow")
    public String updateHideWizardWorkflow(@RequestParam(name = "hideWizardWorkflow", required = false) Boolean hideWizardWorkflow) {
        configService.updateHideWizardWorkflow(hideWizardWorkflow);
        return "redirect:/admin/configs";
    }

    @PostMapping(path = "/update-hide-wizard", params = "hideWizard")
    public String updateHideWizard(@RequestParam(name = "hideWizard", required = false) Boolean hideWizard) {
        configService.updateHideWizard(hideWizard);
        return "redirect:/admin/configs#es-id-alert-wizard-visibility-settings";
    }

    @PostMapping(path = "/update-hide-send-sign-request", params = "hideSendSignRequest")
    public String updateHideSendSignRequest(@RequestParam(name = "hideSendSignRequest", required = false) Boolean hideSendSignRequest) {
        configService.updateHideSendSignRequest(hideSendSignRequest);
        return "redirect:/admin/configs#es-id-alert-send-sign-request-visibility-settings";
    }

    @PostMapping("/update-hide-wizard-except-roles")
    public String updateHideWizardExceptRoles(@RequestParam("inherit") boolean inherit, @RequestParam("roles") String roles) {
        configService.updateHideWizardExceptRoles(roleExceptionsOverride(inherit, roles));
        return "redirect:/admin/configs#es-id-config-wizard-role-exceptions";
    }

    @PostMapping("/update-hide-auto-sign-except-roles")
    public String updateHideAutoSignExceptRoles(@RequestParam("inherit") boolean inherit, @RequestParam("roles") String roles) {
        configService.updateHideAutoSignExceptRoles(roleExceptionsOverride(inherit, roles));
        return "redirect:/admin/configs#es-id-config-auto-sign-role-exceptions";
    }

    @PostMapping("/update-hide-send-sign-except-roles")
    public String updateHideSendSignExceptRoles(@RequestParam("inherit") boolean inherit, @RequestParam("roles") String roles) {
        configService.updateHideSendSignExceptRoles(roleExceptionsOverride(inherit, roles));
        return "redirect:/admin/configs#es-id-config-send-sign-request-role-exceptions";
    }

    private String roleExceptionsOverride(boolean inherit, String roles) {
        if(inherit) {
            return null;
        }
        return roles;
    }

    @PostMapping(path = "/update-pdf-only", params = "pdfOnly")
    public String updatePdfOnly(@RequestParam(name = "pdfOnly", required = false) Boolean pdfOnly) {
        configService.updatePdfOnly(pdfOnly);
        return "redirect:/admin/configs#es-id-config-pdf-only-settings";
    }

    @PostMapping(path = "/update-hours-before-refresh-notif", params = "hoursBeforeRefreshNotif")
    public String updateHoursBeforeRefreshNotif(
            @RequestParam(name = "hoursBeforeRefreshNotif", required = false) Integer hoursBeforeRefreshNotif,
            RedirectAttributes redirectAttributes) {
        if(!configService.updateHoursBeforeRefreshNotif(hoursBeforeRefreshNotif)) {
            redirectAttributes.addFlashAttribute("invalidHoursBeforeRefreshNotif", true);
        }
        return "redirect:/admin/configs#es-id-config-hours-before-refresh-notif-settings";
    }

    @PostMapping("/update-document-setting/{setting}")
    public String updateDocumentSetting(@PathVariable String setting, @RequestParam("value") String value,
                                        @RequestParam("inherit") boolean inherit, RedirectAttributes redirectAttributes) {
        if(!DOCUMENT_SETTINGS.contains(setting)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        if(inherit) {
            value = null;
        }
        if(!configService.updateDocumentSetting(setting, value)) {
            redirectAttributes.addFlashAttribute("invalidDocumentSetting", setting);
        }
        return "redirect:/admin/configs#es-id-config-" + setting;
    }

    @PostMapping("/preview-document-name/{setting}")
    public String previewDocumentName(@PathVariable String setting, @RequestParam("value") String value, Locale locale, Model model) {
        String preview;
        switch (setting) {
            case "namingTemplate", "namingTemplateArchive" -> preview = signBookService.previewNamingTemplate(
                    value, "namingTemplateArchive".equals(setting), locale);
            case "signedSuffix" -> preview = documentService.previewSignedName(
                    messageSource.getMessage("adminConfig.namingSampleFile", null, locale), value, null);
            case "fileNameSpacesReplaceBy" -> preview = documentService.previewSignedName(
                    messageSource.getMessage("adminConfig.namingSampleFile", null, locale), null, value);
            default -> throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        model.addAttribute("preview", preview);
        return "admin/configs/document-setting :: preview";
    }
}
