package com.ticketing.api.repository;

import com.ticketing.api.domain.Reservation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.UUID;

public interface ReservationRepository extends JpaRepository<Reservation, UUID> {

    @Query("select coalesce(sum(r.seats), 0) from Reservation r where r.eventId = :eventId and r.status <> 'CANCELLED'")
    int sumActiveSeats(@Param("eventId") UUID eventId);
}
