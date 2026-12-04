package org.esupportail.esupsignature.service.export;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.dto.ws.SedaExportDataWsDto;
import org.esupportail.esupsignature.entity.Document;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.service.SignRequestService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Flow;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SedaExportServiceTest {

    @Test
    @SuppressWarnings("unchecked")
    void sendsExportDataAndDocumentToTheIsolatedExporter() throws Exception {
        GlobalProperties properties = new GlobalProperties();
        properties.setSedaExportUrl("http://localhost:8081/");
        properties.setSedaExportApiKey("export-key");

        SedaExportDataWsDto data = new SedaExportDataWsDto(
                "1.0", "2.3", Instant.parse("2026-09-09T10:15:30Z"), 12L, "Test",
                List.of(new SedaExportDataWsDto.DocumentDto(1L, "document.pdf", "application/pdf", 3L, "/unused")),
                List.of(), null);
        SedaExportDataProvider provider = mock(SedaExportDataProvider.class);
        when(provider.buildExportData(12L)).thenReturn(data);

        Document document = mock(Document.class);
        when(document.getInputStream()).thenReturn(new ByteArrayInputStream(new byte[]{4, 5, 6}));
        SignRequest signRequest = mock(SignRequest.class);
        when(signRequest.getLastSignedDocument()).thenReturn(document);
        SignRequestService signRequestService = mock(SignRequestService.class);
        when(signRequestService.getById(12L)).thenReturn(signRequest);

        HttpResponse<InputStream> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(200);
        when(response.body()).thenReturn(new ByteArrayInputStream(new byte[]{1, 2, 3}));
        HttpClient httpClient = mock(HttpClient.class);
        AtomicReference<byte[]> sentBody = new AtomicReference<>();
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenAnswer(invocation -> {
            HttpRequest sentRequest = invocation.getArgument(0);
            sentBody.set(readBody(sentRequest.bodyPublisher().orElseThrow()));
            return response;
        });

        SedaExportService service = new SedaExportService(
                properties, provider, signRequestService, new ObjectMapper().findAndRegisterModules(), httpClient);

        assertArrayEquals(new byte[]{1, 2, 3}, service.generateSip(12L).readAllBytes());
        ArgumentCaptor<HttpRequest> requestCaptor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(httpClient).send(requestCaptor.capture(), any(HttpResponse.BodyHandler.class));
        HttpRequest request = requestCaptor.getValue();
        assertEquals("POST", request.method());
        assertEquals("http://localhost:8081/seda", request.uri().toString());
        assertEquals("export-key", request.headers().firstValue("X-Api-Key").orElseThrow());
        assertTrue(request.headers().firstValue("Content-Type").orElseThrow().startsWith("multipart/form-data;"));
        String multipartBody = new String(sentBody.get(), StandardCharsets.UTF_8);
        assertTrue(multipartBody.contains("name=\"data\""));
        assertTrue(multipartBody.contains("\"contractVersion\":\"1.0\""));
        assertTrue(multipartBody.contains("name=\"document\""));
    }

    private byte[] readBody(HttpRequest.BodyPublisher publisher) {
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        CompletableFuture<Void> completed = new CompletableFuture<>();
        publisher.subscribe(new Flow.Subscriber<>() {
            @Override
            public void onSubscribe(Flow.Subscription subscription) {
                subscription.request(Long.MAX_VALUE);
            }

            @Override
            public void onNext(ByteBuffer item) {
                byte[] bytes = new byte[item.remaining()];
                item.get(bytes);
                outputStream.writeBytes(bytes);
            }

            @Override
            public void onError(Throwable throwable) {
                completed.completeExceptionally(throwable);
            }

            @Override
            public void onComplete() {
                completed.complete(null);
            }
        });
        completed.join();
        return outputStream.toByteArray();
    }
}
