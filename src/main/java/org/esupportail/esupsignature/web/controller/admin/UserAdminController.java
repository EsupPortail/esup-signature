package org.esupportail.esupsignature.web.controller.admin;

import org.esupportail.esupsignature.dto.ui.global.UiMessageDto;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.enums.UserType;
import org.esupportail.esupsignature.exception.EsupSignatureUserException;
import org.esupportail.esupsignature.repository.UserRepository;
import org.esupportail.esupsignature.service.utils.AnonymizeService;
import org.esupportail.esupsignature.service.utils.database.LikePatternUtils;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.SortDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.Locale;
import java.util.Set;

@RequestMapping("/admin/users")
@Controller
@PreAuthorize("hasRole('ROLE_ADMIN')")
public class UserAdminController {

    private static final Set<String> SORT_FIELDS = Set.of("id", "firstname", "name", "eppn", "email", "phone", "userType");

    private final UserRepository userRepository;
    private final AnonymizeService anonymizeService;

    public UserAdminController(UserRepository userRepository, AnonymizeService anonymizeService) {
        this.userRepository = userRepository;
        this.anonymizeService = anonymizeService;
    }

    @ModelAttribute("adminMenu")
    String getCurrentMenu() {
        return "active";
    }

    @ModelAttribute("activeMenu")
    public String getActiveMenu() {
        return "users";
    }

    @GetMapping
    public String list(@RequestParam(required = false) Long idFilter,
                       @RequestParam(defaultValue = "") String firstnameFilter,
                       @RequestParam(defaultValue = "") String nameFilter,
                       @RequestParam(defaultValue = "") String eppnFilter,
                       @RequestParam(defaultValue = "") String emailFilter,
                       @RequestParam(defaultValue = "") String phoneFilter,
                       @RequestParam(required = false) UserType typeFilter,
                       @SortDefault(value = "name", direction = Sort.Direction.ASC) @PageableDefault(size = 10) Pageable pageable,
                       Model model) {
        Sort sort = Sort.by(pageable.getSort().stream()
                .filter(order -> SORT_FIELDS.contains(order.getProperty())).toList());
        if (sort.isUnsorted()) {
            sort = Sort.by("name");
        }
        Sort stableSort = sort;
        if (sort.getOrderFor("id") == null) {
            stableSort = sort.and(Sort.by("id"));
        }
        Pageable userPageable = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), stableSort);
        Page<User> users = userRepository.findAdminUsers(idFilter, searchPattern(firstnameFilter),
                searchPattern(nameFilter), searchPattern(eppnFilter), searchPattern(emailFilter),
                searchPattern(phoneFilter), typeFilter, userPageable);
        model.addAttribute("users", new PageImpl<>(users.getContent(),
                PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), sort), users.getTotalElements()));
        model.addAttribute("userSortParams", sort.stream()
                .map(order -> order.getProperty() + "," + order.getDirection().name().toLowerCase(Locale.ROOT)).toList());
        model.addAttribute("idFilter", idFilter);
        model.addAttribute("firstnameFilter", firstnameFilter);
        model.addAttribute("nameFilter", nameFilter);
        model.addAttribute("eppnFilter", eppnFilter);
        model.addAttribute("emailFilter", emailFilter);
        model.addAttribute("phoneFilter", phoneFilter);
        model.addAttribute("typeFilter", typeFilter);
        model.addAttribute("userTypes", UserType.values());
        return "admin/users/list";
    }

    private String searchPattern(String text) {
        if (text.isBlank()) {
            return null;
        }
        return LikePatternUtils.containsPattern(text.strip().toLowerCase(Locale.ROOT));
    }

    @PostMapping("/anonymize/{id}")
    public String anonymize(@ModelAttribute("userEppn") String userEppn, @PathVariable Long id, @RequestParam(required = false) Boolean force, RedirectAttributes redirectAttributes) {
        try {
            anonymizeService.anonymize(id, force);
            redirectAttributes.addFlashAttribute("message", new UiMessageDto("success", "Suppression effectuée"));
        } catch (EsupSignatureUserException e) {
            redirectAttributes.addFlashAttribute("message", new UiMessageDto("error", e.getMessage()));
        }
        return "redirect:/admin/users";
    }

}
