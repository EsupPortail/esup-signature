package org.esupportail.esupsignature.service.export;

import org.esupportail.esupsignature.dto.ws.SedaExportDataWsDto;

public interface SedaExportDataProvider {

    SedaExportDataWsDto buildExportData(Long signRequestId);
}
