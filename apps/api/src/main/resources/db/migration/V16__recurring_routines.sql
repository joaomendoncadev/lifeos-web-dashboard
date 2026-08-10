-- Rotinas recorrentes: um "molde" (dias da semana + horário) que gera automaticamente
-- os blocos concretos em calendar_blocks para qualquer semana, passada ou futura,
-- em vez de depender de linhas fixas cadastradas manualmente para uma única semana.
CREATE TABLE recurring_routines (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  title VARCHAR(240) NOT NULL,
  description TEXT NOT NULL DEFAULT '',
  block_type VARCHAR(20) NOT NULL DEFAULT 'ROUTINE',
  domain VARCHAR(20) NOT NULL DEFAULT 'PESSOAL',
  days_of_week VARCHAR(40) NOT NULL,
  start_time TIME NOT NULL,
  end_time TIME NOT NULL,
  start_date DATE NOT NULL,
  end_date DATE,
  task_id UUID,
  active BOOLEAN NOT NULL DEFAULT true,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Marca de qual rotina recorrente um bloco concreto foi gerado (nulo = bloco avulso).
ALTER TABLE calendar_blocks ADD COLUMN recurring_routine_id UUID REFERENCES recurring_routines(id) ON DELETE SET NULL;

-- Exceções: datas em que uma ocorrência foi excluída manualmente e não deve ser
-- regenerada automaticamente na próxima vez que a agenda for carregada.
CREATE TABLE recurring_routine_exceptions (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  recurring_routine_id UUID NOT NULL REFERENCES recurring_routines(id) ON DELETE CASCADE,
  occurrence_date DATE NOT NULL,
  UNIQUE (recurring_routine_id, occurrence_date)
);

-- Recria como rotinas recorrentes o planejamento semanal restaurado na V14, que até
-- aqui só existia como blocos fixos de uma única semana (03-09/08/2026).
INSERT INTO recurring_routines (title, description, block_type, domain, days_of_week, start_time, end_time, start_date) VALUES
  ('Trabalho', 'Rotina de trabalho', 'ROUTINE', 'TRABALHO', 'MONDAY,TUESDAY,WEDNESDAY,THURSDAY,FRIDAY', '08:00', '17:00', '2026-08-03'),
  ('Conversação particular de inglês', 'Aula particular de conversação', 'MEETING', 'ESTUDO', 'TUESDAY', '19:00', '20:00', '2026-08-03'),
  ('Conversação em grupo de inglês', 'Aula em grupo de conversação', 'MEETING', 'ESTUDO', 'THURSDAY', '19:00', '20:00', '2026-08-03'),
  ('Aula de gramática de inglês', 'Estudo de gramática', 'FOCUS', 'ESTUDO', 'SATURDAY', '10:00', '11:00', '2026-08-03'),
  ('Musculação', 'Treino de musculação', 'ROUTINE', 'SAUDE', 'MONDAY,WEDNESDAY,FRIDAY,SATURDAY', '18:30', '19:30', '2026-08-03'),
  ('Futebol', 'Futebol semanal', 'ROUTINE', 'SAUDE', 'THURSDAY', '21:00', '23:00', '2026-08-03'),
  ('Cardio', 'Treino cardiovascular', 'ROUTINE', 'SAUDE', 'TUESDAY,THURSDAY,SUNDAY', '07:00', '07:45', '2026-08-03');

-- Vincula os blocos já existentes daquela semana à rotina correspondente, para que a
-- geração automática não crie duplicatas para as datas que já estavam preenchidas.
UPDATE calendar_blocks cb SET recurring_routine_id = rr.id
FROM recurring_routines rr
WHERE cb.title = rr.title AND cb.recurring_routine_id IS NULL;
