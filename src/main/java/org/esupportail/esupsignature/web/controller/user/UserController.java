package org.esupportail.esupsignature.web.controller.user;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.dto.ui.global.SignatureUiConfigDto;
import org.esupportail.esupsignature.dto.ui.global.UiMessageDto;
import org.esupportail.esupsignature.entity.FieldPropertie;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.dto.ui.global.UiUserLookupDto;
import org.esupportail.esupsignature.entity.enums.EmailAlertFrequency;
import org.esupportail.esupsignature.exception.EsupSignatureRuntimeException;
import org.esupportail.esupsignature.service.*;
import org.esupportail.esupsignature.service.security.oauth.OidcAttributeService;
import org.esupportail.esupsignature.service.interfaces.extvalue.ExtValue;
import org.esupportail.esupsignature.service.interfaces.extvalue.ExtValueService;
import org.esupportail.esupsignature.service.interfaces.listsearch.UserListService;
import org.esupportail.esupsignature.service.ldap.entry.PersonLightLdap;
import org.esupportail.esupsignature.service.utils.sign.MobileSignTokenService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.util.MultiValueMap;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.servlet.ModelAndView;

import java.io.IOException;
import java.time.DayOfWeek;
import java.util.*;
import java.util.stream.Collectors;

@RequestMapping("/user/users")
@Controller
public class UserController {

	private static final Logger logger = LoggerFactory.getLogger(UserController.class);

    private final UserKeystoreService userKeystoreService;
    private final FormService formService;
    private final UserService userService;
    private final SignBookService signBookService;
    private final UserPropertieService userPropertieService;
    private final FieldPropertieService fieldPropertieService;
    private final MessageService messageService;
    private final UserListService userListService;
    private final ExtValueService extValueService;
    private final GlobalProperties globalProperties;
    private final MobileSignTokenService mobileSignTokenService;
    private final ObjectMapper objectMapper;
    private final SignTextpartPrefillService signTextpartPrefillService;
    private final OidcAttributeService oidcAttributeService;

    public UserController(@Autowired(required=false) UserKeystoreService userKeystoreService,
                          FormService formService, UserService userService, SignBookService signBookService,
                          UserPropertieService userPropertieService, FieldPropertieService fieldPropertieService,
                          MessageService messageService, UserListService userListService, ExtValueService extValueService,
                          GlobalProperties globalProperties, MobileSignTokenService mobileSignTokenService,
                          ObjectMapper objectMapper, SignTextpartPrefillService signTextpartPrefillService,
                          @Nullable OidcAttributeService oidcAttributeService) {
        this.userKeystoreService = userKeystoreService;
        this.formService = formService;
        this.userService = userService;
        this.signBookService = signBookService;
        this.userPropertieService = userPropertieService;
        this.fieldPropertieService = fieldPropertieService;
        this.messageService = messageService;
        this.userListService = userListService;
        this.extValueService = extValueService;
        this.globalProperties = globalProperties;
        this.mobileSignTokenService = mobileSignTokenService;
        this.objectMapper = objectMapper;
        this.signTextpartPrefillService = signTextpartPrefillService;
        this.oidcAttributeService = oidcAttributeService;
    }

    @GetMapping({"", "/sections/preferences"})
	public String updateForm(@ModelAttribute("authUserEppn") String authUserEppn, Model model, @RequestParam(value = "referer", required=false) String referer, HttpServletRequest request) throws IOException {
		model.addAttribute("emailAlertFrequencies", Arrays.asList(EmailAlertFrequency.values()));
		model.addAttribute("daysOfWeek", Arrays.asList(DayOfWeek.values()));
		if(referer != null && !"".equals(referer) && !"null".equals(referer)) {
			model.addAttribute("referer", request.getHeader(HttpHeaders.REFERER));
		}
		model.addAttribute("activeMenu", "user");
		model.addAttribute("paramMenu", "settings");
        User user = userService.getByEppn(authUserEppn);
        if (oidcAttributeService != null) {
            model.addAttribute("oidcAttributes", oidcAttributeService.getAttributes(authUserEppn));
        }
        List<String> signImages = Collections.singletonList(userService.getFavoriteImage64(authUserEppn));
        SignatureUiConfigDto signatureUiConfig = SignatureUiConfigDto.fromGlobalProperties(globalProperties);
		model.addAttribute("signImages", signImages);
		model.addAttribute("signatureUiConfig", signatureUiConfig);
        model.addAttribute("favoriteSignRequestParamsJson", userService.getFavoriteSignRequestParamsJson(authUserEppn));
        model.addAttribute("signImagesJson", objectMapper.writeValueAsString(signImages));
        model.addAttribute("signatureUiConfigJson", objectMapper.writeValueAsString(signatureUiConfig));
        if (request.getRequestURI().endsWith("/sections/preferences")) {
            return "user/users/update :: panel";
        }
        return "user/users/update";
    }

	@PutMapping
	public ModelAndView update(@ModelAttribute("authUserEppn") String authUserEppn, @RequestParam(value = "signImageBase64", required=false) String signImageBase64,
						 @RequestParam(value = "saveSignRequestParams", required=false) Boolean saveSignRequestParams,
						 @RequestParam(value = "returnToHomeAfterSign", required=false) Boolean returnToHomeAfterSign,
						 @RequestParam(value = "emailAlertFrequency", required=false) EmailAlertFrequency emailAlertFrequency,
						 @RequestParam(value = "emailAlertHour", required=false) Integer emailAlertHour,
						 @RequestParam(value = "emailAlertDay", required=false) DayOfWeek emailAlertDay,
						 @RequestParam(value = "multipartKeystore", required=false) MultipartFile multipartKeystore,
						 @RequestParam(value = "mobileSignToken", required=false) String mobileSignToken,
						 @RequestParam(value = "signRequestParamsJsonString", required=false) String signRequestParamsJsonString,
						 RedirectAttributes redirectAttributes, HttpServletRequest httpServletRequest) throws Exception {
        if(returnToHomeAfterSign == null) returnToHomeAfterSign = false;
		userService.updateUserAndSignRequestParams(authUserEppn, signImageBase64, saveSignRequestParams, returnToHomeAfterSign, emailAlertFrequency, emailAlertHour, emailAlertDay, multipartKeystore, signRequestParamsJsonString);
        mobileSignTokenService.consumePendingSignaturePreview(mobileSignToken, authUserEppn, signImageBase64);
		redirectAttributes.addFlashAttribute("message", new UiMessageDto("success", "Vos paramètres ont été enregistrés"));
		String referer = httpServletRequest.getHeader(HttpHeaders.REFERER);
		return UserSettingsResponse.complete(httpServletRequest, redirectAttributes, "redirect:" + referer, "settings.operation.saved");
    }


	@PostMapping
	public ModelAndView update(@ModelAttribute("authUserEppn") String authUserEppn, @RequestParam(value = "signImageBase64", required=false) String signImageBase64,
						 @RequestParam(value = "name", required = false) String name,
						 @RequestParam(value = "firstname", required = false) String firstname,
						 @RequestParam(value = "saveSignRequestParams", required=false) Boolean saveSignRequestParams,
						 @RequestParam(value = "returnToHomeAfterSign", required=false) Boolean returnToHomeAfterSign,
						 @RequestParam(value = "emailAlertFrequency", required=false) EmailAlertFrequency emailAlertFrequency,
						 @RequestParam(value = "emailAlertHour", required=false) Integer emailAlertHour,
						 @RequestParam(value = "emailAlertDay", required=false) DayOfWeek emailAlertDay,
						 @RequestParam(value = "multipartKeystore", required=false) MultipartFile multipartKeystore,
						 @RequestParam(value = "mobileSignToken", required=false) String mobileSignToken,
						 @RequestParam(value = "signRequestParamsJsonString", required=false) String signRequestParamsJsonString,
						 RedirectAttributes redirectAttributes, HttpServletRequest httpServletRequest) throws Exception {
        if(returnToHomeAfterSign == null) returnToHomeAfterSign = false;
		if(saveSignRequestParams != null || signRequestParamsJsonString != null) {
			userService.updateUserAndSignRequestParams(authUserEppn, signImageBase64, saveSignRequestParams, returnToHomeAfterSign, emailAlertFrequency, emailAlertHour, emailAlertDay, multipartKeystore, signRequestParamsJsonString);
		} else {
			userService.updateUser(authUserEppn, name, firstname, signImageBase64, emailAlertFrequency, emailAlertHour, emailAlertDay, multipartKeystore, null, returnToHomeAfterSign);
		}
        mobileSignTokenService.consumePendingSignaturePreview(mobileSignToken, authUserEppn, signImageBase64);
		redirectAttributes.addFlashAttribute("message", new UiMessageDto("success", "Vos paramètres ont été enregistrés"));
		String referer = httpServletRequest.getHeader(HttpHeaders.REFERER);
		return UserSettingsResponse.complete(httpServletRequest, redirectAttributes, "redirect:" + referer, "settings.operation.saved");
	}

    @GetMapping("/personal-properties/row")
    public String newPersonalPropertyRow(Model model) {
        model.addAttribute("rowId", UUID.randomUUID().toString());
        return "user/users/includes/personal-properties :: new-row";
    }

    @PostMapping("/personal-properties")
    public String savePersonalProperties(@ModelAttribute("authUserEppn") String authUserEppn,
                                         @RequestParam MultiValueMap<String, String> formParameters,
                                         Model model, HttpServletResponse response) {
        try {
            signTextpartPrefillService.updatePersonalPropertiesTable(authUserEppn,
                    getPersonalProperties(formParameters.toSingleValueMap()),
                    formParameters.getOrDefault("newLabels", List.of()), formParameters.getOrDefault("newValues", List.of()));
        } catch (ResponseStatusException exception) {
            response.setHeader("HX-Retarget", "#es-personal-properties-status");
            response.setHeader("HX-Reswap", "innerHTML");
            model.addAttribute("personalPropertiesError", exception.getReason());
            return "user/users/includes/personal-properties :: error";
        }
        model.addAttribute("signTextpartPrefills", signTextpartPrefillService.resolve(authUserEppn));
        model.addAttribute("personalPropertiesSaved", true);
        return "user/users/includes/personal-properties :: section";
    }

    private Map<String, String> getPersonalProperties(Map<String, String> formParameters) {
        Map<String, String> personalProperties = new LinkedHashMap<>();
        String prefix = "personalProperties[";
        formParameters.forEach((name, value) -> {
            if (name.startsWith(prefix) && name.endsWith("]")) {
                personalProperties.put(name.substring(prefix.length(), name.length() - 1), value);
            }
        });
        return personalProperties;
    }

	@DeleteMapping("/delete-sign/{id}")
	public ModelAndView deleteSign(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable long id, RedirectAttributes redirectAttributes, HttpServletRequest httpServletRequest) {
		userService.deleteSign(authUserEppn, id);
		redirectAttributes.addFlashAttribute("message", new UiMessageDto("info", "Signature supprimée"));
		String referer = httpServletRequest.getHeader(HttpHeaders.REFERER);
		return UserSettingsResponse.complete(httpServletRequest, redirectAttributes, "redirect:" + referer, "settings.operation.signatureDeleted");
	}

	@PostMapping(value = "/view-cert")
	public ModelAndView viewCert(@ModelAttribute("authUserEppn") String authUserEppn, @RequestParam(value =  "password", required = false) String password, RedirectAttributes redirectAttributes, HttpServletRequest httpServletRequest) {
		try {
            if ("true".equals(httpServletRequest.getHeader("X-ES-Settings"))) {
                redirectAttributes.addFlashAttribute("certificateDetails", userKeystoreService.getCertificateDetails(authUserEppn, password));
            } else {
                redirectAttributes.addFlashAttribute("message", new UiMessageDto("custom", userKeystoreService.checkKeystore(authUserEppn, password)));
            }
        } catch (Exception e) {
        	logger.warn("open keystore fail : " + e.getMessage());
        	redirectAttributes.addFlashAttribute("message", new UiMessageDto("error", "Mauvais mot de passe"));
		}
        return UserSettingsResponse.complete(httpServletRequest, redirectAttributes, "redirect:/user/users", "settings.operation.certificateChecked");
    }

	@PostMapping(value = "/remove-keystore")
	public ModelAndView removeKeystore(@ModelAttribute("authUserEppn") String authUserEppn, RedirectAttributes redirectAttributes, HttpServletRequest httpServletRequest) {
		userService.removeKeystore(authUserEppn);
		redirectAttributes.addFlashAttribute("message", new UiMessageDto("info", "Le magasin de clés a bien été supprimé"));
		return UserSettingsResponse.complete(httpServletRequest, redirectAttributes, "redirect:/user/users", "settings.operation.certificateDeleted");
	}

	@GetMapping(value="/search-user")
	@ResponseBody
	public List<PersonLightLdap> searchLdap(@RequestParam(value="searchString") String searchString, @ModelAttribute("authUserEppn") String authUserEppn) {
		logger.debug("ldap search for : " + searchString);
		return userService.getPersonLdapsLight(searchString, authUserEppn).stream().sorted(Comparator.comparing(PersonLightLdap::getDisplayName, Comparator.nullsLast(String::compareTo))).collect(Collectors.toList());
   }

	@GetMapping(value = "/search-user-list")
	@ResponseBody
	public ResponseEntity<List<String>> searchUserList(@RequestParam(value="searchString") String searchString) {
		try {
			return ResponseEntity.ok(userListService.getUsersEmailFromList(searchString));
		} catch (DataAccessException | EsupSignatureRuntimeException e) {
			logger.warn(e.getMessage(), e);
            return ResponseEntity.internalServerError().body(Collections.emptyList());
		}
	}

	@GetMapping({"/properties", "/sections/saisies"})
	public String properties(@ModelAttribute("authUserEppn") String authUserEppn, Model model,
                             @RequestHeader(value = "HX-Request", defaultValue = "false") boolean htmxRequest) {
        if (!htmxRequest) return "redirect:/user/users#saisies";
        model.addAttribute("signTextpartPrefills", signTextpartPrefillService.resolve(authUserEppn));
		model.addAttribute("userProperties", userPropertieService.getFavoriteUserProperties(authUserEppn));
		List<FieldPropertie> fieldProperties = fieldPropertieService.getFieldProperties(authUserEppn);
		model.addAttribute("fieldProperties", fieldProperties);
		model.addAttribute("forms", formService.getFormsByUser(authUserEppn, authUserEppn));
		model.addAttribute("paramMenu", "properties");
        model.addAttribute("activeMenu", "user");
		return "user/users/properties :: panel";
	}

	@DeleteMapping("/delete-user-propertie/{id}")
	public ModelAndView deleteUserPropertie(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id, RedirectAttributes redirectAttributes, HttpServletRequest httpServletRequest) {
		userPropertieService.delete(authUserEppn, id);
		redirectAttributes.addFlashAttribute("message", new UiMessageDto("info", "Le favori a bien été supprimé"));
		return UserSettingsResponse.complete(httpServletRequest, redirectAttributes, "redirect:/user/users/properties", "settings.operation.entryDeleted");
	}

	@DeleteMapping("/delete-field-propertie/{id}")
	public ModelAndView deleteFieldPropertie(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id, @RequestParam("key") String key, RedirectAttributes redirectAttributes, HttpServletRequest httpServletRequest) {
		FieldPropertie fieldPropertie = fieldPropertieService.getById(id);
		if(fieldPropertie.getUser().getEppn().equals(authUserEppn)) {
			fieldPropertieService.delete(id, key);
			redirectAttributes.addFlashAttribute("message", new UiMessageDto("info", "Le favori a bien été supprimé"));
		}
		return UserSettingsResponse.complete(httpServletRequest, redirectAttributes, "redirect:/user/users/properties", "settings.operation.entryDeleted");
	}

	@PostMapping("/mark-intro-as-read/{name}")
	public String markIntroAsRead(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable String name, HttpServletRequest httpServletRequest) {
		logger.info("user " + authUserEppn + " mark intro " + name + " as read");
		userService.disableIntro(authUserEppn, name);
		String referer = httpServletRequest.getHeader(HttpHeaders.REFERER);
		return "redirect:" + referer;
	}

	@PostMapping("/mark-as-read/{id}")
	public String markAsRead(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable long id, HttpServletRequest httpServletRequest) {
    	logger.info("user " + authUserEppn + " mark " + id + " as read");
		messageService.disableMessageForUser(authUserEppn, id);
		String referer = httpServletRequest.getHeader(HttpHeaders.REFERER);
		return "redirect:" + referer;
	}

	@PostMapping("/mark-help-as-read/{id}")
	public String markHelpAsRead(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable long id, HttpServletRequest httpServletRequest) {
		logger.info("user " + authUserEppn + " mark help" + id + " as read");
		userService.setFormMessage(authUserEppn, id);
		String referer = httpServletRequest.getHeader(HttpHeaders.REFERER);
		return "redirect:"+ referer;
	}

	@ResponseBody
	@PostMapping(value ="/check-users-certificate")
	public List<UiUserLookupDto> checkUserCertificate(@RequestBody List<String> userEmails) {
        return userService.getUserWithoutCertificate(userEmails).stream().map(user -> {
            UiUserLookupDto dto = new UiUserLookupDto();
            dto.setEmail(user.getEmail());
            dto.setFirstname(user.getFirstname());
            dto.setName(user.getName());
            return dto;
        }).toList();
	}

	@PostMapping("/set-default-sign-image/{signImageNumber}")
	public ModelAndView setDefaultSignImage(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("signImageNumber") Integer signImageNumber, HttpServletRequest httpServletRequest, RedirectAttributes redirectAttributes) {
    	userService.setDefaultSignImage(authUserEppn, signImageNumber);
		String referer = httpServletRequest.getHeader(HttpHeaders.REFERER);
		return UserSettingsResponse.complete(httpServletRequest, redirectAttributes, "redirect:"+ referer, "settings.operation.signatureSelected");
	}

	@GetMapping({"/replace", "/sections/remplacement"})
	public String showReplace(@ModelAttribute("authUserEppn") String authUserEppn, Model model,
                              @RequestHeader(value = "HX-Request", defaultValue = "false") boolean htmxRequest) {
        if (!htmxRequest) return "redirect:/user/users#remplacement";
		List<SignRequest> signRequests = signBookService.getSignRequestsToReplace(authUserEppn);
		model.addAttribute("signRequests", signRequests);
		model.addAttribute("activeMenu", "shares");
        model.addAttribute("paramMenu", "replace");
		return "user/users/replace :: panel";
	}

	@PostMapping("/replace/update")
	public ModelAndView showReplace(@ModelAttribute("authUserEppn") String authUserEppn,
							  @RequestParam(value = "userIds", required = false) String[] userEmails,
							  @RequestParam(value = "beginDate", required = false) String beginDate,
							  @RequestParam(value = "endDate", required = false) String endDate,
							  RedirectAttributes redirectAttributes, HttpServletRequest httpServletRequest) {
		userService.updateReplaceUserBy(authUserEppn, userEmails, beginDate, endDate);
		redirectAttributes.addFlashAttribute("message", new UiMessageDto("success", "Le remplacement a été modifier"));
		return UserSettingsResponse.complete(httpServletRequest, redirectAttributes, "redirect:/user/users/replace", "settings.operation.replacementSaved");
	}

	@PostMapping("/replace/transfer")
	public ModelAndView transfert(@ModelAttribute("authUserEppn") String authUserEppn, RedirectAttributes redirectAttributes, HttpServletRequest httpServletRequest) {
		int result = signBookService.transfer(authUserEppn);
		if(result > 0) {
			redirectAttributes.addFlashAttribute("message", new UiMessageDto("success", "Le transfert des demandes a bien été effectué. " + result + " demande(s) transférées."));
		} else {
			redirectAttributes.addFlashAttribute("message", new UiMessageDto("error", "Aucune modification n'a été effectuée"));
		}
		return UserSettingsResponse.complete(httpServletRequest, redirectAttributes, "redirect:/user/users/replace", "settings.operation.transferred");
	}

	@PostMapping(value ="/renew-token")
	public ModelAndView renewToken(@ModelAttribute("authUserEppn") String authUserEppn, RedirectAttributes redirectAttributes, HttpServletRequest httpServletRequest) {
		userService.renewToken(authUserEppn);
		redirectAttributes.addFlashAttribute("message", new UiMessageDto("success", "Votre token a bien été renouvelé"));
		ModelAndView modelAndView = UserSettingsResponse.complete(httpServletRequest, redirectAttributes, "redirect:/user/users", "settings.operation.tokenRenewed");
        if ("true".equals(httpServletRequest.getHeader("X-ES-Settings"))) {
            modelAndView.addObject("settingsAccessToken", userService.getByEppn(authUserEppn).getAccessToken());
        }
        return modelAndView;
	}

    @GetMapping(value="/search-extvalue")
    @ResponseBody
    public List<Map<String, Object>> searchValue(@RequestParam(value="searchType") String searchType, @RequestParam(value="searchString") String searchString, @RequestParam(value = "serviceName") String serviceName, @RequestParam(value = "searchReturn") String searchReturn) {
        ExtValue extValue = extValueService.getExtValueServiceByName(serviceName);
        List<Map<String, Object>> values = extValue.search(searchType, searchString, searchReturn);
        return values.stream().sorted(Comparator.comparing(v -> v.values().iterator().next().toString())).collect(Collectors.toList());
    }

}
