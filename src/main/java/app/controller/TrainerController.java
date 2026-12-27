package app.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import app.api.ClubRequests.Specialty;
import app.api.TrainerBookingResponse;
import app.api.TrainerClientResponse;
import app.api.TrainerRequest;
import app.api.TrainerResponse;
import app.api.TransferBookingsResponse;
import app.service.AdminService;
import app.service.BookingTransferService;
import app.service.TrainerService;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/trainers")
public class TrainerController {
    private final TrainerService trainerService;
    private final AdminService adminService;
    private final BookingTransferService transfers;

    public TrainerController(TrainerService trainerService, AdminService adminService,
            BookingTransferService transfers) {
        this.transfers = transfers;
        this.adminService = adminService;
        this.trainerService = trainerService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TrainerResponse create(@Valid @RequestBody TrainerRequest request) {
        return TrainerResponse.from(trainerService.createTrainer(request.toDomain()));
    }

    @GetMapping
    public List<TrainerResponse> getAll(
            @RequestParam(required = false) String specialty) {
        return trainerService.getTrainers(specialty).stream()
                .map(TrainerResponse::from)
                .toList();
    }

    @GetMapping("/{id}")
    public TrainerResponse getById(@PathVariable String id) {
        return TrainerResponse.from(trainerService.getTrainer(id));
    }

    @PutMapping("/{id}")
    public TrainerResponse update(
            @PathVariable String id,
            @Valid @RequestBody TrainerRequest request) {
        return TrainerResponse.from(trainerService.updateTrainer(
                id, request.toDomain(), request.active(), request.version()));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String id) {
        adminService.deleteTrainer(id);
    }

    @PostMapping("/{id}/transfer-bookings")
    public TransferBookingsResponse transferBookings(
            @PathVariable String id,
            @RequestParam String toTrainerId) {
        return TransferBookingsResponse.from(transfers.transferBookings(id, toTrainerId));
    }

    @GetMapping("/me")
    public TrainerResponse me() {
        return TrainerResponse.from(trainerService.me());
    }

    @GetMapping("/me/clients")
    public List<TrainerClientResponse> clients() {
        return trainerService.myClients();
    }

    @GetMapping("/me/bookings")
    public List<TrainerBookingResponse> bookings() {
        return trainerService.me().bookings().stream().map(TrainerBookingResponse::from).toList();
    }

    @PatchMapping("/me")
    public TrainerResponse updateSpecialty(@Valid @RequestBody Specialty request) {
        return TrainerResponse.from(trainerService.specialty(request.specialty(), request.version()));
    }
}
