package com.joaomendonca.lifeos.agenda;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.*;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/recurring-routines")
public class RecurringRoutineController {
  private final RecurringRoutineRepository routines;
  private final CalendarBlockRepository blocks;
  private final RecurringRoutineGenerationService generation;

  public RecurringRoutineController(RecurringRoutineRepository routines, CalendarBlockRepository blocks, RecurringRoutineGenerationService generation) {
    this.routines = routines; this.blocks = blocks; this.generation = generation;
  }

  record Request(@NotBlank @Size(max=240) String title, @Size(max=4000) String description,
      @Pattern(regexp="FOCUS|MEETING|PERSONAL|ROUTINE|BREAK") String blockType,
      @Pattern(regexp="TRABALHO|SAUDE|ESTUDO|SOCIAL|DESCANSO|PESSOAL") String domain,
      @NotEmpty List<DayOfWeek> daysOfWeek, @NotNull LocalTime startTime, @NotNull LocalTime endTime,
      LocalDate startDate, LocalDate endDate, UUID taskId) {}
  record Response(String id, String title, String description, String blockType, String domain,
      List<DayOfWeek> daysOfWeek, LocalTime startTime, LocalTime endTime, LocalDate startDate, LocalDate endDate,
      String taskId, boolean active) {}

  @GetMapping
  List<Response> list() { return routines.findAll().stream().map(this::map).toList(); }

  @PostMapping @ResponseStatus(HttpStatus.CREATED)
  @Transactional
  Response create(@Valid @RequestBody Request request) {
    validatePeriod(request.startTime(), request.endTime());
    var entity = new RecurringRoutineEntity();
    apply(entity, request);
    entity = routines.save(entity);
    generation.ensureOccurrences(entity.getStartDate(), entity.getStartDate().plusDays(56));
    return map(entity);
  }

  @PutMapping("/{id}")
  @Transactional
  Response update(@PathVariable UUID id, @Valid @RequestBody Request request) {
    validatePeriod(request.startTime(), request.endTime());
    var entity = routines.findById(id).orElseThrow(() -> new IllegalArgumentException("Rotina recorrente não encontrada."));
    apply(entity, request);
    entity = routines.save(entity);
    generation.ensureOccurrences(LocalDate.now(), LocalDate.now().plusDays(56));
    return map(entity);
  }

  @DeleteMapping("/{id}") @ResponseStatus(HttpStatus.NO_CONTENT)
  @Transactional
  void delete(@PathVariable UUID id) {
    var entity = routines.findById(id).orElseThrow(() -> new IllegalArgumentException("Rotina recorrente não encontrada."));
    entity.setActive(false);
    routines.save(entity);
    blocks.deleteByRecurringRoutineIdAndStartAtGreaterThanEqualAndCompletedFalse(id, Instant.now());
  }

  private void validatePeriod(LocalTime start, LocalTime end) { if (!end.isAfter(start)) throw new IllegalArgumentException("O fim deve ser posterior ao início."); }

  private void apply(RecurringRoutineEntity e, Request r) {
    e.setTitle(r.title().trim()); e.setDescription(r.description() == null ? "" : r.description().trim());
    e.setBlockType(r.blockType() == null ? "ROUTINE" : r.blockType()); e.setDomain(r.domain() == null ? "PESSOAL" : r.domain());
    e.setDaysOfWeek(r.daysOfWeek().stream().map(Enum::name).collect(Collectors.joining(",")));
    e.setStartTime(r.startTime()); e.setEndTime(r.endTime());
    e.setStartDate(r.startDate() == null ? LocalDate.now() : r.startDate()); e.setEndDate(r.endDate());
    e.setTaskId(r.taskId());
  }

  private Response map(RecurringRoutineEntity e) {
    var days = Arrays.stream(e.getDaysOfWeek().split(",")).map(DayOfWeek::valueOf).toList();
    return new Response(e.getId().toString(), e.getTitle(), e.getDescription(), e.getBlockType(), e.getDomain(), days,
        e.getStartTime(), e.getEndTime(), e.getStartDate(), e.getEndDate(), e.getTaskId()==null?null:e.getTaskId().toString(), e.getActive());
  }
}
