package org.esupportail.esupsignature.dto.projection.chart;

import java.math.BigDecimal;

public interface WorkflowDurationChartProjectionDto {
    String getCircuit();
    String getTags();
    Long getNbEtapesMin();
    Long getNbEtapesMax();
    Long getNbIntervenantsMin();
    Long getNbIntervenantsMax();
    Long getDossiersReussis();
    BigDecimal getDelaiMoyenHeures();
    BigDecimal getDelaiMoyenJours();
}
