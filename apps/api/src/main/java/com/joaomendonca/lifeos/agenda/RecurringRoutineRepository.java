package com.joaomendonca.lifeos.agenda;

import java.util.*;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RecurringRoutineRepository extends JpaRepository<RecurringRoutineEntity, UUID> {
  List<RecurringRoutineEntity> findByActiveTrue();
}
