package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.dto.projection.chart.CountByYearsChartProjectionDto;
import org.esupportail.esupsignature.dto.projection.chart.WorkflowStatusChartProjectionDto;
import org.esupportail.esupsignature.dto.projection.chart.SignatureLevelChartProjectionDto;
import org.esupportail.esupsignature.dto.mapper.SignatureEvidenceMapper;
import org.esupportail.esupsignature.repository.AuditStepRepository;
import org.esupportail.esupsignature.repository.LogRepository;
import org.esupportail.esupsignature.repository.WorkflowRepository;
import org.esupportail.esupsignature.repository.SignBookRepository;
import org.esupportail.esupsignature.dto.projection.chart.WorkflowDurationChartProjectionDto;
import org.springframework.stereotype.Service;
import org.icepear.echarts.Option;
import org.icepear.echarts.charts.bar.BarSeries;
import org.icepear.echarts.charts.bar.BarItemStyle;
import org.icepear.echarts.components.series.ItemStyle;
import org.icepear.echarts.charts.line.LineSeries;
import org.icepear.echarts.charts.pie.PieSeries;
import org.icepear.echarts.charts.pie.PieLabel;
import org.icepear.echarts.components.grid.Grid;
import org.icepear.echarts.charts.pie.PieDataItem;
import org.icepear.echarts.charts.pie.PieItemStyle;
import org.icepear.echarts.components.coord.cartesian.CategoryAxis;
import org.icepear.echarts.components.coord.cartesian.ValueAxis;
import org.icepear.echarts.components.legend.Legend;
import org.icepear.echarts.components.tooltip.Tooltip;
import org.icepear.echarts.render.Engine;
import org.icepear.echarts.origin.util.SeriesOption;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;

import java.util.*;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.stream.Collectors;

@Service
public class ChartsService {

    private final LogRepository logRepository;

    private final AuditStepRepository auditStepRepository;

    private final WorkflowRepository workflowRepository;

    private final MessageSource messageSource;

    private final SignBookRepository signBookRepository;

    public ChartsService(LogRepository logRepository, AuditStepRepository auditStepRepository, WorkflowRepository workflowRepository, MessageSource messageSource, SignBookRepository signBookRepository) {
        this.messageSource = messageSource;
        this.signBookRepository = signBookRepository;
        this.logRepository = logRepository;
        this.auditStepRepository = auditStepRepository;
        this.workflowRepository = workflowRepository;
    }

    private Date periodStart(LocalDate date, ZoneId zone) {
        if (date == null) {
            return null;
        }
        return Date.from(date.atStartOfDay(zone).toInstant());
    }

    private Date periodEnd(LocalDate date, ZoneId zone) {
        if (date == null) {
            return null;
        }
        return Date.from(date.plusDays(1).atStartOfDay(zone).toInstant());
    }

    public String getSignsByYears(LocalDate startDate, LocalDate endDate) {
        ZoneId zone = ZoneId.systemDefault();
        Date start = periodStart(startDate, zone);
        Date endExclusive = periodEnd(endDate, zone);
        List<CountByYearsChartProjectionDto> signsByYears = logRepository.countAllByYears(start, endExclusive);
        List<CountByYearsChartProjectionDto> signaturesByYears = auditStepRepository.countAllByYears(start, endExclusive);
        List<CountByYearsChartProjectionDto> signaturesCertByYears = auditStepRepository.countAllCertByYears(start, endExclusive);
        List<CountByYearsChartProjectionDto> refusedByYears = logRepository.countAllRefusedByYears(start, endExclusive);
        Set<String> labels = signsByYears.stream().map(CountByYearsChartProjectionDto::getYear).collect(Collectors.toSet());
        labels.addAll(signaturesByYears.stream().map(CountByYearsChartProjectionDto::getYear).collect(Collectors.toSet()));
        labels.addAll(signaturesCertByYears.stream().map(CountByYearsChartProjectionDto::getYear).collect(Collectors.toSet()));
        labels.addAll(refusedByYears.stream().map(CountByYearsChartProjectionDto::getYear).collect(Collectors.toSet()));
        if (labels.isEmpty()) {
            return "";
        }
        List<String> years = labels.stream().sorted(Comparator.comparingInt(Integer::parseInt)).toList();
        List<Integer> documents = new ArrayList<>();
        List<Integer> certificates = new ArrayList<>();
        List<Integer> signatures = new ArrayList<>();
        List<Integer> refused = new ArrayList<>();
        List<Integer> totalSignatures = new ArrayList<>();
        for (String year : years) {
            totalSignatures.add(count(signaturesByYears, year));
            documents.add(count(signsByYears, year));
            certificates.add(count(signaturesCertByYears, year));
            signatures.add(count(signaturesByYears, year) - count(signaturesCertByYears, year));
            refused.add(count(refusedByYears, year));
        }
        Option option = new Option().setAnimationDuration(650)
                .setColor(new String[] {"#10b981", "#fbbf24", "#38bdf8", "#f43f5e"})
                .setTextStyle(Map.of("fontFamily", "system-ui, sans-serif", "color", "#64748b"))
                .setLegend(new Legend().setType("scroll").setBottom(0))
                .setTooltip(new Tooltip().setTrigger("axis"))
                .setGrid(new Grid().setLeft(16).setRight(24).setTop(32).setBottom(80).setContainLabel(true))
                .setXAxis(new CategoryAxis().setData(years.toArray()))
                .setYAxis(new ValueAxis().setMinInterval(1))
                .setSeries(new SeriesOption[] {
                        new BarSeries().setName(message("charts.documents")).setData(documents.toArray()).setBarMaxWidth(36)
                                .setItemStyle(new BarItemStyle().setColor("#10b981")),
                        new BarSeries().setName(message("charts.certificates")).setStack("signatures").setData(certificates.toArray()).setBarMaxWidth(36)
                                .setItemStyle(new BarItemStyle().setColor("#fbbf24")),
                        new BarSeries().setName(message("charts.signatures")).setStack("signatures").setData(signatures.toArray()).setBarMaxWidth(36)
                                .setItemStyle(new BarItemStyle().setColor("#38bdf8")),
                        new BarSeries().setName(message("charts.refused")).setData(refused.toArray()).setBarMaxWidth(36)
                                .setItemStyle(new BarItemStyle().setColor("#f43f5e")),
                        new LineSeries().setName(message("charts.documentsLine")).setData(documents.toArray()).setSmooth(true)
                                .setItemStyle(new ItemStyle().setColor("#10b981")),
                        new LineSeries().setName(message("charts.signaturesLine")).setData(totalSignatures.toArray()).setSmooth(true)
                                .setItemStyle(new ItemStyle().setColor("#0ea5e9")),
                        new LineSeries().setName(message("charts.refusedLine")).setData(refused.toArray()).setSmooth(true)
                                .setItemStyle(new ItemStyle().setColor("#f43f5e"))
                });
        return new Engine().renderJsonOption(option);
    }

    public List<WorkflowDurationChartProjectionDto> getWorkflowDurations(LocalDate startDate, LocalDate endDate, String workflowType) {
        ZoneId zone = ZoneId.systemDefault();
        return signBookRepository.findWorkflowDurations(periodStart(startDate, zone),
                periodEnd(endDate, zone), workflowType);
    }

    public String getWorkflowDurationChart(List<WorkflowDurationChartProjectionDto> durations) {
        List<String> circuits = new ArrayList<>();
        for (WorkflowDurationChartProjectionDto duration : durations) {
            String circuit = duration.getCircuit();
            if (circuit == null || circuit.isBlank()) {
                circuit = message("charts.workflowDuration.unnamed");
            }
            circuits.add(circuit);
        }
        String[] metrics = {"hours", "days", "count", "stepsMin", "stepsMax", "peopleMin", "peopleMax"};
        int[] axes = {0, 1, 2, 3, 3, 3, 3};
        List<SeriesOption> series = new ArrayList<>();
        for (int index = 0; index < metrics.length; index++) {
            List<Map<String, Object>> data = new ArrayList<>();
            for (WorkflowDurationChartProjectionDto duration : durations) {
                Object value = duration.getDelaiMoyenHeures();
                if (index == 1) {
                    value = duration.getDelaiMoyenJours();
                } else if (index == 2) {
                    value = duration.getDossiersReussis();
                } else if (index == 3) {
                    value = duration.getNbEtapesMin();
                } else if (index == 4) {
                    value = duration.getNbEtapesMax();
                } else if (index == 5) {
                    value = duration.getNbIntervenantsMin();
                } else if (index == 6) {
                    value = duration.getNbIntervenantsMax();
                }
                Map<String, Object> item = new HashMap<>();
                item.put("value", value);
                item.put("tags", duration.getTags());
                data.add(item);
            }
            series.add(new BarSeries().setId(metrics[index]).setName(message("charts.workflowDuration." + metrics[index]))
                    .setXAxisIndex(axes[index]).setData(data.toArray()).setBarMaxWidth(24));
        }
        Option option = new Option().setAnimationDuration(650)
                .setTextStyle(Map.of("fontFamily", "system-ui, sans-serif", "color", "#64748b"))
                .setTooltip(new Tooltip().setTrigger("item"))
                .setGrid(new Grid().setLeft(16).setRight(32).setTop(80).setBottom(100).setContainLabel(true))
                .setXAxis(new ValueAxis[] {
                        new ValueAxis().setName(message("charts.workflowDuration.hours")).setPosition("bottom"),
                        new ValueAxis().setName(message("charts.workflowDuration.days")).setPosition("top"),
                        new ValueAxis().setName(message("charts.workflowDuration.count")).setPosition("bottom").setOffset(48).setMinInterval(1),
                        new ValueAxis().setName(message("charts.workflowDuration.axisPeople")).setPosition("top").setOffset(48).setMinInterval(1)
                })
                .setYAxis(new CategoryAxis().setData(circuits.toArray()).setInverse(true)
                        .setAxisLabel(Map.of("width", 160, "overflow", "truncate")))
                .setSeries(series.toArray(new SeriesOption[0]));
        return new Engine().renderJsonOption(option);
    }

    public Map<String, String> getDistributions(LocalDate startDate, LocalDate endDate) {
        ZoneId zone = ZoneId.systemDefault();
        Date start = periodStart(startDate, zone);
        Date end = periodEnd(endDate, zone);
        Map<String, String> charts = new LinkedHashMap<>();
        charts.put("status", distribution(signBookRepository.countStatusesByPeriod(start, end), "signbook.status."));
        charts.put("archive", distribution(signBookRepository.countArchiveStatusesByPeriod(start, end), "charts.archive."));
        Map<String, Integer> signatureCounts = new LinkedHashMap<>();
        for (SignatureLevelChartProjectionDto level : auditStepRepository.countSignatureLevelsByPeriod(start, end)) {
            String reportedLevel = SignatureEvidenceMapper.reportedSignLevel(level.getSignLevel(), Boolean.TRUE.equals(level.getWithCertificate()));
            signatureCounts.merge(reportedLevel, level.getCount(), Integer::sum);
        }
        charts.put("signatureLevel", distribution(signatureCounts, "signlevelShort."));
        return charts;
    }

    private String distribution(List<WorkflowStatusChartProjectionDto> counts, String prefix) {
        Map<String, Integer> grouped = new LinkedHashMap<>();
        for (WorkflowStatusChartProjectionDto count : counts) {
            grouped.merge(count.getStatus(), count.getCount(), Integer::sum);
        }
        return distribution(grouped, prefix);
    }

    private String distribution(Map<String, Integer> counts, String prefix) {
        if (counts.isEmpty()) {
            return "";
        }
        Map<String, String> colors = Map.of("expired", "#fb923c", "refused", "#f43f5e", "pending", "#fbbf24",
                "completed", "#10b981", "none", "#94a3b8", "archived", "#38bdf8", "cleaned", "#10b981",
                "simple", "#38bdf8", "advanced", "#fbbf24", "qualified", "#10b981");
        PieDataItem[] data = counts.entrySet().stream().map(item -> new PieDataItem()
                .setName(messageSource.getMessage(prefix + item.getKey(), null,
                        message("charts.distribution.unknown"), LocaleContextHolder.getLocale()))
                .setValue(item.getValue())
                .setItemStyle(new PieItemStyle().setColor(colors.getOrDefault(item.getKey(), "#94a3b8"))))
                .toArray(PieDataItem[]::new);
        Option option = new Option().setAnimationDuration(650)
                .setLegend(new Legend().setType("scroll").setBottom(0))
                .setTooltip(new Tooltip().setTrigger("item").setFormatter("{b}: {c} ({d}%)"))
                .setSeries(new SeriesOption[] {new PieSeries().setRadius(new String[] {"48%", "72%"})
                        .setCenter(new String[] {"50%", "43%"}).setLabel(new PieLabel().setShow(false))
                        .setItemStyle(new PieItemStyle().setBorderRadius(8)).setData(data)});
        return new Engine().renderJsonOption(option);
    }

    private int count(List<CountByYearsChartProjectionDto> counts, String year) {
        return Integer.parseInt(counts.stream().filter(item -> item.getYear().equals(year))
                .map(CountByYearsChartProjectionDto::getCount).findFirst().orElse("0"));
    }

    public Map<String, Integer> getWorkflowSignBooksCounts(Long id) {
        Map<String, Integer> counts = new HashMap<>();
        int total = 0;
        for (WorkflowStatusChartProjectionDto statusCount : workflowRepository.findWorkflowStatusCount(id)) {
            counts.put(statusCount.getStatus(), statusCount.getCount());
            total += statusCount.getCount();
        }
        counts.put("total", total);
        return counts;
    }

    public String getWorkflowSignBooksStatus(Long id) {
        List<WorkflowStatusChartProjectionDto> counts = workflowRepository.findWorkflowStatusCount(id);
        if (counts.isEmpty()) {
            return null;
        }
        Map<String, String> colors = Map.of(
                "completed", "#10b981", "pending", "#fbbf24",
                "refused", "#f43f5e", "expired", "#fb923c");
        PieDataItem[] data = counts.stream()
                .sorted(Comparator.comparing(WorkflowStatusChartProjectionDto::getStatus))
                .map(item -> new PieDataItem().setName(message("signbook.status." + item.getStatus()))
                        .setValue(item.getCount())
                        .setItemStyle(new PieItemStyle().setColor(colors.getOrDefault(item.getStatus(), "#94a3b8"))))
                .toArray(PieDataItem[]::new);
        Option option = new Option().setAnimationDuration(650)
                .setColor(new String[] {"#10b981", "#fbbf24", "#38bdf8", "#f43f5e"})
                .setTextStyle(Map.of("fontFamily", "system-ui, sans-serif", "color", "#64748b"))
                .setLegend(new Legend().setType("scroll").setBottom(0))
                .setTooltip(new Tooltip().setTrigger("item").setFormatter("{b}: {c} ({d}%)"))
                .setSeries(new SeriesOption[] {new PieSeries().setRadius(new String[] {"48%", "72%"})
                        .setCenter(new String[] {"50%", "43%"})
                        .setLabel(new PieLabel().setShow(false))
                        .setItemStyle(new PieItemStyle().setBorderRadius(8)).setData(data)});
        return new Engine().renderJsonOption(option);
    }

    private String message(String key) {
        return messageSource.getMessage(key, null, LocaleContextHolder.getLocale());
    }
}
