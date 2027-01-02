package app.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import app.api.AuditEvent;
import app.api.ClientResponse;
import app.api.ClubRequests.Assignment;
import app.api.ClubRequests.Status;
import app.api.UserResponse;
import app.service.AdminService;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/admin")
public class AdminController {
    private final AdminService admin;

    public AdminController(AdminService admin) {
        this.admin = admin;
    }

    @GetMapping("/users")
    public List<UserResponse> users() {
        return admin.users();
    }

    @GetMapping("/users/{id}")
    public UserResponse user(@PathVariable UUID id) {
        return admin.user(id);
    }

    @PatchMapping("/users/{id}/status")
    public UserResponse status(@PathVariable UUID id, @Valid @RequestBody Status request) {
        return admin.status(id, request.enabled());
    }

    @PutMapping("/trainers/{id}/user")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void appoint(@PathVariable String id, @Valid @RequestBody Assignment request) {
        admin.appoint(id, request.userId());
    }

    @DeleteMapping("/trainers/{id}/user")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void detach(@PathVariable String id) {
        admin.detach(id);
    }

    @PutMapping("/clients/{id}/owner")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void assign(@PathVariable String id, @Valid @RequestBody Assignment request) {
        admin.assignOwner(id, request.userId());
    }

    @GetMapping("/clients/unassigned")
    public List<ClientResponse> unassigned() {
        return admin.unassigned().stream().map(ClientResponse::from).toList();
    }

    @GetMapping("/audit")
    public List<AuditEvent> audit() {
        return admin.audit();
    }
}
