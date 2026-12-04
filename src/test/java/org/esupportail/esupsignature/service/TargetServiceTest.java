package org.esupportail.esupsignature.service;

import com.sun.net.httpserver.HttpServer;
import org.esupportail.esupsignature.ExpectedErrorLogsExtension;
import org.esupportail.esupsignature.exception.EsupSignatureRestException;
import org.esupportail.esupsignature.repository.TargetRepository;
import org.esupportail.esupsignature.service.interfaces.fs.FsAccessFactoryService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.springframework.context.i18n.LocaleContextHolder;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TargetServiceTest {

    @RegisterExtension
    final ExpectedErrorLogsExtension expectedLogs = new ExpectedErrorLogsExtension(TargetService.class);

    private TargetService service() {
        StaticMessageSource messageSource = new StaticMessageSource();
        messageSource.addMessage("target.rest.unavailable", LocaleContextHolder.getLocale(), "REST unavailable");
        return new TargetService(mock(FsAccessFactoryService.class), mock(TargetRepository.class), messageSource);
    }

    @ParameterizedTest
    @CsvSource({"200,200", "200,503", "503,200", "200,201", "201,200"})
    void preservesGetThenPostAndAcceptsEitherSuccess(int getStatus, int postStatus) throws Exception {
        HttpServer httpServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        List<String> methods = new ArrayList<>();
        List<String> payloads = new ArrayList<>();
        httpServer.createContext("/notify", exchange -> {
            String method = exchange.getRequestMethod();
            methods.add(method);
            int responseStatus = getStatus;
            if ("POST".equals(method)) {
                responseStatus = postStatus;
                payloads.add(new String(exchange.getRequestBody().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
            } else {
                payloads.add(exchange.getRequestURI().getQuery());
            }
            exchange.sendResponseHeaders(responseStatus, -1);
            exchange.close();
        });
        httpServer.start();
        try {
            service().sendRest("http://127.0.0.1:" + httpServer.getAddress().getPort() + "/notify", "42", "pending", "2", "user", "comment");
            assertEquals(List.of("GET", "POST"), methods);
            assertTrue(payloads.get(0).contains("signRequestId=42"));
            assertTrue(payloads.get(1).contains("\"signRequestId\":\"42\""));
        } finally {
            httpServer.stop(0);
        }
    }

    @Test
    void rejectsCreatedWhenNeitherRequestReturnsOk() throws Exception {
        HttpServer httpServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        httpServer.createContext("/notify", exchange -> {
            exchange.getRequestBody().readAllBytes();
            exchange.sendResponseHeaders(201, -1);
            exchange.close();
        });
        httpServer.start();
        try {
            assertThrows(EsupSignatureRestException.class, () -> service().sendRest(
                    "http://127.0.0.1:" + httpServer.getAddress().getPort() + "/notify",
                    "42", "pending", "2", "user", "comment"));
        } finally {
            httpServer.stop(0);
        }
    }

    @Test
    void timesOutAndRollsBackCallerTransactionWhenBothRequestsHang() throws Exception {
        HttpServer httpServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        ExecutorService executorService = Executors.newCachedThreadPool();
        CountDownLatch countDownLatch = new CountDownLatch(1);
        httpServer.setExecutor(executorService);
        httpServer.createContext("/notify", exchange -> {
            try {
                countDownLatch.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                exchange.close();
            }
        });
        httpServer.start();
        try {
            TargetService targetService = service();
            ReflectionTestUtils.setField(targetService, "readTimeout", 100);
            PlatformTransactionManager platformTransactionManager = mock(PlatformTransactionManager.class);
            TransactionStatus transactionStatus = mock(TransactionStatus.class);
            when(platformTransactionManager.getTransaction(any())).thenReturn(transactionStatus);
            TransactionTemplate transactionTemplate = new TransactionTemplate(platformTransactionManager);
            assertTimeoutPreemptively(Duration.ofSeconds(5), () -> {
                EsupSignatureRestException exception = assertThrows(EsupSignatureRestException.class,
                        () -> transactionTemplate.executeWithoutResult(status -> targetService.sendRest(
                                "http://127.0.0.1:" + httpServer.getAddress().getPort() + "/notify", "42", "pending", "2", "user", "")));
                assertEquals("REST unavailable", exception.getMessage());
            });
            verify(platformTransactionManager).rollback(transactionStatus);
            verify(platformTransactionManager, never()).commit(any());
        } finally {
            countDownLatch.countDown();
            httpServer.stop(0);
            executorService.shutdownNow();
        }
    }
}
