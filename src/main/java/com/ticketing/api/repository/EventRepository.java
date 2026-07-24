package com.ticketing.api.repository;

import com.ticketing.api.domain.Event;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EventRepository extends JpaRepository<Event, UUID> {

    List<Event> findByOwnerId(UUID ownerId);

    /**
     * Row lock used only when creating a reservation. This is the mechanism that
     * prevents overselling: it serializes "count active seats, then insert" per event.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from Event e where e.id = :id")
    Optional<Event> lockById(@Param("id") UUID id);

    @Query("select e from Event e where e.published = true " +
            "and (:from is null or e.startsAt >= :from) " +
            "and (:to is null or e.endsAt <= :to) " +
            "and (:q is null or lower(e.title) like lower(concat('%', :q, '%')))")
    List<Event> searchPublic(@Param("from") Instant from, @Param("to") Instant to, @Param("q") String q);
}
