package com.olalla.plantplan.service;

import com.olalla.plantplan.dto.CompletedRemindersResponse;
import com.olalla.plantplan.dto.ReminderResponse;
import com.olalla.plantplan.dto.ReminderResponse.WateringWeather;
import com.olalla.plantplan.entity.Crop;
import com.olalla.plantplan.entity.CropSheet;
import com.olalla.plantplan.entity.Garden;
import com.olalla.plantplan.entity.Reminder;
import com.olalla.plantplan.entity.ReminderType;
import com.olalla.plantplan.entity.Seed;
import com.olalla.plantplan.entity.Seedling;
import com.olalla.plantplan.exception.ForbiddenException;
import com.olalla.plantplan.exception.ResourceNotFoundException;
import com.olalla.plantplan.repository.CropRepository;
import com.olalla.plantplan.repository.ReminderRepository;
import com.olalla.plantplan.repository.SeedRepository;
import com.olalla.plantplan.repository.SeedlingRepository;
import com.olalla.plantplan.repository.UserRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Month;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static com.olalla.plantplan.entity.ReminderStatus.CANCELLED;
import static com.olalla.plantplan.entity.ReminderStatus.COMPLETED;
import static com.olalla.plantplan.entity.ReminderStatus.PENDING;

@Service
public class ReminderService {

    private static final ZoneId CALENDAR_ZONE = ZoneId.of("Europe/Madrid");
    private static final int MAX_RANGE_DAYS = 366;
    private static final int HISTORY_PAGE_SIZE = 20;

    private final ReminderRepository reminderRepository;
    private final SeedRepository seedRepository;
    private final SeedlingRepository seedlingRepository;
    private final CropRepository cropRepository;
    private final UserRepository userRepository;

    public ReminderService(
            ReminderRepository reminderRepository,
            SeedRepository seedRepository,
            SeedlingRepository seedlingRepository,
            CropRepository cropRepository,
            UserRepository userRepository
    ) {
        this.reminderRepository = reminderRepository;
        this.seedRepository = seedRepository;
        this.seedlingRepository = seedlingRepository;
        this.cropRepository = cropRepository;
        this.userRepository = userRepository;
    }

    static LocalDate today() {
        return LocalDate.now(CALENDAR_ZONE);
    }

    @Transactional
    public List<ReminderResponse> findByUserAndRange(Long userId, LocalDate from, LocalDate to) {
        if (from == null || to == null || from.isAfter(to) || ChronoUnit.DAYS.between(from, to) >= MAX_RANGE_DAYS) {
            throw new IllegalArgumentException("El rango de recordatorios debe abarcar entre 1 y 366 días");
        }

        lockUser(userId);
        seedRepository.findByCropSheetUserId(userId).forEach(this::generateForSeed);
        seedlingRepository.findByCropSheetUserId(userId).forEach(this::generateForSeedling);
        generateWateringForCrops(cropRepository.findByGardenUserId(userId));

        return reminderRepository.findVisibleByUserAndRange(userId, List.of(PENDING, COMPLETED), PENDING,
                        from, to, today()).stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public ReminderResponse findById(Long userId, Long id) {
        return toResponse(findOwnedEntity(userId, id));
    }

    @Transactional(readOnly = true)
    public CompletedRemindersResponse findCompleted(Long userId, int page) {
        if (page < 0 || page > Integer.MAX_VALUE / HISTORY_PAGE_SIZE) {
            throw new IllegalArgumentException("La página de recordatorios completados no es válida");
        }
        var history = reminderRepository.findByUserIdAndStatusOrderByCompletedAtDescIdDesc(
                userId, COMPLETED, PageRequest.of(page, HISTORY_PAGE_SIZE));
        return new CompletedRemindersResponse(history.map(this::toResponse).getContent(), history.hasNext());
    }

    @Transactional
    public ReminderResponse complete(Long userId, Long id) {
        lockUser(userId);
        Reminder reminder = findOwnedEntity(userId, id);
        if (reminder.getStatus() == CANCELLED) {
            throw new IllegalArgumentException("No se puede completar un recordatorio cancelado");
        }
        if (reminder.getStatus() == COMPLETED) return toResponse(reminder);

        LocalDate day = today();
        boolean deferredToday = reminder.getType() == ReminderType.WATERING && day.equals(reminder.getRainDeferredOn());
        if (reminder.getScheduledDate().isAfter(day) && !deferredToday) {
            throw new IllegalArgumentException("No se puede completar un recordatorio futuro");
        }
        if (reminder.getExpiresOn() != null && !day.isBefore(reminder.getExpiresOn())) {
            throw new IllegalArgumentException("No se puede completar un recordatorio caducado");
        }

        reminder.setStatus(COMPLETED);
        reminder.setCompletedAt(LocalDateTime.now(CALENDAR_ZONE).truncatedTo(ChronoUnit.MICROS));
        switch (reminder.getType()) {
            case WATERING -> {
                if (reminder.getCropSheet() != null && reminder.getGarden() != null) {
                    generateWatering(reminder.getCropSheet(), reminder.getGarden());
                }
            }
            case SOWING_START, SOWING_END_WARNING -> {
                if (reminder.getSeed() != null) generateForSeed(reminder.getSeed());
            }
            case TRANSPLANT_START, TRANSPLANT_END_WARNING -> {
                if (reminder.getSeedling() != null) generateForSeedling(reminder.getSeedling());
            }
            case TRANSPLANT_AFTER_SOWING -> {
                // This reminder covers a single sowing window.
            }
        }
        return toResponse(reminder);
    }

    @Transactional
    public Map<Long, ReminderResponse> deferWateringByRain(Long userId, LocalDate day,
                                                          Map<Long, ReminderResponse> evaluated) {
        lockUser(userId);
        // A manual completion may have committed while the forecast was in flight.
        for (ReminderResponse reminder : evaluated.values()) {
            reminderRepository.deferWateringIfCurrent(reminder.id(), userId, reminder.gardenId(),
                    reminder.scheduledDate(), day, day.plusDays(1), PENDING, ReminderType.WATERING);
        }
        Map<Long, ReminderResponse> result = new HashMap<>();
        for (Reminder reminder : reminderRepository.findAllById(evaluated.keySet())) {
            if (reminder.getUser().getId().equals(userId) && reminder.getStatus() != CANCELLED) {
                result.put(reminder.getId(), toResponse(reminder));
            }
        }
        return result;
    }

    @Transactional
    public void generateForSeed(Seed seed) {
        CropSheet sheet = seed.getCropSheet();
        reconcileSeasons(sheet, seed, null, seed.getQuantity() > 0,
                reminderRepository.findBySeedId(seed.getId()));
    }

    @Transactional
    public void generateForSeedling(Seedling seedling) {
        CropSheet sheet = seedling.getCropSheet();
        boolean eligible = seedling.getRemainingQuantity() > 0;
        List<Reminder> reminders = reminderRepository.findBySeedlingId(seedling.getId());
        reconcileSeasons(sheet, null, seedling, eligible, reminders);
        reconcileTransplantAfterSowing(seedling, eligible, reminders);
    }

    private void reconcileTransplantAfterSowing(Seedling seedling, boolean eligible, List<Reminder> reminders) {
        List<Reminder> transplantReminders = reminders.stream()
                .filter(reminder -> reminder.getType() == ReminderType.TRANSPLANT_AFTER_SOWING)
                .toList();
        LocalDate sowing = seedling.getSowingDate();
        LocalDate start = sowing != null ? sowing.plusDays(15) : null;
        LocalDate expiry = start != null ? start.plusMonths(1) : null;
        if (!eligible || expiry == null || !today().isBefore(expiry)
                || transplantReminders.stream().anyMatch(reminder ->
                        reminder.getStatus() == COMPLETED && reminder.getScheduledDate().equals(start))) {
            transplantReminders.stream().filter(reminder -> reminder.getStatus() == PENDING)
                    .forEach(reminder -> reminder.setStatus(CANCELLED));
            return;
        }

        Reminder next = transplantReminders.stream().filter(reminder -> reminder.getStatus() != COMPLETED)
                .min(Comparator.comparing((Reminder reminder) -> reminder.getStatus() != PENDING)
                        .thenComparing(Reminder::getId))
                .orElseGet(Reminder::new);
        transplantReminders.stream().filter(reminder -> reminder != next && reminder.getStatus() == PENDING)
                .forEach(reminder -> reminder.setStatus(CANCELLED));
        CropSheet sheet = seedling.getCropSheet();
        next.setType(ReminderType.TRANSPLANT_AFTER_SOWING);
        next.setStatus(PENDING);
        next.setScheduledDate(start);
        next.setExpiresOn(expiry);
        next.setTitle("Trasplantar " + sheet.getName());
        next.setDescription("Trasplantar las plántulas de " + sheet.getName() + " de la siembra del " + sowing + ".");
        next.setUser(sheet.getUser());
        next.setCropSheet(sheet);
        next.setSeedling(seedling);
        if (next.getId() == null) reminderRepository.save(next);
    }

    void generateWatering(CropSheet sheet, Garden garden) {
        reconcileWatering(sheet, garden, cropRepository.findByCropSheetIdAndGardenId(sheet.getId(), garden.getId()));
    }

    private void generateWateringForCrops(List<Crop> crops) {
        var groups = crops.stream().collect(Collectors.groupingBy(
                crop -> new WateringGroup(crop.getCropSheet().getId(), crop.getGarden().getId())));
        for (var group : groups.values()) {
            Crop first = group.getFirst();
            reconcileWatering(first.getCropSheet(), first.getGarden(), group);
        }
    }

    private void reconcileWatering(CropSheet sheet, Garden garden, List<Crop> crops) {
        LocalDate day = today();
        Integer frequency = sheet.getWateringFrequencyDays();
        var pending = reminderRepository.findByCropSheetIdAndGardenIdAndTypeAndStatusOrderByScheduledDateAscIdAsc(
                sheet.getId(), garden.getId(), ReminderType.WATERING, PENDING);
        if (frequency == null || frequency <= 0 || crops.isEmpty()) {
            pending.forEach(reminder -> reminder.setStatus(CANCELLED));
            return;
        }

        LocalDate lastWatered = reminderRepository
                .findFirstByCropSheetIdAndGardenIdAndTypeAndStatusOrderByCompletedAtDescIdDesc(
                        sheet.getId(), garden.getId(), ReminderType.WATERING, COMPLETED)
                .map(reminder -> reminder.getCompletedAt() != null
                        ? reminder.getCompletedAt().toLocalDate() : reminder.getScheduledDate())
                .orElse(null);
        var nextWatering = crops.stream()
                .filter(crop -> crop.getCurrentQuantity() > 0 && crop.getTransplantDate() != null)
                .map(crop -> {
                    LocalDate transplant = crop.getTransplantDate();
                    LocalDate base = lastWatered != null && lastWatered.isAfter(transplant) ? lastWatered : transplant;
                    LocalDate date = base.plusDays(frequency);
                    return new ScheduledWatering(crop, date.isBefore(day) ? day : date);
                })
                .filter(task -> task.crop().getEndDate() == null || !task.date().isAfter(task.crop().getEndDate()))
                .min(Comparator.comparing(ScheduledWatering::date).thenComparing(task -> task.crop().getId()));
        if (nextWatering.isEmpty()) {
            pending.forEach(reminder -> reminder.setStatus(CANCELLED));
            return;
        }

        ScheduledWatering task = nextWatering.get();
        Reminder next = pending.stream().filter(reminder -> day.equals(reminder.getRainDeferredOn()))
                .findFirst().orElseGet(() -> pending.isEmpty() ? new Reminder() : pending.getFirst());
        pending.stream().filter(reminder -> reminder != next).forEach(reminder -> reminder.setStatus(CANCELLED));
        next.setType(ReminderType.WATERING);
        next.setScheduledDate(day.equals(next.getRainDeferredOn()) ? day.plusDays(1) : task.date());
        next.setTitle("Regar " + sheet.getName());
        next.setDescription("Próximo riego de " + sheet.getName() + " en " + garden.getName() + ".");
        next.setUser(garden.getUser());
        next.setCropSheet(sheet);
        next.setCrop(task.crop());
        next.setGarden(garden);
        if (next.getId() == null) reminderRepository.save(next);
    }

    void refreshForCropSheet(Long sheetId) {
        seedRepository.findByCropSheetId(sheetId).forEach(this::generateForSeed);
        seedlingRepository.findByCropSheetId(sheetId).forEach(this::generateForSeedling);
        generateWateringForCrops(cropRepository.findByCropSheetId(sheetId));
    }

    @Transactional
    public void deleteForSeed(Long seedId) {
        reminderRepository.findBySeedId(seedId).forEach(reminderRepository::delete);
    }

    @Transactional
    public void deleteForSeedling(Long seedlingId) {
        reminderRepository.findBySeedlingId(seedlingId).forEach(reminderRepository::delete);
    }

    void detachCropFromWatering(Long cropId) {
        for (Reminder reminder : reminderRepository.findByCropId(cropId)) {
            if (reminder.getType() == ReminderType.WATERING
                    && reminder.getCropSheet() != null && reminder.getGarden() != null) {
                reminder.setCrop(null);
            } else {
                reminderRepository.delete(reminder);
            }
        }
    }

    private record WateringGroup(Long sheetId, Long gardenId) {
    }

    private record ScheduledWatering(Crop crop, LocalDate date) {
    }

    private void reconcileSeasons(CropSheet sheet, Seed seed, Seedling seedling, boolean eligible,
                                  List<Reminder> reminders) {
        boolean sowing = seed != null;
        ReminderType startType = sowing ? ReminderType.SOWING_START : ReminderType.TRANSPLANT_START;
        ReminderType warningType = sowing ? ReminderType.SOWING_END_WARNING : ReminderType.TRANSPLANT_END_WARNING;
        Month startMonth = sowing ? sheet.getSowingStartMonth() : sheet.getTransplantStartMonth();
        Month endMonth = sowing ? sheet.getSowingEndMonth() : sheet.getTransplantEndMonth();
        List<Reminder> seasonReminders = reminders.stream()
                .filter(reminder -> reminder.getType() == startType || reminder.getType() == warningType)
                .toList();
        var desired = new LinkedHashSet<SeasonTask>();
        LocalDate day = today();
        if (eligible && startMonth != null && endMonth != null) {
            for (int year = day.getYear() - 1; year <= day.getYear() + 1; year++) {
                LocalDate start = LocalDate.of(year, startMonth, 1);
                int endYear = year + (endMonth.getValue() < startMonth.getValue() ? 1 : 0);
                LocalDate end = YearMonth.of(endYear, endMonth).atEndOfMonth();
                if (end.isBefore(day) || wasCompletedInSeason(seasonReminders, start, end)) continue;
                desired.add(new SeasonTask(startType, start));
                LocalDate warning = end.minusDays(sowing ? 14 : 5);
                if (!warning.isBefore(start)) desired.add(new SeasonTask(warningType, warning));
            }
        }

        for (Reminder reminder : seasonReminders) {
            if (reminder.getStatus() == PENDING) {
                var task = new SeasonTask(reminder.getType(), reminder.getScheduledDate());
                if (desired.remove(task)) applySeasonTask(reminder, task, sheet, seed, seedling);
                else reminder.setStatus(CANCELLED);
            }
        }
        for (SeasonTask task : desired) {
            Reminder reminder = seasonReminders.stream()
                    .filter(candidate -> candidate.getStatus() == CANCELLED
                            && candidate.getType() == task.type() && candidate.getScheduledDate().equals(task.date()))
                    .findFirst().orElseGet(Reminder::new);
            applySeasonTask(reminder, task, sheet, seed, seedling);
            if (reminder.getId() == null) reminderRepository.save(reminder);
        }
    }

    private boolean wasCompletedInSeason(List<Reminder> reminders, LocalDate start, LocalDate end) {
        return reminders.stream().anyMatch(reminder -> reminder.getStatus() == COMPLETED
                && !reminder.getScheduledDate().isBefore(start) && !reminder.getScheduledDate().isAfter(end));
    }

    private void applySeasonTask(Reminder reminder, SeasonTask task, CropSheet sheet, Seed seed, Seedling seedling) {
        String name = sheet.getName();
        String message = switch (task.type()) {
            case SOWING_START -> "Inicio de siembra de " + name;
            case SOWING_END_WARNING -> "Quedan 2 semanas para sembrar " + name;
            case TRANSPLANT_START -> "Inicio de trasplante de " + name;
            case TRANSPLANT_END_WARNING -> "Quedan 5 días para trasplantar " + name;
            case WATERING, TRANSPLANT_AFTER_SOWING ->
                    throw new IllegalArgumentException("El tipo indicado no es un recordatorio de temporada");
        };
        reminder.setType(task.type());
        reminder.setStatus(PENDING);
        reminder.setScheduledDate(task.date());
        reminder.setTitle(message);
        reminder.setDescription(message);
        reminder.setUser(sheet.getUser());
        reminder.setCropSheet(sheet);
        reminder.setSeed(seed);
        reminder.setSeedling(seedling);
    }

    private record SeasonTask(ReminderType type, LocalDate date) {
    }

    private void lockUser(Long userId) {
        userRepository.findLockedById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("No existe un usuario con id " + userId));
    }

    private Reminder findOwnedEntity(Long userId, Long id) {
        Reminder reminder = reminderRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("No existe un recordatorio con id " + id));
        if (!reminder.getUser().getId().equals(userId)) {
            throw new ForbiddenException("No puedes acceder al recordatorio con id " + id);
        }
        return reminder;
    }

    private ReminderResponse toResponse(Reminder reminder) {
        CropSheet sheet = reminder.getCropSheet();
        Garden garden = reminder.getGarden();
        Seed seed = reminder.getSeed();
        Seedling seedling = reminder.getSeedling();
        Crop crop = reminder.getCrop();
        WateringWeather weather = reminder.getStatus() == PENDING && today().equals(reminder.getRainDeferredOn())
                ? WateringWeather.DEFERRED_BY_RAIN : null;
        return new ReminderResponse(
                reminder.getId(), reminder.getType(), reminder.getStatus(), reminder.getScheduledDate(),
                reminder.getCompletedAt(), reminder.getTitle(), reminder.getDescription(), reminder.getUser().getId(),
                sheet != null ? sheet.getId() : null, sheet != null ? sheet.getName() : null,
                seed != null ? seed.getId() : null, seedling != null ? seedling.getId() : null,
                crop != null ? crop.getId() : null, garden != null ? garden.getId() : null,
                garden != null ? garden.getName() : null, weather, reminder.getExpiresOn()
        );
    }
}
