# API Gateway

Единая точка входа для REST API микросервисов. Сервис маршрутизирует запросы через Spring Cloud Gateway, находит адреса микросервисов через Eureka и защищает вызовы с помощью Circuit Breaker (Resilience4j).

## Архитектура

```text
Клиент
  │
  ▼
API Gateway :8082
  ├── /api/users/** ──────────► lb://user-service :8080
  └── /api/notifications/** ──► lb://notification-service :8081

API Gateway получает настройки из Config Server :8888
и находит экземпляры сервисов через Eureka :8761
```

## Возможности

- Маршрутизация запросов к `user-service` по пути `/api/users/**`.
- Маршрутизация запросов к `notification-service` по пути `/api/notifications/**`.
- Определение адресов сервисов через Service Discovery (`lb://user-service`, `lb://notification-service`).
- Circuit Breaker с fallback-ответом `503 Service Unavailable`.
- Загрузка маршрутов и настроек из Config Server.
- Регистрация в Eureka.
- Сохранение заголовка `Host`, чтобы HATEOAS-ссылки в ответах указывали на Gateway.

## Используемые технологии

- **Java 21** - язык программирования.
- **Maven** - сборка проекта и управление зависимостями.
- **Spring Boot 4.2.0** - основной фреймворк.
- **Spring Cloud 2026.0.0** - интеграция с микросервисной инфраструктурой.
- **Spring Cloud Gateway** - маршрутизация HTTP-запросов.
- **Spring Cloud Netflix Eureka Client** - регистрация в Service Discovery.
- **Spring Cloud Config Client** - получение внешней конфигурации.
- **Spring Cloud Circuit Breaker + Resilience4j** - обработка недоступности сервисов и таймаутов.
- **JUnit 5 и WebTestClient** - тестирование маршрутизации и fallback.

## Порты и адреса

| Компонент | Адрес |
|---|---|
| API Gateway | `http://localhost:8082` |
| Eureka Dashboard | `http://localhost:8761/` |
| Config Server | `http://localhost:8888` |
| user-service | `http://localhost:8080` |
| notification-service | `http://localhost:8081` (Kafka consumer, без публичного REST API) |

Порт Gateway и маршруты задаются во внешней конфигурации `config-server/config-repo/api-gateway.yml`.

## Маршруты

| Маршрут | Целевой сервис | Circuit Breaker | Fallback |
|---|---|---|---|
| `/api/users/**` | `lb://user-service` | `userServiceCircuitBreaker` | `/fallback/users` |
| `/api/notifications/**` | `lb://notification-service` | `notificationServiceCircuitBreaker` | `/fallback/notification-service` |

## Circuit Breaker

Для каждого маршрута настроен фильтр `CircuitBreaker`:

- `user-service` - `userServiceCircuitBreaker`, fallback `/fallback/users`;
- `notification-service` - `notificationServiceCircuitBreaker`, fallback `/fallback/notification-service`.

Параметры Resilience4j заданы в `Resilience4jConfiguration`:

- таймаут вызова - 5 секунд;
- окно для расчёта ошибок - 10 вызовов;
- порог ошибок - 50%;
- время в открытом состоянии - 10 секунд;
- разрешённых вызовов в полуоткрытом состоянии - 3.

Если целевой сервис недоступен или не ответил вовремя, Gateway возвращает `503 Service Unavailable` с JSON:

```json
{
  "error": "User service is temporarily unavailable"
}
```

Обычные HTTP-ответы `400`, `404` и `409` от `user-service` передаются клиенту без изменений и не заменяются на `503`.

## Запуск

### Порядок запуска

1. Запустить `discovery-server` (порт `8761`).
2. Запустить `config-server` (порт `8888`).
3. Запустить `user-service` (порт `8080`) с переменными окружения `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`.
4. При необходимости запустить `notification-service` (порт `8081`) с переменными окружения `DB_PASSWORD`, `MAIL_USERNAME`, `MAIL_PASSWORD`.
5. Запустить `api-gateway`.

Для запуска `api-gateway` из его корневой папки:

```powershell
.\mvnw.cmd spring-boot:run
```

Или запустить класс `ApiGatewayApplication` через IntelliJ IDEA.

Gateway не требует собственных переменных окружения, кроме стандартных переменных окружения Config Server/Eureka при необходимости. Основные настройки загружаются из `http://localhost:8888`.

## Примеры запросов через Gateway

Базовый адрес: `http://localhost:8082`

### Получить всех пользователей

```powershell
curl.exe http://localhost:8082/api/users
```

### Получить пользователя по ID

```powershell
curl.exe http://localhost:8082/api/users/1
```

### Создать пользователя

```powershell
curl.exe -X POST http://localhost:8082/api/users `
  -H "Content-Type: application/json" `
  -d '{"name":"Ivan","email":"ivan@example.com","age":25}'
```

### Обновить пользователя

```powershell
curl.exe -X PUT http://localhost:8082/api/users/1 `
  -H "Content-Type: application/json" `
  -d '{"name":"Ivan Updated","email":"ivan.updated@example.com","age":26}'
```

### Удалить пользователя

```powershell
curl.exe -X DELETE http://localhost:8082/api/users/1
```

Через Gateway сохраняются исходные ответы `user-service`, включая HATEOAS-ссылки и коды ошибок `400`, `404`, `409`.

## Запуск тестов

```powershell
.\mvnw.cmd test
```

Тесты проверяют:

- маршрутизацию `GET` и `POST` запросов через Gateway с использованием Service Discovery;
- сохранение заголовка `Host` для HATEOAS-ссылок;
- прохождение ответов `400`, `404` и `409` без замены на `503`;
- отсутствие ложных ответов `503` при успешной обработке запросов;
- возврат fallback-ответа `503` с JSON `{"error":"User service is temporarily unavailable"}` при недоступности `user-service`.

## Структура проекта

```text
api-gateway/
├── src/
│   ├── main/
│   │   ├── java/com/example/apigateway/
│   │   │   ├── config/
│   │   │   │   └── Resilience4jConfiguration.java
│   │   │   ├── controller/
│   │   │   │   └── FallbackController.java
│   │   │   └── ApiGatewayApplication.java
│   │   └── resources/
│   │       └── application.properties
│   └── test/
│       ├── java/com/example/apigateway/
│       │   ├── ApiGatewayRoutingTest.java
│       │   └── ApiGatewayFallbackTest.java
│       └── resources/
│           └── application.properties
├── pom.xml
├── README.md
└── .gitignore
```

## Связанные проекты

- **discovery-server** - Eureka Server для регистрации и обнаружения сервисов.
- **config-server** - Config Server с внешними настройками сервисов.
- **user-service** - REST API для управления пользователями.
- **notification-service** - обработка событий из Kafka и отправка email.
