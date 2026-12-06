/**
 * Licensed to ESUP-Portail under one or more contributor license
 * agreements. See the NOTICE file distributed with this work for
 * additional information regarding copyright ownership.
 *
 * ESUP-Portail licenses this file to you under the Apache License,
 * Version 2.0 (the "License"); you may not use this file except in
 * compliance with the License. You may obtain a copy of the License at:
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.esupportail.esupsignature.web.controller.admin;

import org.esupportail.esupsignature.dto.page.admin.HttpSessionViewDto;
import org.esupportail.esupsignature.repository.custom.SessionRepositoryCustom;
import org.esupportail.esupsignature.service.security.SessionTrackingFilter;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.session.SessionInformation;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.session.Session;
import org.springframework.session.jdbc.JdbcIndexedSessionRepository;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.List;

@RequestMapping("/admin/currentsessions")
@Controller
@PreAuthorize("hasRole('ROLE_ADMIN')")
public class CurrentSessionsController {
	
	@ModelAttribute("adminMenu")
	String getCurrentMenu() {
		return "active";
	}

	@ModelAttribute("activeMenu")
	public String getActiveMenu() {
		return "currentSessions";
	}

	private final SessionRegistry sessionRegistry;
	private final SessionTrackingFilter sessionTrackingFilter;
	private final JdbcIndexedSessionRepository sessionRepository;
	private final SessionRepositoryCustom sessionRepositoryCustom;

	public CurrentSessionsController(SessionRegistry sessionRegistry, SessionTrackingFilter sessionTrackingFilter, JdbcIndexedSessionRepository sessionRepository, SessionRepositoryCustom sessionRepositoryCustom) {
		this.sessionRegistry = sessionRegistry;
        this.sessionTrackingFilter = sessionTrackingFilter;
        this.sessionRepository = sessionRepository;
        this.sessionRepositoryCustom = sessionRepositoryCustom;
    }

	@GetMapping
	public String getCurrentSessions(Model model,
                                    @RequestParam(defaultValue = "all") String type,
                                    @RequestParam(defaultValue = "all") String activity) {
		List<HttpSessionViewDto> sessions = new ArrayList<>();
		List<String> allSessionIds = sessionRepositoryCustom.findAllSessionIds();
        for (String sessionId : allSessionIds) {
			Session session = sessionRepository.findById(sessionId);
			if(session != null) {
				HttpSessionViewDto httpSession = sessionTrackingFilter.getSessions().get(sessionId);
				if (httpSession == null) {
					httpSession = new HttpSessionViewDto();
				}
				httpSession.setSessionId(session.getId());
				httpSession.setCreatedDate(Date.from(session.getCreationTime()));
				httpSession.setLastRequest(Date.from(session.getLastAccessedTime()));
				httpSession.setUserEppn(session.getAttribute("userEppn"));
				httpSession.setExpired(session.isExpired());
                httpSession.setExpiresAt(null);
                if (!session.getMaxInactiveInterval().isNegative()) {
                    httpSession.setExpiresAt(Date.from(session.getLastAccessedTime().plus(session.getMaxInactiveInterval())));
                }
				sessions.add(httpSession);
			}
		}
		sessions.sort(Comparator.comparing(HttpSessionViewDto::getLastRequest, Comparator.nullsLast(Comparator.naturalOrder())).reversed());
		long now = System.currentTimeMillis();
        List<HttpSessionViewDto> activeSessions = sessions.stream()
                .filter(s -> now - s.getLastRequest().getTime() < 60 * 1000).toList();
        model.addAttribute("httpSessionsAlive", activeSessions);
        model.addAttribute("totalCount", sessions.size());
        model.addAttribute("identifiedCount", sessions.stream().filter(s -> StringUtils.hasText(s.getUserEppn())).count());
        model.addAttribute("anonymousCount", sessions.stream().filter(s -> !StringUtils.hasText(s.getUserEppn())).count());
        model.addAttribute("userCount", sessions.stream().map(HttpSessionViewDto::getUserEppn)
                .filter(StringUtils::hasText).distinct().count());
        model.addAttribute("singleAccessCount", sessions.stream()
                .filter(s -> !StringUtils.hasText(s.getUserEppn()) && s.isSingleAccess()).count());
        model.addAttribute("snapshotDate", new Date(now));
        model.addAttribute("type", type);
        model.addAttribute("activity", activity);
        model.addAttribute("httpSessions", sessions.stream()
                .filter(s -> !"anonymous".equals(type) || !StringUtils.hasText(s.getUserEppn()))
                .filter(s -> !"identified".equals(type) || StringUtils.hasText(s.getUserEppn()))
                .filter(s -> !"recent".equals(activity) || activeSessions.contains(s))
                .filter(s -> !"idle".equals(activity) || !activeSessions.contains(s))
                .filter(s -> !"single".equals(activity) || s.isSingleAccess())
                .toList());
		model.addAttribute("active", "sessions");
		return "admin/currentsessions";
	}

	@DeleteMapping
	public String deleteSessions(@RequestParam String sessionId) {
		sessionTrackingFilter.getSessions().remove(sessionId);
		SessionInformation sessionInformation = sessionRegistry.getSessionInformation(sessionId);
		if (sessionInformation != null) {
			sessionInformation.expireNow();
		}
		sessionRepository.deleteById(sessionId);
		return "redirect:/admin/currentsessions";
	}

}
