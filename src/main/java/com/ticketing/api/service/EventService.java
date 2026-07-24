package com.ticketing.api.service;

import com.ticketing.api.domain.Event;
import com.ticketing.api.domain.Role;
import com.ticketing.api.dto.EventCreateRequest;
import com.ticketing.api.dto.EventResponse;
import com.ticketing.api.dto.EventUpdateRequest;
import com.ticketing.api.exception.ApiException;
import com.ticketing.api.repository.EventRepository;
import com.ticketing.api.repository.ReservationRepository;
import com.ticketing.api.security.UserPrincipal;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class EventService {

    private final EventRepository eventRepository;
    private final ReservationRepository reservationRepository;
    private final AuditService auditService;

    public EventService(EventRepository eventRepository, ReservationRepository reservationRepository, AuditService auditService) {
        this.eventRepository = eventRepository;
        this.reservationRepository = reservationRepository;
        this.auditService = auditService;
    }

    @Transactional
    public EventResponse create(EventCreateRequest request, UserPrincipal actor) {
        requireValidWindow(request.startsAt(), request.endsAt());
        Event event = new Event(actor.userId(), request.title(), request.venue(), request.startsAt(), request.endsAt(), request.capacity());
        eventRepository.save(event);
        auditService.record(actor.userId(), "EVENT_CREATED", "Event", event.getId().toString());
        return toResponse(event, 0);
    }

    @Transactional
    public EventResponse update(UUID eventId, EventUpdateRequest request, UserPrincipal actor, Authentication auth) {
        Event event = eventRepository.findById(eventId).orElseThrow(() -> ApiException.notFound("Event", eventId));
        requireOwnerOrAdmin(event, actor, auth);
        requireValidWindow(request.startsAt(), request.endsAt());

        int activeSeats = reservationRepository.sumActiveSeats(eventId);
        if (request.capacity() < activeSeats) {
            throw ApiException.badRequest("capacity cannot be reduced below already-reserved seats (" + activeSeats + ")");
        }

        event.setTitle(request.title());
        event.setVenue(request.venue());
        event.setStartsAt(request.startsAt());
        event.setEndsAt(request.endsAt());
        event.setCapacity(request.capacity());
        eventRepository.save(event); // @Version guards against a lost update if two PUTs race

        auditService.record(actor.userId(), "EVENT_UPDATED", "Event", event.getId().toString());
        return toResponse(event, activeSeats);
    }

    @Transactional
    public EventResponse publish(UUID eventId, UserPrincipal actor, Authentication auth) {
        Event event = eventRepository.findById(eventId).orElseThrow(() -> ApiException.notFound("Event", eventId));
        requireOwnerOrAdmin(event, actor, auth);

        event.setPublished(true);
        eventRepository.save(event);
        auditService.record(actor.userId(), "EVENT_PUBLISHED", "Event", event.getId().toString());
        return toResponse(event, reservationRepository.sumActiveSeats(eventId));
    }

    @Transactional(readOnly = true)
    public List<EventResponse> listByOwner(UUID ownerId, UserPrincipal actor, Authentication auth) {
        boolean isAdmin = hasRole(auth, Role.ADMIN);
        if (!isAdmin && (ownerId == null || !ownerId.equals(actor.userId()))) {
            throw ApiException.forbidden("Organizers may only list their own events");
        }
        List<Event> events = ownerId != null ? eventRepository.findByOwnerId(ownerId) : eventRepository.findAll();
        return events.stream().map(e -> toResponse(e, reservationRepository.sumActiveSeats(e.getId()))).toList();
    }

    @Transactional(readOnly = true)
    public List<EventResponse> searchPublic(Instant from, Instant to, String q) {
        return eventRepository.searchPublic(from, to, q).stream()
                .map(e -> toResponse(e, reservationRepository.sumActiveSeats(e.getId()))).toList();
    }

    private void requireValidWindow(Instant startsAt, Instant endsAt) {
        if (!endsAt.isAfter(startsAt)) {
            throw ApiException.badRequest("endsAt must be after startsAt");
        }
    }

    private void requireOwnerOrAdmin(Event event, UserPrincipal actor, Authentication auth) {
        if (!hasRole(auth, Role.ADMIN) && !event.getOwnerId().equals(actor.userId())) {
            throw ApiException.forbidden("You do not own this event");
        }
    }

    private boolean hasRole(Authentication auth, Role role) {
        return auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_" + role.name()));
    }

    private EventResponse toResponse(Event event, int reservedSeats) {
        return new EventResponse(event.getId(), event.getOwnerId(), event.getTitle(), event.getVenue(),
                event.getStartsAt(), event.getEndsAt(), event.getCapacity(), event.getCapacity() - reservedSeats, event.isPublished());
    }
}
