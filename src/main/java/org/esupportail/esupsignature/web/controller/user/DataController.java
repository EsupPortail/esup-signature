package org.esupportail.esupsignature.web.controller.user;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.esupportail.esupsignature.dto.ui.global.UiMessageDto;
import org.esupportail.esupsignature.dto.ws.WorkflowStepDto;
import org.esupportail.esupsignature.entity.Data;
import org.esupportail.esupsignature.entity.Form;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.service.DataService;
import org.esupportail.esupsignature.service.FormService;
import org.esupportail.esupsignature.service.SignBookService;
import org.esupportail.esupsignature.service.utils.pdf.PdfService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.stereotype.Controller;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Controller
@RequestMapping("/user/datas")
public class DataController {

	private static final Logger logger = LoggerFactory.getLogger(DataController.class);
    @ModelAttribute("activeMenu")
	public String getActiveMenu() {
		return "datas";
	}

	private final DataService dataService;
	private final SignBookService signBookService;
	private final FormService formService;
	private final PdfService pdfService;
	private final ObjectMapper objectMapper;
	private final MessageSource messageSource;

    public DataController(DataService dataService, SignBookService signBookService, FormService formService, PdfService pdfService, ObjectMapper objectMapper, MessageSource messageSource) {
        this.dataService = dataService;
        this.signBookService = signBookService;
        this.formService = formService;
        this.pdfService = pdfService;
        this.objectMapper = objectMapper;
        this.messageSource = messageSource;
    }

    @PostMapping(value = "/send-form/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseBody
    public ResponseEntity<String> sendForm(@ModelAttribute("userEppn") String userEppn,
                                           @ModelAttribute("authUserEppn") String authUserEppn,
                                           @RequestParam(value = "title", required = false) String title,
                                           @RequestBody List<WorkflowStepDto> steps,
                                           @PathVariable("id") Long id, Locale locale) {
        return sendForm(userEppn, authUserEppn, title, steps, id, null, locale);
    }

    @PostMapping(value = "/send-form/{id}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseBody
    public ResponseEntity<String> sendFormWithDocument(@ModelAttribute("userEppn") String userEppn,
                                                       @ModelAttribute("authUserEppn") String authUserEppn,
                                                       @RequestParam(value = "title", required = false) String title,
                                                       @RequestPart("steps") List<WorkflowStepDto> steps,
                                                       @PathVariable("id") Long id,
                                                       @RequestParam(value = "multipartFile", required = false) MultipartFile multipartFile,
                                                       Locale locale) {
        return sendForm(userEppn, authUserEppn, title, steps, id, multipartFile, locale);
    }

    private ResponseEntity<String> sendForm(String userEppn, String authUserEppn, String title,
                                            List<WorkflowStepDto> steps, Long id, MultipartFile multipartFile,
                                            Locale locale) {
        try {
            if (!formService.isFormAuthorized(userEppn, authUserEppn, id)) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .body(messageSource.getMessage("authorization.form.denied", null, locale));
            }
            Form form = formService.getById(id);
            if (Boolean.TRUE.equals(form.getRequireDocumentUpload())) {
                if (multipartFile == null || multipartFile.isEmpty()) {
                    return ResponseEntity.badRequest()
                            .body(messageSource.getMessage("wizard.form.document.required", null, locale));
                }
                try (InputStream inputStream = multipartFile.getInputStream()) {
                    if (pdfService.getPdfParameters(inputStream, 1) == null) {
                        return ResponseEntity.badRequest()
                                .body(messageSource.getMessage("wizard.form.document.invalid", null, locale));
                    }
                }
            } else {
                multipartFile = null;
            }
            List<String> targetEmails = steps.stream().flatMap(step -> step.getTargetEmails().stream()).distinct().toList();
            try (InputStream inputStream = getFormDocumentInputStream(multipartFile)) {
                Data data = dataService.addData(id, userEppn);
                SignBook signBook = signBookService.sendForSign(data.getId(), steps, targetEmails, null, userEppn,
                        authUserEppn, false, null, inputStream, title, true, true, null, false, null);
                return ResponseEntity.ok().body(signBook.getId().toString());
            }
        } catch (Exception e) {
            logger.debug(e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(e.getMessage());
        }
    }

    private InputStream getFormDocumentInputStream(MultipartFile multipartFile) throws IOException {
        if (multipartFile != null) {
            return multipartFile.getInputStream();
        }
        return null;
    }

	@PostMapping("/form/{id}")
	@ResponseBody
	@PreAuthorize("@formService.isFormAuthorized(#userEppn, #authUserEppn, #id)")
	public String addData(@ModelAttribute("userEppn") String userEppn, @ModelAttribute("authUserEppn") String authUserEppn,
						  @PathVariable("id") Long id,
						  @RequestParam Long dataId,
						  @RequestParam MultiValueMap<String, String> formData,
						  RedirectAttributes redirectAttributes,
						  Locale locale) throws JsonProcessingException {
		TypeReference<HashMap<String, String>> type = new TypeReference<>(){};
		Map<String, String> datas = objectMapper.readValue(formData.getFirst("formData"), type);
		Data data = dataService.addData(id, dataId, datas, userEppn, authUserEppn);
		redirectAttributes.addFlashAttribute("message", new UiMessageDto("success", messageSource.getMessage("data.saved", null, locale)));
		return data.getId().toString();
	}


}
