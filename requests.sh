#!/usr/bin/env bash

set -u

BASE_URL="${BASE_URL:-http://localhost:8080}"

extract_id() {
  sed -n 's/.*"id":"\([^"]*\)".*/\1/p'
}

section() {
  printf '\n\n======================================================================\n'
  printf '=== %s ===\n' "$1"
  printf '======================================================================\n'
}

section "1. Создаем тренера А по Кроссфиту (вместимость 1): 201"
TRAINER_A_RESPONSE=$(curl -sS -X POST "$BASE_URL/trainers" \
  -H "Content-Type: application/json" \
  -d '{"name":"Иван","specialty":"Crossfit","maxCapacity":1}')
printf '%s\n' "$TRAINER_A_RESPONSE"
TRAINER_A_ID=$(printf '%s' "$TRAINER_A_RESPONSE" | extract_id)

section "2. Создаем тренера Б по Йоге (вместимость 2): 201"
TRAINER_B_RESPONSE=$(curl -sS -X POST "$BASE_URL/trainers" \
  -H "Content-Type: application/json" \
  -d '{"name":"Анна","specialty":"Yoga","maxCapacity":2}')
printf '%s\n' "$TRAINER_B_RESPONSE"
TRAINER_B_ID=$(printf '%s' "$TRAINER_B_RESPONSE" | extract_id)

section "3. Создаем Клиента с Базовым абонементом: 201"
CLIENT_BASIC_RESPONSE=$(curl -sS -X POST "$BASE_URL/clients" \
  -H "Content-Type: application/json" \
  -d '{"name":"Олег","type":"BASIC"}')
printf '%s\n' "$CLIENT_BASIC_RESPONSE"
CLIENT_BASIC_ID=$(printf '%s' "$CLIENT_BASIC_RESPONSE" | extract_id)

section "4. Создаем Клиента с Премиум абонементом: 201"
CLIENT_PREMIUM_RESPONSE=$(curl -sS -X POST "$BASE_URL/clients" \
  -H "Content-Type: application/json" \
  -d '{"name":"Мария","type":"PREMIUM"}')
printf '%s\n' "$CLIENT_PREMIUM_RESPONSE"
CLIENT_PREMIUM_ID=$(printf '%s' "$CLIENT_PREMIUM_RESPONSE" | extract_id)

section "5. Получение полных списков тренеров и клиентов без фильтрации (со связями): 200"
curl -i -sS "$BASE_URL/trainers"
printf '\n\n'
curl -i -sS "$BASE_URL/clients"

section "6. Получение тренера и клиента по ID: 200"
curl -i -sS "$BASE_URL/trainers/$TRAINER_A_ID"
printf '\n\n'
curl -i -sS "$BASE_URL/clients/$CLIENT_BASIC_ID"

section "7. Фильтрация: Получаем тренеров по Кроссфиту без учета регистра: 200"
curl -i -sS "$BASE_URL/trainers?specialty=crossfit"

section "8. Фильтрация: Получаем клиентов по типу абонемента без учета регистра: 200"
curl -i -sS "$BASE_URL/clients?type=basic"

section "9. БИЗНЕС-ОПЕРАЦИЯ: Базовый клиент записывается к Тренеру А с заметкой: 201"
BOOKING_1_RESPONSE=$(curl -sS -X POST "$BASE_URL/clients/$CLIENT_BASIC_ID/book?trainerId=$TRAINER_A_ID" \
  -H "Content-Type: application/json" \
  -d '{"notes":"Первая тренировка по кроссфиту"}')
printf '%s\n' "$BOOKING_1_RESPONSE"
BOOKING_1_ID=$(printf '%s' "$BOOKING_1_RESPONSE" | extract_id)

section "10. Просмотр записи по ID и связанных данных у клиента и тренера: 200"
curl -i -sS "$BASE_URL/bookings/$BOOKING_1_ID"
printf '\n\n'
curl -i -sS "$BASE_URL/clients/$CLIENT_BASIC_ID"
printf '\n\n'
curl -i -sS "$BASE_URL/trainers/$TRAINER_A_ID"

section "11. БИЗНЕС-ПРАВИЛО 1: Базовый клиент пытается записаться второй раз: 409"
curl -i -sS -X POST "$BASE_URL/clients/$CLIENT_BASIC_ID/book?trainerId=$TRAINER_B_ID"

section "12. БИЗНЕС-ПРАВИЛО 2: Премиум клиент пытается записаться к Тренеру А, но мест нет: 409"
curl -i -sS -X POST "$BASE_URL/clients/$CLIENT_PREMIUM_ID/book?trainerId=$TRAINER_A_ID"

section "13. Изменение записи (PUT с version): обновляем заметку и переносим к Тренеру Б: 200"
curl -i -sS -X PUT "$BASE_URL/bookings/$BOOKING_1_ID" \
  -H "Content-Type: application/json" \
  -d "{\"trainerId\":\"$TRAINER_B_ID\",\"notes\":\"Переведен на йогу\",\"version\":0}"

section "14. ОПТИМИСТИЧЕСКАЯ БЛОКИРОВКА: Повторный PUT записи с устаревшей version=0: 409"
curl -i -sS -X PUT "$BASE_URL/bookings/$BOOKING_1_ID" \
  -H "Content-Type: application/json" \
  -d "{\"trainerId\":\"$TRAINER_B_ID\",\"notes\":\"Устаревшая правка\",\"version\":0}"

section "15. БИЗНЕС-ОПЕРАЦИЯ: Премиум клиент записывается к Тренеру Б: 201"
BOOKING_2_RESPONSE=$(curl -sS -X POST "$BASE_URL/clients/$CLIENT_PREMIUM_ID/book?trainerId=$TRAINER_B_ID" \
  -H "Content-Type: application/json" \
  -d '{"notes":"Вечерняя группа"}')
printf '%s\n' "$BOOKING_2_RESPONSE"

section "16. БИЗНЕС-ПРАВИЛО 3: Попытка записаться к одному тренеру дважды: 409"
curl -i -sS -X POST "$BASE_URL/clients/$CLIENT_PREMIUM_ID/book?trainerId=$TRAINER_B_ID"

section "17. Обновление данных тренера и клиента (PUT с version=0 -> 200) и конфликт версий (409)"
curl -i -sS -X PUT "$BASE_URL/trainers/$TRAINER_B_ID" \
  -H "Content-Type: application/json" \
  -d '{"name":"Анна Иванова","specialty":"Yoga","maxCapacity":2,"version":0}'
printf '\n\n'
curl -i -sS -X PUT "$BASE_URL/trainers/$TRAINER_B_ID" \
  -H "Content-Type: application/json" \
  -d '{"name":"Анна Устаревшая","specialty":"Yoga","maxCapacity":2,"version":0}'
printf '\n\n'
curl -i -sS -X PUT "$BASE_URL/clients/$CLIENT_BASIC_ID" \
  -H "Content-Type: application/json" \
  -d '{"name":"Олег Петров","type":"BASIC","version":0}'

section "18. Запрет ручной деактивации тренера с активными записями: 409"
curl -i -sS -X PUT "$BASE_URL/trainers/$TRAINER_B_ID" \
  -H "Content-Type: application/json" \
  -d '{"name":"Анна Иванова","specialty":"Yoga","maxCapacity":2,"active":false}'

section "19. ТРАНЗАКЦИОННЫЙ ПЕРЕНОС (ОШИБКА 409): У Тренера А мест 1 < 2 — полный откат"
curl -i -sS -X POST "$BASE_URL/trainers/$TRAINER_B_ID/transfer-bookings?toTrainerId=$TRAINER_A_ID"
printf '\n\n'
curl -i -sS "$BASE_URL/trainers/$TRAINER_B_ID"

section "20. ТРАНЗАКЦИОННЫЙ ПЕРЕНОС (УСПЕХ 200): Создаем Тренера В (вместимость 3) и переносим записи Б -> В"
TRAINER_C_RESPONSE=$(curl -sS -X POST "$BASE_URL/trainers" \
  -H "Content-Type: application/json" \
  -d '{"name":"Виктор","specialty":"Yoga","maxCapacity":3}')
printf '%s\n' "$TRAINER_C_RESPONSE"
TRAINER_C_ID=$(printf '%s' "$TRAINER_C_RESPONSE" | extract_id)
printf '\n'
curl -i -sS -X POST "$BASE_URL/trainers/$TRAINER_B_ID/transfer-bookings?toTrainerId=$TRAINER_C_ID"

section "21. PUT деактивированного Тренера Б без поля active сохраняет active=false (200), запись к нему -> 409"
curl -i -sS -X PUT "$BASE_URL/trainers/$TRAINER_B_ID" \
  -H "Content-Type: application/json" \
  -d '{"name":"Анна Иванова (отпуск)","specialty":"Yoga","maxCapacity":2}'
printf '\n\n'
CLIENT_NEW_RESPONSE=$(curl -sS -X POST "$BASE_URL/clients" \
  -H "Content-Type: application/json" \
  -d '{"name":"Дмитрий","type":"BASIC"}')
printf '%s\n' "$CLIENT_NEW_RESPONSE"
CLIENT_NEW_ID=$(printf '%s' "$CLIENT_NEW_RESPONSE" | extract_id)
printf '\n'
curl -i -sS -X POST "$BASE_URL/clients/$CLIENT_NEW_ID/book?trainerId=$TRAINER_B_ID"

section "22. Отмена конкретной записи освобождает место и лимит (DELETE /bookings): 204"
curl -i -sS -X DELETE "$BASE_URL/bookings/$BOOKING_1_ID"
printf '\n\n'
curl -i -sS "$BASE_URL/clients/$CLIENT_BASIC_ID"

section "23. БИЗНЕС-ПРАВИЛО 4: Понижение вместимости тренера ниже текущих записей: 409"
curl -i -sS -X POST "$BASE_URL/clients/$CLIENT_NEW_ID/book?trainerId=$TRAINER_C_ID"
printf '\n\n'
curl -i -sS -X PUT "$BASE_URL/trainers/$TRAINER_C_ID" \
  -H "Content-Type: application/json" \
  -d '{"name":"Виктор","specialty":"Yoga","maxCapacity":1}'

section "24. БИЗНЕС-ПРАВИЛО 5: Запрет понижения абонемента клиента ниже текущих записей: 409"
curl -i -sS -X POST "$BASE_URL/clients/$CLIENT_PREMIUM_ID/book?trainerId=$TRAINER_A_ID"
printf '\n\n'
curl -i -sS -X PUT "$BASE_URL/clients/$CLIENT_PREMIUM_ID" \
  -H "Content-Type: application/json" \
  -d '{"name":"Мария","type":"BASIC"}'

section "25. Удаление клиента освобождает место у Тренера В (409 -> DELETE 204 -> GET 200 -> 201)"
curl -i -sS -X POST "$BASE_URL/clients/$CLIENT_BASIC_ID/book?trainerId=$TRAINER_C_ID"
printf '\n\n'
CLIENT_EXTRA_RESPONSE=$(curl -sS -X POST "$BASE_URL/clients" \
  -H "Content-Type: application/json" \
  -d '{"name":"Елизавета","type":"BASIC"}')
printf '%s\n' "$CLIENT_EXTRA_RESPONSE"
CLIENT_EXTRA_ID=$(printf '%s' "$CLIENT_EXTRA_RESPONSE" | extract_id)
printf '\n'
curl -i -sS -X POST "$BASE_URL/clients/$CLIENT_EXTRA_ID/book?trainerId=$TRAINER_C_ID"
printf '\n\n'
curl -i -sS -X DELETE "$BASE_URL/clients/$CLIENT_NEW_ID"
printf '\n\n'
curl -i -sS "$BASE_URL/trainers/$TRAINER_C_ID"
printf '\n\n'
curl -i -sS -X POST "$BASE_URL/clients/$CLIENT_EXTRA_ID/book?trainerId=$TRAINER_C_ID"

section "26. Удаление тренера В каскадно удаляет его записи без нарушения целостности: 204"
curl -i -sS -X DELETE "$BASE_URL/trainers/$TRAINER_C_ID"
printf '\n\n'
curl -i -sS "$BASE_URL/clients/$CLIENT_BASIC_ID"

section "27. ОШИБКИ 404: Несуществующие ресурсы и префиксные пути /trainersx, /clientsx"
curl -i -sS "$BASE_URL/trainers/invalid-id-123"
printf '\n\n'
curl -i -sS "$BASE_URL/clients/invalid-id-123"
printf '\n\n'
curl -i -sS "$BASE_URL/bookings/invalid-id-123"
printf '\n\n'
curl -i -sS "$BASE_URL/trainersx"
printf '\n\n'
curl -i -sS "$BASE_URL/clientsx"

section "28. ПРОВЕРКА ВАЛИДАЦИИ: Пустое имя и некорректная вместимость (0 и -1): 400"
curl -i -sS -X POST "$BASE_URL/trainers" \
  -H "Content-Type: application/json" \
  -d '{"name":" ","specialty":"Yoga","maxCapacity":1}'
printf '\n\n'
curl -i -sS -X POST "$BASE_URL/trainers" \
  -H "Content-Type: application/json" \
  -d '{"name":"Ошибочный","specialty":"Crossfit","maxCapacity":0}'
printf '\n\n'
curl -i -sS -X POST "$BASE_URL/trainers" \
  -H "Content-Type: application/json" \
  -d '{"name":"Ошибочный","specialty":"Crossfit","maxCapacity":-1}'

section "29. ПРОВЕРКА ВАЛИДАЦИИ: Неизвестный тип абонемента, некорректный JSON, null и параметры: 400"
curl -i -sS -X POST "$BASE_URL/clients" \
  -H "Content-Type: application/json" \
  -d '{"name":"Иван","type":"UNKNOWN"}'
printf '\n\n'
curl -i -sS "$BASE_URL/clients?type=UNKNOWN"
printf '\n\n'
curl -i -sS -X POST "$BASE_URL/trainers" \
  -H "Content-Type: application/json" \
  -d '{"name":"Сломанный JSON","maxCapacity":}'
printf '\n\n'
curl -i -sS -X POST "$BASE_URL/trainers" \
  -H "Content-Type: application/json" \
  -d 'null'
printf '\n\n'
curl -i -sS -X POST "$BASE_URL/clients/$CLIENT_EXTRA_ID/book"
printf '\n\n'
curl -i -sS -X POST "$BASE_URL/trainers/$TRAINER_A_ID/transfer-bookings"

section "30. ПРОВЕРКА HTTP-ОШИБОК: 405, 406, 413 и 415"
curl -i -sS -X DELETE "$BASE_URL/trainers"
printf '\n\n'
curl -i -sS -H "Accept: application/xml" "$BASE_URL/trainers"
printf '\n\n'
{
  printf '{"name":"'
  head -c 70000 /dev/zero | tr '\0' 'a'
  printf '","specialty":"Crossfit","maxCapacity":1}'
} | curl -i -sS -X POST "$BASE_URL/trainers" \
  -H "Content-Type: application/json" \
  --data-binary @-
printf '\n\n'
curl -i -sS -X POST "$BASE_URL/trainers" \
  -H "Content-Type: text/plain" \
  -d '{"name":"Иван","specialty":"Crossfit","maxCapacity":1}'
printf '\n'