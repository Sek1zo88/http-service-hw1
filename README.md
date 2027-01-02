# Домашнее задание 4. Управление доступом

**ФИО:** Виевский Роман Юрьевич

**Группа:** Б9125-02.03.01сцт

**Предметная область:** Фитнес-клуб

REST API для управления клиентами, тренерами и записями на тренировки. Доступ зависит от роли пользователя и принадлежности данных.

**Стек:** Java 25, Spring Boot 4.1.2, Spring Security, Spring Data JPA, Flyway, PostgreSQL 18.

## Запуск

Нужны JDK 25, Maven и Docker с Compose. Запустите Docker и откройте Bash или Git Bash в корне проекта.

При первом запуске задайте логин администратора и пароль от 12 до 128 символов. Если администратор уже создан, используйте его учётные данные.

```bash
docker compose up -d --wait
export ADMIN_USERNAME=admin
read -rs -p 'Пароль администратора: ' ADMIN_PASSWORD
echo
export ADMIN_PASSWORD
mvn spring-boot:run
```

Если проект уже собран, вместо `mvn spring-boot:run` можно выполнить `java -jar target/gym-http-service-4.0.0-SNAPSHOT.jar`.

Сервис доступен по адресу `http://localhost:8080`. Для остановки нажмите Ctrl+C и выполните `docker compose down`.

## Тесты

Для запуска всех тестов нужен работающий Docker. Testcontainers создаст отдельную базу PostgreSQL. Запускать приложение вручную не требуется.

```bash
mvn test
```

Для запуска только модульных тестов Docker не нужен.

```bash
mvn "-Dtest=GymServiceTest,AccessPolicyTest,RegistrationServiceTest,LoginLimiterTest" test
```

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
