package org.esupportail.esupsignature.repository;

import org.esupportail.esupsignature.entity.SignRequestCommentReadState;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.CrudRepository;
import org.springframework.data.repository.query.Param;

import java.util.Date;
import java.util.List;
import java.util.Optional;

public interface SignRequestCommentReadStateRepository extends CrudRepository<SignRequestCommentReadState, Long> {
    Optional<SignRequestCommentReadState> findBySignRequestIdAndUserId(Long signRequestId, Long userId);

    @Query("select s.signRequest.id from SignRequestCommentReadState s where s.id = :id")
    Optional<Long> findSignRequestId(@Param("id") Long id);

    @Query("select s.id from SignRequestCommentReadState s where s.id > :lastProcessedId and s.notificationDueAt <= :processingDate order by s.id")
    List<Long> findIdsToNotify(@Param("lastProcessedId") Long lastProcessedId, @Param("processingDate") Date processingDate, Pageable pageable);

    @Query("""
        select s.id from SignRequestCommentReadState s
        where s.id > :lastProcessedId and s.notificationDueAt is null
          and s.signRequest.parentSignBook.status in :statuses order by s.id
        """)
    List<Long> findIdsToPurge(@Param("lastProcessedId") Long lastProcessedId, @Param("statuses") List<SignRequestStatus> statuses, Pageable pageable);
}
