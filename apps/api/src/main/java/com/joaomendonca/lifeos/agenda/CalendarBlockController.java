package com.joaomendonca.lifeos.agenda;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.*;
import java.util.*;
import org.springframework.http.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/calendar-blocks")
public class CalendarBlockController {
  private final CalendarBlockRepository blocks;
  private final AgendaSyncService sync;
  private final RecurringRoutineGenerationService generation;
  private final RecurringRoutineExceptionRepository exceptions;

  public CalendarBlockController(CalendarBlockRepository blocks, AgendaSyncService sync, RecurringRoutineGenerationService generation, RecurringRoutineExceptionRepository exceptions) {
    this.blocks = blocks; this.sync = sync; this.generation = generation; this.exceptions = exceptions;
  }

  record Request(@NotBlank @Size(max=240) String title, @Size(max=4000) String description,
      @Pattern(regexp="FOCUS|MEETING|PERSONAL|ROUTINE|BREAK") String blockType,
      @Pattern(regexp="TRABALHO|SAUDE|ESTUDO|SOCIAL|DESCANSO|PESSOAL") String domain,
      @NotNull Instant startAt, @NotNull Instant endAt, UUID taskId, UUID projectId, Boolean completed) {}
  record Response(String id, String title, String description, String blockType, String domain, Instant startAt, Instant endAt,
      String taskId, String projectId, String recurringRoutineId, boolean completed) {}

  @GetMapping
  @Transactional
  List<Response> list(@RequestParam(required=false) Instant from, @RequestParam(required=false) Instant to) {
    Instant start = from == null ? LocalDate.now().minusDays(7).atStartOfDay(ZoneId.systemDefault()).toInstant() : from;
    Instant end = to == null ? LocalDate.now().plusDays(30).atStartOfDay(ZoneId.systemDefault()).toInstant() : to;
    generation.ensureOccurrences(LocalDate.ofInstant(start, ZoneId.systemDefault()), LocalDate.ofInstant(end, ZoneId.systemDefault()));
    return blocks.findByStartAtGreaterThanEqualAndStartAtLessThanOrderByStartAtAsc(start, end).stream().map(this::map).toList();
  }

  @PostMapping @ResponseStatus(HttpStatus.CREATED)
  @Transactional
  Response create(@Valid @RequestBody Request request) {
    validatePeriod(request.startAt(), request.endAt());
    var entity = new CalendarBlockEntity();
    apply(entity, request);
    entity = blocks.save(entity);
    sync.fromBlock(entity);
    return map(entity);
  }

  @PutMapping("/{id}")
  @Transactional
  Response update(@PathVariable UUID id, @Valid @RequestBody Request request) {
    validatePeriod(request.startAt(), request.endAt());
    var entity = blocks.findById(id).orElseThrow(() -> new IllegalArgumentException("Bloco de agenda não encontrado."));
    detachIfMovedToAnotherDay(entity, request.startAt());
    apply(entity, request);
    entity = blocks.save(entity);
    sync.fromBlock(entity);
    return map(entity);
  }

  /**
   * Moving a generated occurrence to a different day (drag-and-drop or editing its start date)
   * must not leave it tied to the routine: otherwise the vacated day looks empty on the next
   * agenda load and the generator recreates an occurrence there, duplicating the block.
   */
  private void detachIfMovedToAnotherDay(CalendarBlockEntity entity, Instant newStartAt) {
    if (entity.getRecurringRoutineId() == null) return;
    var zone = ZoneId.systemDefault();
    var oldDate = LocalDate.ofInstant(entity.getStartAt(), zone);
    var newDate = LocalDate.ofInstant(newStartAt, zone);
    if (oldDate.equals(newDate)) return;
    if (!exceptions.existsByRecurringRoutineIdAndOccurrenceDate(entity.getRecurringRoutineId(), oldDate)) {
      var exception = new RecurringRoutineExceptionEntity();
      exception.setRecurringRoutineId(entity.getRecurringRoutineId());
      exception.setOccurrenceDate(oldDate);
      exceptions.save(exception);
    }
    entity.setRecurringRoutineId(null);
  }

  @PatchMapping("/{id}/complete")
  @Transactional
  Response complete(@PathVariable UUID id, @RequestBody Map<String, Boolean> body) {
    var entity = blocks.findById(id).orElseThrow(() -> new IllegalArgumentException("Bloco de agenda não encontrado."));
    entity.setCompleted(Boolean.TRUE.equals(body.get("completed")));
    entity = blocks.save(entity);
    sync.fromBlock(entity);
    return map(entity);
  }

  @DeleteMapping("/{id}") @ResponseStatus(HttpStatus.NO_CONTENT)
  @Transactional
  void delete(@PathVariable UUID id) {
    var entity = blocks.findById(id).orElseThrow(() -> new IllegalArgumentException("Bloco de agenda não encontrado."));
    if (entity.getRecurringRoutineId() != null) {
      var date = LocalDate.ofInstant(entity.getStartAt(), ZoneId.systemDefault());
      if (!exceptions.existsByRecurringRoutineIdAndOccurrenceDate(entity.getRecurringRoutineId(), date)) {
        var exception = new RecurringRoutineExceptionEntity();
        exception.setRecurringRoutineId(entity.getRecurringRoutineId());
        exception.setOccurrenceDate(date);
        exceptions.save(exception);
      }
    }
    blocks.deleteById(id);
  }

  private void validatePeriod(Instant start, Instant end) { if (!end.isAfter(start)) throw new IllegalArgumentException("O fim deve ser posterior ao início."); }
  private void apply(CalendarBlockEntity e, Request r) {
    e.setTitle(r.title().trim()); e.setDescription(r.description() == null ? "" : r.description().trim());
    e.setBlockType(r.blockType() == null ? "FOCUS" : r.blockType()); e.setDomain(r.domain() == null ? "PESSOAL" : r.domain());
    e.setStartAt(r.startAt()); e.setEndAt(r.endAt());
    e.setTaskId(r.taskId()); e.setProjectId(r.projectId()); if (r.completed() != null) e.setCompleted(r.completed());
  }

  private Response map(CalendarBlockEntity e) { return new Response(e.getId().toString(), e.getTitle(), e.getDescription(), e.getBlockType(), e.getDomain(), e.getStartAt(), e.getEndAt(), e.getTaskId()==null?null:e.getTaskId().toString(), e.getProjectId()==null?null:e.getProjectId().toString(), e.getRecurringRoutineId()==null?null:e.getRecurringRoutineId().toString(), e.getCompleted()); }
}
