package org.esupportail.esupsignature.repository;

import java.util.Set;
import org.esupportail.esupsignature.entity.Tag;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.CrudRepository;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;


public interface TagRepository extends CrudRepository<Tag, Long>  {

    boolean existsByParentTagId(Long id);

    @Query("select (count(w) > 0) from Workflow w join w.tags t where t.id = :id")
    boolean isUsedByWorkflow(@Param("id") Long id);

    @Query("select distinct t.parentTag.id from Tag t where t.parentTag is not null")
    Set<Long> findParentTagIds();

    @Query("select (count(sb) > 0) from SignBook sb join sb.tags t where t.id = :id")
    boolean isUsedBySignBook(@Param("id") Long id);

    @Query("select t from Tag t left join fetch t.parentTag p where t.id in :selectedIds or (p.parentTag is null and p.availableForRequests = true and not exists (select 1 from Tag child where child.parentTag = t))")
    java.util.List<Tag> findRequestTagOptions(@Param("selectedIds") java.util.Collection<Long> selectedIds);

    @Query("select t from Tag t left join fetch t.parentTag where t.id in :ids")
    java.util.List<Tag> findWithParentByIdIn(@Param("ids") java.util.Collection<Long> ids);

    Page<Tag> findAll(Pageable pageable);

}
