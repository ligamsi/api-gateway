# Запуск системы через Docker Compose

Корневой `docker-compose.yml` находится в репозитории `api-gateway` и поднимает все компоненты микросервисной системы:

- `postgres` — PostgreSQL 17 с базами `user_service` и `notification_service`;
- `kafka` — Apache Kafka 4.1.1 (KRaft);
- `discovery-server` — Eureka Server, порт `8761`;
- `config-server` — Config Server, порт `8888`, конфигурация монтируется из `../config-server/config-repo`;
- `user-service` — REST API, порт `8080`;
- `notification-service` — Kafka consumer и отправка email, порт `8081`;
- `api-gateway` — Spring Cloud Gateway, порт `8082`.


## Сборка и запуск

Выполнять из корня `api-gateway`:

```powershell
docker compose build
docker compose up -d
docker compose ps
```

Порядок запуска обеспечивается `depends_on` и healthcheck-ами: PostgreSQL, Kafka и Eureka → Config Server → `user-service` и `notification-service` → API Gateway.

## Логи и остановка

```powershell
docker compose logs -f
docker compose logs -f api-gateway
docker compose logs -f user-service
docker compose logs -f notification-service
docker compose stop
docker compose down
docker compose down -v
```

## Проверка

```powershell
curl.exe http://localhost:8761/eureka/apps
curl.exe http://localhost:8888/user-service/default
curl.exe http://localhost:8082/api/users
```

CRUD через Gateway:

```powershell
curl.exe -X POST http://localhost:8082/api/users `
  -H "Content-Type: application/json" `
  -d '{"name":"Ivan","email":"ivan@example.com","age":25}'

curl.exe http://localhost:8082/api/users/1

curl.exe -X DELETE http://localhost:8082/api/users/1
```

## Dockerfile-ы


- `api-gateway/Dockerfile`
- `discovery-server/Dockerfile`
- `config-server/Dockerfile`
- `user-service/Dockerfile`
- `notification-service/Dockerfile`

Сборка multi-stage: Maven + JDK 21 для сборки jar, затем JRE 21 для запуска. При запуске из `api-gateway` пути сборки указывают на соседние репозитории.
