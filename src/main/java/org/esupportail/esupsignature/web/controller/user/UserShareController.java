package org.esupportail.esupsignature.web.controller.user;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.esupportail.esupsignature.dto.page.user.share.UserShareViewDto;
import org.esupportail.esupsignature.dto.ui.global.UiMessageDto;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.enums.ShareType;
import org.esupportail.esupsignature.exception.EsupSignatureUserException;
import org.esupportail.esupsignature.service.FormService;
import org.esupportail.esupsignature.service.UserService;
import org.esupportail.esupsignature.service.UserShareService;
import org.esupportail.esupsignature.service.WorkflowService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Controller;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.servlet.ModelAndView;

import java.util.List;

@Controller
@ConditionalOnExpression("${global.share-mode} > 0")
public class UserShareController {

    private final UserShareService userShareService;
    private final UserService userService;
    private final FormService formService;
    private final WorkflowService workflowService;

    public UserShareController(UserShareService userShareService,
                               UserService userService,
                               FormService formService,
                               WorkflowService workflowService) {
        this.userShareService = userShareService;
        this.userService = userService;
        this.formService = formService;
        this.workflowService = workflowService;
    }

    @GetMapping({"/user/users/shares", "/user/users/sections/delegations"})
    public String params(@ModelAttribute("authUserEppn") String authUserEppn,
                         @RequestParam(value = "edit", required = false) Long edit, Model model,
                         @RequestHeader(value = "HX-Request", defaultValue = "false") boolean htmxRequest) {
        if (!htmxRequest) {
            if (edit != null) return "redirect:/user/users?edit=" + edit + "#delegations";
            return "redirect:/user/users#delegations";
        }
        model.addAttribute("shareEditId", edit);
        List<UserShareViewDto> userShares = userShareService.getUserShareViewsByUser(authUserEppn);
        model.addAttribute("userShares", userShares);
        model.addAttribute("shareTypes", ShareType.values());
        model.addAttribute("forms", formService.getAuthorizedToShareForms());
        model.addAttribute("workflows", workflowService.getAuthorizedToShareWorkflows());
        model.addAttribute("activeMenu", "shares");
        model.addAttribute("paramMenu", "shares");
        return "user/users/shares/list :: panel";
    }

    @GetMapping("/user/users/shares/update/{id}")
    public String params(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id, @RequestHeader(value = "HX-Request", defaultValue = "false") boolean htmxRequest,
                         Model model, RedirectAttributes redirectAttributes) {
        model.addAttribute("activeMenu", "shares");
        UserShareViewDto userShare = userShareService.getUserShareViewByIdAndUser(id, authUserEppn).orElse(null);
        if(userShare != null) {
            model.addAttribute("shareTypes", ShareType.values());
            model.addAttribute("userShare", userShare);
            if (htmxRequest) {
                return "user/users/shares/update :: editModal";
            }
            redirectAttributes.addAttribute("edit", id);
            return "redirect:/user/users/shares";
        } else {
            if (htmxRequest) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
            redirectAttributes.addFlashAttribute("message", new UiMessageDto("error", "Accès refusé"));
            return "redirect:/user/users/shares";
        }
    }

    @PostMapping("/user/users/shares/add")
    public ModelAndView addShare(@ModelAttribute("authUserEppn") String authUserEppn,
                           @RequestParam(value = "signWithOwnSign", required = false) Boolean signWithOwnSign,
                           @RequestParam(value = "forceTransmitEmails", required = false) Boolean forceTransmitEmails,
                           @RequestParam(value = "includePreviousSignBooks", defaultValue = "false") boolean includePreviousSignBooks,
                           @RequestParam(value = "form", required = false) Long[] form,
                           @RequestParam(value = "workflow", required = false) Long[] workflow,
                           @RequestParam("types") String[] types,
                           @RequestParam("userIds") String[] userEmails,
                           @RequestParam("beginDate") String beginDate,
                           @RequestParam("endDate") String endDate, Model model,
                           RedirectAttributes redirectAttributes, HttpServletRequest httpServletRequest) {
        User authUser = userService.getByEppn(authUserEppn);
        if(form == null) form = new Long[] {};
        if(workflow == null) workflow = new Long[] {};
        if(signWithOwnSign == null) signWithOwnSign = false;
        if(forceTransmitEmails == null) forceTransmitEmails = false;
        try {
            userShareService.addUserShare(authUser, signWithOwnSign, forceTransmitEmails, form, workflow, types, userEmails, beginDate, endDate, includePreviousSignBooks);
        } catch (EsupSignatureUserException e) {
            redirectAttributes.addFlashAttribute("message", new UiMessageDto("error", e.getMessage()));
        }
        return UserSettingsResponse.complete(httpServletRequest, redirectAttributes, "redirect:/user/users/shares", "settings.operation.delegationSaved");
    }

    @PostMapping("/user/users/shares/update/{id}")
    public ModelAndView updateShare(@ModelAttribute("authUserEppn") String authUserEppn,
                              @PathVariable("id") Long id,
                              @RequestParam(value = "signWithOwnSign", required = false) Boolean signWithOwnSign,
                              @RequestParam(value = "forceTransmitEmails", required = false) Boolean forceTransmitEmails,
                              @RequestParam(value = "includePreviousSignBooks", defaultValue = "false") boolean includePreviousSignBooks,
                              @RequestParam("types") String[] types,
                              @RequestParam("userIds") String[] userEmails,
                              @RequestParam("beginDate") String beginDate,
                              @RequestParam("endDate") String endDate, RedirectAttributes redirectAttributes, HttpServletRequest httpServletRequest) {
        try {
            userShareService.updateUserShare(authUserEppn, types, userEmails, beginDate, endDate, id, signWithOwnSign, forceTransmitEmails, includePreviousSignBooks);
        } catch (EsupSignatureUserException e) {
            redirectAttributes.addFlashAttribute("message", new UiMessageDto("error", e.getMessage()));
        }
        return UserSettingsResponse.complete(httpServletRequest, redirectAttributes, "redirect:/user/users/shares", "settings.operation.delegationSaved");
    }

    @DeleteMapping("/user/users/shares/del/{id}")
    public ModelAndView delShare(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable long id, RedirectAttributes redirectAttributes, HttpServletRequest httpServletRequest) {
        userShareService.delete(id, authUserEppn);
        redirectAttributes.addFlashAttribute("message", new UiMessageDto("info", "Élément supprimé"));
        return UserSettingsResponse.complete(httpServletRequest, redirectAttributes, "redirect:/user/users/shares", "settings.operation.delegationDeleted");
    }

    @GetMapping("/user/users/shares/change")
    public String confirmChange(@RequestParam(required = false) String eppn,
                                @RequestParam(required = false) Long userShareId, Model model) {
        model.addAttribute("eppn", eppn);
        model.addAttribute("userShareId", userShareId);
        return "user/users/shares-confirm";
    }

    @PostMapping("/user/users/shares/change")
    public String change(@ModelAttribute("authUserEppn") String authUserEppn, @RequestParam(required = false) String eppn, @RequestParam(required = false) Long userShareId, RedirectAttributes redirectAttributes, HttpSession httpSession, HttpServletRequest httpServletRequest) {
        if(eppn == null || eppn.isEmpty()) {
            httpSession.setAttribute("suEppn", null);
            httpSession.removeAttribute("userShareId");
            redirectAttributes.addFlashAttribute("message", new UiMessageDto("success", "Délégation désactivée"));
        } else {
            if(userShareId != null && userShareService.isActiveShare(userShareId, eppn, authUserEppn)) {
                httpSession.setAttribute("suEppn", eppn);
                httpSession.setAttribute("userShareId", userShareId);
                redirectAttributes.addFlashAttribute("message", new UiMessageDto("success", "Délégation activée : " + eppn));
            } else {
                redirectAttributes.addFlashAttribute("message", new UiMessageDto("error", "Aucune délégation active en ce moment"));
            }
        }
        return "redirect:/";
    }


}
