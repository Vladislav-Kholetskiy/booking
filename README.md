# Hotel Booking Platform (Microservices)

Микросервисное приложение для управления отелями и номерами и создания бронирований с двухшаговой согласованностью между сервисами (Saga с компенсацией), JWT-аутентификацией и разграничением ролей.

Проект реализован на Spring Boot 3.5.x и Spring Cloud с использованием API Gateway и Eureka Service Discovery.

---

## Состав системы

Система состоит из четырёх независимых Spring Boot приложений:

- **Eureka Server (`eureka-server`)**  
  Реестр сервисов (Service Discovery), обеспечивающий динамическое обнаружение микросервисов.

- **API Gateway (`api-gateway`)**  
  Шлюз на Spring Cloud Gateway:
  - маршрутизация `/api/**` запросов в backend-сервисы;
  - проксирование JWT;
  - сквозная корреляция запросов через `X-Request-Id`.

- **Hotel Service (`hotel-service`)**  
  Микросервис управления отелями и номерами:
  - CRUD отелей и номеров;
  - проверка доступности номеров по датам;
  - статистика загруженности (`timesBooked`);
  - internal-эндпойнты для подтверждения и компенсации бронирований.

- **Booking Service (`booking-service`)**  
  Микросервис бронирований:
  - регистрация и авторизация пользователей (JWT);
  - создание и управление бронированиями;
  - реализация Saga для согласованности с Hotel Service;
  - идемпотентность операций.

Каждый сервис использует **in-memory базу данных H2** и запускается независимо.

---

## Архитектура и согласованность данных

Создание бронирования реализовано как **последовательность локальных транзакций** (без распределённых XA-транзакций):

1. Booking Service создаёт бронирование в статусе `PENDING`.
2. Booking Service вызывает Hotel Service  
   `POST /api/rooms/{id}/confirm-availability`:
   - если номер доступен — создаётся временная блокировка (HOLD);
   - при конфликте дат возвращается `409 Conflict`.
3. При успешном подтверждении:
   - бронирование переводится в `CONFIRMED`;
   - вызывается `POST /api/rooms/{id}/commit`, увеличивающий `timesBooked`.
4. При ошибке, таймауте или исчерпании retry:
   - бронирование переводится в `CANCELLED`;
   - выполняется компенсация `POST /api/rooms/{id}/release`.

---

## Идемпотентность и конкурентный доступ

- Все ключевые операции используют заголовок **`X-Request-Id`**.
- Повторный запрос с тем же `X-Request-Id`:
  - не создаёт дубликатов бронирований;
  - не приводит к повторному изменению состояния номера.
- При конкурентных попытках бронирования одного номера на пересекающиеся даты:
  - один запрос завершается успешно (`201`);
  - остальные получают `409 Conflict`.

---

## Технологии

- Java 17  
- Spring Boot 3.5.8  
- Spring Cloud 2025.0.1 (Gateway, Eureka)  
- Spring Data JPA + H2  
- Spring Security + JWT (Resource Server)  
- Resilience4j (Retry / Timeout)  
- Lombok, MapStruct  
- Swagger / OpenAPI (springdoc)

---

## Предзаполнение данных

В **Booking Service** реализован `DataInitializer`, который при старте гарантирует наличие администратора:

- **username:** `admin`  
- **password:** `admin`  
- **role:** `ADMIN`

Это позволяет сразу выполнять административные операции и запускать E2E-сценарии.

---

## Безопасность и роли

JWT-аутентификация, срок действия токена — 1 час.

Роли:
- **USER** — пользовательские операции (создание и просмотр бронирований).
- **ADMIN** — управление отелями, номерами и пользователями.
- **SERVICE** — internal-взаимодействие между сервисами.

Каждый сервис самостоятельно валидирует JWT (Resource Server).

HTTP-статусы:
- `401 Unauthorized` — нет или невалидный токен;
- `403 Forbidden` — недостаточно прав.

---

## Основные эндпойнты

### Booking Service (через Gateway)

**Аутентификация**
- `POST /api/user/register`
- `POST /api/user/auth`

**Бронирования**
- `POST /api/bookings`
- `GET /api/bookings`
- `GET /api/bookings/{id}`
- `DELETE /api/bookings/{id}`

### Hotel Service (через Gateway)

**Отели**
- `POST /api/hotels` (ADMIN)
- `GET /api/hotels`

**Номера**
- `POST /api/rooms` (ADMIN)
- `GET /api/rooms`
- `GET /api/rooms/recommend`
- `PATCH /api/rooms/{id}` (ADMIN)
- `DELETE /api/rooms/{id}` (ADMIN)
- `GET /api/rooms/stats` (ADMIN)

**Internal (не публикуются наружу)**
- `POST /api/rooms/{id}/confirm-availability`
- `POST /api/rooms/{id}/commit`
- `POST /api/rooms/{id}/release`

---

## Сборка и запуск

### Сборка проекта
```bash
mvn clean package
mvn -pl eureka-server spring-boot:run
mvn -pl api-gateway spring-boot:run
mvn -pl hotel-service spring-boot:run
mvn -pl booking-service spring-boot:run
```

### Проверка доступности
```bash
GET http://localhost:8080/actuator/health
GET http://localhost:8080/api/hotels/ping
GET http://localhost:8080/api/bookings/ping
```

## Тестирование

### JUnit / Integration tests

```bash
mvn test
```

### E2E-тесты (PowerShell)
В репозитории присутствуют готовые скрипты сквозного тестирования через Gateway:
```bash
.\full-e2e.ps1
.\full-e2e-admin-v2.ps1
.\full-e2e-extended.ps1
```

### Скрипты проверяют:

- **регистрацию и аутентификацию;**
- **CRUD отелей и номеров;**
- **создание бронирований;**
- **идемпотентность (X-Request-Id);**
- **конкурентные бронирования (201 + 409);**
- **компенсацию и отмену;**
- **RBAC и негативные сценарии.**

## Обработка ошибок и логирование

- **Централизованная обработка ошибок (ApiError);**
- **Корреляция логов через X-Request-Id;**
- **Логируются ключевые шаги саги и компенсации.**
