package app.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import app.api.BookingResponse;
import app.api.BookingUpdateRequest;
import app.api.ClubRequests.Comment;
import app.api.CommentResponse;
import app.service.BookingService;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/bookings")
public class BookingController {
    private final BookingService bookingService;

    public BookingController(BookingService bookingService) {
        this.bookingService = bookingService;
    }

    @GetMapping("/{id}")
    public BookingResponse getById(@PathVariable String id) {
        return BookingResponse.from(bookingService.getBooking(id));
    }

    @PutMapping("/{id}")
    public BookingResponse update(
            @PathVariable String id,
            @Valid @RequestBody BookingUpdateRequest request) {
        return BookingResponse.from(bookingService.updateBooking(
                id, request.trainerId(), request.notes(), request.version()));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String id) {
        bookingService.deleteBooking(id);
    }

    @PostMapping("/{id}/comments")
    @ResponseStatus(HttpStatus.CREATED)
    public CommentResponse comment(@PathVariable String id, @Valid @RequestBody Comment request) {
        return bookingService.addComment(id, request.body());
    }

    @GetMapping("/{id}/comments")
    public List<CommentResponse> comments(@PathVariable String id) {
        return bookingService.comments(id);
    }
}
