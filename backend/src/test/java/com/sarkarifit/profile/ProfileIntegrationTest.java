package com.sarkarifit.profile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sarkarifit.auth.security.JwtService;
import com.sarkarifit.profile.event.CandidateProfileChangedEvent;
import com.sarkarifit.profile.service.ProfileService;
import com.sarkarifit.support.AbstractPostgresIntegrationTest;
import com.sarkarifit.user.entity.Role;
import com.sarkarifit.user.entity.UserEntity;
import com.sarkarifit.user.repository.UserRepository;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;

@AutoConfigureMockMvc
@RecordApplicationEvents
class ProfileIntegrationTest extends AbstractPostgresIntegrationTest {

    private static final String PROFILE = "/api/v1/profile";
    private static final String QUALIFICATIONS = PROFILE + "/qualifications";
    private static final String EXPERIENCES = PROFILE + "/experiences";
    private static final String JOBS = "/api/v1/preferences/jobs";
    private static final String NOTIFICATIONS = "/api/v1/preferences/notifications";
    private static final String COMPLETED = """
            {"level":"TWELFTH","degreeName":"Senior Secondary","status":"COMPLETED",
             "completionDate":"2020-05-01","percentageMarks":87.50}
            """;
    private static final String PURSUING = """
            {"level":"UG","degreeName":"B.Tech","branchOrStream":"Computer Science",
             "status":"PURSUING","expectedCompletionDate":"2030-05-01"}
            """;
    private static final String EXPERIENCE = """
            {"organizationName":"Example Lab","roleTitle":"Engineer","employmentSector":"PRIVATE",
             "startDate":"2021-05-01","currentlyWorking":true}
            """;

    @Autowired
    private MockMvc mvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private UserRepository users;
    @Autowired
    private JwtService jwt;
    @Autowired
    private ProfileService profiles;
    @Autowired
    private ApplicationEvents events;

    @Test
    void profilePatchPreservesFieldsAndReportsCompleteness() throws Exception {
        String auth = bearer(candidate(Role.USER));
        mvc.perform(get(PROFILE)).andExpect(status().isUnauthorized());
        mvc.perform(get(PROFILE).header(HttpHeaders.AUTHORIZATION, auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profileVersion").value(1))
                .andExpect(jsonPath("$.completeness.missingFacts").isArray());

        mvc.perform(patch(PROFILE).header(HttpHeaders.AUTHORIZATION, auth)
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"dateOfBirth":"2000-02-29","nationality":"Indian","category":"GENERAL",
                                 "domicileState":"Uttar Pradesh","gender":"FEMALE","heightCm":165.20}
                                """))
                .andExpect(status().isOk()).andExpect(jsonPath("$.profileVersion").value(2));
        mvc.perform(patch(PROFILE).header(HttpHeaders.AUTHORIZATION, auth)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"pwdBenchmarkPercentage\":40}"))
                .andExpect(status().isUnprocessableEntity());
        create(QUALIFICATIONS, auth, COMPLETED);
        mvc.perform(get(PROFILE).header(HttpHeaders.AUTHORIZATION, auth))
                .andExpect(jsonPath("$.dateOfBirth").value("2000-02-29"))
                .andExpect(jsonPath("$.heightCm").value(165.20))
                .andExpect(jsonPath("$.profileVersion").value(3))
                .andExpect(jsonPath("$.completeness.readyForBasicMatching").value(true));
        assertThat(events.stream(CandidateProfileChangedEvent.class)
                .map(CandidateProfileChangedEvent::profileVersion).toList()).containsExactly(2L, 3L);
    }

    @Test
    void qualificationAndExperienceCrudRejectCrossUserAccess() throws Exception {
        String owner = bearer(candidate(Role.USER));
        String other = bearer(candidate(Role.USER));
        String admin = bearer(candidate(Role.ADMIN));
        String qualification = create(QUALIFICATIONS, owner, COMPLETED);
        create(QUALIFICATIONS, owner, PURSUING);
        String experience = create(EXPERIENCES, owner, EXPERIENCE);

        mvc.perform(get(QUALIFICATIONS).param("size", "1").header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.totalElements").value(2));
        mvc.perform(get(QUALIFICATIONS).header(HttpHeaders.AUTHORIZATION, other))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
        mvc.perform(get(EXPERIENCES).header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1));

        assertOwnedCrud(QUALIFICATIONS, qualification, owner, other, PURSUING);
        assertOwnedCrud(EXPERIENCES, experience, owner, admin,
                EXPERIENCE.replace("Engineer", "Senior Engineer"));
        mvc.perform(get(PROFILE).header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(jsonPath("$.profileVersion").value(8))
                .andExpect(jsonPath("$.qualificationsCount").value(1))
                .andExpect(jsonPath("$.experiencesCount").value(0));
    }

    @Test
    void invalidDatesAndCookieWritesLeaveCandidateDataUnchanged() throws Exception {
        UserEntity user = candidate(Role.USER);
        String auth = bearer(user);
        mvc.perform(post(QUALIFICATIONS).header(HttpHeaders.AUTHORIZATION, auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(COMPLETED.replace("COMPLETED", "PURSUING")))
                .andExpect(status().isUnprocessableEntity());
        mvc.perform(post(EXPERIENCES).header(HttpHeaders.AUTHORIZATION, auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(EXPERIENCE.replace("true", "false,\"endDate\":\"2020-01-01\"")))
                .andExpect(status().isUnprocessableEntity());
        mvc.perform(patch(PROFILE).cookie(new Cookie("sf_access_token", jwt.issueAccessToken(user)))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"nationality\":\"Indian\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(get(PROFILE).header(HttpHeaders.AUTHORIZATION, auth))
                .andExpect(jsonPath("$.profileVersion").value(1))
                .andExpect(jsonPath("$.qualificationsCount").value(0))
                .andExpect(jsonPath("$.experiencesCount").value(0));
    }

    @Test
    void preferencesPersistPerAccountWithEmailOptInDisabledByDefault() throws Exception {
        String owner = bearer(candidate(Role.USER));
        String other = bearer(candidate(Role.USER));
        mvc.perform(get(JOBS).header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(jsonPath("$.technicalFocus").value("ANY"));
        mvc.perform(get(NOTIFICATIONS).header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(jsonPath("$.emailAlertsEnabled").value(false));
        mvc.perform(put(JOBS).header(HttpHeaders.AUTHORIZATION, owner)
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"preferredOrganizations":[" SSC ","SSC"],"preferredCategories":["Engineering"],
                                 "preferredLocations":["Delhi"],"technicalFocus":"TECHNICAL","preferredLanguage":"HI",
                                 "willingToRelocate":false}
                                """))
                .andExpect(status().isOk());
        mvc.perform(put(NOTIFICATIONS).header(HttpHeaders.AUTHORIZATION, owner)
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"inAppEnabled":true,"emailAlertsEnabled":true,"deadlineRemindersEnabled":false,
                                 "amendmentAlertsEnabled":true,"alertFrequency":"WEEKLY_DIGEST"}
                                """))
                .andExpect(status().isOk());

        mvc.perform(get(JOBS).header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(jsonPath("$.preferredOrganizations.length()").value(1))
                .andExpect(jsonPath("$.preferredOrganizations[0]").value("SSC"))
                .andExpect(jsonPath("$.preferredCategories[0]").value("Engineering"))
                .andExpect(jsonPath("$.preferredLocations[0]").value("Delhi"))
                .andExpect(jsonPath("$.preferredLanguage").value("HI"));
        mvc.perform(get(NOTIFICATIONS).header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(jsonPath("$.alertFrequency").value("WEEKLY_DIGEST"))
                .andExpect(jsonPath("$.emailAlertsEnabled").value(true));
        mvc.perform(get(JOBS).header(HttpHeaders.AUTHORIZATION, other))
                .andExpect(jsonPath("$.preferredOrganizations").isEmpty());
        mvc.perform(get(NOTIFICATIONS).header(HttpHeaders.AUTHORIZATION, other))
                .andExpect(jsonPath("$.emailAlertsEnabled").value(false));
        mvc.perform(get(PROFILE).header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(jsonPath("$.profileVersion").value(2));
        assertThat(events.stream(CandidateProfileChangedEvent.class)
                .map(CandidateProfileChangedEvent::changeType).toList()).containsExactly("JOB_PREFERENCES_UPDATED");
    }

    @Test
    void concurrentFirstReadsReturnTheSameProfile() throws Exception {
        UUID userId = candidate(Role.USER).getId();
        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> {
                start.await();
                return profiles.getProfile(userId);
            });
            var second = executor.submit(() -> {
                start.await();
                return profiles.getProfile(userId);
            });
            start.countDown();
            assertThat(first.get(15, TimeUnit.SECONDS).id()).isEqualTo(second.get(15, TimeUnit.SECONDS).id());
        }
    }

    private void assertOwnedCrud(String path, String id, String owner, String other, String update)
            throws Exception {
        String item = path + "/" + id;
        mvc.perform(get(item).header(HttpHeaders.AUTHORIZATION, owner)).andExpect(status().isOk());
        mvc.perform(get(item).header(HttpHeaders.AUTHORIZATION, other)).andExpect(status().isForbidden());
        mvc.perform(put(item).header(HttpHeaders.AUTHORIZATION, other)
                        .contentType(MediaType.APPLICATION_JSON).content(update))
                .andExpect(status().isForbidden());
        mvc.perform(delete(item).header(HttpHeaders.AUTHORIZATION, other)).andExpect(status().isForbidden());
        mvc.perform(put(item).header(HttpHeaders.AUTHORIZATION, owner)
                        .contentType(MediaType.APPLICATION_JSON).content(update))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id));
        mvc.perform(delete(item).header(HttpHeaders.AUTHORIZATION, owner)).andExpect(status().isNoContent());
        mvc.perform(get(item).header(HttpHeaders.AUTHORIZATION, owner)).andExpect(status().isNotFound());
    }

    private String create(String path, String bearer, String body) throws Exception {
        var result = mvc.perform(post(path).header(HttpHeaders.AUTHORIZATION, bearer)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).required("id").asText();
    }

    private UserEntity candidate(Role role) {
        return users.save(UserEntity.create(UUID.randomUUID() + "@example.test",
                "unused-test-password-hash", "Test Candidate", role, true, Instant.now()));
    }

    private String bearer(UserEntity user) {
        return "Bearer " + jwt.issueAccessToken(user);
    }
}
