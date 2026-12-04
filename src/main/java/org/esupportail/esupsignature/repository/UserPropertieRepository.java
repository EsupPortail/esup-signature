package org.esupportail.esupsignature.repository;

import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.UserPropertie;
import org.esupportail.esupsignature.dto.projection.jpa.FavoriteUserProjectionDto;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.CrudRepository;

import java.util.List;
import java.util.Date;

public interface UserPropertieRepository extends CrudRepository<UserPropertie, Long>  {
    @Query("""
            select displayed.id as id, displayed.email as email, displayed.firstname as firstname,
                   displayed.name as name, value(favorites) as lastUsed,
                   case when length(displayed.phone) > 4
                        then concat(repeat('*', length(displayed.phone) - 4),
                                    substring(displayed.phone, length(displayed.phone) - 3))
                        else '' end as hidedPhone
            from UserPropertie p join p.favorites favorites
            join User favorite on favorite = key(favorites)
            left join User replacement on replacement.id = favorite.replaceByUser.id and :replaceUsers = true
                and (favorite.replaceBeginDate is null or favorite.replaceBeginDate < :now)
                and (favorite.replaceEndDate is null or favorite.replaceEndDate > :now)
            join User displayed on displayed.id = case when replacement.id is not null
                                                       then replacement.id else favorite.id end
            where p.user.eppn = :userEppn
            order by value(favorites) desc nulls last,
                     lower(displayed.name) nulls last, lower(displayed.firstname) nulls last,
                     displayed.id, favorite.id, p.id
            """)
    List<FavoriteUserProjectionDto> findFavoriteViews(@Param("userEppn") String userEppn,
            @Param("now") Date now, @Param("replaceUsers") boolean replaceUsers, Pageable pageable);

	List<UserPropertie> findByUserEppn(String userEppn);
	@Query("select up from UserPropertie up where key(up.favorites) = :user")
	List<UserPropertie> findByFavoritesContains(User user);
}
