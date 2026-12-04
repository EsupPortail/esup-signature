package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.dto.page.user.report.ReportListViewDto;
import org.esupportail.esupsignature.entity.Report;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.entity.enums.ReportStatus;
import org.esupportail.esupsignature.repository.ReportRepository;
import org.springframework.context.annotation.Lazy;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.util.*;

@Service
public class ReportService {

    private final ReportRepository reportRepository;
    private final UserService userService;
    private final SignRequestService signRequestService;

    public ReportService(ReportRepository reportRepository, UserService userService, @Lazy SignRequestService signRequestService) {
        this.reportRepository = reportRepository;
        this.userService = userService;
        this.signRequestService = signRequestService;
    }

    public Report getById(Long id) {
        return reportRepository.findById(id).get();
    }

    public int countByUser(String eppn) {
        return reportRepository.countByUserEppn(eppn);
    }

    public List<Report> getAll() {
        List<Report> list = new ArrayList<>();
        reportRepository.findAll().forEach(list::add);
        return list;
    }

    public List<Report> getByUser(String userEppn) {
        return reportRepository.findByUserEppn(userEppn);
    }

    @Transactional(readOnly = true)
    public ReportListViewDto buildReportListView(String userEppn) {
        ReportListViewDto reportListViewDto = new ReportListViewDto();
        reportListViewDto.setReports(
                reportRepository.findByUserEppn(userEppn).stream()
                        .sorted(Comparator.comparing(Report::getDate, Comparator.nullsLast(Comparator.naturalOrder())).reversed())
                        .map(this::toReportRowDto)
                        .toList()
        );
        return reportListViewDto;
    }

    public Report createReport(String userEppn) {
        Report report = new Report();
        report.setUser(userService.getByEppn(userEppn));
        report.setDate(new Date());
        reportRepository.save(report);
        return report;
    }

    @Transactional(readOnly = true)
    public void checkReportOwner(Long reportId, String authUserEppn) {
        if (reportId != null) {
            getOwnedReport(reportId, authUserEppn);
        }
    }

    @Transactional
    public void addSignRequestToReport(Long massSignReportId, Long signRequestId, ReportStatus reportStatus, String authUserEppn) {
        getOwnedReport(massSignReportId, authUserEppn).getSignRequestReportStatusMap().put(signRequestId, reportStatus);
    }

    private Report getOwnedReport(Long reportId, String authUserEppn) {
        if (reportId != null && authUserEppn != null) {
            return reportRepository.findByIdAndUserEppn(reportId, authUserEppn)
                    .orElseThrow(() -> new AccessDeniedException("reportId"));
        }
        throw new AccessDeniedException("reportId");
    }

    @Transactional
    public void delete(Long id) {
        Report report = reportRepository.findById(id).get();
        reportRepository.delete(report);
    }

    @Transactional
    public void anonymize(String userEppn) {
        List<Report> reports = reportRepository.findByUserEppn(userEppn);
        for (Report report : reports) {
            report.setUser(userService.getAnonymousUser());
        }
    }

    public byte[] getReportBytes(SignRequest signRequest) throws IOException {
        try {
            return signRequestService.getZipWithDocAndReport(signRequest);
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException(e);
        }
    }

    @Transactional
    public void deleteAll(String authUserEppn) {
        List<Report> reports = reportRepository.findByUserEppn(authUserEppn);
        reportRepository.deleteAll(reports);
    }

    private ReportListViewDto.RowDto toReportRowDto(Report report) {
        Map<ReportStatus, List<Long>> signRequestIdsByStatus = new EnumMap<>(ReportStatus.class);
        report.getSignRequestReportStatusMap().forEach((signRequestId, reportStatus) ->
                signRequestIdsByStatus.computeIfAbsent(reportStatus, key -> new ArrayList<>()).add(signRequestId)
        );

        ReportListViewDto.RowDto rowDto = new ReportListViewDto.RowDto();
        rowDto.setId(report.getId());
        rowDto.setDate(report.getDate());
        rowDto.setStatuses(
                signRequestIdsByStatus.entrySet().stream()
                        .map(this::toStatusDto)
                        .toList()
        );
        return rowDto;
    }

    private ReportListViewDto.StatusDto toStatusDto(Map.Entry<ReportStatus, List<Long>> signRequestIdsByStatus) {
        ReportListViewDto.StatusDto statusDto = new ReportListViewDto.StatusDto();
        statusDto.setStatus(signRequestIdsByStatus.getKey());
        statusDto.setSignRequestIds(signRequestIdsByStatus.getValue().stream().sorted().toList());
        return statusDto;
    }
}
