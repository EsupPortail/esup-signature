package org.esupportail.esupsignature.web.template;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Download;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class OtpDownloadBrowserIT {
    // Real Thymeleaf controls; the authorization rules and authentication are tested by MockMvc separately.
    @ParameterizedTest
    @ValueSource(strings = {"ROLE_OTP", "ROLE_OTP_VIEWER"})
    void consultationNavigatesBetweenDocumentsAndDownloadsFilesAndProofs(String role) throws Exception {
        SignRequestToolsTemplateTest fixture = new SignRequestToolsTemplateTest();
        fixture.setup();
        String first;
        String second;
        try {
            first = fixture.renderOtpDownload(role, 42L);
            second = fixture.renderOtpDownload(role, 43L);
        } finally {
            fixture.cleanup();
        }
        List<String> errors = new ArrayList<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            String body;
            if (path.equals("/otp/signrequests/42") || path.equals("/otp/signrequests/43")) {
                body = first;
                if (path.endsWith("/43")) {
                    body = second;
                }
                body = "<html><head><base href='/'></head><body>" + body + "</body></html>";
                exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
            } else if (path.startsWith("/public/control/")) {
                body = path;
                exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=UTF-8");
            } else if (path.startsWith("/ws-secure/global/")) {
                body = path;
                exchange.getResponseHeaders().set("Content-Type", "application/octet-stream");
                exchange.getResponseHeaders().set("Content-Disposition", "attachment; filename=download.bin");
            } else {
                exchange.sendResponseHeaders(404, -1);
                exchange.close();
                return;
            }
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        try (Playwright playwright = Playwright.create();
             Browser browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
             BrowserContext context = browser.newContext();
             Page page = context.newPage()) {
            page.onPageError(errors::add);
            page.setDefaultTimeout(10000);
            page.navigate("http://127.0.0.1:" + server.getAddress().getPort() + "/otp/signrequests/42");
            page.locator("a[href='otp/signrequests/43']").first().click();
            page.waitForURL("**/otp/signrequests/43");
            assertThat(page.locator("a[href='/public/control/document-token-43']").count()).isPositive();
            page.locator("a[href='otp/signrequests/42']").first().click();
            page.waitForURL("**/otp/signrequests/42");
            for (String path : List.of("/ws-secure/global/get-last-file/42",
                    "/ws-secure/global/get-last-files/7", "/ws-secure/global/get-last-file-report/42")) {
                // Icon fonts are absent from this fragment fixture; dispatch the link's native click.
                Download download = page.waitForDownload(() -> page.locator("a[href='" + path + "']").first().dispatchEvent("click"));
                assertThat(download.failure()).isNull();
                assertThat(Files.readString(download.path(), StandardCharsets.UTF_8)).isEqualTo(path);
            }
            assertThat(page.locator("#es-id-forward-btn, #es-id-add-spot-button").count()).isZero();
            assertThat(page.locator("a[href^='/user/validation/document/']").count()).isZero();
            page.locator("a[href='/public/control/document-token-42']").first().dispatchEvent("click");
            page.waitForURL("**/public/control/document-token-42");
            assertThat(page.locator("body").textContent()).isEqualTo("/public/control/document-token-42");
            assertThat(errors).isEmpty();
        } finally {
            server.stop(0);
        }
    }
}
