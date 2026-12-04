package org.esupportail.esupsignature.repository;

import org.esupportail.esupsignature.entity.Recipient;
import org.esupportail.esupsignature.entity.User;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.CrudRepository;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface RecipientRepository extends CrudRepository<Recipient, Long> {
    List<Recipient> findByUser(User user);

    @Query("""
            select r from Recipient r
            where exists (select p.id from r.draftSignRequestParams p where p.signRequest.id = :signRequestId)
               or exists (select d.id from r.dataDrafts d where d.signRequest.id = :signRequestId)
            """)
    List<Recipient> findWithDraftsBySignRequestId(@Param("signRequestId") Long signRequestId);
}
