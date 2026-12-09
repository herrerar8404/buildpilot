package com.acdiorr.buildpilot.access;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(properties = {
    "buildpilot.collaboration.enabled=true",
    "buildpilot.collaboration.owner=bp024-owner",
    "buildpilot.collaboration.owner-password=owner-test-credential"
})
@AutoConfigureMockMvc
class CollaborationIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired JsonMapper json;

    record Client(MockHttpSession session, String csrf) {}

    @Test
    void protectsProjectsAndDocumentsAndAppliesRoleChangesToAnExistingSession() throws Exception {
        String user = "bp024-" + java.util.UUID.randomUUID();
        mvc.perform(get("/api/v1/projects")).andExpect(status().isUnauthorized());
        Client owner = login("bp024-owner", "owner-test-credential");
        Client collaborator;
        long assigned = project(owner, "Assigned");
        long privateProject = project(owner, "Private");
        try {
            mvc.perform(post("/api/v1/collaborators").session(owner.session()).contentType(MediaType.APPLICATION_JSON)
                .content(credentials(user, "collaborator-test-password"))).andExpect(status().isForbidden());
            mvc.perform(post("/api/v1/collaborators").session(owner.session()).header("X-CSRF-TOKEN", owner.csrf())
                .contentType(MediaType.APPLICATION_JSON).content(credentials(user, "collaborator-test-password")))
                .andExpect(status().isNoContent());

            long secretRoom = room(owner, privateProject);
            collaborator = login(user, "collaborator-test-password");

            assign(owner, assigned, user, "CONSULTA");
            mvc.perform(get("/api/v1/projects").session(collaborator.session()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(assigned));
            mvc.perform(get("/api/v1/projects/{id}/floor-plan", assigned).session(collaborator.session())).andExpect(status().isOk());
            mvc.perform(get("/api/v1/projects/{id}/quotation/pdf", privateProject).session(collaborator.session())).andExpect(status().isNotFound());
            mvc.perform(get("/api/v1/rooms/{id}", secretRoom).session(collaborator.session())).andExpect(status().isNotFound());
            mvc.perform(post("/api/v1/projects/{id}/rooms", assigned).session(collaborator.session())
                .header("X-CSRF-TOKEN", collaborator.csrf()).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());

            assign(owner, assigned, user, "EDITOR");
            long selectedRoom = room(collaborator, assigned);
            putRoom(collaborator, selectedRoom, 0).andExpect(status().isOk()).andExpect(jsonPath("$.editRevision").value(1));
            putRoom(collaborator, selectedRoom, 0).andExpect(status().isConflict());
            mvc.perform(post("/api/v1/projects/{id}/quotation-versions", assigned).session(collaborator.session())
                .header("X-CSRF-TOKEN", collaborator.csrf()).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());

            mvc.perform(delete("/api/v1/projects/{id}/collaborators/{user}", assigned, user).session(owner.session())
                .header("X-CSRF-TOKEN", owner.csrf())).andExpect(status().isNoContent());
            mvc.perform(get("/api/v1/rooms/{id}", selectedRoom).session(collaborator.session())).andExpect(status().isNotFound());
            mvc.perform(get("/api/v1/projects/{id}/collaboration-audit", assigned).session(owner.session()))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].action").value("REVOKE_ACCESS"))
                .andExpect(jsonPath("$[1].actor").value(user)).andExpect(jsonPath("$[1].action").value("PUT"));
        } finally {
            for (long project : new long[]{assigned, privateProject}) {
                mvc.perform(delete("/api/v1/projects/{id}", project).session(owner.session()).header("X-CSRF-TOKEN", owner.csrf()))
                    .andExpect(status().isNoContent());
            }
        }
    }

    private org.springframework.test.web.servlet.ResultActions putRoom(Client client, long id, long expected) throws Exception {
        return mvc.perform(put("/api/v1/rooms/{id}", id).session(client.session()).header("X-CSRF-TOKEN", client.csrf())
            .contentType(MediaType.APPLICATION_JSON).content("""
                {"name":"Updated","height":3,"width":2,"length":2,"expectedRevision":%d}
                """.formatted(expected)));
    }

    private long room(Client client, long project) throws Exception {
        var result = mvc.perform(post("/api/v1/projects/{id}/rooms", project).session(client.session())
            .header("X-CSRF-TOKEN", client.csrf()).contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"name":"Room","height":3,"width":2,"length":2,"positionX":1,"positionY":1}
                """)).andExpect(status().isCreated()).andReturn();
        return json.readTree(result.getResponse().getContentAsString()).path("id").asLong();
    }

    private void assign(Client owner, long project, String user, String role) throws Exception {
        mvc.perform(put("/api/v1/projects/{id}/collaborators/{user}", project, user).session(owner.session())
            .header("X-CSRF-TOKEN", owner.csrf()).contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsString(new CollaborationController.RoleAssignment(Collaboration.Role.valueOf(role)))))
            .andExpect(status().isNoContent());
    }

    private long project(Client client, String name) throws Exception {
        var result = mvc.perform(post("/api/v1/projects").session(client.session()).header("X-CSRF-TOKEN", client.csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsString(java.util.Map.of("projectName", name, "clientName", "BP-024 test",
                "status", "PENDING", "landWidth", 20, "landLength", 20))))
            .andExpect(status().isCreated()).andReturn();
        return json.readTree(result.getResponse().getContentAsString()).path("id").asLong();
    }

    private Client login(String username, String password) throws Exception {
        var initial = mvc.perform(get("/api/v1/session")).andExpect(status().isOk()).andReturn();
        String csrf = json.readTree(initial.getResponse().getContentAsString()).path("csrf").asText();
        var login = mvc.perform(post("/api/v1/session/login").session((MockHttpSession) initial.getRequest().getSession(false))
            .header("X-CSRF-TOKEN", csrf).contentType(MediaType.APPLICATION_JSON).content(credentials(username, password)))
            .andExpect(status().isNoContent()).andReturn();
        var session = (MockHttpSession) login.getRequest().getSession(false);
        assertThat(session).isNotNull();
        var loggedIn = mvc.perform(get("/api/v1/session").session(session)).andExpect(status().isOk())
            .andExpect(jsonPath("$.username").value(username)).andReturn();
        return new Client(session, json.readTree(loggedIn.getResponse().getContentAsString()).path("csrf").asText());
    }

    private String credentials(String username, String password) {
        return json.writeValueAsString(new SessionController.Credentials(username, password));
    }
}
