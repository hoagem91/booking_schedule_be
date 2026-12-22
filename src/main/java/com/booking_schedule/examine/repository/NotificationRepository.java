package com.booking_schedule.examine.repository;

import com.booking_schedule.examine.entity.Notification;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface NotificationRepository extends JpaRepository<Notification, Long> {
    List<Notification> findByUserIdOrderByCreatedAtDesc(Long userId);
    List<Notification> findByUserIdAndIsReadFalse(Long userId);
    Page<Notification> findByUserId(Long userId, Pageable pageable);
    Optional<Notification> findByIdAndUserId(Long id, Long userId);

    @Query("""
            select n from Notification n
            where n.user.id = :userId and (n.isRead = false or n.isRead is null)
            """)
    Page<Notification> findUnreadByUserId(@Param("userId") Long userId, Pageable pageable);

    @Query("""
            select count(n) from Notification n
            where n.user.id = :userId and (n.isRead = false or n.isRead is null)
            """)
    long countUnreadByUserId(@Param("userId") Long userId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update Notification n set n.isRead = true
            where n.user.id = :userId and (n.isRead = false or n.isRead is null)
            """)
    int markAllReadByUserId(@Param("userId") Long userId);
}