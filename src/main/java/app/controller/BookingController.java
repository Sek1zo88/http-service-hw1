package app.controller;

import app.api.BookingResponse;
import app.api.BookingUpdateRequest;
import app.service.GymService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/bookings")
public class BookingController {
    private final GymService gymService;

    public BookingController(GymService gymService) {
        this.gymService = gymService;
    }

    @GetMapping("/{id}")
    public BookingResponse getById(@PathVariable String id) {
        return BookingResponse.from(gymService.getBooking(id));
    }

    @PutMapping("/{id}")
    public BookingResponse update(
            @PathVariable String id,
            @Valid @RequestBody BookingUpdateRequest request) {
        return BookingResponse.from(gymService.updateBooking(
                id, request.trainerId(), request.notes(), request.version()));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String id) {
        gymService.deleteBooking(id);
    }
}