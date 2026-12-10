package org.esupportail.esupsignature.repository;

import jakarta.persistence.LockModeType;
import org.esupportail.esupsignature.dto.projection.jpa.RoleManagerProjectionDto;
import org.esupportail.esupsignature.dto.projection.jpa.UserProjectionDto;
import org.esupportail.esupsignature.dto.projection.jpa.WorkflowStepUserProjectionDto;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.enums.UserType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.CrudRepository;

import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public interface UserRepository extends CrudRepository<User, Long>  {
    @Query("select u.id from User u where u.id > :lastProcessedId order by u.id")
    List<Long> findIdsForEmailAlerts(long lastProcessedId, Pageable pageable);

    Page<User> findAll(Pageable pageable);
    @Query("""
        select u.id from User u
        where u.userType <> 'system'
        and exists (select sb.id from SignBook sb where u member of sb.team)
        and not exists (
            select sb.id from SignBook sb
            where u member of sb.team
            and (sb.status = 'pending' or sb.status is null
                or sb.createDate >= :cutoff or sb.createDate is null)
        )
        order by u.id
        """)
    List<Long> findUserIdsToAnonymize(Date cutoff);

    @Query("select distinct u.name as name, u.firstname as firstname, u.eppn as eppn, u.email as email from User u")
    List<UserProjectionDto> findAllUsersDto();

    @Query("select u.name as name, u.firstname as firstname, u.eppn as eppn, u.email as email from User u where u.id in :ids")
    List<UserProjectionDto> findUsersDtoByIdIn(List<Long> ids);

    @Query("""
        select distinct u from User u left join fetch u.roles left join fetch u.favoriteSignRequestParams
        where u.id in (
            select b.createBy.id from SignBook b where b.id in :bookIds
            union select member.id from SignBook b join b.team member where b.id in :bookIds
            union select viewer.id from SignBook b join b.viewers viewer where b.id in :bookIds
            union select hidden.id from SignBook b join b.hidedBy hidden where b.id in :bookIds
            union select sr.createBy.id from SignRequest sr where sr.parentSignBook.id in :bookIds
            union select viewer.id from SignRequest sr join sr.viewedBy viewer where sr.parentSignBook.id in :bookIds
            union select c.createBy.id from SignRequest sr join sr.comments c where sr.parentSignBook.id in :bookIds
            union select key(a).user.id from SignRequest sr join sr.recipientHasSigned a where sr.parentSignBook.id in :bookIds
            union select r.user.id from SignBook b join b.liveWorkflow.liveWorkflowSteps s join s.recipients r where b.id in :bookIds
            union select p.recipient.user.id from SignRequest sr join sr.signRequestParams p where sr.parentSignBook.id in :bookIds
            union select p.recipient.user.id from SignBook b join b.liveWorkflow.liveWorkflowSteps s join s.signRequestParams p where b.id in :bookIds
            union select w.createBy.id from SignBook b join b.liveWorkflow.workflow w where b.id in :bookIds
            union select viewer.id from SignBook b join b.liveWorkflow.workflow.viewers viewer where b.id in :bookIds
            union select shared.id from SignBook b join b.liveWorkflow.workflow.sharedToUsers shared where b.id in :bookIds
        )
        """)
    List<User> findSignBookUsersForExport(Set<Long> bookIds);

    Optional<User> findByEmailIgnoreCase(String email);
    List<User> findByReplaceByUser(User user);
    @Query("""
            select u from User u
            where (:id is null or u.id = :id)
              and (:firstname is null or lower(u.firstname) like :firstname escape '\\')
              and (:name is null or lower(u.name) like :name escape '\\')
              and (:eppn is null or lower(u.eppn) like :eppn escape '\\')
              and (:email is null or lower(u.email) like :email escape '\\')
              and (:phone is null or u.phone like :phone escape '\\')
              and (:userType is null or u.userType = :userType)
            """)
    Page<User> findAdminUsers(Long id, String firstname, String name, String eppn, String email,
                              String phone, UserType userType, Pageable pageable);

    Optional<User> findByEppn(String eppn);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.eppn = :eppn")
    Optional<User> findByEppnForUpdate(String eppn);
    @Query("select u from User u left join fetch u.replaceByUser where u.eppn = :eppn")
    Optional<User> findByEppnWithReplacement(String eppn);

    @Query("""
        select u.id as id, u.eppn as eppn, u.email as email,
               u.firstname as firstname, u.name as name, u.phone as phone, u.userType as userType,
               replacement.id as replacementId, replacement.eppn as replacementEppn,
               replacement.email as replacementEmail, replacement.firstname as replacementFirstname,
               replacement.name as replacementName, replacement.phone as replacementPhone,
               replacement.userType as replacementUserType
        from User u
        left join User replacement on replacement.id = u.replaceByUser.id
            and (u.replaceBeginDate is null or u.replaceBeginDate < :now)
            and (u.replaceEndDate is null or u.replaceEndDate > :now)
        where u.id in :ids
        order by u.id
        """)
    List<WorkflowStepUserProjectionDto> findWorkflowUserViews(Set<Long> ids, Date now);

    Optional<User> findByAccessToken(String accessToken);
    @Query("select u from User u where u.eppn like :eppn escape '\\'")
    List<User> findByEppnStartingWith(String eppn);
    @Query("select u from User u where upper(u.name) like :name escape '\\'")
    List<User> findByNameStartingWithIgnoreCase(String name);
    @Query("select u from User u where u.email like :email escape '\\'")
    List<User> findByEmailStartingWith(String email);
    @Query(value = "select distinct roles from user_roles", nativeQuery = true)
    List<String> getAllRoles();
    @Query("select new org.esupportail.esupsignature.dto.projection.jpa.RoleManagerProjectionDto(role, u) from User u join u.managersRoles role")
    List<RoleManagerProjectionDto> findAllRoleManagers();
    @Query("select new org.esupportail.esupsignature.dto.projection.jpa.RoleManagerProjectionDto(role, u) from User u join u.managersRoles role where role in :roles")
    List<RoleManagerProjectionDto> findRoleManagersByRoles(List<String> roles);
    @Query("select role from User u join u.managersRoles role where u.eppn = :eppn")
    List<String> findManagersRolesByEppn(String eppn);
    @Query("select role from User u join u.roles role where u.eppn = :eppn")
    Set<String> findRolesByEppn(String eppn);
    @Query("select distinct u from Workflow w join w.workflowSteps s join s.users u left join fetch u.roles " +
            "where w.id = :workflowId and (u.userType = :external or (u.eppn = u.email and u.userType <> :groupType and u.eppn = u.name))")
    List<User> findTemporaryWorkflowUsers(Long workflowId, UserType external, UserType groupType);
    @Query("select distinct u from User u join u.managersRoles role where role in :roles")
    List<User> findByManagersRolesIn(List<String> roles);
    @Query("select distinct u from User u join u.managersRoles role")
    List<User> findByManagersRolesNotNull();
    User findByPhone(String phone);

    List<User> findAllByUserType(UserType userType);
}
