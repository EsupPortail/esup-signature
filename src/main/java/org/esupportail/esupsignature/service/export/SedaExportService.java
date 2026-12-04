package org.esupportail.esupsignature.service.export;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.dto.ws.SedaExportDataWsDto;
import org.esupportail.esupsignature.entity.Document;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.exception.EsupSignatureRuntimeException;
import org.esupportail.esupsignature.service.SignRequestService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

@Service
public class SedaExportService {

    private final GlobalProperties globalProperties;
    private final SedaExportDataProvider sedaExportDataProvider;
    private final SignRequestService signRequestService;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public SedaExportService(GlobalProperties globalProperties, SedaExportDataProvider sedaExportDataProvider,
                             SignRequestService signRequestService, ObjectMapper objectMapper, HttpClient httpClient) {
        this.globalProperties = globalProperties;
        this.sedaExportDataProvider = sedaExportDataProvider;
        this.signRequestService = signRequestService;
        this.objectMapper = objectMapper;
        this.httpClient = httpClient;
    }

    @Transactional(readOnly = true)
    public InputStream generateSip(Long signRequestId) {
        if (!StringUtils.hasText(globalProperties.getSedaExportUrl())) {
            throw new EsupSignatureRuntimeException("Le service d'export SEDA n'est pas configuré");
        }
        if (!StringUtils.hasText(globalProperties.getSedaExportApiKey())) {
            throw new EsupSignatureRuntimeException("La clé du service d'export SEDA n'est pas configurée");
        }

        SedaExportDataWsDto data = sedaExportDataProvider.buildExportData(signRequestId);
        SignRequest signRequest = signRequestService.getById(signRequestId);
        Document document;
        if (signRequest != null) {
            document = signRequest.getLastSignedDocument();
        } else {
            document = null;
        }
        if (document == null) {
            throw new EsupSignatureRuntimeException("Aucun document exportable pour la demande : " + signRequestId);
        }

        String baseUrl = globalProperties.getSedaExportUrl().replaceAll("/+$", "");
        String boundary = "esup-signature-" + UUID.randomUUID();
        try (InputStream documentInputStream = document.getInputStream()) {
            if (documentInputStream == null) {
                throw new EsupSignatureRuntimeException("Impossible de lire le document à exporter");
            }
            HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/seda"))
                    .header("X-Api-Key", globalProperties.getSedaExportApiKey())
                    .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                    .POST(multipartBody(data, documentInputStream, boundary))
                    .build();
            HttpResponse<InputStream> response = httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                response.body().close();
                throw new EsupSignatureRuntimeException(
                        "Le service d'export SEDA a répondu avec le statut " + response.statusCode());
            }
            return response.body();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new EsupSignatureRuntimeException("L'appel au service d'export SEDA a été interrompu", e);
        } catch (IOException e) {
            throw new EsupSignatureRuntimeException("Le service d'export SEDA est indisponible", e);
        }
    }

    private HttpRequest.BodyPublisher multipartBody(SedaExportDataWsDto data, InputStream document, String boundary) {
        try {
            byte[] dataPart = ("--" + boundary + "\r\n"
                    + "Content-Disposition: form-data; name=\"data\"\r\n"
                    + "Content-Type: application/json; charset=UTF-8\r\n\r\n"
                    + objectMapper.writeValueAsString(data) + "\r\n"
                    + "--" + boundary + "\r\n"
                    + "Content-Disposition: form-data; name=\"document\"; filename=\"document\"\r\n"
                    + "Content-Type: application/octet-stream\r\n\r\n")
                    .getBytes(StandardCharsets.UTF_8);
            byte[] end = ("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8);
            return HttpRequest.BodyPublishers.concat(
                    HttpRequest.BodyPublishers.ofByteArray(dataPart),
                    HttpRequest.BodyPublishers.ofInputStream(() -> document),
                    HttpRequest.BodyPublishers.ofByteArray(end));
        } catch (JsonProcessingException e) {
            throw new EsupSignatureRuntimeException("Impossible de sérialiser les données d'export SEDA", e);
        }
    }
}
