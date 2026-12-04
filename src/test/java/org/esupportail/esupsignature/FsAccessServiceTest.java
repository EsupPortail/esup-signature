package org.esupportail.esupsignature;

import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.config.fs.FsProperties;
import org.esupportail.esupsignature.exception.EsupSignatureFsException;
import org.esupportail.esupsignature.service.interfaces.fs.FsAccessFactoryService;
import org.esupportail.esupsignature.service.interfaces.fs.FsAccessService;
import org.esupportail.esupsignature.service.interfaces.fs.FsFile;
import org.esupportail.esupsignature.service.interfaces.fs.UploadActionType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringExtension;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

@ExtendWith(SpringExtension.class)
@SpringBootTest(classes = EsupSignatureApplication.class)
@TestPropertySource(properties = {"app.scheduling.enable=false"})
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
public class FsAccessServiceTest {

    private static final Logger logger = LoggerFactory.getLogger(FsAccessServiceTest.class);

    private final FsAccessFactoryService fsAccessFactoryService;
    private final GlobalProperties globalProperties;
    private final FsProperties fsProperties;

    FsAccessServiceTest(FsAccessFactoryService fsAccessFactoryService,
                        GlobalProperties globalProperties,
                        FsProperties fsProperties) {
        this.fsAccessFactoryService = fsAccessFactoryService;
        this.globalProperties = globalProperties;
        this.fsProperties = fsProperties;
    }

    @TempDir
    Path vfsTestDirectory;

    @Test
    public void testSmbAccessImpl() throws EsupSignatureFsException {
        assumeTrue(fsProperties.getSmbTestUri() != null && !fsProperties.getSmbTestUri().isEmpty(), "SMB not configured");
        try (FsAccessService fsAccessService = fsAccessFactoryService.getFsAccessService("smb://test")) {
            fsAccessService.listFiles(fsProperties.getSmbTestUri());
            logger.info("SMB ready");
        } catch (Exception e) {
            logger.error("SMB configuration error. You can disable it in application.yml", e);
            fail();
        }

    }

    @Test
    public void testCmisAccessImpl() throws EsupSignatureFsException {
        assumeTrue(fsProperties.getCmisTestUri() != null && !fsProperties.getCmisTestUri().isEmpty(), "cmis not configured");
        try (FsAccessService fsAccessService = fsAccessFactoryService.getFsAccessService("cmis://test")) {
            fsAccessService.listFiles("/");
            logger.info("CMIS ready");
        } catch (Exception e) {
            logger.error("CMIS configuration error. You can disable it in application.yml", e);
            fail();
        }
    }

    @Test
    public void testVfsAccessImpl() throws Exception {
        assumeTrue(fsProperties.getVfsTestUri() != null && !fsProperties.getVfsTestUri().isEmpty(), "vfs not configured");
        Path targetDirectory = vfsTestDirectory.resolve("nested/directory");
        Path targetFile = targetDirectory.resolve("document.txt");
        byte[] content = "filesystem lifecycle test".getBytes(StandardCharsets.UTF_8);
        FsFile downloadedFile;
        try (FsAccessService fsAccessService = fsAccessFactoryService.getFsAccessService(vfsTestDirectory.toString());
             FsAccessService anotherFsAccessService = fsAccessFactoryService.getFsAccessService(vfsTestDirectory.toString())) {
            assertNotSame(fsAccessService, anotherFsAccessService);
            fsAccessService.createURITree(targetDirectory.toString());
            assertTrue(Files.isDirectory(targetDirectory));
            assertTrue(fsAccessService.putFile(targetDirectory.toString(), targetFile.getFileName().toString(),
                    new ByteArrayInputStream(content), UploadActionType.OVERRIDE));
            downloadedFile = fsAccessService.getFileFromURI(targetFile.toString());
            downloadedFile.setPath(targetDirectory.toString());
            fsAccessService.remove(downloadedFile);
            logger.info("VFS ready");
        } catch (Exception e) {
            logger.error("VFS configuration error. You can disable it in application.yml", e);
            fail();
            return;
        }
        assertArrayEquals(content, downloadedFile.getInputStream().readAllBytes());
        assertFalse(Files.exists(targetFile));
    }

    @Test
    public void testArchiveUri() throws EsupSignatureFsException {
        assumeTrue(globalProperties.getArchiveUri() != null, "archive url not configured");
        try (FsAccessService fsAccessService = fsAccessFactoryService.getFsAccessService(globalProperties.getArchiveUri())) {
            fsAccessService.createURITree(globalProperties.getArchiveUri());
        }
    }

    @Test
    public void testUnsupportedFsAccessFailsExplicitly() {
        assertThrows(EsupSignatureFsException.class,
                () -> fsAccessFactoryService.getFsAccessService("https://example.org/document"));
    }

}
