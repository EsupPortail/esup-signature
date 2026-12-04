package org.esupportail.esupsignature.repository;

import org.esupportail.esupsignature.entity.Report;
import org.springframework.data.repository.CrudRepository;

import java.util.List;
import java.util.Optional;

public interface ReportRepository extends CrudRepository<Report, Long> {
    List<Report> findByUserEppn(String eppn);
    Optional<Report> findById(Long id);
    Optional<Report> findByIdAndUserEppn(Long id, String userEppn);
    int countByUserEppn(String eppn);
}
