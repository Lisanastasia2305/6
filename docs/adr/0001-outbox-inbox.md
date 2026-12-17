# ADR-0001: Outbox и Inbox для надёжной доставки событий

- **Статус:** Accepted
- **Дата:** 2026-12-17
- **Автор:** Старостина/Backend developer
- **Контекст ЛР:** Лабораторная работа №6, Вариант 1 (Достижения)
- **Связанные файлы:** `enrollment/.../service/PaidEnrollmentSagaService.java`,
  `enrollment/.../service/OutboxRelayService.java`,
  `achievement-service/.../service/AchievementHandlerService.java`,
  `achievement-service/.../messaging/EnrollmentConfirmedListener.java`

## Контекст и проблема

В ЛР5 после перехода Saga в `CONFIRMED` сервис `enrollment` публикует событие
`EnrollmentConfirmed` в RabbitMQ (exchange `edu.saga.exchange`, routing key
`enrollment.confirmed`), а `achievement-service` по нему выдаёт достижение
(`COURSE_COMPLETED_<courseId>`).

Проблема воспроизведена в ЛР6 (задание 1): если обработчик
`EnrollmentConfirmedListener` падает **после** сохранения достижения в БД,
но **до** подтверждения сообщения (`basicAck`), RabbitMQ доставит событие
повторно (at-least-once). Без защиты это приводит к дубликату достижения.

Подтверждение из опыта «без inbox»:
- `deliveryCount = 2` — событие доставлено дважды;
- `issuedOnConfirmedCount = 2` — создано два достижения;
- в таблице `achievements` — две строки с одинаковым `source_event_id`
  (`<вставь eventId из опыта, например 51300da4-dbd4-45db-bb0a-b90ad7e69e66>`);
- `inboxCount = 0` — защиты нет.

Аналогичная проблема существует на стороне отправки: если транзакция
в `enrollment` закоммичена (состояние Saga изменено), а команда в RabbitMQ
не отправлена, сообщение теряется; если отправлена дважды — получатель
должен распознать дубль по `commandId`.

## Требования (decision drivers)

| № | Требование | Почему важно |
|---|---|---|
| R1 | Гарантия доставки «хотя бы один раз» (at-least-once) | Событие не должно теряться при сбое |
| R2 | Идемпотентная обработка на получателе | Повторная доставка не должна менять результат |
| R3 | Отсутствие распределённых транзакций (2PC/XA) | Не усложнять инфраструктуру и не блокировать сервисы |
| R4 | Атомарность: изменение состояния БД и постановка сообщения согласованы | Не бывает «состояние изменилось, а команда не ушла» |
| R5 | Устойчивость к падению после commit до ack | Воспроизведённый сбой должен быть устранён |
| R6 | Наблюдаемость | Счётчики/таблицы для подтверждения (stats, outbox, inbox) |

## Рассмотренные альтернативы

Сравнение по **одинаковым критериям** (R1–R6):

| Критерий | A. Прямая отправка в RabbitMQ | B. 2PC / XA | C. Outbox + Inbox (выбран) |
|---|---|---|---|
| R1: at-least-once | Частично: при падении после commit сообщение теряется | Да | Да |
| R2: идемпотентность | Нет (нужна отдельно) | Нет (нужна отдельно) | Да (Inbox по event_id) |
| R3: без 2PC | Да | **Нет** (нужен XA) | Да |
| R4: атомарность state+message | **Нет** | Да | Да (одна локальная транзакция) |
| R5: сбой после commit до ack | Не решает | Не решает (повтор всё равно) | Решает (Inbox) |
| Сложность реализации | Низкая | Высокая | Средняя |
| Задержка доставки | Минимальная | Высокая | +200 мс (опрос outbox) |
| Операционная нагрузка | Низкая | Высокая (XA-менеджер) | Средняя (чистка outbox/inbox) |

### A. Прямая отправка в RabbitMQ из бизнес-метода

Плюсы: просто, минимальная задержка.
Минусы: нет атомарности (R4), сообщение теряется при сбое после commit;
дубликаты при повторе (R5). **Не удовлетворяет R1, R4, R5.**

### B. Распределённые транзакции (2PC/XA)

Плюсы: атомарность между БД и брокером.
Минусы: сложно, требует XA-поддержки RabbitMQ и БД, блокировки, низкая
производительность; **не решает повторную доставку** (R5 всё равно требует
идемпотентности). **Нарушает R3, не решает R5.**

### C. Outbox + Inbox (выбран)

Плюсы: атомарность через локальную транзакцию (state + outbox_events);
отдельный релей публикует сообщения; на получателе Inbox-таблица с
уникальным `(event_id, handler_id)` гасит дубли. Удовлетворяет R1–R6.
Минусы: дополнительная задержка (~200 мс), нужно обслуживать таблицы,
сложнее отладка (смотреть и БД, и очередь).

## Принятое решение

**Выбран вариант C — Outbox в `enrollment` + Inbox в `achievement-service`.**

### Outbox (сторона отправителя, `enrollment`)

- Таблица `outbox_events`: `event_id`, `command_id`, `event_type`, `exchange_name`,
  `routing_key`, `payload`, `status` (`PENDING`/`PUBLISHED`/`UNROUTABLE`),
  `attempts`, `locked_by`, `locked_until`.
- В одной `@Transactional` транзакции с изменением `saga.state` и записью в
  `saga_transition_logs` сохраняется `outbox_events` (`PaidEnrollmentSagaService`).
- `OutboxRelayService` (`@Scheduled(fixedDelay = 200)`) выбирает `PENDING`
  с пессимистичной блокировкой и лизом, публикует в RabbitMQ, ждёт publisher
  confirm (`CorrelationData`) и помечает `PUBLISHED` только при подтверждении.
- Если приложение упало после commit — релей отправит сообщение после старта.

### Inbox (сторона получателя, `achievement-service`)

- Таблица `inbox_messages`: `event_id`, `handler_id`, `processed_at`,
  уникальное ограничение `(event_id, handler_id)`.
- `AchievementHandlerService.issueIdempotently(eventId, enrollmentId, userId, courseId)`:
  1. `pg_advisory_xact_lock(hashtext(eventId + ":" + handlerId))` — защита от гонки;
  2. проверка `inboxRepository.existsByEventIdAndHandlerId(eventId, HANDLER_CONFIRMED)`
     → если уже обработано, вернуть `false` (дубль погашен);
  3. `inboxRepository.saveAndFlush(new InboxMessageEntity(eventId, HANDLER_CONFIRMED))`;
  4. `achievementRepository.saveAndFlush(new AchievementEntity(...))`.
- `HANDLER_CONFIRMED = "achievement-confirmed-handler"`.
- Всё в одной `@Transactional` — либо и inbox-запись, и достижение, либо ничего.

### Связь с вариантом 1 (Достижения)

Inbox гарантирует, что повторная доставка `EnrollmentConfirmed` не создаёт
второе достижение (`COURSE_COMPLETED_1`). Проверка:
- опыт «без inbox»: `deliveryCount = 2`, `issuedOnConfirmedCount = 2`;
- опыт «с inbox»: `deliveryCount = 2`, `issuedOnConfirmedCount = 1`,
  `inboxCount = 1`, `duplicateSkippedCount >= 1`.

## Последствия

### Положительные

- Гарантированная доставка событий и команд (R1).
- Идемпотентность: повтор не создаёт дубликатов (R2, R5).
- Нет распределённых блокировок и 2PC (R3).
- Атомарность state + outbox в локальной транзакции (R4).
- Наблюдаемость: счётчики `outboxPending/Published`, `deliveryCount`,
  `duplicateSkippedCount`, `inboxCount`, `issuedOnConfirmedCount` (R6).

### Отрицательные

- Задержка доставки до ~200 мс (период опроса релея).
- Нужно обслуживать таблицы `outbox_events` и `inbox_messages`
  (очистка старых записей, контроль размера).
- Сложнее отладка: состояние процесса распределено между БД и RabbitMQ.
- Релей — дополнительный компонент, который нужно мониторить.

### Нейтральные / риски

- При очень большом объёме событий outbox может стать «узким местом»
  (нужно партиционирование или CDC).
- Inbox-таблица растёт; нужна политика ретеншена.

## Когда пересмотреть решение

| Условие | Что делать |
|---|---|
| Задержка релея критична (SLA < 50 мс) | Перейти на CDC (Debezium) — потоковая передача outbox-событий |
| Большой объём событий | Партиционирование/шардирование outbox и inbox |
| Требование строгого exactly-once | Более сложная координация (транзакционные очереди, идемпотентные продюсеры) |
| Появление XA-инфраструктуры и отказ от своих релеев | Пересмотреть вариант B (2PC) с идемпотентностью |
| Смена брокера (Kafka) | Outbox остаётся, меняется только релей и confirm-механика |

## Доказательства (ссылки на опыты ЛР6)

| Вывод | Доказательство |
|---|---|
| Без Inbox повтор создаёт дубликат | `GET /api/debug/stats`: `deliveryCount=2`, `issuedOnConfirmedCount=2`, `inboxCount=0`; в `achievements` — 2 строки с одним `source_event_id` |
| С Inbox дубликат гасится | `GET /api/debug/stats`: `deliveryCount=2`, `issuedOnConfirmedCount=1`, `inboxCount=1`, `duplicateSkippedCount>=1` |
| Причина — отсутствие проверки `eventId` | Дифф `AchievementHandlerService` (закомментированный блок Inbox) |
| Событие доставлено повторно | Лог `EnrollmentConfirmedListener`: `Simulated redelivery of EnrollmentConfirmed eventId=...` |

## Ссылки

- `docs/postmortem-2026-12-17-duplicate-achievement.md` — разбор инцидента (задание 3)
- `docs/lab6/no-inbox-stats.json`, `docs/lab6/with-inbox-stats.json` — выводы опытов
- Код: `OutboxRelayService.java`, `AchievementHandlerService.java`,
  `EnrollmentConfirmedListener.java`, `InboxMessageEntity.java`