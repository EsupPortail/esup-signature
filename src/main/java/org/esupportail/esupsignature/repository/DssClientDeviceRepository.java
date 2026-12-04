package org.esupportail.esupsignature.repository;

import org.esupportail.esupsignature.entity.DssClientDevice;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.enums.DssClientDeviceStatus;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.CrudRepository;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface DssClientDeviceRepository extends CrudRepository<DssClientDevice, Long> {
    Optional<DssClientDevice> findByDeviceId(String deviceId);
    @Query("""
            select d.deviceId as deviceId,
                   d.secretHash as secretHash,
                   d.status as status,
                   u.eppn as userEppn
            from DssClientDevice d
            join d.user u
            where d.deviceId = :deviceId
            """)
    Optional<DssClientHelloProjection> findHelloProjectionByDeviceId(@Param("deviceId") String deviceId);
    Optional<DssClientDevice> findByUserEppnAndDeviceIdAndStatus(String userEppn, String deviceId, DssClientDeviceStatus status);
    Optional<DssClientDevice> findByUserEppnAndDeviceId(String userEppn, String deviceId);
    List<DssClientDevice> findByUserEppnOrderByCreatedDateDesc(String userEppn);
    boolean existsByUserAndStatusIn(User user, List<DssClientDeviceStatus> statuses);

    interface DssClientHelloProjection {
        String getDeviceId();
        String getSecretHash();
        DssClientDeviceStatus getStatus();
        String getUserEppn();
    }
}
