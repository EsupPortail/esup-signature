package org.esupportail.esupsignature.web.controller;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.context.MessageSource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ResponseBody;

@Controller
public class I18nController {

    private static final MediaType JAVASCRIPT_MEDIA_TYPE = MediaType.parseMediaType("application/javascript");

    private static final List<String> JAVASCRIPT_MESSAGE_KEYS = List.of(
            "common.action.cancel",
            "report.massSign.error",
            "common.action.close",
            "common.action.confirm",
            "client.flow.passwordTitle",
            "dialog.title.info",
            "dialog.title.confirm",
            "dialog.title.warning",
            "dialog.title.error",
            "dialog.title.success",
            "dialog.title.progress",
            "dialog.action.restore",
            "dialog.action.sign",
            "dialog.message.signatureInsidePage",
            "dialog.message.mobileSignatureFailed",
            "dialog.message.placeSignature",
            "dialog.message.emptySignature",
            "dialog.message.visaImageRequired",
            "dialog.message.attachmentRequired",
            "dialog.message.attachmentRequested",
            "dialog.message.certifiedDocument",
            "dialog.message.signatureImageFailed",
            "dialog.message.addStepFailed",
            "dialog.message.participantsRequired",
            "dialog.message.signatureUiFailed",
            "dialog.message.saveSpotFailed",
            "dialog.message.signatureOverlap",
            "dialog.message.deleteSpot",
            "dialog.message.deleteWorkflow",
            "dialog.message.discardStepSettings",
            "dialog.message.resetSignatureSettings",
            "dialog.message.signatureSettingsReset",
            "dialog.message.restoreSelection",
            "dialog.message.noSignableRequests",
            "common.search.noResult",
            "common.search.placeholder",
            "common.action.delete",
            "colorPicker.open",
            "colorPicker.close",
            "colorPicker.clear",
            "colorPicker.marker",
            "colorPicker.hueSlider",
            "colorPicker.alphaSlider",
            "colorPicker.input",
            "colorPicker.format",
            "colorPicker.swatch",
            "colorPicker.instruction",
            "slimSelect.placeholder",
            "slimSelect.results",
            "slimSelect.clear",
            "slimSelect.selectedCount",
            "slimSelect.selectAll",
            "slimSelect.unselectAll",
            "selectUser.searching",
            "selectUser.minimumSearch",
            "selectUser.addExternal",
            "nav.status.connected",
            "nav.status.disconnected",
            "nav.dssClient.connected",
            "nav.dssClient.statusUnavailable",
            "nav.dssClient.disconnected",
            "dssClientSettings.error.checkClient",
            "dssClientSettings.unknownHost",
            "dssClientSettings.deviceIdentifier",
            "dssClientSettings.error.generateLink",
            "dssClientSettings.error.clipboard",
            "dssClientSettings.copied",
            "dssClientSettings.error.copyManually",
            "dssClientSettings.error.codeRequired",
            "dssClientSettings.error.authorize",
            "dssClientSettings.cleanupConfirm",
            "dssClientSettings.error.cleanup",
            "home.favorites.add",
            "home.favorites.remove",
            "home.favorites.show",
            "home.favorites.hide",
            "home.favorites.unavailable",
            "home.workflow.deleteConfirm",
            "home.start.formNotFound",
            "home.start.workflowNotFound",
            "home.columns.compact",
            "home.columns.expanded",
            "home.documents.toSign",
            "home.documents.column.name",
            "home.documents.column.workflow",
            "home.documents.column.creator",
            "home.documents.column.issuedAt",
            "home.documents.read",
            "home.documents.unread",
            "home.documents.hasAttachments",
            "home.documents.showPostits",
            "home.documents.empty.search",
            "home.documents.empty.toSign",
            "home.documents.empty.sent",
            "home.documents.empty.all",
            "home.search.instructions",
            "home.search.addTag",
            "home.search.searching",
            "home.search.error",
            "home.search.tagLabel",
            "home.search.removeTag",
            "home.search.minimum",
            "home.search.empty",
            "home.search.count",
            "home.search.query",
            "home.search.created",
            "home.search.creator",
            "home.search.related",
            "home.search.open",
            "home.search.start",
            "home.search.create",
            "home.search.range",
            "home.search.previous",
            "home.search.next",
            "common.label.document",
            "common.label.workflow",
            "common.label.form",
            "signbook.status.pending",
            "signbook.status.refused",
            "signbook.status.expired",
            "signbook.status.completed",
            "filepond.error.reorder",
            "filepond.error.fileTooLarge",
            "filepond.error.upload",
            "filepond.password.title",
            "filepond.password.explanation",
            "filepond.password.unlock",
            "filepond.error.delete",
            "filepond.error.cleanup",
            "filepond.preview.view",
            "filepond.preview.unnamedFile",
            "filepond.preview.viewFile",
            "filepond.preview.title",
            "filepond.preview.imageAlt",
            "filepond.preview.unavailable",
            "filepond.preview.open",
            "filepond.preview.pdfPage",
            "filepond.preview.pdfError",
            "filepond.preview.loading",
            "filepond.preview.zoomOut",
            "filepond.preview.zoomIn",
            "filepond.preview.download",
            "wizard.error.workflowStart",
            "wizard.error.workflowLaunch",
            "wizard.closeWarning"
    );

    private final MessageSource messageSource;

    private final ObjectMapper objectMapper;

    public I18nController(MessageSource messageSource, ObjectMapper objectMapper) {
        this.messageSource = messageSource;
        this.objectMapper = objectMapper;
    }

    @GetMapping(value = "/i18n/messages.js", produces = "application/javascript")
    @ResponseBody
    public ResponseEntity<String> messages(Locale locale) throws JsonProcessingException {
        Map<String, String> messages = new LinkedHashMap<>();
        for (String key : JAVASCRIPT_MESSAGE_KEYS) {
            messages.put(key, messageSource.getMessage(key, null, locale));
        }

        String body = "globalThis.esupLocale = " + objectMapper.writeValueAsString(locale.getLanguage()) + ";\n"
                + "globalThis.esupMessages = Object.freeze(" + objectMapper.writeValueAsString(messages) + ");\n"
                + "globalThis.esupMessage = (key, fallback = key) => globalThis.esupMessages[key] ?? fallback;\n";

        return ResponseEntity.ok()
                .contentType(JAVASCRIPT_MEDIA_TYPE)
                .cacheControl(CacheControl.noCache().cachePrivate())
                .header(HttpHeaders.CONTENT_LANGUAGE, locale.toLanguageTag())
                .body(body);
    }
}
