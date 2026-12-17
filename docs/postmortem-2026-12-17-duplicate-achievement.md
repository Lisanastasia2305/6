# Постмортем: дублирование достижения при повторной доставке EnrollmentConfirmed

- **Дата инцидента:** 2026-12-17
- **Дата разбора:** 2026-12-17
- **Статус:** Final
- **Автор:** Старостина/Backend developer
- **Связанный ADR:** `docs/adr/0001-outbox-inbox.md`
- **Вариант:** 1 (Достижения)
- **Сервис:** `achievement-service`
- **Событие:** `EnrollmentConfirmed` (`eventId = 51300da4-dbd4-45db-bb0a-b90ad7e69e66`)

## 1. Сводка

При повторной доставке события `EnrollmentConfirmed` (сценарий «падение
обработчика после commit, но до ack») сервис `achievement-service` **без
Inbox-защиты** создал два одинаковых достижения `COURSE_COMPLETED_1` для
одного `enrollmentId`. После включения Inbox повторная доставка гасится:
достижение выдаётся один раз.

## 2. Влияние на пользователя

| Аспект | Описание |
|---|---|
| Что увидел пользователь | Два достижения `COURSE_COMPLETED_1` за один курс вместо одного |
| Затронутые пользователи | 1 (`userId = 101`) в учебном стенде |
| Затронутая функция варианта | Выдача достижений после `CONFIRMED` (Вариант 1) |
| Потеря данных | Нет; данные не потеряны, но нарушена бизнес-логика «одно достижение за курс» |
| Влияние на API 2.0 | `achievementAvailable` остаётся `true`, но список `GET /api/achievements` содержит дубликат |

> В продакшене влияние могло бы быть шире: дубликаты в списке достижений,
> некорректная статистика, письма/уведомления о достижении дважды.
> **Это гипотеза** (не проверялась на реальной нагрузке) — см. раздел 9.

## 3. Временная шкала (UTC)

Точные моменты взяты из `createdAt` достижений (`achievements`), логов
`EnrollmentConfirmedListener` и `GET /api/debug/stats`. Часовой пояс — **UTC**
(в логах Spring Boot и PostgreSQL время в UTC, суффикс `Z`).

| Время (UTC) | Событие |
|---|---|
| `2026-12-17T02:36:5xZ` | Запущена платная запись `SUCCESS` (`POST /api/enrollments/paid`), Saga стартовала |
| `2026-12-17T02:36:54.629Z` | Первая обработка `EnrollmentConfirmed`: достижение `id=9` сохранено (`createdAt` из `achievements`) |
| сразу после сохранения | Обработчик падает до `basicAck` (симуляция `crashBeforeAckOnce=true`) → `basicNack(requeue=true)` |
| +~0–1 с | RabbitMQ повторно доставляет `EnrollmentConfirmed` с тем же `eventId = 51300da4-...` |
| вторая доставка | Без Inbox: сохранено второе достижение с тем же `sourceEventId` |
| `2026-12-17T02:36:5xZ` | Обнаружено: `GET /api/debug/stats` → `deliveryCount=2`, `issuedOnConfirmedCount=2`, `inboxCount=0` |

## 4. Обнаружение

| Способ | Что показало |
|---|---|
| Ручная проверка `GET /api/debug/stats` | `deliveryCount = 2`, `issuedOnConfirmedCount = 2`, `inboxCount = 0` |
| `GET /api/achievements` | Два элемента с одинаковым `achievementCode = COURSE_COMPLETED_1` и одинаковым `sourceEventId` |
| SQL `SELECT ... FROM achievements` | Две строки с одним `source_event_id` |
| Логи `achievement-service` | `Simulated redelivery of EnrollmentConfirmed eventId=...` |

**Как обнаруживать в продакшене (предложение):**
- алерт на `issuedOnConfirmedCount > 1` для одного `enrollmentId` / `sourceEventId`;
- алерт на `inboxCount == 0` при `deliveryCount > 1`;
- уникальный индекс на `(enrollment_id, achievement_code)` как страховка на уровне БД.

> Алерты — **предложение**, не проверялись в рамках ЛР (см. раздел 9).

## 5. Причина

### Техническая причина

В `AchievementHandlerService.issueIdempotently(...)` **отсутствовала проверка
идемпотентности**: перед сохранением достижения не проверялось, было ли уже
обработано событие с данным `eventId`. В опыте «без inbox» блок

```java
if (inboxRepository.existsByEventIdAndHandlerId(eventId, HANDLER_CONFIRMED)) {
    return false;
}
inboxRepository.saveAndFlush(new InboxMessageEntity(eventId, HANDLER_CONFIRMED));