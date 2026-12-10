package org.esupportail.esupsignature.service.interfaces.fs.smb;

import org.codelibs.jcifs.smb.CIFSException;
import org.codelibs.jcifs.smb.context.BaseContext;
import org.codelibs.jcifs.smb.context.CIFSContextCredentialWrapper;
import org.codelibs.jcifs.smb.impl.SmbException;
import org.codelibs.jcifs.smb.impl.SmbFile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.MockedConstruction;

import java.util.Properties;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class SmbAccessImplTest {

    private MockedConstruction<BaseContext> baseContexts;
    private MockedConstruction<SmbFile> smbFiles;

    @BeforeEach
    void setUp() {
        baseContexts = mockConstruction(BaseContext.class, (baseContext, context) ->
                when(baseContext.withCredentials(any())).thenAnswer(invocation ->
                        new CIFSContextCredentialWrapper(baseContext, invocation.getArgument(0))));
        smbFiles = mockConstruction(SmbFile.class, (smbFile, context) -> when(smbFile.exists()).thenReturn(true));
    }

    @AfterEach
    void tearDown() {
        smbFiles.close();
        baseContexts.close();
    }

    @Test
    void repeatedOpenReusesContextUntilCloseAndReleasesEachCycle() throws Exception {
        SmbAccessImpl smbAccessImpl = newService();
        for (int i = 0; i < 20; i++) {
            smbAccessImpl.open();
            smbAccessImpl.open();
            assertEquals(i + 1, baseContexts.constructed().size());
            assertEquals(i + 1, smbFiles.constructed().size());
            smbAccessImpl.close();
            smbAccessImpl.close();
            InOrder inOrder = inOrder(smbFiles.constructed().get(i), baseContexts.constructed().get(i));
            inOrder.verify(smbFiles.constructed().get(i)).close();
            inOrder.verify(baseContexts.constructed().get(i)).close();
            verify(baseContexts.constructed().get(i), times(1)).close();
            verify(smbFiles.constructed().get(i), times(1)).close();
            assertNull(smbAccessImpl.root);
            assertNull(smbAccessImpl.cifsContext);
        }
    }

    @Test
    void closingOneServiceDoesNotCloseAnotherServicesContext() throws Exception {
        SmbAccessImpl first = newService();
        SmbAccessImpl second = newService();
        first.open();
        second.open();
        assertNotSame(first.cifsContext, second.cifsContext);
        first.close();
        verify(baseContexts.constructed().get(0)).close();
        verify(baseContexts.constructed().get(1), never()).close();
        assertNotNull(second.root);
        second.close();
        verify(baseContexts.constructed().get(1)).close();
    }

    @Test
    void missingRootReleasesResourcesAndAllowsRetry() throws Exception {
        smbFiles.close();
        smbFiles = mockConstruction(SmbFile.class, (smbFile, context) -> when(smbFile.exists()).thenReturn(false));
        assertFailedOpenReleasesResources();
    }

    @Test
    void connectionFailureReleasesResourcesAndAllowsRetry() throws Exception {
        smbFiles.close();
        smbFiles = mockConstruction(SmbFile.class, (smbFile, context) ->
                when(smbFile.exists()).thenThrow(new SmbException("connection failed")));
        assertFailedOpenReleasesResources();
    }

    @Test
    void rootCloseFailureStillClosesContextAndClearsReferences() throws Exception {
        SmbAccessImpl smbAccessImpl = newService();
        smbAccessImpl.open();
        doThrow(new IllegalStateException("close failed")).when(smbAccessImpl.root).close();
        assertThrows(IllegalStateException.class, smbAccessImpl::close);
        verify(baseContexts.constructed().get(0)).close();
        assertNull(smbAccessImpl.root);
        assertNull(smbAccessImpl.cifsContext);
        smbAccessImpl.close();
        verify(baseContexts.constructed().get(0), times(1)).close();
    }

    @Test
    void contextCloseFailureClearsReferencesAndAllowsReopening() throws Exception {
        SmbAccessImpl smbAccessImpl = newService();
        smbAccessImpl.open();
        doThrow(new CIFSException("close failed")).when(baseContexts.constructed().get(0)).close();
        assertDoesNotThrow(smbAccessImpl::close);
        assertNull(smbAccessImpl.root);
        assertNull(smbAccessImpl.cifsContext);
        smbAccessImpl.open();
        assertEquals(2, baseContexts.constructed().size());
        smbAccessImpl.close();
    }

    @Test
    void connectionProbeClosesItsOwnContextWithoutAffectingOpenService() throws Exception {
        SmbAccessImpl smbAccessImpl = newService();
        smbAccessImpl.open();
        assertFalse(smbAccessImpl.testConnection());
        verify(baseContexts.constructed().get(0), never()).close();
        verify(baseContexts.constructed().get(1)).close();
        verify(smbFiles.constructed().get(1)).close();
        smbAccessImpl.close();
    }

    @Test
    void credentialsFailureClosesBaseContextBeforeAnyFileIsCreated() throws Exception {
        baseContexts.close();
        baseContexts = mockConstruction(BaseContext.class, (baseContext, context) ->
                when(baseContext.withCredentials(any())).thenThrow(new IllegalStateException("credentials failed")));
        SmbAccessImpl smbAccessImpl = newService();
        assertThrows(IllegalStateException.class, smbAccessImpl::open);
        verify(baseContexts.constructed().get(0)).close();
        assertTrue(smbFiles.constructed().isEmpty());
        assertNull(smbAccessImpl.cifsContext);
        assertNull(smbAccessImpl.root);
    }

    @Test
    void failedConnectionProbeReleasesFileAndContext() throws Exception {
        smbFiles.close();
        smbFiles = mockConstruction(SmbFile.class, (smbFile, context) ->
                when(smbFile.isDirectory()).thenThrow(new SmbException("connection failed")));
        SmbAccessImpl smbAccessImpl = newService();
        assertThrows(SmbException.class, smbAccessImpl::testConnection);
        verify(smbFiles.constructed().get(0)).close();
        verify(baseContexts.constructed().get(0)).close();
    }

    private void assertFailedOpenReleasesResources() throws Exception {
        SmbAccessImpl smbAccessImpl = newService();
        for (int i = 0; i < 2; i++) {
            smbAccessImpl.open();
            verify(baseContexts.constructed().get(i)).close();
            verify(smbFiles.constructed().get(i)).close();
            assertNull(smbAccessImpl.root);
            assertNull(smbAccessImpl.cifsContext);
        }
    }

    private SmbAccessImpl newService() {
        return new SmbAccessImpl("smb://server/share/", new Properties(), "user", "password", "domain");
    }
}
