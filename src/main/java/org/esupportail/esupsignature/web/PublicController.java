package org.esupportail.esupsignature.web;

import com.google.zxing.WriterException;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import com.google.zxing.qrcode.encoder.ByteMatrix;
import com.google.zxing.qrcode.encoder.Encoder;
import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import jakarta.servlet.http.HttpSession;
import org.apache.commons.io.FileUtils;
import org.esupportail.esupsignature.service.utils.sign.MobileSignTokenService;
import org.esupportail.esupsignature.service.validation.DocumentValidationService;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.dto.validation.DocumentValidationResult;
import org.esupportail.esupsignature.entity.AuditTrail;
import org.esupportail.esupsignature.entity.Log;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.exception.EsupSignatureFsException;
import org.esupportail.esupsignature.service.*;
import org.esupportail.esupsignature.service.security.PreAuthorizeService;
import org.esupportail.esupsignature.service.utils.file.FileService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.info.BuildProperties;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.util.UriUtils;

import java.io.ByteArrayOutputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;

@Controller

@RequestMapping("/public")
public class PublicController {

    private static final Logger logger = LoggerFactory.getLogger(PublicController.class);

    private final BuildProperties buildProperties;
    private final GlobalProperties globalProperties;
    private final LogService logService;
    private final SignRequestService signRequestService;
    private final AuditTrailService auditTrailService;
    private final FileService fileService;
    private final UserService userService;
    private final PreAuthorizeService preAuthorizeService;
    private final DocumentValidationService documentValidationService;
    private final MobileSignTokenService mobileSignTokenService;

    public PublicController(@Autowired(required = false) BuildProperties buildProperties, GlobalProperties globalProperties, LogService logService, SignRequestService signRequestService, AuditTrailService auditTrailService, FileService fileService, UserService userService, PreAuthorizeService preAuthorizeService, DocumentValidationService documentValidationService, MobileSignTokenService mobileSignTokenService) {
        this.buildProperties = buildProperties;
        this.globalProperties = globalProperties;
        this.logService = logService;
        this.signRequestService = signRequestService;
        this.auditTrailService = auditTrailService;
        this.fileService = fileService;
        this.userService = userService;
        this.preAuthorizeService = preAuthorizeService;
        this.documentValidationService = documentValidationService;
        this.mobileSignTokenService = mobileSignTokenService;
    }

    @GetMapping(value = {"/control", "/control/"})
    public String control() {
        return "public/control";
    }

    @GetMapping("/control/{token}/login")
    public String loginForControl(@PathVariable String token, HttpSession session) {
        if (auditTrailService.getAuditTrailByToken(token) == null) {
            return "error";
        }
        String resumeUrl = "/user/signrequests/control/" + UriUtils.encodePathSegment(token, StandardCharsets.UTF_8);
        session.setAttribute("after_oauth_redirect", resumeUrl);
        return "redirect:" + resumeUrl + "?redirect=" + resumeUrl;
    }

    @GetMapping(value = "/control/{token}")
    public String controlToken(@PathVariable String token, Model model) throws EsupSignatureFsException, IOException {
        AuditTrail auditTrail = auditTrailService.getAuditTrailByToken(token);
        if(auditTrail == null) {
            return "error";
        }
        model.addAttribute("auditTrailChecked", false);
        addReferenceInformation(model, token);
        if (buildProperties != null) {
            model.addAttribute("version", buildProperties.getVersion());
        }
        model.addAttribute("token", token);
        return "public/control";
    }

    @PostMapping(value = "/control/{token}")
    public String checkFile(@PathVariable String token, @RequestParam(value = "multipartFile") MultipartFile multipartFile,
                            Model model, HttpSession httpSession) throws IOException {
        byte[] bytes = multipartFile.getBytes();
        String checksum = fileService.getFileChecksum(new ByteArrayInputStream(bytes));
        AuditTrail auditTrail = auditTrailService.getAuditTrailFromCheksum(checksum);
        boolean matchingAudit = auditTrail != null && (token == null || "null".equals(token) || token.equals(auditTrail.getToken()));
        model.addAttribute("token", matchingAudit ? auditTrail.getToken() : token);
        model.addAttribute("auditTrailChecked", matchingAudit);
        model.addAttribute("error", !matchingAudit);
        if (!matchingAudit) {
            addErrorReason(model, token, auditTrail, checksum, multipartFile);
            addReferenceInformation(model, token);
        } else if (hasUserRole()) {
            model.addAttribute("showTechnicalDetails", true);
        }
        if (matchingAudit) {
            addValidation(model, documentValidationService.validate(bytes, null, auditTrail, true));
            model.addAttribute("auditTrail", auditTrail);
            if (auditTrail.getDocumentSize() != null) {
                model.addAttribute("size", FileUtils.byteCountToDisplaySize(auditTrail.getDocumentSize()));
            }
            List<Log> logs = logService.getFullByToken(auditTrail.getToken());
            model.addAttribute("logs", logs);
            Optional<SignRequest> signRequest = signRequestService.getSignRequestByToken(auditTrail.getToken());
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            String eppn = null;
            if (auth != null && !"anonymousUser".equals(auth.getName())) {
                eppn = userService.tryGetEppnFromLdap(auth);
                if (httpSession.getAttribute("suEppn") != null) {
                    eppn = httpSession.getAttribute("suEppn").toString();
                }
            }
            setControlValues(model, signRequest, auditTrail, eppn);
        }
        if (buildProperties != null) {
            model.addAttribute("version", buildProperties.getVersion());
        }
        return "public/control";
    }

    private void addReferenceInformation(Model model, String token) {
        model.addAttribute("controlLoginRequired", !hasUserRole());
        if (hasUserRole() && token != null && !"null".equals(token)) {
            AuditTrail reference = auditTrailService.getAuditTrailByToken(token);
            if (reference != null) {
                model.addAttribute("referenceDocumentName", reference.getDocumentName());
                model.addAttribute("referenceDocumentType", reference.getDocumentType());
                model.addAttribute("referenceDocumentSize", reference.getDocumentSize());
                model.addAttribute("referenceDocumentChecksum", reference.getDocumentCheckSum());
                model.addAttribute("referenceSignatures", auditTrailService.getReferenceSignatures(token));
                model.addAttribute("referenceAvailable", true);
            }
        }
    }

    private boolean hasUserRole() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.isAuthenticated() && auth.getAuthorities().stream().anyMatch(a -> "ROLE_USER".equals(a.getAuthority()));
    }

    private void addErrorReason(Model model, String token, AuditTrail foundAuditTrail, String checksum, MultipartFile multipartFile) {
        boolean showReason = hasUserRole();
        if (foundAuditTrail != null) {
            if (showReason) {
                model.addAttribute("errorReason", "publicControl.error.otherWorkflow");
            }
            logger.warn("control: document of another workflow (token={}, foundToken={}, file={}, checksum={})", token, foundAuditTrail.getToken(), multipartFile.getOriginalFilename(), checksum);
        } else if (token == null || "null".equals(token)) {
            if (showReason) {
                model.addAttribute("errorReason", "publicControl.error.unknownChecksum");
            }
            logger.warn("control: unknown checksum {} (file={}, size={})", checksum, multipartFile.getOriginalFilename(), multipartFile.getSize());
        } else {
            AuditTrail expectedAuditTrail = auditTrailService.getAuditTrailByToken(token);
            if (expectedAuditTrail != null) {
                if (showReason) {
                model.addAttribute("errorReason", "publicControl.error.checksumMismatch");
            }
                logger.warn("control: checksum mismatch for token {} (file={}, providedChecksum={}, providedSize={}, expectedChecksum={}, expectedSize={}, expectedName={})", token, multipartFile.getOriginalFilename(), checksum, multipartFile.getSize(), expectedAuditTrail.getDocumentCheckSum(), expectedAuditTrail.getDocumentSize(), expectedAuditTrail.getDocumentName());
            } else {
                if (showReason) {
                model.addAttribute("errorReason", "publicControl.error.noAuditTrail");
            }
                logger.warn("control: no audit trail for token {} (file={}, providedChecksum={})", token, multipartFile.getOriginalFilename(), checksum);
            }
        }
    }

    private void addValidation(Model model, DocumentValidationResult validation) {
        model.addAttribute("validationAvailable", validation.isValidationAvailable());
        model.addAttribute("validationSignatures", validation.getSignatures());
        model.addAttribute("pdfaReport", validation.getPdfaReport());
    }

    private void setControlValues(Model model, Optional<SignRequest> signRequest, AuditTrail auditTrail, String eppn) {
        if(signRequest.isPresent()) {
            model.addAttribute("signRequest", signRequest.get());
            if (auditTrail.getDocumentCheckSum() == null) {
                model.addAttribute("usersHasRefused", auditTrailService.checkUserResponseRefused(signRequest.get()));
            }
            if (eppn != null) {
                model.addAttribute("viewAccess", preAuthorizeService.checkUserViewRights(signRequest.get().getId(), eppn, eppn));
            }

        }
    }

    // Mobile sign endpoints
    
    @GetMapping("/mobile-sign/{token}")
    public String showMobileSignPage(@PathVariable String token, Model model) {
        boolean valid = mobileSignTokenService.validateToken(token);
        boolean used = mobileSignTokenService.isTokenUsed(token);
        boolean expired = !used && !valid;
        Date expirationDate = mobileSignTokenService.getTokenExpirationDate(token);

        model.addAttribute("token", token);
        model.addAttribute("expired", expired);
        model.addAttribute("used", used);
        model.addAttribute("expiresAtEpochMillis", expirationDate != null ? expirationDate.getTime() : null);
        return "public/mobile-sign";
    }

    @GetMapping(value = "/mobile-sign/{token}/qrcode.png", produces = MediaType.IMAGE_PNG_VALUE)
    @ResponseBody
    public ResponseEntity<byte[]> showMobileSignQrCode(@PathVariable String token) throws Exception {
        if (!mobileSignTokenService.tokenExists(token)) {
            return ResponseEntity.notFound().build();
        }

        String mobileSignUrl = buildMobileSignUrl(token);
        BufferedImage qrCode = renderMobileSignQrCode(mobileSignUrl);
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        ImageIO.write(qrCode, "PNG", outputStream);

        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_PNG)
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(outputStream.toByteArray());
    }

    private BufferedImage renderMobileSignQrCode(String url) throws WriterException {
        ByteMatrix matrix = Encoder.encode(url, ErrorCorrectionLevel.H).getMatrix();
        int size = 300;
        int moduleSize = size / (matrix.getWidth() + 8);
        int offset = (size - matrix.getWidth() * moduleSize) / 2;
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, size, size);
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Color foreground = new Color(20, 39, 72);
            graphics.setColor(foreground);
            for (int y = 0; y < matrix.getHeight(); y++) {
                for (int x = 0; x < matrix.getWidth(); x++) {
                    boolean finder = (x < 7 && y < 7)
                            || (x >= matrix.getWidth() - 7 && y < 7)
                            || (x < 7 && y >= matrix.getHeight() - 7);
                    if (matrix.get(x, y) == 1 && !finder) {
                        graphics.fillRoundRect(offset + x * moduleSize, offset + y * moduleSize,
                                moduleSize, moduleSize, moduleSize, moduleSize);
                    }
                }
            }
            drawQrCodeFinder(graphics, offset, offset, moduleSize, foreground);
            drawQrCodeFinder(graphics, offset + (matrix.getWidth() - 7) * moduleSize, offset, moduleSize, foreground);
            drawQrCodeFinder(graphics, offset, offset + (matrix.getHeight() - 7) * moduleSize, moduleSize, foreground);
        } finally {
            graphics.dispose();
        }
        return image;
    }

    private void drawQrCodeFinder(Graphics2D graphics, int x, int y, int moduleSize, Color foreground) {
        graphics.setColor(foreground);
        graphics.fillRoundRect(x, y, 7 * moduleSize, 7 * moduleSize, 2 * moduleSize, 2 * moduleSize);
        graphics.setColor(Color.WHITE);
        graphics.fillRoundRect(x + moduleSize, y + moduleSize, 5 * moduleSize, 5 * moduleSize, moduleSize, moduleSize);
        graphics.setColor(foreground);
        graphics.fillRoundRect(x + 2 * moduleSize, y + 2 * moduleSize, 3 * moduleSize, 3 * moduleSize, moduleSize, moduleSize);
    }

    @PostMapping("/mobile-sign/{token}/preview")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> saveSignaturePreview(
            @PathVariable String token,
            @RequestParam(value = "signImageBase64", required = false) String signImageBase64,
            @RequestParam(value = "signatureSource", required = false, defaultValue = MobileSignTokenService.SIGNATURE_SOURCE_DRAW) String signatureSource) {

        Map<String, Object> response = new HashMap<>();

        if (mobileSignTokenService.validateToken(token)) {
            boolean success = mobileSignTokenService.saveSignaturePreview(token, signImageBase64, signatureSource);
            if (success) {
                response.put("success", true);
                response.put("message", "Signature transmise. Revenez sur votre ordinateur pour la vérifier, puis utilisez le bouton d'enregistrement si elle vous convient.");
                return ResponseEntity.ok(response);
            } else {
                response.put("success", false);
                response.put("message", "Erreur lors de la transmission de la signature");
                return ResponseEntity.badRequest().body(response);
            }
        } else {
            response.put("success", false);
            response.put("message", "Token invalide ou expiré. Veuillez générer un nouveau QR code.");
            return ResponseEntity.badRequest().body(response);
        }
    }

    @PostMapping("/mobile-sign/{token}/finish")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> finishSignaturePreview(@PathVariable String token) {
        Map<String, Object> response = new HashMap<>();

        if (mobileSignTokenService.markFinished(token)) {
            response.put("success", true);
            response.put("message", "Signature confirmée.");
            return ResponseEntity.ok(response);
        }

        response.put("success", false);
        response.put("message", "Token invalide ou expiré.");
        return ResponseEntity.badRequest().body(response);
    }

    @GetMapping("/mobile-sign/{token}/preview")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> getSignaturePreview(@PathVariable String token) {
        Map<String, Object> response = new HashMap<>();
        String signImageBase64 = mobileSignTokenService.getPendingSignaturePreview(token);

        if (signImageBase64 == null) {
            response.put("success", false);
            response.put("message", "Aucune signature temporaire n'est disponible pour ce lien.");
            return noStore(ResponseEntity.badRequest()).body(response);
        }

        response.put("success", true);
        response.put("signImageBase64", signImageBase64);
        response.put("signatureSource", mobileSignTokenService.getPendingSignaturePreviewSource(token));
        return noStore(ResponseEntity.ok()).body(response);
    }

    @GetMapping("/mobile-sign/{token}/status")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> checkTokenStatus(@PathVariable String token) {
        Map<String, Object> response = new HashMap<>();
        boolean valid = mobileSignTokenService.validateToken(token);
        boolean used = mobileSignTokenService.isTokenUsed(token);
        boolean expired = mobileSignTokenService.isTokenExpired(token);
        Date expirationDate = mobileSignTokenService.getTokenExpirationDate(token);

        response.put("exists", mobileSignTokenService.tokenExists(token));
        response.put("valid", valid);
        response.put("used", used);
        response.put("expired", expired);
        response.put("previewAvailable", mobileSignTokenService.hasPendingSignaturePreview(token));
        response.put("previewTimestamp", mobileSignTokenService.getPendingSignaturePreviewTimestamp(token));
        response.put("finished", mobileSignTokenService.isTokenFinished(token));
        if (expirationDate != null) {
            response.put("expiresAtEpochMillis", expirationDate.getTime());
        }

        if (valid) {
            response.put("message", "Lien mobile valide");
        } else if (used) {
            response.put("message", "Signature enregistrée");
        } else if (expired) {
            response.put("message", "Lien mobile expiré");
        } else {
            response.put("message", "Lien mobile invalide");
        }

        return noStore(ResponseEntity.ok()).body(response);
    }

    private ResponseEntity.BodyBuilder noStore(ResponseEntity.BodyBuilder response) {
        return response
                .header(HttpHeaders.CACHE_CONTROL, "no-store, no-cache, max-age=0, must-revalidate")
                .header(HttpHeaders.PRAGMA, "no-cache")
                .header(HttpHeaders.EXPIRES, "0");
    }

    private String buildMobileSignUrl(String token) {
        String baseUrl = globalProperties.getRootUrl();
        if (baseUrl == null || baseUrl.isEmpty()) {
            baseUrl = "http://" + globalProperties.getDomain();
        }
        if (baseUrl.endsWith("/")) {
            baseUrl = baseUrl.substring(0, baseUrl.length() - 1);
        }
        return baseUrl + "/public/mobile-sign/" + token;
    }
}
