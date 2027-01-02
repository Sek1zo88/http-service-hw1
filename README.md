# Домашнее задание 5. CI/CD

[![CI](https://github.com/Sek1zo88/http-service-hw1/actions/workflows/ci.yml/badge.svg?branch=main&event=push)](https://github.com/Sek1zo88/http-service-hw1/actions/workflows/ci.yml?query=branch%3Amain+event%3Apush)

**ФИО:** Виевский Роман Юрьевич

**Группа:** Б9125-02.03.01сцт

**Предметная область:** Фитнес-клуб

REST API для управления клиентами, тренерами и записями на тренировки. Доступ зависит от роли пользователя и принадлежности данных.

**Стек:** Java 25, Spring Boot 4.1.2, Spring Security, Spring Data JPA, Flyway, PostgreSQL 18.

## Требования к окружению

- Для запуска JAR нужны Java 25 и PostgreSQL 18. Для локальной базы из репозитория нужен Docker с Compose.
- Для сборки нужен JDK 25. Maven Wrapper скачает Maven при первом запуске. Для интеграционных тестов нужен запущенный Docker.
- Команды ниже рассчитаны на Bash или Git Bash в корне репозитория. В PowerShell вместо `./mvnw` используйте `.\mvnw.cmd`.

## Запуск из JAR

Откройте [успешный запуск CI в main](https://github.com/Sek1zo88/http-service-hw1/actions/workflows/ci.yml?query=branch%3Amain+event%3Apush+is%3Asuccess) и скачайте архив `gym-http-service` из раздела **Artifacts**. В корне репозитория создайте каталог для JAR.

```bash
mkdir -p target
```

Извлеките из архива файл `gym-http-service.jar` в `target/`. Запустите локальную базу. При первом запуске приложения задайте логин администратора и пароль длиной от 12 до 128 символов. Flyway автоматически применит миграции.

```bash
docker compose up -d --wait
export ADMIN_USERNAME=admin
read -rs -p 'Пароль администратора: ' ADMIN_PASSWORD
echo
export ADMIN_PASSWORD
java -jar target/gym-http-service.jar
```

Для собственной базы PostgreSQL вместо запуска Compose задайте `DB_URL` в формате JDBC, `DB_USERNAME` и `DB_PASSWORD`.

Сервис доступен по адресу `http://localhost:8080`. Для остановки нажмите Ctrl+C и выполните `docker compose down`.

## Сборка и тесты

Полная сборка запускает юнит-тесты и интеграционные тесты и создаёт `target/gym-http-service.jar`. Testcontainers поднимает отдельную PostgreSQL 18. Запускать приложение или базу через Compose для сборки не требуется.

```bash
./mvnw clean verify
```

Для запуска только модульных тестов Docker не нужен.

```bash
./mvnw test
```

## Проверка API

Для проверки API запустите сервис на тестовой базе. Во втором терминале Bash или Git Bash из корня проекта выполните команды с теми же данными администратора. Нужны `curl`, `jq` и `openssl`.

```bash
export ADMIN_USERNAME=admin
read -rs -p 'Пароль администратора: ' ADMIN_PASSWORD
echo
export ADMIN_PASSWORD
bash requests.sh
unset ADMIN_PASSWORD
```

При успехе скрипт выведет `All checks passed.` Созданные учётные записи и журнал действий останутся в базе.

## CI

GitHub Actions запускает сборку при создании, обновлении и повторном открытии pull request в `main`, а также при каждом push в `main`.

В разделе **Summary** запуска доступны сводка и список упавших тестов с причинами ошибок. В **Artifacts** хранятся отчёты `test-reports` в формате XML и TXT. После успешных проверок там же доступен `gym-http-service` с исполняемым JAR. Срок хранения артефактов — 30 дней.
