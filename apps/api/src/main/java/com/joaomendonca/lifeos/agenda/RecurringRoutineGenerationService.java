package com.joaomendonca.lifeos.agenda;

import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;

/**
 * Materializes concrete calendar_blocks occurrences from active recurring routines,
 * lazily and idempotently, whenever the agenda is viewed for a given date range —
 * so a routine keeps showing up on every matching weekday without a scheduled job.
 */
@Service
public class RecurringRoutineGenerationService {
  private final RecurringRoutineRepository routines;
  private final RecurringRoutineExceptionRepository exceptions;
  private final CalendarBlockRepository blocks;

  public RecurringRoutineGenerationService(RecurringRoutineRepository routines, RecurringRoutineExceptionRepository exceptions, CalendarBlockRepository blocks) {
    this.routines = routines; this.exceptions = exceptions; this.blocks = blocks;
  }

  public void ensureOccurrences(LocalDate from, LocalDate to) {
    var zone = ZoneId.systemDefault();
    for (var routine : routines.findByActiveTrue()) {
      var days = parseDays(routine.getDaysOfWeek());
      var rangeStart = routine.getStartDate().isAfter(from) ? routine.getStartDate() : from;
      var rangeEnd = routine.getEndDate() != null && routine.getEndDate().isBefore(to.minusDays(1)) ? routine.getEndDate() : to.minusDays(1);
      for (var date = rangeStart; !date.isAfter(rangeEnd); date = date.plusDays(1)) {
        if (!days.contains(date.getDayOfWeek())) continue;
        if (exceptions.existsByRecurringRoutineIdAndOccurrenceDate(routine.getId(), date)) continue;
        var dayStart = date.atStartOfDay(zone).toInstant();
        var dayEnd = date.plusDays(1).atStartOfDay(zone).toInstant();
        if (blocks.existsByRecurringRoutineIdAndStartAtGreaterThanEqualAndStartAtLessThan(routine.getId(), dayStart, dayEnd)) continue;
        var entity = new CalendarBlockEntity();
        entity.setTitle(routine.getTitle());
        entity.setDescription(routine.getDescription());
        entity.setBlockType(routine.getBlockType());
        entity.setDomain(routine.getDomain());
        entity.setStartAt(date.atTime(routine.getStartTime()).atZone(zone).toInstant());
        entity.setEndAt(date.atTime(routine.getEndTime()).atZone(zone).toInstant());
        entity.setTaskId(routine.getTaskId());
        entity.setRecurringRoutineId(routine.getId());
        blocks.save(entity);
      }
    }
  }

  private Set<DayOfWeek> parseDays(String csv) {
    var result = EnumSet.noneOf(DayOfWeek.class);
    for (var part : csv.split(",")) result.add(DayOfWeek.valueOf(part.trim()));
    return result;
  }
}
