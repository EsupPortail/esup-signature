package org.esupportail.esupsignature.repository;

import org.esupportail.esupsignature.dto.projection.jpa.FormProjectionDto;
import org.esupportail.esupsignature.entity.Field;
import org.esupportail.esupsignature.entity.Form;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.CrudRepository;

import java.util.List;
import java.util.Optional;
import java.util.Set;

public interface FormRepository extends CrudRepository<Form, Long> {
    @Query("select f from Form f left join fetch f.workflow where f.id = :id")
    Optional<Form> findByIdWithWorkflow(Long id);
	List<Form> findFormByNameAndActiveVersionAndDeletedNot(String name, Boolean activeVersion, Boolean deleted);
	@Query("select distinct f from Form f where (f.deleted is null or f.deleted = false) and size(f.authorizedShareTypes) > 0")
	List<Form> findDistinctByAuthorizedShareTypesIsNotNullAndDeletedIsNullOrDeletedIsFalse();
	@Query("select distinct f from Form f where f.name = :name and (f.deleted is null or f.deleted = false)")
	List<Form> findFormByNameAndDeletedIsNullOrDeletedIsFalse(String name);
    @Query("""
        select distinct f.id
        from Form f
        where (f.publicUsage = true
           or exists (
                select r from f.roles r
                where r in :roles
           )) and f.activeVersion = true
        order by f.id
    """)
    List<Long> findAuthorizedIdsByRoles(Set<String> roles);
    List<Form> findByManagerRole(String role);
	List<Form> findByWorkflowIdEquals(Long workflowId);
	List<Form> findByFieldsContaining(Field field);
  @Query("""
    select distinct f
    from Form f
    left join fetch f.workflow w
    left join fetch w.tags
    where f.id in :ids
  """)
  List<Form> findByIdInWithWorkflowTags(Set<Long> ids);
	@Query("select f from Form f left join fetch f.workflow where f.id = :id")
    FormProjectionDto getByIdJson(Long id);
	@Query("select f from Form f left join fetch f.workflow")
	List<FormProjectionDto> findAllJson();
}
