package org.esupportail.esupsignature.web.controller.admin;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import org.esupportail.esupsignature.dto.page.admin.AdminSignRequestShowViewDto;
import org.esupportail.esupsignature.dto.ui.global.UiMessageDto;
import org.esupportail.esupsignature.service.SignBookService;
import org.esupportail.esupsignature.service.ui.UiFetchService;
import org.esupportail.esupsignature.service.ui.UiFetchSignRequestService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.io.IOException;

@RequestMapping("/admin/signrequests")
@Controller
@PreAuthorize("hasRole('ROLE_ADMIN')")
public class SignRequestAdminController {

	private static final Logger logger = LoggerFactory.getLogger(SignRequestAdminController.class);
	private final UiFetchSignRequestService uiFetchSignRequestService;
	private final ObjectMapper objectMapper;

	@ModelAttribute("adminMenu")
	public String getAdminMenu() {
		return "active";
	}

	@ModelAttribute("activeMenu")
	public String getActiveMenu() {
		return "adminsignrequests";
	}

	private final SignBookService signBookService;
	private final UiFetchService uiFetchService;

	public SignRequestAdminController(SignBookService signBookService, UiFetchService uiFetchService, UiFetchSignRequestService uiFetchSignRequestService, ObjectMapper objectMapper) {
		this.signBookService = signBookService;
		this.uiFetchService = uiFetchService;
		this.uiFetchSignRequestService = uiFetchSignRequestService;
		this.objectMapper = objectMapper;
	}

	@GetMapping
	public String list(HttpServletRequest request) {
		String query = request.getQueryString();
		if (query != null) {
			return "redirect:/admin/signbooks?" + query;
		}
		return "redirect:/admin/signbooks";
	}

	@GetMapping(value = "/{id}")
	public String show(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id, Model model, RedirectAttributes redirectAttributes) throws IOException {
		AdminSignRequestShowViewDto view = uiFetchSignRequestService.buildAdminSignRequestShowView(id, authUserEppn);
		if(view != null) {
			model.addAttribute("adminSignRequestView", view);
			model.addAttribute("signRequestLight", view.signRequestLight());
			model.addAttribute("signRequestFull", view.signRequestFull());
			model.addAttribute("signBookLight", view.signBookLight());
			model.addAttribute("workflow", view.workflow());
			model.addAttribute("steps", view.steps());
			model.addAttribute("targets", view.targets());
			model.addAttribute("comments", view.comments());
			model.addAttribute("logs", view.logs());
			model.addAttribute("originalDocuments", view.originalDocuments());
			model.addAttribute("signedDocuments", view.signedDocuments());
			model.addAttribute("documentsHistory", view.documentsHistory());
			model.addAttribute("originalDocumentsJson", objectMapper.writeValueAsString(view.originalDocuments()));
			model.addAttribute("signedDocumentsJson", objectMapper.writeValueAsString(view.signedDocuments()));
			model.addAttribute("documentsHistoryJson", objectMapper.writeValueAsString(view.documentsHistory()));
			model.addAttribute("isManager", view.manager());
			return "admin/signrequests/show";
		} else {
			redirectAttributes.addFlashAttribute("message", new UiMessageDto("error", "La demande de signature n'existe pas"));
			return "redirect:/admin/signrequests";
		}
	}

	@DeleteMapping(value = "delete-definitive/{id}", produces = "text/html")
	public String deleteDefinitive(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id, HttpServletRequest httpServletRequest, RedirectAttributes redirectAttributes) {
		if(signBookService.deleteDefinitive(id, authUserEppn)) {
			redirectAttributes.addFlashAttribute("message", new UiMessageDto("info", "Le document a été supprimé définitivement"));
		} else {
			redirectAttributes.addFlashAttribute("message", new UiMessageDto("info", "Le document ne peut pas être supprimé définitivement"));
		}
		return "redirect:" + httpServletRequest.getHeader(HttpHeaders.REFERER);
	}

}
