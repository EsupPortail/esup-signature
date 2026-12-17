package org.esupportail.esupsignature.web.controller.user;

import eu.europa.esig.dss.alert.exception.AlertException;
import eu.europa.esig.dss.model.ToBeSigned;
import jakarta.validation.Valid;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.dss.model.*;
import org.esupportail.esupsignature.dssclient.dto.DssClientDeviceDto;
import org.esupportail.esupsignature.dssclient.exception.DssClientSignatureException;
import org.esupportail.esupsignature.dssclient.service.DssClientConnectionRegistry;
import org.esupportail.esupsignature.dssclient.service.DssClientDeviceService;
import org.esupportail.esupsignature.dssclient.service.DssClientSignatureService;
import org.esupportail.esupsignature.entity.Report;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.enums.*;
import org.esupportail.esupsignature.exception.EsupSignatureException;
import org.esupportail.esupsignature.exception.EsupSignatureRuntimeException;
import org.esupportail.esupsignature.service.ReportService;
import org.esupportail.esupsignature.service.SignBookService;
import org.esupportail.esupsignature.service.SignRequestService;
import org.esupportail.esupsignature.service.UserService;
import org.esupportail.esupsignature.service.security.PreAuthorizeService;
import org.esupportail.esupsignature.service.utils.StepStatus;
import org.esupportail.esupsignature.service.utils.sign.NexuService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.Serializable;
import java.io.StringWriter;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Controller
@RequestMapping("/nexu-sign")
public class NexuProcessController implements Serializable {

	private static final Logger logger = LoggerFactory.getLogger(NexuProcessController.class);

	@ModelAttribute("activeMenu")
	public String getActiveMenu() {
		return "signrequests";
	}

	private final PreAuthorizeService preAuthorizeService;
	private final NexuService nexuService;
	private final UserService userService;
	private final SignBookService signBookService;
	private final SignRequestService signRequestService;
	private final ReportService reportService;
	private final GlobalProperties globalProperties;
	private final DssClientDeviceService dssClientDeviceService;
	private final DssClientConnectionRegistry dssClientConnectionRegistry;
	private final DssClientSignatureService dssClientSignatureService;

    public NexuProcessController(PreAuthorizeService preAuthorizeService, NexuService nexuService, UserService userService, SignBookService signBookService, SignRequestService signRequestService, ReportService reportService, GlobalProperties globalProperties, DssClientDeviceService dssClientDeviceService, DssClientConnectionRegistry dssClientConnectionRegistry, DssClientSignatureService dssClientSignatureService) {
        this.preAuthorizeService = preAuthorizeService;
        this.nexuService = nexuService;
        this.userService = userService;
        this.signBookService = signBookService;
        this.signRequestService = signRequestService;
        this.reportService = reportService;
        this.globalProperties = globalProperties;
        this.dssClientDeviceService = dssClientDeviceService;
        this.dssClientConnectionRegistry = dssClientConnectionRegistry;
        this.dssClientSignatureService = dssClientSignatureService;
    }

	@GetMapping(value = "/start", produces = "text/html")
	public String startNexuProcess(@ModelAttribute("userEppn") String userEppn, @ModelAttribute("authUserEppn") String authUserEppn,
								   @RequestParam("ids") List<Long> ids, Model model) {
		populateNexuStartModel(userEppn, authUserEppn, ids, model);
		model.addAttribute("fullScreen", true);
		return "user/signrequests/nexu-signature-process";
	}

	@GetMapping(value = "/start-fragment", produces = "text/html")
	public String startNexuProcessFragment(@ModelAttribute("userEppn") String userEppn, @ModelAttribute("authUserEppn") String authUserEppn,
									 @RequestParam("ids") List<Long> ids, Model model) {
		populateNexuStartModel(userEppn, authUserEppn, ids, model);
		model.addAttribute("fullScreen", false);
		return "user/signrequests/nexu-signature-process-content";
	}

	private void populateNexuStartModel(String userEppn, String authUserEppn, List<Long> ids, Model model) {
		for(Long id : ids) {
			if(!preAuthorizeService.signRequestSign(id, userEppn, authUserEppn)) throw new EsupSignatureRuntimeException("Vous n'avez pas les droits pour signer ce document");
			signRequestService.deleteNexu(id);
//			SignRequest signRequest = signRequestService.getById(id);
//			allIds.addAll(signRequest.getParentSignBook().getSignRequests().stream().map(SignRequest::getId).toList());
		}
		logger.info("init nexu sign by : " + userEppn + " for signRequest : " + ids);
		model.addAttribute("ids", ids);
		model.addAttribute("id", ids.get(0));
		if(ids.size() > 1) {
			Report report = reportService.createReport(authUserEppn);
			model.addAttribute("massSignReportId", report.getId());
		}
		User user = userService.getByEppn(userEppn);
		if(user.getUserType().equals(UserType.external)) {
			model.addAttribute("urlProfil", "otp");
		} else {
			model.addAttribute("urlProfil", "user");
		}
		model.addAttribute("rootUrl", globalProperties.getRootUrl());
		model.addAttribute("addExtra", false);
		model.addAttribute("legacyNexuEnabled", globalProperties.isNexuEnabled());
		boolean hasRegisteredDssClient = dssClientDeviceService.hasRegisteredDevice(userEppn);
		List<String> connectedDeviceIds = dssClientConnectionRegistry.findConnectedDevices(userEppn);
		List<DssClientDeviceDto> dssClientDevices = dssClientDeviceService.listDevices(userEppn).stream()
				.map(device -> DssClientDeviceDto.from(device, connectedDeviceIds.contains(device.getDeviceId())))
				.toList();
		model.addAttribute("hasRegisteredDssClient", hasRegisteredDssClient);
		model.addAttribute("dssClientDevices", dssClientDevices);
		model.addAttribute("connectedDssClientDeviceIds", connectedDeviceIds);
	}

	@GetMapping(value = "/dss-client-status")
	@ResponseBody
	public Map<String, Object> dssClientStatus(@ModelAttribute("userEppn") String userEppn) {
		return buildDssClientStatus(userEppn);
	}

	@GetMapping(value = "/dss-client-sign-progress")
	@ResponseBody
	public ResponseEntity<Map<String, Object>> dssClientSignProgress(
			@ModelAttribute("userEppn") String userEppn,
			@RequestParam("deviceId") String deviceId) {
		if (dssClientDeviceService.findActiveDevice(userEppn, deviceId).isEmpty()) {
			return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
		}
		return ResponseEntity.ok(dssClientConnectionRegistry.getSignatureProgress(deviceId));
	}

    @GetMapping("/dss-client-documents")
    public String dssClientDocuments(@ModelAttribute("userEppn") String userEppn,
                                     @RequestParam("deviceId") String deviceId,
                                     @RequestParam("ids") List<Long> ids,
                                     @RequestParam("preparationId") String preparationId,
                                     @RequestParam(value = "statusOnly", defaultValue = "false") boolean statusOnly, Model model) {
        if (dssClientDeviceService.findActiveDevice(userEppn, deviceId).isEmpty()) {
            throw new AccessDeniedException(userEppn);
        }
        DssClientSignatureService.PreparedDocuments preparedDocuments =
                dssClientSignatureService.getPreparedDocuments(deviceId, ids, preparationId);
        model.addAttribute("preparedDocuments", preparedDocuments);
        Map<String, Object> workflow = Map.of();
        if (preparedDocuments != null) {
            workflow = dssClientConnectionRegistry.getWorkflow(deviceId);
        }
        model.addAttribute("workflow", workflow);
        int completedSignatureCount = 0;
        if (preparedDocuments != null && "finalizing".equals(workflow.get("phase"))) {
            completedSignatureCount = preparedDocuments.getSignatureCount();
        } else if (preparedDocuments != null && "signing".equals(workflow.get("phase"))) {
            Map<String, Object> signatureProgress = dssClientConnectionRegistry.getSignatureProgress(deviceId);
            completedSignatureCount = ((Number) signatureProgress.getOrDefault("completed", 0)).intValue();
        }
        model.addAttribute("completedSignatureCount", completedSignatureCount);
        int finalizedDocuments = ((Number) workflow.getOrDefault("finalizedDocuments", 0)).intValue();
        int totalDocuments = ((Number) workflow.getOrDefault("totalDocuments", 0)).intValue();
        int finalizationPercent = 0;
        if (totalDocuments > 0) {
            finalizationPercent = finalizedDocuments * 100 / totalDocuments;
        }
        model.addAttribute("finalizedDocuments", finalizedDocuments);
        model.addAttribute("totalDocuments", totalDocuments);
        model.addAttribute("finalizationPercent", finalizationPercent);
        model.addAttribute("statusOnly", statusOnly);
        model.addAttribute("deviceId", deviceId);
        model.addAttribute("ids", ids);
        model.addAttribute("preparationId", preparationId);
        if (statusOnly) {
            model.addAttribute("finalizationSwapOob", "true");
            return "fragments/signatures/dss-client-documents :: status";
        }
        return "fragments/signatures/dss-client-documents :: documents";
    }

	private Map<String, Object> buildDssClientStatus(String userEppn) {
		boolean hasRegisteredDssClient = dssClientDeviceService.hasRegisteredDevice(userEppn);
		List<String> connectedDeviceIds = dssClientConnectionRegistry.findConnectedDevices(userEppn);
		List<DssClientDeviceDto> dssClientDevices = dssClientDeviceService.listDevices(userEppn).stream()
				.map(device -> DssClientDeviceDto.from(device, connectedDeviceIds.contains(device.getDeviceId())))
				.toList();
		Map<String, Object> status = new HashMap<>();
		status.put("hasRegisteredDssClient", hasRegisteredDssClient);
		status.put("hasConnectedDssClient", !connectedDeviceIds.isEmpty());
		status.put("connectedDeviceIds", connectedDeviceIds);
		status.put("devices", dssClientDevices);
		return status;
	}

    @GetMapping("/dss-client-modes")
    public String dssClientModes(@ModelAttribute("userEppn") String userEppn,
                                 @RequestParam("deviceId") String deviceId, Model model) {
        checkDssClientOwner(userEppn, deviceId);
        populateLocalModes(deviceId, model);
        return "fragments/signatures/dss-client-modes :: modes";
    }

    private void checkDssClientOwner(String userEppn, String deviceId) {
        if (dssClientDeviceService.findActiveDevice(userEppn, deviceId).isEmpty()) {
            throw new AccessDeniedException(userEppn);
        }
    }

    private void populateLocalModes(String deviceId, Model model) {
        model.addAttribute("deviceId", deviceId);
        model.addAttribute("addCorrelationId", java.util.UUID.randomUUID().toString());
        model.addAttribute("manageCorrelationId", java.util.UUID.randomUUID().toString());
        String protocolState = dssClientConnectionRegistry.getProtocolState(deviceId);
        model.addAttribute("protocolState", protocolState);
        if ("COMPATIBLE".equals(protocolState)) {
            try {
                model.addAttribute("inventory", dssClientSignatureService.localModes(deviceId));
            } catch (RuntimeException exception) {
                model.addAttribute("modesError", "dssclient.modes.error");
            }
        }
    }

    @PostMapping("/dss-client-pkcs12-add")
    public String addDssClientPkcs12(@ModelAttribute("userEppn") String userEppn,
                                     @RequestParam("deviceId") String deviceId,
                                     @RequestParam("addCorrelationId") String addCorrelationId, Model model) {
        checkDssClientOwner(userEppn, deviceId);
        try {
            dssClientSignatureService.addPkcs12(deviceId, addCorrelationId);
        } catch (RuntimeException exception) {
            model.addAttribute("modesError", "dssclient.modes.add.error");
        }
        populateLocalModes(deviceId, model);
        return "fragments/signatures/dss-client-modes :: modes";
    }

    @PostMapping("/dss-client-keystores-manage")
    public String manageDssClientKeystores(@ModelAttribute("userEppn") String userEppn,
                                          @RequestParam("deviceId") String deviceId,
                                          @RequestParam("manageCorrelationId") String manageCorrelationId, Model model) {
        checkDssClientOwner(userEppn, deviceId);
        try {
            dssClientSignatureService.manageKeystores(deviceId, manageCorrelationId);
            model.addAttribute("manageMessage", "dssclient.manage.opened");
        } catch (DssClientSignatureException exception) {
            String key = "dssclient.error.generic";
            switch (exception.getErrorCode()) {
                case "client.busy", "mode.unavailable", "protocol.unsupported", "client.not_authenticated" -> key = "dssclient.manage." + exception.getErrorCode();
                case "timeout" -> key = "dssclient.error.timeout";
                default -> { }
            }
            model.addAttribute("manageError", key);
        } catch (RuntimeException exception) {
            model.addAttribute("manageError", "dssclient.error.generic");
        }
        model.addAttribute("deviceId", deviceId);
        model.addAttribute("manageCorrelationId", java.util.UUID.randomUUID().toString());
        model.addAttribute("protocolState", dssClientConnectionRegistry.getProtocolState(deviceId));
        return "fragments/signatures/dss-client-modes :: manage";
    }

    @PostMapping("/dss-client-pkcs12-cancel")
    @ResponseBody
    public ResponseEntity<Void> cancelDssClientPkcs12(@ModelAttribute("userEppn") String userEppn,
                                                      @RequestParam("deviceId") String deviceId,
                                                      @RequestParam("addCorrelationId") String addCorrelationId) {
        checkDssClientOwner(userEppn, deviceId);
        dssClientSignatureService.cancelPkcs12(deviceId, addCorrelationId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/dss-client-cancel")
    @ResponseBody
    public ResponseEntity<Void> cancelDssClient(@ModelAttribute("userEppn") String userEppn,
                                               @RequestParam("deviceId") String deviceId,
                                               @RequestParam("preparationId") String preparationId) {
        if (dssClientDeviceService.findActiveDevice(userEppn, deviceId).isEmpty()) {
            throw new AccessDeniedException(userEppn);
        }
        dssClientSignatureService.cancel(userEppn, deviceId, preparationId);
        return ResponseEntity.noContent().build();
    }

	@PostMapping(value = "/dss-client-sign")
	@ResponseBody
	public ResponseEntity<?> dssClientSign(@ModelAttribute("userEppn") String userEppn,
										   @ModelAttribute("authUserEppn") String authUserEppn,
										   @RequestParam("ids") List<Long> ids,
										   @RequestParam("deviceId") String deviceId,
										   @RequestParam(value = "massSignReportId", required = false) Long massSignReportId,
                                           @RequestParam("preparationId") String preparationId,
                                           @RequestParam("inventoryId") String inventoryId,
                                           @RequestParam("modeId") String modeId) {
		try {
			dssClientSignatureService.sign(userEppn, authUserEppn, ids, deviceId, massSignReportId, preparationId, inventoryId, modeId);
			return ResponseEntity.ok(Map.of("status", "signed"));
		} catch (DssClientSignatureException e) {
			Map<String, Object> body = new HashMap<>();
			body.put("errorCode", e.getErrorCode());
            body.put("signatureStatus", e.getSignatureStatus());
            body.put("finalizedIndexes", e.getFinalizedIndexes());
			body.put("userMessage", e.getMessage());
			body.put("errorMessage", e.getMessage());
			if (e.getTechnicalDetail() != null && !e.getTechnicalDetail().isBlank()) {
				body.put("technicalDetail", e.getTechnicalDetail());
			}
			if (e.getFailedIndex() != null) {
				body.put("failedIndex", e.getFailedIndex());
			}
			if (e.getFailedDocumentName() != null && !e.getFailedDocumentName().isBlank()) {
				body.put("failedDocumentName", e.getFailedDocumentName());
			}
			return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(body);
		} catch (AccessDeniedException e) {
			throw e;
		} catch (Exception e) {
			logger.error("DSS client signature failed: {}", e.getMessage(), e);
			return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("errorMessage", e.getMessage()));
		}
	}

	@PreAuthorize("@preAuthorizeService.signRequestSign(#id, #userEppn, #authUserEppn)")
	@PostMapping(value = "/get-data-to-sign")
	@ResponseBody
	public ResponseEntity<?> getDataToSign(@ModelAttribute("userEppn") String userEppn,
										   @ModelAttribute("authUserEppn") String authUserEppn,
										   @RequestBody @Valid DataToSignParams dataToSignParams,
										   @RequestParam(value = "massSignReportId", required = false) Long massSignReportId,
										   @RequestParam("id") Long id) throws IOException {
		reportService.checkReportOwner(massSignReportId, authUserEppn);
		logger.info("get data to sign for signRequest: " + id);
		try {
			AbstractSignatureForm abstractSignatureForm = nexuService.getSignatureForm(id, userEppn, new Date());
			abstractSignatureForm.setCertificate(dataToSignParams.getSigningCertificate());
			abstractSignatureForm.setCertificateChain(dataToSignParams.getCertificateChain());
			abstractSignatureForm.setEncryptionAlgorithm(dataToSignParams.getEncryptionAlgorithm());
			GetDataToSignResponse responseJson = new GetDataToSignResponse();
			ToBeSigned dataToSign = nexuService.getDataToSign(id, userEppn, abstractSignatureForm);
			responseJson.setDataToSign(dataToSign.getBytes());
			nexuService.saveNexuSignature(id, abstractSignatureForm, userEppn);
			return ResponseEntity.ok(responseJson);
		} catch (Exception e) {
			// build stacktrace string
			StringWriter sw = new StringWriter();
			e.printStackTrace(new PrintWriter(sw));
			String trace = sw.toString();

			// Log as WARN for DSS alert exceptions or expired certificate messages, otherwise as ERROR
			if (e instanceof AlertException || (e.getMessage() != null && e.getMessage().toLowerCase().contains("expired"))) {
				logger.warn("Error on signature creation (alert): {}", e.getMessage());
			} else {
				logger.error(e.getMessage(), e);
			}

			if(massSignReportId != null) {
				reportService.addSignRequestToReport(massSignReportId, id, ReportStatus.nexuError, authUserEppn);
			}
			signRequestService.cleanSignRequestParams(id);

			Map<String, Object> body = new HashMap<>();
			body.put("errorMessage", e.getMessage());
			body.put("trace", trace);

			return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(body);
		}
	}

	@PreAuthorize("@preAuthorizeService.signRequestSign(#id, #userEppn, #authUserEppn)")
	@PostMapping(value = "/sign-document")
	@ResponseBody
	public ResponseEntity<?> signDocument(@ModelAttribute("userEppn") String userEppn, @ModelAttribute("authUserEppn") String authUserEppn,
										  @RequestBody @Valid SignResponse signatureValue,
										  @RequestParam(value = "massSignReportId", required = false) Long massSignReportId,
									  @RequestParam("id") Long id) throws EsupSignatureRuntimeException, EsupSignatureException {
		reportService.checkReportOwner(massSignReportId, authUserEppn);
		AbstractSignatureForm abstractSignatureForm = nexuService.getAbstractSignatureForm(id);
		abstractSignatureForm.setSignatureValue(signatureValue.getSignatureValue());
        SignDocumentResponse responseJson = nexuService.getSignDocumentResponse(id, signatureValue, abstractSignatureForm, userEppn);
		signRequestService.updateStatus(id, SignRequestStatus.signed, BusinessActionType.SIGNATURE_APPLIED, "Signature", null, "SUCCESS", null,null,null,null, userEppn, authUserEppn);
		StepStatus stepStatus = signRequestService.applyEndOfSignRules(id, userEppn, authUserEppn, SignType.signature, "");
		if(stepStatus.equals(StepStatus.last_end)) {
			signBookService.completeSignRequest(id, authUserEppn, "Tous les documents sont signés");
		} else if (stepStatus.equals(StepStatus.completed)){
			signBookService.pendingSignRequest(id, null, userEppn, authUserEppn, false);
		}
		if(massSignReportId != null) {
			reportService.addSignRequestToReport(massSignReportId, id, ReportStatus.signed, authUserEppn);
		}
		signRequestService.deleteNexu(id);
		return ResponseEntity.ok().body(responseJson);
	}

	@PostMapping(value = "/error")
	@ResponseBody
	public void error(@ModelAttribute("userEppn") String userEppn, @ModelAttribute("authUserEppn") String authUserEppn, @RequestParam List<Long> ids, @RequestParam(value = "massSignReportId", required = false) Long massSignReportId) throws EsupSignatureRuntimeException, IOException {
		reportService.checkReportOwner(massSignReportId, authUserEppn);
		for(Long id : ids) {
			if(preAuthorizeService.signRequestSign(id, userEppn, authUserEppn)) {
				signRequestService.cleanSignRequestParams(id);
				signRequestService.deleteNexu(id);
				if(massSignReportId != null) {
					reportService.addSignRequestToReport(massSignReportId, id, ReportStatus.nexuError, authUserEppn);
				}
			}
		}
	}

}
