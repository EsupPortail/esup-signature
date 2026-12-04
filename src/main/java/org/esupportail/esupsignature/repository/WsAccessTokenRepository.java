package org.esupportail.esupsignature.repository;


import org.esupportail.esupsignature.dto.projection.jpa.WsAccessTokenWorkflowProjectionDto;
import org.esupportail.esupsignature.entity.WsAccessToken;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.CrudRepository;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface WsAccessTokenRepository extends CrudRepository<WsAccessToken, Long> {
    boolean existsByTokenIsNotNull();
    boolean existsByWorkflowsEmptyAndTokenIsNotNull();
    boolean existsByToken(String token);

    @Query("""
            select count(t) > 0 from WsAccessToken t
            where t.token = :token
              and t.workflows is empty
              and (t.readSignrequest = true or t.readSignrequest is null)
            """)
    boolean existsGlobalReadAccessByToken(@Param("token") String token);

    @Query("""
            select count(t) > 0 from WsAccessToken t join t.workflows w
            where w.id = :workflowId and t.token = :token
              and (t.createSignrequest = true or t.createSignrequest is null)
            """)
    boolean existsCreateAccess(@Param("workflowId") Long workflowId, @Param("token") String token);

    @Query("""
            select count(t) > 0 from WsAccessToken t join t.workflows w
            where w.id = :workflowId and t.token = :token
              and (t.readSignrequest = true or t.readSignrequest is null)
            """)
    boolean existsReadAccess(@Param("workflowId") Long workflowId, @Param("token") String token);

    @Query("""
            select count(t) > 0 from WsAccessToken t join t.workflows w
            where w.id = :workflowId and t.token = :token
              and (t.updateSignrequest = true or t.updateSignrequest is null)
            """)
    boolean existsUpdateAccess(@Param("workflowId") Long workflowId, @Param("token") String token);

    @Query("""
            select t.id as id, t.appName as appName, t.token as token,
                   w.id as workflowId, w.description as workflowDescription
            from WsAccessToken t left join t.workflows w
            order by t.appName nulls first, t.id, w.description, w.id
            """)
    List<WsAccessTokenWorkflowProjectionDto> findAllViews();

    WsAccessToken findByToken(String token);
}
