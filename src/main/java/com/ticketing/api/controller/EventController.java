package com.ticketing.api.controller;

import com.ticketing.api.dto.EventCreateRequest;
import com.ticketing.api.dto.EventResponse;
import com.ticketing.api.dto.EventUpdateRequest;
import com.ticketing.api.security.UserPrincipal;
import com.ticketing.api.service.EventService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/events")
public class EventController {

    private final EventService eventService;

    public EventController(EventService eventService) {
        this.eventService = eventService;
    }

    @PostMapping
    public ResponseEntity<EventResponse> create(@Valid @RequestBody EventCreateRequest request, Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED).body(eventService.create(request, actor(auth)));
    }

    @PutMapping("/{id}")
    public ResponseEntity<EventResponse> update(@PathVariable UUID id, @Valid @RequestBody EventUpdateRequest request, Authentication auth) {
        return ResponseEntity.ok(eventService.update(id, request, actor(auth), auth));
    }

    @PostMapping("/{id}/publish")
    public ResponseEntity<EventResponse> publish(@PathVariable UUID id, Authentication auth) {
        return ResponseEntity.ok(eventService.publish(id, actor(auth), auth));
    }

    @GetMapping
    public ResponseEntity<List<EventResponse>> list(@RequestParam(required = false) UUID ownerId, Authentication auth) {
        return ResponseEntity.ok(eventService.listByOwner(ownerId, actor(auth), auth));
    }

    private UserPrincipal actor(Authentication auth) {
        return (UserPrincipal) auth.getPrincipal();
    }
}
