package com.ticketing.api.service;

import com.ticketing.api.domain.Event;
import com.ticketing.api.domain.Reservation;
import com.ticketing.api.domain.ReservationStatus;
import com.ticketing.api.domain.Role;
import com.ticketing.api.dto.ReservationCreateRequest;
import com.ticketing.api.dto.ReservationResponse;
import com.ticketing.api.exception.ApiException;
import com.ticketing.api.repository.EventRepository;
import com.ticketing.api.repository.ReservationRepository;
import com.ticketing.api.security.UserPrincipal;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class ReservationService {

    private final EventRepository eventRepository;
    private final ReservationRepository reservationRepository;
    private final AuditService auditService;

    public ReservationService(EventRepository eventRepository, ReservationRepository reservationRepository, AuditService auditService) {
        this.eventRepository = eventRepository;
        this.reservationRepository = reservationRepository;
        this.auditService = auditService;
    }

    /**
     * The event row is locked for the life of this transaction (EventRepository.lockById),
     * so "count active seats, then insert" is atomic per event - this is what makes
     * overselling impossible under concurrent requests. Idempotency is handled by the
     * caller (ReservationController) before this method runs.
     */
    @Transactional
    public ReservationResponse create(UUID eventId, ReservationCreateRequest request, UserPrincipal actor) {
        Event event = eventRepository.lockById(eventId).orElseThrow(() -> ApiException.notFound("Event", eventId));

        if (!event.isPublished()) {
            throw ApiException.badRequest("Cannot reserve seats for an unpublished event");
        }

        int activeSeats = reservationRepository.sumActiveSeats(eventId);
        if (activeSeats + request.seats() > event.getCapacity()) {
            throw ApiException.conflict("Not enough seats available: requested " + request.seats()
                    + ", available " + (event.getCapacity() - activeSeats));
        }

        Reservation reservation = new Reservation(eventId, actor.userId(), request.seats());
        reservationRepository.save(reservation);
        auditService.record(actor.userId(), "RESERVATION_CREATED", "Reservation", reservation.getId().toString());
        return toResponse(reservation);
    }

    @Transactional
    public ReservationResponse confirm(UUID reservationId, UserPrincipal actor, Authentication auth) {
        Reservation reservation = ownedReservation(reservationId, actor, auth);
        if (reservation.getStatus() != ReservationStatus.PENDING) {
            throw ApiException.conflict("Only PENDING reservations can be confirmed (current: " + reservation.getStatus() + ")");
        }
        reservation.setStatus(ReservationStatus.CONFIRMED);
        reservationRepository.save(reservation);
        auditService.record(actor.userId(), "RESERVATION_CONFIRMED", "Reservation", reservation.getId().toString());
        return toResponse(reservation);
    }

    @Transactional
    public ReservationResponse cancel(UUID reservationId, UserPrincipal actor, Authentication auth) {
        Reservation reservation = ownedReservation(reservationId, actor, auth);
        if (reservation.getStatus() == ReservationStatus.CANCELLED) {
            throw ApiException.conflict("Reservation is already cancelled");
        }
        reservation.setStatus(ReservationStatus.CANCELLED);
        reservationRepository.save(reservation);
        auditService.record(actor.userId(), "RESERVATION_CANCELLED", "Reservation", reservation.getId().toString());
        return toResponse(reservation);
    }

    private Reservation ownedReservation(UUID reservationId, UserPrincipal actor, Authentication auth) {
        Reservation reservation = reservationRepository.findById(reservationId)
                .orElseThrow(() -> ApiException.notFound("Reservation", reservationId));
        boolean isAdmin = auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_" + Role.ADMIN.name()));
        if (!isAdmin && !reservation.getUserId().equals(actor.userId())) {
            throw ApiException.forbidden("You do not own this reservation");
        }
        return reservation;
    }

    private ReservationResponse toResponse(Reservation r) {
        return new ReservationResponse(r.getId(), r.getEventId(), r.getUserId(), r.getStatus(), r.getSeats(), r.getCreatedAt());
    }
}
