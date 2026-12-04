package org.esupportail.esupsignature.web.controller.admin;

import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.service.UserService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RequestMapping({"/manager/roles-managers", "/admin/roles-managers"})
@Controller
public class RolesManagersController {

    private final UserService userService;

    public RolesManagersController(UserService userService) {
        this.userService = userService;
    }

    @ModelAttribute("activeMenu")
    public String getActiveMenu() {
        return "rolesManagers";
    }

    @ModelAttribute("urlPrefix")
    public String getUrlPrefix(@ModelAttribute("authUserEppn") String authUserEppn) {
        if (userService.getRoles(authUserEppn).contains("ROLE_ADMIN")) {
            return "/admin";
        }
        return "/manager";
    }

    @GetMapping
    public String getRoles(@ModelAttribute("authUserEppn") String authUserEppn, Model model) {
        Map<String, List<User>> roleManagers;
        if(userService.getRoles(authUserEppn).contains("ROLE_ADMIN")) {
            roleManagers = userService.getRoleManagersMap();
            model.addAttribute("roles", userService.getAllRoles());
        } else {
            roleManagers = userService.getRoleManagersMap(userService.getManagersRoles(authUserEppn));
        }
        model.addAttribute("roleManagers", roleManagers);
        return "admin/roles-managers";
    }

    @PostMapping
    @PreAuthorize("hasRole('ROLE_ADMIN') || @userService.canManageRole(#authUserEppn, #role)")
    public String createRoles(@ModelAttribute("authUserEppn") String authUserEppn, @ModelAttribute("urlPrefix") String urlPrefix, @RequestParam String role, @RequestParam(required = false) List<String> rolesManagers) {
        userService.createRole(role, rolesManagers);
        return "redirect:" + urlPrefix + "/roles-managers";
    }

    @PutMapping
    @PreAuthorize("hasRole('ROLE_ADMIN') || @userService.canManageRole(#authUserEppn, #role)")
    public String editRoles(@ModelAttribute("authUserEppn") String authUserEppn, @ModelAttribute("urlPrefix") String urlPrefix, @RequestParam String role, @RequestParam(required = false) List<String> rolesManagers) {
        userService.updateRole(role, rolesManagers, authUserEppn);
        return "redirect:" + urlPrefix + "/roles-managers";
    }

    @DeleteMapping
    @PreAuthorize("hasRole('ROLE_ADMIN') || @userService.canManageRole(#authUserEppn, #role)")
    public String deleteRole(@ModelAttribute("authUserEppn") String authUserEppn, @ModelAttribute("urlPrefix") String urlPrefix, @RequestParam String role) {
        userService.deleteRole(role);
        return "redirect:" + urlPrefix + "/roles-managers";
    }

}
