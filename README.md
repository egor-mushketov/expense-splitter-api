# Expense Splitter API

REST API сервис «Распределение общих расходов» (аналог Splitwise) на Java 21 и Spring Boot 3.4 со встроенной базой данных H2 in-memory.

## Технологический стек
- **Язык:** Java 21 (`record` для DTO, без Lombok)
- **Фреймворк:** Spring Boot 3.4.13 (Web, Data JPA, Validation)
- **База данных:** H2 in-memory (`jdbc:h2:mem:expensesplitter;DB_CLOSE_DELAY=-1`)
- **Сборка и тесты:** Maven, JUnit 5, MockMvc
- **Контейнеризация и CI/CD:** Docker (multi-stage), GitHub Actions, GHCR, GitHub Pages (Swagger UI)

## Основные возможности
- Создание и удаление групп расходов, добавление участников (уникальность имён без учёта регистра и пробелов).
- Добавление и удаление трат с произвольным составом участников.
- Фиксация погашений долгов (`Settlement`) между участниками.
- Точный расчёт долей с распределением остатка копеек по `id ASC` и жадный алгоритм минимизации количества переводов (`DebtCalculator`).
- Поддержка CORS и Private Network Access (`Access-Control-Allow-Private-Network: true`) для запросов из HTTPS-приложений (например, GitHub Pages) к локальному бэкенду.
- Предзагрузка демонстрационной группы «Поездка в горы» при старте (отключается свойством `app.demo-data.enabled=false`).

## Основные эндпоинты
- `GET /api/health` — проверка состояния (`{"status": "UP"}`)
- `GET /api/groups` — список групп
- `POST /api/groups` — создание группы
- `GET /api/groups/{id}` — детали группы
- `DELETE /api/groups/{id}` — удаление группы
- `POST /api/groups/{id}/participants` — добавление участника
- `POST /api/groups/{id}/expenses` — добавление траты
- `DELETE /api/groups/{id}/expenses/{expenseId}` — удаление траты
- `POST /api/groups/{id}/settlements` — фиксация погашения долга
- `GET /api/groups/{id}/balances` — расчёт балансов и оптимальных переводов

Интерактивная документация Swagger UI (GitHub Pages): https://egor-mushketov.github.io/expense-splitter-api/

Исходная спецификация OpenAPI 3.0.3 и шаблон страницы находятся в папке `docs/` (`docs/openapi.yaml` и `docs/index.html`).

## Локальный запуск и тестирование

Требуются JDK 21 и Maven 3.9+.

```bash
# Запуск всех тестов (юнит + интеграционные)
mvn -B test

# Локальный запуск сервера на порту 8080
mvn spring-boot:run
```

## Запуск в Docker

Локальная сборка и запуск одной командой:

```bash
docker build -t expense-splitter-api:local .
docker run --rm -p 8080:8080 expense-splitter-api:local
```

Запуск готового образа из GitHub Container Registry:

```bash
docker run --rm -p 8080:8080 ghcr.io/egor-mushketov/expense-splitter-api:latest
```

После запуска сервис доступен по адресу `http://localhost:8080/api/health`.
