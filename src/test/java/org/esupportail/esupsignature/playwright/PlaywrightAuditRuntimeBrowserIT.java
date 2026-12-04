package org.esupportail.esupsignature.playwright;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Duration;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@ResourceLock("SYSTEM_PROPERTIES")
class PlaywrightAuditRuntimeBrowserIT {
    @Test
    void auditDisablesContinuousRecordingAndAllowsExplicitDiagnosticRecording() {
        String previousAudit = System.getProperty("rgaa.audit");
        String previousHeadless = System.getProperty("playwright.headless");
        String previousArtifacts = System.getProperty("rgaa.audit.artifacts");
        try {
            System.setProperty("rgaa.audit", "true");
            System.setProperty("playwright.headless", "true");
            System.clearProperty("rgaa.audit.artifacts");
            verifyRecording(false);
            System.setProperty("rgaa.audit.artifacts", "true");
            verifyRecording(true);
        } finally {
            restore("rgaa.audit", previousAudit);
            restore("playwright.headless", previousHeadless);
            restore("rgaa.audit.artifacts", previousArtifacts);
        }
    }

    @ParameterizedTest
    @CsvSource({"390, 844", "1280, 720"})
    void sessionsUseTheRequestedViewport(int width, int height) {
        PlaywrightTestSupport support = new PlaywrightTestSupport("viewport-fixture", width, height, Duration.ofSeconds(5));
        try {
            PlaywrightTestSupport.UiSession session = support.newSession("fixture");
            assertThat(session.page().viewportSize().width).isEqualTo(width);
            assertThat(session.page().viewportSize().height).isEqualTo(height);
        } finally {
            support.close(null);
        }
    }

    @Test
    void javascriptErrorsDuringCleanupPreserveTheOriginalFailure(@TempDir Path artifacts) {
        String previousArtifacts = System.getProperty("playwright.artifacts.dir");
        System.setProperty("playwright.artifacts.dir", artifacts.toString());
        AssertionError originalFailure = new AssertionError("fixture-original-failure");
        try {
            PlaywrightTestSupport support = new PlaywrightTestSupport("cleanup-fixture", 390, 844, Duration.ofSeconds(5));
            try {
                PlaywrightTestSupport.UiSession session = support.newSession("fixture");
                List<String> errors = new ArrayList<>();
                session.page().onPageError(errors::add);
                session.page().evaluate("() => { setTimeout(() => { throw new Error('fixture-js-error'); }, 0); }");
                session.page().waitForCondition(() -> !errors.isEmpty());
            } finally {
                support.close(originalFailure);
            }
            assertThat(originalFailure.getSuppressed()).hasSize(1);
            assertThat(originalFailure.getSuppressed()[0]).isInstanceOf(AssertionError.class)
                    .hasMessageContaining("fixture-js-error");
        } finally {
            restore("playwright.artifacts.dir", previousArtifacts);
        }
    }

    private void verifyRecording(boolean expected) {
        PlaywrightTestSupport support = new PlaywrightTestSupport("audit-runtime-fixture", 1920, 1080, Duration.ofSeconds(5));
        try {
            PlaywrightTestSupport.UiSession session = support.newSession("fixture");
            session.page().setContent("<button id=es-action>Action</button>");
            session.page().screenshot();
            session.page().close();
            if (expected) assertThat(Files.exists(session.page().video().path())).isTrue();
            else assertThatThrownBy(() -> session.page().video().path()).isInstanceOf(RuntimeException.class);
        } finally {
            support.close(null);
        }
    }

    private void restore(String key, String previous) {
        if (previous == null) System.clearProperty(key);
        else System.setProperty(key, previous);
    }
}
