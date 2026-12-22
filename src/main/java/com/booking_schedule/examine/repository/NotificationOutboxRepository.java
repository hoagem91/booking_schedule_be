package com.booking_schedule.examine.repository;

import com.booking_schedule.examine.entity.NotificationOutbox;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface NotificationOutboxRepository extends JpaRepository<NotificationOutbox, String> {
    List<NotificationOutbox> findByPublishedAtIsNullOrderByCreatedAtAsc(Pageable pageable);

    @Modifying
    @Transactional
    @Query("update NotificationOutbox e set e.publishedAt = :publishedAt, e.lastError = null where e.eventId = :eventId and e.publishedAt is null")
    int markPublished(@Param("eventId") String eventId, @Param("publishedAt") LocalDateTime publishedAt);

    @Modifying
    @Transactional
    @Query("update NotificationOutbox e set e.attempts = e.attempts + 1, e.lastError = :error where e.eventId = :eventId and e.publishedAt is null")
    int markAttemptFailed(@Param("eventId") String eventId, @Param("error") String error);
}
