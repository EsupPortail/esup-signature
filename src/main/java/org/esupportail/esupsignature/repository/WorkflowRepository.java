package org.esupportail.esupsignature.repository;

import org.esupportail.esupsignature.entity.WorkflowStep;
import org.esupportail.esupsignature.dto.projection.chart.WorkflowStatusChartProjectionDto;
import org.esupportail.esupsignature.dto.projection.export.WorkflowDatasCsvProjectionDto;
import org.esupportail.esupsignature.dto.projection.jpa.WorkflowDto;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.Workflow;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.CrudRepository;

import java.util.List;
import java.util.Set;

public interface WorkflowRepository extends CrudRepository<Workflow, Long> {
    List<Workflow> findAll();

    @Query("select distinct w.id from Workflow w join w.tags t where t.id in :tagIds")
    List<Long> findIdsByTagIds(@org.springframework.data.repository.query.Param("tagIds") List<Long> tagIds);
    @Query("""
        select distinct u from User u left join fetch u.roles left join fetch u.favoriteSignRequestParams
        where u.id in (
            select w.createBy.id from Workflow w where w.id in :ids
            union select viewer.id from Workflow w join w.viewers viewer where w.id in :ids
            union select shared.id from Workflow w join w.sharedToUsers shared where w.id in :ids
            union select p.recipient.user.id from Workflow w join w.workflowSteps s join s.signRequestParams p where w.id in :ids
        )
        """)
    List<User> findUsersForExport(Set<Long> ids);

    @Query("select distinct s from Workflow w join w.workflowSteps s left join fetch s.users u left join fetch u.roles left join fetch u.favoriteSignRequestParams where w.id in :ids")
    List<WorkflowStep> findStepsWithUsersForExport(Set<Long> ids);
    @Query("select distinct s from LiveWorkflow lw join lw.liveWorkflowSteps lws join lws.workflowStep s " +
            "left join fetch s.users u left join fetch u.roles left join fetch u.favoriteSignRequestParams where lw.workflow.id in :ids")
    List<WorkflowStep> findLiveSourceStepsWithUsersForExport(Set<Long> ids);
    @Query("select w from Workflow w")
    List<WorkflowDto> findAllJson();
    Workflow findByName(String name);
    @Query("select w from Workflow w where w.id = :idLong or w.token = :idStr")
    Workflow findByIdOrToken(Long idLong, String idStr);
    @Query("select w.id from Workflow w where w.id = :idLong or w.token = :idStr")
    Long findIdByIdOrToken(Long idLong, String idStr);
    List<Workflow> findByFromCodeIsTrue();
    @Query("select w from Workflow w where w.createBy = :user or exists (select v.id from w.viewers v where v = :user)")
    List<Workflow> findForAnonymization(User user);
    @Query("select w.id from Workflow w join w.sharedToUsers u where u = :user")
    List<Long> findIdsBySharedToUser(User user);
    @Query("select w.id from Workflow w where w.createBy.eppn = :userEppn and (w.managerRole is null or w.managerRole = '')")
    List<Long> findUnmanagedIdsByCreator(String userEppn);
    List<Workflow> findDistinctByAuthorizedShareTypesIsNotNull();
    List<Workflow> findByManagerRole(String role);
    @Query(value = "select count(*) from workflow as w where w.name = :name", nativeQuery = true)
    Long countByName(String name);
    Long countByNameAndCreateByEppn(String name, String userEppn);
    @Query("""
        select distinct w.id
        from Workflow w
        where w.publicUsage = true
           or exists (
                select r from w.roles r
                where r in :roles
           )
        order by w.id
    """)
    List<Long> findAuthorizedIdsByRoles(Set<String> roles);
    @Query("select distinct w from Workflow w where w.id not in (select distinct f.workflow.id from Form f where f.workflow is not null) and w.createBy.eppn = 'system'")
    List<Workflow> findNotInForm();
    @Query("select distinct w from Workflow w " +
            "where :email member of w.managers " +
            "or exists (select r from Workflow w2 join w2.dashboardRoles r where w = w2 and r in :roles)")
    List<Workflow> findWorkflowByManagersIn(String email, Set<String> roles);
    @Query("select w.id from Workflow w " +
            "where :email member of w.managers " +
            "or exists (select r from w.dashboardRoles r where r in :roles)")
    List<Long> findIdsByManagersIn(String email, Set<String> roles);
    @Query("select w from Workflow w where w.id = :idLong or w.token = :idStr")
    WorkflowDto getByIdJson(Long idLong, String idStr);
    @Query("""
        select distinct w
        from Workflow w
        left join fetch w.tags
        where w.id in :ids
    """)
    List<Workflow> findByIdInWithTags(Set<Long> ids);
    @Query("select distinct w from Workflow w left join fetch w.workflowSteps s left join fetch s.users where w.id in :ids")
    List<Workflow> findByIdInWithStepsAndUsers(Set<Long> ids);

    @Query("select distinct w from Workflow w left join fetch w.targets where w.id in :ids")
    List<Workflow> findByIdInWithTargets(Set<Long> ids);

    @Query(value = """
        select distinct
            sb.id as signBookId,
            array_to_string(array_agg(distinct cast(sbsr.id as text)), ',') as workflowDatasSignRequestIds,
            array_to_string(array_agg(distinct sbsr.title), ',') as workflowDatasSignRequestTitles,
            sb.status as signBookStatus,
            cb.eppn as signBookCreateBy,
            cast(sb.create_date as text) as signBookCreateDate,
            case when sb.status in ('completed', 'exported', 'archived', 'cleaned') then cast(sb.end_date as text) end as completedDate,
            case when sb.status in ('completed', 'exported', 'archived', 'cleaned') then
                (array_agg(actor.eppn order by a.date desc, sbsr.id desc, rhs.recipient_has_signed_key desc, rhs.recipient_has_signed_id desc)
                    filter (where a.date is not null and a.action_type not in ('none', 'refused')))[1]
            end as completedBy,
            lw.current_step_id as currentStepId,
            ws.description as currentStepDescription,
            array_to_string(array_agg(coalesce(actor.email, '') ORDER BY a.date NULLS LAST, sbsr.id, rhs.recipient_has_signed_key, rhs.recipient_has_signed_id), ',') as workflowDatasStepsRecipientsEmails,
            array_to_string(array_agg(coalesce(cast(a.action_type as text), '') ORDER BY a.date NULLS LAST, sbsr.id, rhs.recipient_has_signed_key, rhs.recipient_has_signed_id), ',') as workflowDatasStepsActionsTypes,
            array_to_string(array_agg(coalesce(cast(a.date as text), '') ORDER BY a.date NULLS LAST, sbsr.id, rhs.recipient_has_signed_key, rhs.recipient_has_signed_id), ',') as workflowDatasStepsActionsDates
        from sign_book sb
             join sign_request sbsr on sbsr.parent_sign_book_id = sb.id
             join public.sign_request_recipient_has_signed rhs on rhs.sign_request_id = sbsr.id
             left join action a on a.id = rhs.recipient_has_signed_id
             left join recipient r on r.id = rhs.recipient_has_signed_key
             left join user_account actor on actor.id = r.user_id
             join user_account cb on cb.id = sb.create_by_id
             join live_workflow lw on lw.id = sb.live_workflow_id
             join live_workflow_step lws on lws.id = lw.current_step_id
             join workflow_step ws on ws.id = lws.workflow_step_id
             join workflow w on w.id = lw.workflow_id
        where w.id = :id and sb.deleted is not true
        group by sb.id, sb.status, cb.eppn, sb.create_date, sb.end_date, lw.current_step_id, ws.description
    """, nativeQuery = true)
    List<WorkflowDatasCsvProjectionDto> findWorkflowDatas(Long id);
    @Query("""
            select sb.status as status, count(sb.status) as count from SignBook sb
            where sb.liveWorkflow.workflow.id = :id and sb.deleted is not true group by sb.status order by sb.status
            """)
    List<WorkflowStatusChartProjectionDto> findWorkflowStatusCount(Long id);
    List<Workflow> findByTokenStartingWith(String token);
}
