package com.olalla.plantplan.repository;

import com.olalla.plantplan.entity.Crop;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface CropRepository extends JpaRepository<Crop, Long> {

    List<Crop> findByGardenId(Long gardenId);

    List<Crop> findByCropSheetId(Long cropSheetId);

    List<Crop> findByCropSheetIdAndGardenId(Long cropSheetId, Long gardenId);

    List<Crop> findByGardenUserId(Long userId);

    Optional<Crop> findFirstByCropSheetIdAndGardenIdAndTransplantDateAndEndDateIsNullOrderById(
            Long cropSheetId, Long gardenId, LocalDate transplantDate);
}


