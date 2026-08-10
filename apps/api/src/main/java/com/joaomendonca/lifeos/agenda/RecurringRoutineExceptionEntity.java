package com.joaomendonca.lifeos.agenda;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.util.UUID;
import lombok.*;

@Entity
@Table(name = "recurring_routine_exceptions", uniqueConstraints = @UniqueConstraint(columnNames = {"recurring_routine_id", "occurrence_date"}))
@Getter @Setter @NoArgsConstructor
public class RecurringRoutineExceptionEntity {
  @Id @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;
  @Column(name = "recurring_routine_id", nullable = false) private UUID recurringRoutineId;
  @Column(name = "occurrence_date", nullable = false) private LocalDate occurrenceDate;
}
