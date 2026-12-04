package org.esupportail.esupsignature.playwright;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;

import java.time.Duration;
import java.nio.file.Files;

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
