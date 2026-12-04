package org.esupportail.esupsignature.web.controller.admin;

import org.esupportail.esupsignature.dto.ui.global.UiMessageDto;
import org.esupportail.esupsignature.exception.EsupSignatureKeystoreException;
import org.esupportail.esupsignature.service.CertificatService;
import org.esupportail.esupsignature.service.UserService;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.io.IOException;
import java.util.Set;

@RequestMapping("/admin/certificats")
@Controller
@PreAuthorize("hasRole('ROLE_ADMIN')")
public class CertificatController {

    private final CertificatService certificatService;
    private final UserService userService;
    private final MessageSource messageSource;

    public CertificatController(CertificatService certificatService, UserService userService, MessageSource messageSource) {
        this.certificatService = certificatService;
        this.userService = userService;
        this.messageSource = messageSource;
    }

    @ModelAttribute("adminMenu")
    String getCurrentMenu() {
        return "active";
    }

    @ModelAttribute("activeMenu")
    public String getActiveMenu() {
        return "certificats";
    }

    @GetMapping
    public String list(Model model) {
        model.addAttribute("certificats", certificatService.getAllCertificatViews());
        model.addAttribute("roles", userService.getAllRoles());
        model.addAttribute("sealCertificatPropertieses", certificatService.getCheckedSealCertificates());
        model.addAttribute("openscVersion", certificatService.getOpenSCVersion());
        return "admin/certificats/list";
    }

    @PostMapping
    public String addCertificat(
            @RequestParam MultipartFile keystore,
            @RequestParam Set<String> roleNames,
            @RequestParam String password,
            RedirectAttributes redirectAttributes) {
        try {
            certificatService.addCertificat(keystore, roleNames, password);
            redirectAttributes.addFlashAttribute("message", new UiMessageDto("success", "Certificat ajouté"));
        } catch (IOException | EsupSignatureKeystoreException e) {
            redirectAttributes.addFlashAttribute("message", new UiMessageDto("error", messageSource.getMessage("admin.certificats.error.add",
                    new Object[]{messageSource.getMessage(e.getMessage(), null, e.getMessage(), LocaleContextHolder.getLocale())},
                    LocaleContextHolder.getLocale())));
        }

        return "redirect:/admin/certificats";
    }

    @DeleteMapping
    public String deleteCertificat(@RequestParam Long id,
            RedirectAttributes redirectAttributes) {
        certificatService.delete(id);
        redirectAttributes.addFlashAttribute("message", new UiMessageDto("success", "Certificat supprimé"));
        return "redirect:/admin/certificats";
    }

    @PostMapping("/refresh")
    public String refreshCertificat(RedirectAttributes redirectAttributes) {
        certificatService.clearSealCertificatsCache();
        redirectAttributes.addFlashAttribute("message", new UiMessageDto("success", "Certificats rafraichis"));
        return "redirect:/admin/certificats";
    }

}
