package com.olalla.plantplan.repository;

import com.olalla.plantplan.entity.ReminderStatus;
import com.olalla.plantplan.entity.Reminder;
import com.olalla.plantplan.entity.ReminderType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ReminderRepository extends JpaRepository<Reminder, Long> {

    @Query("""
            select r from Reminder r where r.user.id = :userId and r.status in :visible
              and (( (r.expiresOn is null or r.status <> :pending) and r.scheduledDate between :from and :to)
                or (r.status = :pending and r.scheduledDate <= :today and r.expiresOn > :today
                    and r.scheduledDate <= :to and r.expiresOn > :from)
                or (r.status = :pending and r.rainDeferredOn = :today and r.rainDeferredOn between :from and :to))
            order by r.scheduledDate, r.id
            """)
    List<Reminder> findVisibleByUserAndRange(
            @Param("userId") Long userId,
            @Param("visible") Collection<ReminderStatus> visible,
            @Param("pending") ReminderStatus pending,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to,
            @Param("today") LocalDate today
    );

    Slice<Reminder> findByUserIdAndStatusOrderByCompletedAtDescIdDesc(
            Long userId, ReminderStatus status, Pageable pageable
    );

    List<Reminder> findByCropSheetIdAndGardenIdAndTypeAndStatusOrderByScheduledDateAscIdAsc(
            Long cropSheetId, Long gardenId, ReminderType type, ReminderStatus status
    );

    Optional<Reminder> findFirstByCropSheetIdAndGardenIdAndTypeAndStatusOrderByCompletedAtDescIdDesc(
            Long cropSheetId, Long gardenId, ReminderType type, ReminderStatus status
    );

    @Modifying(clearAutomatically = true)
    @Query("""
            update Reminder r set r.rainDeferredOn = :day, r.scheduledDate = :tomorrow
            where r.id = :id and r.user.id = :userId and r.garden.id = :gardenId
              and r.scheduledDate = :expectedDate and r.status = :status and r.type = :type
            """)
    void deferWateringIfCurrent(
            @Param("id") Long id,
            @Param("userId") Long userId,
            @Param("gardenId") Long gardenId,
            @Param("expectedDate") LocalDate expectedDate,
            @Param("day") LocalDate day,
            @Param("tomorrow") LocalDate tomorrow,
            @Param("status") ReminderStatus status,
            @Param("type") ReminderType type
    );

    List<Reminder> findBySeedId(Long seedId);

    List<Reminder> findBySeedlingId(Long seedlingId);

    List<Reminder> findByCropId(Long cropId);

    @Modifying
    @Query("delete from Reminder r where r.user.id = :userId")
    void deleteForAccount(@Param("userId") Long userId);

    @Modifying
    @Query("""
            delete from Reminder r
            where r.garden.id = :gardenId
               or r.crop.id in (select c.id from Crop c where c.garden.id = :gardenId)
            """)
    void deleteForGarden(@Param("gardenId") Long gardenId);

    @Modifying
    @Query("""
            delete from Reminder r
            where r.cropSheet.id = :sheetId
               or r.seed.id in (select s.id from Seed s where s.cropSheet.id = :sheetId)
               or r.seedling.id in (select s.id from Seedling s where s.cropSheet.id = :sheetId)
               or r.crop.id in (select c.id from Crop c where c.cropSheet.id = :sheetId)
            """)
    void deleteForCropSheet(@Param("sheetId") Long sheetId);
}
