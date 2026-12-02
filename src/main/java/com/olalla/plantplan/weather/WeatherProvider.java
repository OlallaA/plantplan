package com.olalla.plantplan.weather;

import com.olalla.plantplan.dto.WeatherForecastData;

import java.time.LocalDate;
import java.util.List;

public interface WeatherProvider {

    WeatherForecastData fetchForecast(double latitude, double longitude, int forecastDays);

    List<RainfallDay> fetchRecentAndExpectedRainfall(double latitude, double longitude);

    record RainfallDay(LocalDate date, Double rainfallMm) {
    }
}
