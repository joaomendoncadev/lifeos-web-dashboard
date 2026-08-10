package com.joaomendonca.lifeos.agenda;

import java.time.LocalDate;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RecurringRoutineExceptionRepository extends JpaRepository<RecurringRoutineExceptionEntity, UUID> {
  boolean existsByRecurringRoutineIdAndOccurrenceDate(UUID routineId, LocalDate date);
}
