package com.joaomendonca.lifeos.agenda;

import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import lombok.*;

@Entity
@Table(name = "recurring_routines")
@Getter @Setter @NoArgsConstructor
public class RecurringRoutineEntity {
  @Id @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;
  @Column(nullable = false) private String title;
  @Column(columnDefinition = "text") private String description = "";
  @Column(nullable = false) private String blockType = "ROUTINE";
  @Column(nullable = false) private String domain = "PESSOAL";
  @Column(nullable = false) private String daysOfWeek;
  @Column(nullable = false) private LocalTime startTime;
  @Column(nullable = false) private LocalTime endTime;
  @Column(nullable = false) private LocalDate startDate;
  private LocalDate endDate;
  private UUID taskId;
  @Column(nullable = false) private Boolean active = true;
  @Column(nullable = false, updatable = false) private Instant createdAt = Instant.now();
  @Column(nullable = false) private Instant updatedAt = Instant.now();
  @PreUpdate void preUpdate() { updatedAt = Instant.now(); }
}
