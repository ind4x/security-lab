package com.mundiapolis.taches;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mundiapolis.taches.security.RateLimitFilter;
import com.mundiapolis.taches.util.JwtUtil;
import com.mundiapolis.taches.util.PasswordUtil;

import io.jsonwebtoken.Claims;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource("classpath:application-test.properties")
class SecurityAndNonRegressionTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JwtUtil jwtUtil;

    @Autowired
    private RateLimitFilter rateLimitFilter;

    @BeforeEach
    void resetRateLimit() {
        rateLimitFilter.reset();
    }

    private String loginAndGetToken(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.user.password").doesNotExist())
                .andReturn();

        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString());
        return root.get("token").asText();
    }

    @Test
    void bcryptUsesUniqueSaltAndRejectsLegacyMd5() {
        String h1 = PasswordUtil.hash("MotDePasse2026!");
        String h2 = PasswordUtil.hash("MotDePasse2026!");
        assertThat(h1).isNotEqualTo(h2);
        assertThat(PasswordUtil.isBcryptHash(h1)).isTrue();
        assertThat(PasswordUtil.check("MotDePasse2026!", h1)).isTrue();
        // Rejet strict d'un ancien hash MD5 (32 hex)
        assertThat(PasswordUtil.check("alice123", "7abdccbea8473767e91378e37850d296")).isFalse();
    }

    @Test
    void jwtContainsExpirationClaim() throws Exception {
        String token = loginAndGetToken("alice", "Alice2026!");
        Claims claims = jwtUtil.parseClaims(token);
        assertThat(claims.getSubject()).isEqualTo("alice");
        assertThat(claims.getExpiration()).isNotNull();
        assertThat(claims.getExpiration().getTime()).isGreaterThan(claims.getIssuedAt().getTime());
    }

    @Test
    void unauthenticatedAccessAndH2ConsoleAreBlocked() throws Exception {
        mockMvc.perform(get("/api/tasks")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/users/1")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/admin/users").header("X-Role", "ADMIN")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/h2-console")).andExpect(status().isUnauthorized());
    }

    @Test
    void adminEndpointIgnoresXRoleHeaderAndRequiresAdminJwt() throws Exception {
        String aliceToken = loginAndGetToken("alice", "Alice2026!");
        mockMvc.perform(get("/api/admin/users")
                .header("Authorization", "Bearer " + aliceToken)
                .header("X-Role", "ADMIN"))
                .andExpect(status().isForbidden());

        String adminToken = loginAndGetToken("admin", "Admin2026!");
        mockMvc.perform(get("/api/admin/users")
                .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].password").doesNotExist())
                .andExpect(header().string("X-Content-Type-Options", "nosniff"));
    }

    @Test
    void idorOnTasksAndProfilesIsBlocked() throws Exception {
        String aliceToken = loginAndGetToken("alice", "Alice2026!");
        String bobToken = loginAndGetToken("bob", "Bob2026!");

        // Bob cree une tache
        MvcResult created = mockMvc.perform(post("/api/tasks")
                .header("Authorization", "Bearer " + bobToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"Tache privee Bob\",\"description\":\"Confidentiel\"}"))
                .andExpect(status().isOk())
                .andReturn();
        long bobTaskId = objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asLong();

        // Alice ne peut ni lire ni supprimer la tache de Bob
        mockMvc.perform(get("/api/tasks/" + bobTaskId)
                .header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/tasks/" + bobTaskId)
                .header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isForbidden());

        // Alice ne peut pas consulter le profil de Bob (id=2)
        mockMvc.perform(get("/api/users/2")
                .header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void searchIsParameterizedAndCommentsEscapeHtml() throws Exception {
        String aliceToken = loginAndGetToken("alice", "Alice2026!");

        // Recherche avec apostrophe traitee comme texte litteral (aucune erreur SQL)
        mockMvc.perform(get("/api/tasks/search")
                .param("title", "' OR '1'='1")
                .header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());

        // Echappement HTML sur les commentaires
        mockMvc.perform(post("/api/tasks/1/comments")
                .header("Authorization", "Bearer " + aliceToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"content\":\"<b>Test</b>\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").value("&lt;b&gt;Test&lt;/b&gt;"));
    }

    @Test
    void nominalFlowAndRgpdErasureWorkEndToEnd() throws Exception {
        // 1. Inscription
        mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"youssef_test\",\"password\":\"Securite2026!\",\"email\":\"youssef@mundiapolis.ma\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.password").doesNotExist());

        // 2. Connexion
        String token = loginAndGetToken("youssef_test", "Securite2026!");

        // 3. Creation de tache
        MvcResult taskRes = mockMvc.perform(post("/api/tasks")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"Rendu Jalon 3\",\"description\":\"Verifier non-regression\"}"))
                .andExpect(status().isOk())
                .andReturn();
        long taskId = objectMapper.readTree(taskRes.getResponse().getContentAsString()).get("id").asLong();

        // 4. Ajout de commentaire
        mockMvc.perform(post("/api/tasks/" + taskId + "/comments")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"content\":\"Tests OK\"}"))
                .andExpect(status().isOk());

        // 5. Droit a l'effacement RGPD (DELETE /api/users/me)
        mockMvc.perform(delete("/api/users/me")
                .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());

        // 6. Le jeton du compte supprime n'est plus accepte
        mockMvc.perform(get("/api/tasks")
                .header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());

        // 7. Reinscription avec le meme username : l'ancien jeton reste rejete (userId different)
        mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"youssef_test\",\"password\":\"NouveauMdp2026!\",\"email\":\"youssef2@mundiapolis.ma\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/tasks")
                .header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());

        // Nettoyage du compte recree
        String newToken = loginAndGetToken("youssef_test", "NouveauMdp2026!");
        mockMvc.perform(delete("/api/users/me")
                .header("Authorization", "Bearer " + newToken))
                .andExpect(status().isOk());
    }

    @Test
    void searchWithApostropheFindsEscapedTask() throws Exception {
        String aliceToken = loginAndGetToken("alice", "Alice2026!");

        mockMvc.perform(post("/api/tasks")
                .header("Authorization", "Bearer " + aliceToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"Reviser l'examen final\",\"description\":\"Chapitres 1 a 5\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/tasks/search")
                .param("title", "l'examen")
                .header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].title").value("Reviser l&#39;examen final"));
    }

    @Test
    void registerRejectsInvalidUsernameAndMalformedJsonReturns400() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"<script>alert(1)</script>\",\"password\":\"Securite2026!\",\"email\":\"x@mundiapolis.ma\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{json_malforme"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").isNotEmpty());
    }

    @Test
    void lastAdminCannotDeleteOwnAccount() throws Exception {
        String adminToken = loginAndGetToken("admin", "Admin2026!");

        mockMvc.perform(delete("/api/users/me")
                .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("impossible de supprimer le dernier compte administrateur"));
    }
}
