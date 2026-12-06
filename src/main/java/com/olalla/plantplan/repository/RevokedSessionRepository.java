package com.olalla.plantplan.repository;

import com.olalla.plantplan.entity.RevokedSession;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;

public interface RevokedSessionRepository extends JpaRepository<RevokedSession, String> {
    @Modifying
    @Query("delete from RevokedSession revoked where revoked.expiresAt < :time")
    void deleteExpired(@Param("time") Instant time);
}
