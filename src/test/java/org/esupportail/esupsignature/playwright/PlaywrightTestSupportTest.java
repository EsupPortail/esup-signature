package org.esupportail.esupsignature.playwright;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.PlaywrightException;
import com.microsoft.playwright.Tracing;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Path;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ResourceLock("SYSTEM_PROPERTIES")
class PlaywrightTestSupportTest {

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void reportsCleanupFailuresWithoutReplacingTheOriginalFailure(boolean alreadyFailed, @TempDir Path artifacts) {
        Browser browser = mock(Browser.class);
        BrowserContext browserContext = mock(BrowserContext.class);
        when(browser.newContext(any(Browser.NewContextOptions.class))).thenReturn(browserContext);
        when(browserContext.newPage()).thenReturn(mock(Page.class));
        when(browserContext.tracing()).thenReturn(mock(Tracing.class));
        PlaywrightException cleanupFailure = new PlaywrightException("fixture-context-close");
        doThrow(cleanupFailure).when(browserContext).close();
        String previousArtifacts = System.getProperty("playwright.artifacts.dir");
        try {
            System.setProperty("playwright.artifacts.dir", artifacts.toString());
            PlaywrightTestSupport support = new PlaywrightTestSupport("cleanup-fixture", 390, 844, Duration.ofSeconds(5), browser);
            support.newSession("fixture");
            if (alreadyFailed) {
                AssertionError originalFailure = new AssertionError("fixture-test-failure");
                support.close(originalFailure);
                assertThat(originalFailure.getSuppressed()).containsExactly(cleanupFailure);
            } else {
                assertThatThrownBy(() -> support.close(null)).isSameAs(cleanupFailure);
            }
            verify(browserContext).close();
            verify(browser, never()).close();
        } finally {
            if (previousArtifacts == null) {
                System.clearProperty("playwright.artifacts.dir");
            } else {
                System.setProperty("playwright.artifacts.dir", previousArtifacts);
            }
        }
    }
}
