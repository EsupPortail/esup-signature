package org.esupportail.esupsignature;

import org.esupportail.esupsignature.dss.service.DSSService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringExtension;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

@ExtendWith(SpringExtension.class)
@SpringBootTest(classes = EsupSignatureApplication.class)
@TestPropertySource(properties = {"app.scheduling.enable=false"})
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
public class DSSTest {

    private final DSSService dssService;

    DSSTest(DSSService dssService) {
        this.dssService = dssService;
    }

    @Test
    public void testDss() throws IOException {
        assumeTrue(dssService != null, "DSS not configured");
        assertFalse(dssService.refreshIsNeeded());
    }

}
