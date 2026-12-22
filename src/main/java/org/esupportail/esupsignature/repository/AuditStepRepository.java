package org.esupportail.esupsignature.repository;

import org.esupportail.esupsignature.dto.projection.chart.CountByYearsChartProjectionDto;
import org.esupportail.esupsignature.dto.projection.chart.SignatureLevelChartProjectionDto;
import org.esupportail.esupsignature.entity.AuditStep;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.CrudRepository;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Date;

public interface AuditStepRepository extends CrudRepository<AuditStep, Long>  {
    @Query(nativeQuery = true, value = """
            SELECT CASE WHEN sign_id = 'Signature simple' OR sign_certificat = 'Signature simple'
                        THEN 'simple' ELSE sign_level END AS signLevel,
                   ((NULLIF(sign_certificat, '') IS NOT NULL AND sign_certificat <> 'Signature simple')
                     OR sign_id LIKE 'S-%') AS withCertificate,
                   COUNT(*) AS count
            FROM audit_step
            WHERE (cast(:startDate as timestamp) is null or time_stamp_date >= :startDate) AND (cast(:endDateExclusive as timestamp) is null or time_stamp_date < :endDateExclusive)
              AND (event_type = 'SIGNATURE_APPLIED'
                   OR (event_type IS NULL AND sign_certificat IS NOT NULL AND sign_certificat <> ''))
            GROUP BY 1, 2 ORDER BY count DESC
            """)
    List<SignatureLevelChartProjectionDto> countSignatureLevelsByPeriod(
            @Param("startDate") Date startDate, @Param("endDateExclusive") Date endDateExclusive);

    @Query(nativeQuery = true, value = """
            select cast(date_part('Year', aus.time_stamp_date) as int) as year, count(*) as count from audit_trail at
            join public.audit_trail_audit_steps atas on at.id = atas.audit_trail_id
            join audit_step aus on atas.audit_steps_id = aus.id
            WHERE (cast(:startDate as timestamp) is null or aus.time_stamp_date >= :startDate) AND (cast(:endDateExclusive as timestamp) is null or aus.time_stamp_date < :endDateExclusive)
            group by date_part('Year', aus.time_stamp_date) order by date_part('Year', aus.time_stamp_date) desc
            """)
    List<CountByYearsChartProjectionDto> countAllByYears(@Param("startDate") Date startDate, @Param("endDateExclusive") Date endDateExclusive);
    @Query(nativeQuery = true, value = """
            select cast(date_part('Year', aus.time_stamp_date) as int) as year, count(*) as count from audit_trail at
            join public.audit_trail_audit_steps atas on at.id = atas.audit_trail_id
            join audit_step aus on atas.audit_steps_id = aus.id
            where aus.sign_certificat != '' and aus.sign_certificat not like 'Signature simple'
              AND (cast(:startDate as timestamp) is null or aus.time_stamp_date >= :startDate) AND (cast(:endDateExclusive as timestamp) is null or aus.time_stamp_date < :endDateExclusive)
            group by date_part('Year', aus.time_stamp_date) order by date_part('Year', aus.time_stamp_date) desc
            """)
    List<CountByYearsChartProjectionDto> countAllCertByYears(@Param("startDate") Date startDate, @Param("endDateExclusive") Date endDateExclusive);
}
