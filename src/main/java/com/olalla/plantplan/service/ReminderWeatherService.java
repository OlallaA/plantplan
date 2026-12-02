package com.olalla.plantplan.service;

import com.olalla.plantplan.dto.ReminderResponse;
import com.olalla.plantplan.dto.ReminderResponse.WateringWeather;
import com.olalla.plantplan.entity.ReminderStatus;
import com.olalla.plantplan.entity.ReminderType;
import com.olalla.plantplan.exception.ResourceNotFoundException;
import com.olalla.plantplan.exception.WeatherProviderException;
import com.olalla.plantplan.weather.WeatherProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class ReminderWeatherService {

    private final ReminderService reminderService;
    private final GardenService gardenService;
    private final WeatherProvider weatherProvider;
    private final double rainThresholdMm;

    public ReminderWeatherService(ReminderService reminderService, GardenService gardenService,
                                  WeatherProvider weatherProvider,
                                  @Value("${plantplan.weather.watering-rain-threshold-mm:5}") double rainThresholdMm) {
        if (!Double.isFinite(rainThresholdMm) || rainThresholdMm <= 0) {
            throw new IllegalArgumentException("El umbral de lluvia para riego debe ser mayor que cero");
        }
        this.reminderService = reminderService;
        this.gardenService = gardenService;
        this.weatherProvider = weatherProvider;
        this.rainThresholdMm = rainThresholdMm;
    }

    public List<ReminderResponse> findByUserAndRange(Long userId, LocalDate from, LocalDate to) {
        return checkDueWatering(userId, reminderService.findByUserAndRange(userId, from, to));
    }

    public ReminderResponse findById(Long userId, Long id) {
        return checkDueWatering(userId, List.of(reminderService.findById(userId, id))).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("No existe un recordatorio con id " + id));
    }

    private List<ReminderResponse> checkDueWatering(Long userId, List<ReminderResponse> reminders) {
        LocalDate today = ReminderService.today();
        Map<Long, WateringWeather> weatherByGarden = new HashMap<>();
        Map<Long, ReminderResponse> toDefer = new HashMap<>();
        List<ReminderResponse> evaluated = new ArrayList<>(reminders.size());
        for (ReminderResponse reminder : reminders) {
            if (reminder.tipo() != ReminderType.WATERING || reminder.estado() != ReminderStatus.PENDING
                    || reminder.scheduledDate().isAfter(today)) {
                evaluated.add(reminder);
                continue;
            }

            WateringWeather weather = weatherByGarden.computeIfAbsent(reminder.gardenId(),
                    gardenId -> evaluateRainfall(userId, gardenId, today));
            if (weather == WateringWeather.DEFERRED_BY_RAIN) toDefer.put(reminder.id(), reminder);
            evaluated.add(reminder.withWateringWeather(weather));
        }

        if (toDefer.isEmpty()) return evaluated;
        // External requests finish before reserving the account lock for changes.
        Map<Long, ReminderResponse> updated = reminderService.deferWateringByRain(userId, today, toDefer);
        return evaluated.stream()
                .filter(reminder -> !toDefer.containsKey(reminder.id()) || updated.containsKey(reminder.id()))
                .map(reminder -> updated.getOrDefault(reminder.id(), reminder))
                .toList();
    }

    private WateringWeather evaluateRainfall(Long userId, Long gardenId, LocalDate today) {
        if (gardenId == null) return WateringWeather.UNVERIFIED;
        try {
            var garden = gardenService.findById(userId, gardenId);
            if (garden.latitude() == null || garden.longitude() == null) return WateringWeather.UNVERIFIED;
            var rainfall = weatherProvider.fetchRecentAndExpectedRainfall(garden.latitude(), garden.longitude());
            LocalDate yesterday = today.minusDays(1);
            boolean forecastAvailable = false;
            for (var day : rainfall) {
                Double amount = day.rainfallMm();
                if (amount == null || !Double.isFinite(amount) || amount < 0) continue;
                if ((today.equals(day.date()) || yesterday.equals(day.date())) && amount >= rainThresholdMm) {
                    return WateringWeather.DEFERRED_BY_RAIN;
                }
                if (today.equals(day.date())) forecastAvailable = true;
            }
            return forecastAvailable ? WateringWeather.RAIN_INSUFFICIENT : WateringWeather.UNVERIFIED;
        } catch (WeatherProviderException | ResourceNotFoundException ignored) {
            return WateringWeather.UNVERIFIED;
        }
    }
}
