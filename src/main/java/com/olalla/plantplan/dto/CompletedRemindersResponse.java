package com.olalla.plantplan.dto;

import java.util.List;

public record CompletedRemindersResponse(List<ReminderResponse> items, boolean hasMore) {
}
