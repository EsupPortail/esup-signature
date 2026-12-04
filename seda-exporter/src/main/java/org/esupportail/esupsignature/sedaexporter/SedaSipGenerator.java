package org.esupportail.esupsignature.sedaexporter;

import fr.gouv.vitam.tools.sedalib.core.ArchiveUnit;
import fr.gouv.vitam.tools.sedalib.core.BinaryDataObject;
import fr.gouv.vitam.tools.sedalib.core.DataObjectPackage;
import fr.gouv.vitam.tools.sedalib.core.seda.SedaContext;
import fr.gouv.vitam.tools.sedalib.core.seda.SedaVersion;
import fr.gouv.vitam.tools.sedalib.droid.DroidIdentifier;
import fr.gouv.vitam.tools.sedalib.inout.SIPBuilder;
import fr.gouv.vitam.tools.sedalib.metadata.content.ReferencedObject;
import fr.gouv.vitam.tools.sedalib.metadata.content.Signature;
import fr.gouv.vitam.tools.sedalib.metadata.content.Signer;
import fr.gouv.vitam.tools.sedalib.metadata.content.Validator;
import fr.gouv.vitam.tools.sedalib.metadata.content.Event;
import fr.gouv.vitam.tools.sedalib.metadata.management.AccessRule;
import fr.gouv.vitam.tools.sedalib.metadata.management.ClassificationRule;
import fr.gouv.vitam.tools.sedalib.metadata.management.LogBook;
import fr.gouv.vitam.tools.sedalib.metadata.management.Management;
import fr.gouv.vitam.tools.sedalib.metadata.management.ReuseRule;
import fr.gouv.vitam.tools.sedalib.utils.SEDALibProgressLogger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;

@Service
public class SedaSipGenerator {

    private static final Logger logger = LoggerFactory.getLogger(SedaSipGenerator.class);
    private static final String DROID_SIGNATURE_FILE = "DROID_SignatureFile_V125.xml";
    private static final String DROID_CONTAINER_SIGNATURE_FILE = "container-signature-20260119.xml";
    // SEDALIB 2.9.1 resolves these files from ./config even when another directory is passed to DroidIdentifier.init.
    private static final Path DROID_CONFIG_DIRECTORY = Path.of(".", "config");
    private static final Object DROID_INITIALIZATION_LOCK = new Object();
    private static volatile boolean droidInitialized;

    public Path generate(org.esupportail.esupsignature.sedaexporter.SedaExportData data, Path documentPath) throws Exception {
        if (!"2.3".equals(data.sedaVersion())) {
            throw new IllegalArgumentException("Version SEDA non prise en charge : " + data.sedaVersion());
        }
        if (data.documents() == null || data.documents().size() != 1) {
            throw new IllegalArgumentException("L'export SEDA attend exactement un document");
        }

        org.esupportail.esupsignature.sedaexporter.SedaExportData.DocumentData document = data.documents().getFirst();
        Instant generatedAt = data.generatedAt() != null ? data.generatedAt() : Instant.now();
        Path target = Files.createTempFile("seda-export-", ".zip");
        Path validationPath = null;
        try {
            SEDALibProgressLogger progressLogger = new SEDALibProgressLogger(logger, SEDALibProgressLogger.GLOBAL);
            initializeDroid(progressLogger);
            SedaContext.setVersion(SedaVersion.V2_3);

            SIPBuilder builder = new SIPBuilder(target.toString(), progressLogger);
            builder.setAgencies("FRAN_NP_000001", "FRAN_NP_000010", "FRAN_NP_000015", "FRAN_NP_000019");
            builder.setArchivalAgreement("IC-000001");
            DataObjectPackage dataObjectPackage = builder.getArchiveTransfer().getDataObjectPackage();

            BinaryDataObject validationObject = null;
            if (data.validation() != null && data.validation().diagnosticData() != null) {
                validationPath = Files.createTempFile("seda-validation-", ".xml");
                Files.writeString(validationPath, data.validation().diagnosticData(), StandardCharsets.UTF_8);
                validationObject = new BinaryDataObject(dataObjectPackage, validationPath,
                        data.validation().fileName(), "BinaryMaster_1");
                validationObject.extractTechnicalElements(progressLogger);
            }

            ArchiveUnit rootArchiveUnit = builder.createRootArchiveUnit("ID1", "File", data.title(), "");
            Management management = new Management();
            LogBook logBook = new LogBook();
            if (data.events() != null) {
                for (org.esupportail.esupsignature.sedaexporter.SedaExportData.EventData eventData : data.events()) {
                    Event event = new Event(eventData.identifier(), eventData.type(),
                            toLocalDateTime(eventData.date()), eventData.outcome());
                    event.addNewMetadata("EventTypeCode", eventData.type() + " by " + eventData.actorIdentifier());
                    event.addNewMetadata("EventDetail", eventData.detail());
                    logBook.addMetadata(event);
                }
            }
            management.addMetadata(logBook);
            management.addMetadata(new AccessRule("ACC-00001", toLocalDate(generatedAt)));
            ReuseRule reuseRule = new ReuseRule();
            reuseRule.setPreventInheritance(true);
            management.addMetadata(reuseRule);
            management.addMetadata(new ClassificationRule());
            rootArchiveUnit.setManagement(management);

            BinaryDataObject documentObject = new BinaryDataObject(dataObjectPackage, documentPath,
                    document.fileName(), "BinaryMaster_1");
            rootArchiveUnit.addDataObjectById(documentObject.getInDataObjectPackageId());

            if (validationObject != null) {
                ArchiveUnit validationArchiveUnit = builder.addNewSubArchiveUnit(
                        "ID1", "ID2", "Item", data.validation().fileName(), "");
                documentObject.extractTechnicalElements(progressLogger);
                if (data.validation().signers() != null) {
                    for (org.esupportail.esupsignature.sedaexporter.SedaExportData.SignerData signerData : data.validation().signers()) {
                        Signature signature = new Signature();
                        signature.addMetadata(new Signer(signerData.signedBy(),
                                toLocalDateTime(signerData.bestSignatureTime())));
                        Validator validator = new Validator("DSS Validator", toLocalDateTime(generatedAt));
                        validator.addNewMetadata("Identifier", "DSS");
                        signature.addMetadata(validator);
                        signature.addMetadata(new ReferencedObject(
                                documentObject.getInDataObjectPackageId(),
                                documentObject.getMetadataMessageDigest().getValue(),
                                documentObject.getMetadataMessageDigest().getAlgorithm()));
                        validationArchiveUnit.getContent().addMetadata(signature);
                    }
                }
                validationArchiveUnit.addDataObjectById(validationObject.getInDataObjectPackageId());
            }

            builder.generateSIP();
            return target;
        } catch (Exception e) {
            Files.deleteIfExists(target);
            throw e;
        } finally {
            if (validationPath != null) {
                Files.deleteIfExists(validationPath);
            }
        }
    }

    private void initializeDroid(SEDALibProgressLogger progressLogger) throws Exception {
        if (droidInitialized) {
            return;
        }
        synchronized (DROID_INITIALIZATION_LOCK) {
            if (droidInitialized) {
                return;
            }
            Files.createDirectories(DROID_CONFIG_DIRECTORY);
            copyResource(DROID_SIGNATURE_FILE, DROID_CONFIG_DIRECTORY);
            copyResource(DROID_CONTAINER_SIGNATURE_FILE, DROID_CONFIG_DIRECTORY);
            DroidIdentifier.init(progressLogger, DROID_CONFIG_DIRECTORY.toString());
            droidInitialized = true;
        }
    }

    private void copyResource(String resourceName, Path configDir) throws IOException {
        try (InputStream inputStream = getClass().getClassLoader().getResourceAsStream(resourceName)) {
            if (inputStream == null) {
                throw new IOException("Ressource DROID absente : " + resourceName);
            }
            Files.copy(inputStream, configDir.resolve(resourceName), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private LocalDateTime toLocalDateTime(Instant instant) {
        return instant == null ? null : instant.atZone(ZoneId.systemDefault()).toLocalDateTime();
    }

    private LocalDate toLocalDate(Instant instant) {
        return instant.atZone(ZoneId.systemDefault()).toLocalDate();
    }
}
