package org.esupportail.esupsignature.repository;

import org.esupportail.esupsignature.entity.WorkflowStep;
import org.springframework.data.repository.CrudRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Set;
import java.util.Optional;
import java.util.Date;
import org.esupportail.esupsignature.dto.projection.jpa.WorkflowStepUserProjectionDto;

public interface WorkflowStepRepository extends CrudRepository<WorkflowStep, Long>  {
    @Query("""
        select s.id as stepId, u.id as id, u.eppn as eppn, u.email as email,
               u.firstname as firstname, u.name as name, u.phone as phone, u.userType as userType,
               replacement.id as replacementId, replacement.eppn as replacementEppn,
               replacement.email as replacementEmail, replacement.firstname as replacementFirstname,
               replacement.name as replacementName, replacement.phone as replacementPhone,
               replacement.userType as replacementUserType
        from WorkflowStep s join s.users u
        left join User replacement on replacement.id = u.replaceByUser.id
            and (u.replaceBeginDate is null or u.replaceBeginDate < :now)
            and (u.replaceEndDate is null or u.replaceEndDate > :now)
        where s.id in :stepIds
        order by s.id, u.id
        """)
    List<WorkflowStepUserProjectionDto> findUserViews(Set<Long> stepIds, Date now);

    @Query("select distinct s from WorkflowStep s left join fetch s.users u left join fetch u.roles where s.id = :id")
    Optional<WorkflowStep> findByIdWithUsers(Long id);

    @Query("""
            select distinct s from Workflow w join w.workflowSteps s
            left join fetch s.users u left join fetch u.roles
            where w.id = :workflowId and s.id = :stepId
            """)
    Optional<WorkflowStep> findByWorkflowIdAndStepIdWithUsers(Long workflowId, Long stepId);

    @Modifying(flushAutomatically = true)
    @Query("update WorkflowStep s set s.certificat = null where s.certificat.id = :id")
    int detachCertificat(Long id);

    @Query("select distinct s from WorkflowStep s left join fetch s.users member left join fetch member.roles where exists (select u.id from s.users u where u.eppn = :userEppn)")
    List<WorkflowStep> findByUserEppn(String userEppn);
}
