package org.esupportail.esupsignature.repository;

import org.esupportail.esupsignature.dto.projection.jpa.StepSignLevelProjection;
import org.esupportail.esupsignature.dto.projection.chart.CountByYearsChartProjectionDto;
import org.esupportail.esupsignature.dto.projection.jpa.AdminLogProjectionDto;
import org.esupportail.esupsignature.entity.Log;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.CrudRepository;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Date;
import java.util.Optional;

public interface LogRepository extends CrudRepository<Log, Long>  {
    @Query(value = """
            with latest_signatures as (
                select distinct on (sbs.sign_book_id, l.step_number)
                       sbs.sign_book_id, l.step_number,
                       l.sign_level,
                       (NULLIF(l.signature_id, '') IS NOT NULL OR NULLIF(l.certificate_id, '') IS NOT NULL) AS with_certificate
                from log l
                join sign_book_sign_requests sbs on sbs.sign_requests_id = l.sign_request_id
                where sbs.sign_book_id in (:ids)
                  and not exists (
                      select 1 from sign_book_sign_requests other
                      where other.sign_book_id = sbs.sign_book_id
                        and other.sign_requests_id <> sbs.sign_requests_id
                  )
                  and l.event_type = 'SIGNATURE_APPLIED'
                  and l.step_number is not null
                  and (l.sign_level is not null or NULLIF(l.signature_id, '') is not null or NULLIF(l.certificate_id, '') is not null)
                  and (l.validation_indication = 'TOTAL_PASSED'
                       or l.validation_indication = 'INDETERMINATE'
                       or (l.sign_level = 'simple' and l.validation_indication is null))
                  and not exists (
                      select 1 from log resumed
                      where resumed.sign_request_id = l.sign_request_id
                        and resumed.event_type = 'STEP_CHANGED'
                        and resumed.initial_status in ('refused', 'expired')
                        and resumed.final_status = 'draft'
                        and resumed.step_number <= l.step_number
                        and resumed.id > l.id
                  )
                order by sbs.sign_book_id, l.step_number, l.id desc
            )
            select sign_book_id as signBookId, step_number as stepNumber, sign_level as signLevel, with_certificate as withCertificate
            from latest_signatures
            where sign_level in ('simple', 'advanced', 'qualified', 'digital') or with_certificate
            order by sign_book_id, step_number
            """, nativeQuery = true)
    List<StepSignLevelProjection> findStepSignLevels(@Param("ids") Collection<Long> ids);

    @Query("""
            select l from Log l
            where (cast(:startDate as timestamp) is null or l.logDate >= :startDate)
              and (cast(:endDate as timestamp) is null or l.logDate < :endDate)
              and (:requestId is null or l.signRequestId = :requestId)
              and (:subject is null or lower(l.subject) like :subject escape '\\')
              and (:workflow is null or lower(l.workflowName) like :workflow escape '\\')
              and (:eppn is null or lower(l.eppn) like :eppn escape '\\')
              and (:eventType = '' or l.eventType = :eventType
                   or (:eventType = 'legacy' and l.eventType is null))
              and (:initialStatus = '' or l.initialStatus = :initialStatus)
              and (:finalStatus = '' or l.finalStatus = :finalStatus)
            """)
    Page<Log> findAdminLogs(@Param("startDate") Date startDate, @Param("endDate") Date endDate,
                           @Param("requestId") Long requestId, @Param("subject") String subject,
                           @Param("workflow") String workflow, @Param("eppn") String eppn,
                           @Param("eventType") String eventType, @Param("initialStatus") String initialStatus,
                           @Param("finalStatus") String finalStatus, Pageable pageable);

    Page<Log> findAll(Pageable pageable);
    List<Log> findByEppn(String eppn);
    List<Log> findByEppnOrEppnFor(String eppn, String eppnFor);
    List<Log> findBySignRequestIdAndFinalStatus(Long signResquestId, String finalStatus);
    List<Log> findBySignRequestId(Long signResquestId);
    List<Log> findBySignRequestToken(String token);
    Optional<Log> findByEventId(String eventId);
    List<Log> findBySignRequestIdAndPageNumberIsNotNullAndStepNumberIsNullAndCommentIsNotNull(Long signResquestId);
    @Query("""
            select l.logDate as logDate,
                   l.eppn as eppn,
                   l.action as action,
                   l.eventType as eventType,
                   l.initialStatus as initialStatus,
                   l.finalStatus as finalStatus,
                   l.comment as comment
            from Log l
            where l.signRequestId = :signRequestId
            order by l.logDate desc
            """)
    List<AdminLogProjectionDto> findAdminLogsBySignRequestId(@Param("signRequestId") Long signRequestId);
    @Query(nativeQuery = true, value = "select cast(date_part('Year', log_date) as integer) as year, count(*) as count from log where initial_status = 'completed' and final_status = 'completed' and (cast(:startDate as timestamp) is null or log_date >= :startDate) AND (cast(:endDateExclusive as timestamp) is null or log_date < :endDateExclusive) group by date_part('Year', log_date) order by date_part('Year', log_date) desc")
    List<CountByYearsChartProjectionDto> countAllByYears(@Param("startDate") Date startDate, @Param("endDateExclusive") Date endDateExclusive);
    @Query(nativeQuery = true, value = "select cast(date_part('Year', log_date) as integer) as year, count(*) as count from log where final_status = 'refused' and sign_request_id in (select id from sign_request) and (cast(:startDate as timestamp) is null or log_date >= :startDate) AND (cast(:endDateExclusive as timestamp) is null or log_date < :endDateExclusive) group by date_part('Year', log_date) order by date_part('Year', log_date) desc")
    List<CountByYearsChartProjectionDto> countAllRefusedByYears(@Param("startDate") Date startDate, @Param("endDateExclusive") Date endDateExclusive);
}
