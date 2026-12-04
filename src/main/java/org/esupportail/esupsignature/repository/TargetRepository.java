package org.esupportail.esupsignature.repository;

import org.esupportail.esupsignature.entity.Target;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.CrudRepository;

import java.util.Optional;

public interface TargetRepository extends CrudRepository<Target, Long>  {

    @Query("select t from Workflow w join w.targets t where w.id = :workflowId and t.id = :targetId")
    Optional<Target> findByWorkflowIdAndTargetId(Long workflowId, Long targetId);

}
