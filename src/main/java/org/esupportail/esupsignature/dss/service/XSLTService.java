package org.esupportail.esupsignature.dss.service;

import eu.europa.esig.dss.detailedreport.DetailedReportFacade;
import eu.europa.esig.dss.diagnostic.DiagnosticDataFacade;
import eu.europa.esig.dss.diagnostic.DiagnosticDataXmlDefiner;
import eu.europa.esig.dss.diagnostic.jaxb.XmlDiagnosticData;
import eu.europa.esig.dss.simplereport.SimpleReportFacade;
import eu.europa.esig.dss.xml.utils.DSSXmlErrorListener;
import eu.europa.esig.dss.xml.utils.DomUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import javax.xml.transform.*;
import javax.xml.transform.stream.StreamResult;
import javax.xml.transform.stream.StreamSource;
import java.io.*;
import java.util.regex.Pattern;

@Component
public class XSLTService {

	private static final Logger logger = LoggerFactory.getLogger(XSLTService.class);
	private static final String DSS_SVG_SCRIPT_TAG = "<script type=\"text/javascript\">";
	private static final String DSS_SVG_SCRIPT_MARKER = "document.getSignatureIds = function()";
	private static final Pattern CSP_NONCE = Pattern.compile("[A-Za-z0-9+/=_-]+");

	public Templates init() throws TransformerConfigurationException, IOException {
		TransformerFactory transformerFactory = DomUtils.getSecureTransformerFactory();
		try (InputStream is = new ClassPathResource("/xslt/html/short-report-bootstrap4.xslt").getInputStream()) {
			return transformerFactory.newTemplates(new StreamSource(is));
		}
	}

	public String generateShortReport(String simpleReport) {
		Writer writer = new StringWriter();
		try {
			Transformer transformer = init().newTransformer();
			transformer.setErrorListener(new DSSXmlErrorListener());
			transformer.transform(new StreamSource(new StringReader(simpleReport)), new StreamResult(writer));
		} catch (Exception e) {
			logger.error("Error while generating simple report : " + e.getMessage(), e);
		}
		if(StringUtils.hasText(writer.toString())) {
			return adaptBootstrap5DataAttributes(writer.toString());
		}
		return null;
	}

	public String generateSimpleReport(String xmlSimpleReport) {
		try {
			return adaptBootstrap5DataAttributes(SimpleReportFacade.newFacade().generateHtmlReport(xmlSimpleReport));
		} catch (IOException | TransformerException e) {
			throw new RuntimeException(e);
		}
	}

	public String generateDetailedReport(String xmlDetailedReportReport) {
		try {
			return adaptBootstrap5DataAttributes(DetailedReportFacade.newFacade().generateHtmlReport(xmlDetailedReportReport));
		} catch (IOException | TransformerException e) {
			throw new RuntimeException(e);
		}
	}

	private String adaptBootstrap5DataAttributes(String htmlReport) {
		return htmlReport
				.replace("data-toggle=", "data-bs-toggle=")
				.replace("data-target=", "data-bs-target=")
				.replace("data-placement=", "data-bs-placement=");
	}

	public String generateSVG(String diagnosticDataXml) {
		try (Writer writer = new StringWriter()) {
			Templates svgTemplates = DiagnosticDataXmlDefiner.getSvgTemplates();
			Transformer transformer = svgTemplates.newTransformer();
			transformer.setErrorListener(new DSSXmlErrorListener());
			Source safeSource = new StreamSource(new StringReader(diagnosticDataXml));
			transformer.transform(safeSource, new StreamResult(writer));
			return writer.toString();
		} catch (Exception e) {
			logger.error("Error while generating the SVG : " + e.getMessage(), e);
			return null;
		}
	}

	public String generateSVG(String diagnosticDataXml, String scriptNonce) {
		return addScriptNonce(generateSVG(diagnosticDataXml), scriptNonce);
	}

	static String addScriptNonce(String svg, String scriptNonce) {
		if(!StringUtils.hasText(scriptNonce) || !CSP_NONCE.matcher(scriptNonce).matches()) {
			throw new IllegalArgumentException("Invalid CSP nonce");
		}
		if(svg == null) {
			return null;
		}
		int scriptMarkerIndex = svg.indexOf(DSS_SVG_SCRIPT_MARKER);
		int scriptTagIndex = svg.lastIndexOf(DSS_SVG_SCRIPT_TAG, scriptMarkerIndex);
		if(scriptMarkerIndex < 0 || scriptTagIndex < 0) {
			return svg;
		}
		String nonceScriptTag = "<script nonce=\"" + scriptNonce + "\" type=\"text/javascript\">";
		return svg.substring(0, scriptTagIndex) + nonceScriptTag
				+ svg.substring(scriptTagIndex + DSS_SVG_SCRIPT_TAG.length());
	}

}
