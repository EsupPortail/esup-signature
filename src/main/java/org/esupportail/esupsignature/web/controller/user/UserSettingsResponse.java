package org.esupportail.esupsignature.web.controller.user;

import jakarta.servlet.http.HttpServletRequest;
import org.esupportail.esupsignature.dto.ui.global.UiMessageDto;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

final class UserSettingsResponse {

    private UserSettingsResponse() {
    }

    static ModelAndView complete(HttpServletRequest request, RedirectAttributes redirectAttributes,
                                 String redirect, String messageKey) {
        if (!"true".equals(request.getHeader("X-ES-Settings"))) {
            return new ModelAndView(redirect);
        }
        UiMessageDto message = (UiMessageDto) redirectAttributes.getFlashAttributes().get("message");
        boolean success = true;
        if (message != null && "error".equals(message.getType())) {
            success = false;
        }
        ModelAndView modelAndView = new ModelAndView("fragments/users/settings-result :: result");
        modelAndView.addObject("settingsSuccess", success);
        modelAndView.addObject("settingsMessageKey", messageKey);
        modelAndView.addObject("settingsMessage", message);
        modelAndView.addObject("certificateDetails", redirectAttributes.getFlashAttributes().get("certificateDetails"));
        redirectAttributes.getFlashAttributes().clear();
        return modelAndView;
    }
}
