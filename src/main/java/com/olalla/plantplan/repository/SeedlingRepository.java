package com.olalla.plantplan.repository;

import com.olalla.plantplan.entity.Seedling;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface SeedlingRepository extends JpaRepository<Seedling, Long> {

    List<Seedling> findByCropSheetId(Long cropSheetId);

    List<Seedling> findByCropSheetUserId(Long userId);

    Optional<Seedling> findFirstByCropSheetIdAndSowingDateOrderById(Long cropSheetId, LocalDate sowingDate);

    Optional<Seedling> findFirstByCropSheetIdAndRegistrationDateAndSowingDateIsNullOrderById(
            Long cropSheetId, LocalDate registrationDate);
}


