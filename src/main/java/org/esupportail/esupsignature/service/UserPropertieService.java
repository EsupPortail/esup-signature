package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.dto.ws.RecipientWsDto;
import org.esupportail.esupsignature.dto.ws.WorkflowStepDto;
import org.esupportail.esupsignature.dto.projection.jpa.FavoriteUserProjectionDto;
import org.esupportail.esupsignature.dto.ui.global.UiUserLookupDto;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.UserPropertie;
import org.esupportail.esupsignature.repository.UserPropertieRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
public class UserPropertieService {

    private final UserPropertieRepository userPropertieRepository;
    private final UserService userService;

    public UserPropertieService(UserPropertieRepository userPropertieRepository, UserService userService) {
        this.userPropertieRepository = userPropertieRepository;
        this.userService = userService;
    }

    public UserPropertie getById(Long id) {
        return userPropertieRepository.findById(id).get();
    }

    @Transactional
    public void createUserPropertieFromMails(User user, List<WorkflowStepDto> steps) {
	        for (RecipientWsDto recipient : steps.stream().map(WorkflowStepDto::getRecipients).flatMap(List::stream).toList()) {
            User favoriteUser = userService.getUserByEmail(recipient.getEmail());
            if(favoriteUser!= null) {
                createUserProperty(user, favoriteUser);
            }
        }
    }

    @Transactional
    public void createUserProperty(User user, User favoriteUser) {
        List<UserPropertie> userProperties = getUserProperties(user.getEppn());
        if (userProperties == null || userProperties.isEmpty()) {
            addProperty(user, favoriteUser);
        } else {
            for(UserPropertie userPropertie : userProperties) {
                if(!userPropertie.getFavorites().containsKey(favoriteUser)) {
                    userPropertie.getFavorites().put(favoriteUser, new Date());
                    userPropertieRepository.save(userPropertie);
                } else {
                    userPropertie.getFavorites().put(favoriteUser, new Date());
                }
            }
        }
    }

    private void addProperty(User user, User favoriteUser) {
        UserPropertie userPropertie = new UserPropertie();
        userPropertie.getFavorites().put(favoriteUser, new Date());
        userPropertie.setUser(user);
        userPropertieRepository.save(userPropertie);
    }

    @Transactional(readOnly = true)
    public List<UiUserLookupDto> getFavoriteUsers(String userEppn) {
        Map<Long, UiUserLookupDto> users = new LinkedHashMap<>();
        for (FavoriteUserProjectionDto row : userPropertieRepository.findFavoriteViews(userEppn, new Date(), true, PageRequest.of(0, 5))) {
            users.putIfAbsent(row.getId(), toUserLookupDto(row));
        }
        return new ArrayList<>(users.values());
    }

    @Transactional(readOnly = true)
    public Map<UiUserLookupDto, Date> getFavoriteUserProperties(String userEppn) {
        Map<UiUserLookupDto, Date> properties = new LinkedHashMap<>();
        Set<Long> userIds = new HashSet<>();
        for (FavoriteUserProjectionDto row : userPropertieRepository.findFavoriteViews(userEppn, new Date(), false, Pageable.unpaged())) {
            if (userIds.add(row.getId())) {
                properties.put(toUserLookupDto(row), row.getLastUsed());
            }
        }
        return properties;
    }

    private UiUserLookupDto toUserLookupDto(FavoriteUserProjectionDto row) {
        UiUserLookupDto user = new UiUserLookupDto(row.getEmail(), row.getFirstname(), row.getName(), row.getHidedPhone());
        user.setId(row.getId());
        return user;
    }

    @Transactional
    public List<UserPropertie> getUserProperties(String userEppn) {
        return userPropertieRepository.findByUserEppn(userEppn);
    }

    @Transactional
    public void delete(String authUserEppn, Long id) {
        List<UserPropertie> userProperties = getUserProperties(authUserEppn);
        for(UserPropertie userPropertie : userProperties) {
            User user = userService.getById(id);
            userPropertie.getFavorites().remove(user);
        }
    }

    @Transactional
    public void deleteAll(String authUserEppn) {
        User user = userService.getByEppn(authUserEppn);
        List<UserPropertie> userProperties2 = userPropertieRepository.findByFavoritesContains(user);
        for(UserPropertie userPropertie : userProperties2) {
            userPropertie.getFavorites().clear();
        }
        userPropertieRepository.deleteAll(userProperties2);
        List<UserPropertie> userProperties = getUserProperties(authUserEppn);
        for(UserPropertie userPropertie : userProperties) {
            userPropertie.getFavorites().clear();
        }
        userPropertieRepository.deleteAll(userProperties);
    }


}
