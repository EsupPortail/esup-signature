package org.esupportail.esupsignature.dss;

import eu.europa.esig.dss.model.DSSDocument;
import eu.europa.esig.dss.model.InMemoryDocument;
import eu.europa.esig.dss.utils.Utils;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.dss.model.DssMultipartFile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

@Service
public final class DssUtilsService {

	private static final Logger LOG = LoggerFactory.getLogger(DssUtilsService.class);

	private final GlobalProperties globalProperties;

    public DssUtilsService(GlobalProperties globalProperties) {
        this.globalProperties = globalProperties;
    }

    public DSSDocument toDSSDocument(MultipartFile multipartFile) {
		try {
			if ((multipartFile != null) && !multipartFile.isEmpty()) {
				if (multipartFile.getSize() > globalProperties.getMaxUploadSize()) {
					throw new MaxUploadSizeExceededException(globalProperties.getMaxUploadSize());
				}
				return new InMemoryDocument(multipartFile.getBytes(), multipartFile.getOriginalFilename());
			}
		} catch (IOException e) {
			LOG.error("Cannot read file : " + e.getMessage(), e);
		}
		return null;
	}

	public List<DSSDocument> toDSSDocuments(List<DssMultipartFile> documentsToSign) {
		List<DSSDocument> dssDocuments = new ArrayList<>();
		if (Utils.isCollectionNotEmpty(documentsToSign)) {
			for (MultipartFile multipartFile : documentsToSign) {
				DSSDocument dssDocument = toDSSDocument(multipartFile);
				if (dssDocument != null) {
					dssDocuments.add(dssDocument);
				}
			}
		}
		return dssDocuments;
	}

	public static boolean isCollectionNotEmpty(List<DssMultipartFile> documents) {
		if (Utils.isCollectionNotEmpty(documents)) {
			for (MultipartFile multipartFile : documents) {
				if (multipartFile != null && !multipartFile.isEmpty()) {
					// return true if at least one file is not empty
					return true;
				}
			}
		}
		return false;
	}

}