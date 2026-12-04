package org.esupportail.esupsignature.repository;

import jakarta.persistence.LockModeType;
import java.util.List;
import org.esupportail.esupsignature.entity.Otp;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.CrudRepository;
import org.springframework.data.repository.query.Param;

public interface OtpRepository extends CrudRepository<Otp, Long>  {

    Otp findByUrlId(String url);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select otp from Otp otp where otp.urlId = :urlId and otp.revoked = false")
    Otp findByUrlIdForUpdate(@Param("urlId") String urlId);

    @Modifying(flushAutomatically = true)
    @Query("""
            update Otp otp
               set otp.validityMinutes = coalesce(otp.validityMinutes, :validity),
                   otp.smsRequired = coalesce(otp.smsRequired, :smsRequired),
                   otp.userCanChangePhone = coalesce(otp.userCanChangePhone, :userCanChangePhone)
             where otp.validityMinutes is null or otp.smsRequired is null or otp.userCanChangePhone is null
            """)
    void preserveLegacyPolicies(@Param("validity") Integer validity, @Param("smsRequired") boolean smsRequired,
                                @Param("userCanChangePhone") boolean userCanChangePhone);

    List<Otp> findBySignBookStatus(SignRequestStatus status);

    List<Otp> findBySignBookDeleted(Boolean deleted);

    List<Otp> findByUser(User user);

    boolean existsByUserAndSignBookAndIdGreaterThan(User user, SignBook signBook, Long id);

    List<Otp> findByUserAndSignBook(User user, SignBook signBook);
}
