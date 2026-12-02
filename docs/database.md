# Структура бази даних (до п. 2.1)

Кожен вузол автономний і має власну базу SQLite: `%APPDATA%\Archiver\archiver.db` у Windows або
`~/.archiver/archiver.db` в інших ОС. Схему створює міграція Flyway
[`V1__init.sql`](../archiver-core/src/main/resources/db/migration/V1__init.sql).

У базі зберігаються лише метадані. Записи архіву (`ArchiveEntry`) щоразу читаються з файлу.
Дати зберігаються як текст ISO-8601, логічні значення — як 0/1, переліки — як назви констант з
перевіркою `CHECK`. Для кожного з'єднання ввімкнено зовнішні ключі, журнал WAL і очікування блокування 5 с.

```mermaid
erDiagram
    archives ||--o{ archive_volumes : "має томи"
    archives ||--o{ checksum_records : "має суми"
    archives ||--o{ test_results : "має тести"
    archives |o--o{ operation_logs : "має операції"
    archives ||--o| shared_archives : "надано в доступ"
    archives ||--o{ transfer_sessions : "передається"
    peers ||--o{ transfer_sessions : "бере участь"
    archives {
        INTEGER id PK
        TEXT name
        TEXT path UK
        TEXT format
        INTEGER size
        INTEGER compression_level
        TEXT comment
        INTEGER is_multi_volume
        TEXT created_at
        TEXT modified_at
        TEXT last_opened_at
    }
    archive_volumes {
        INTEGER id PK
        INTEGER archive_id FK
        INTEGER number
        TEXT path
        INTEGER size
        TEXT checksum
    }
    checksum_records {
        INTEGER id PK
        INTEGER archive_id FK
        TEXT algorithm
        TEXT value
        TEXT calculated_at
        INTEGER is_valid
    }
    test_results {
        INTEGER id PK
        INTEGER archive_id FK
        TEXT tested_at
        TEXT status
        INTEGER damaged_entries
        TEXT message
    }
    operation_logs {
        INTEGER id PK
        INTEGER archive_id FK
        TEXT type
        TEXT started_at
        TEXT finished_at
        TEXT status
        TEXT details
    }
    peers {
        TEXT peer_id PK
        TEXT name
        TEXT ip_address
        INTEGER port
        TEXT last_seen
        INTEGER is_online
    }
    shared_archives {
        INTEGER id PK
        INTEGER archive_id FK
        TEXT shared_at
        TEXT sha256
        INTEGER is_active
    }
    transfer_sessions {
        INTEGER id PK
        INTEGER archive_id FK
        TEXT peer_id FK
        TEXT direction
        TEXT started_at
        INTEGER bytes_transferred
        TEXT status
    }
    settings {
        TEXT key PK
        TEXT value
    }
```

| Таблиця | Призначення |
|---|---|
| `archives` | Архіви, з якими працювала програма; `last_opened_at` дає список нещодавніх |
| `archive_volumes` | Частини розбитого архіву та SHA-256 кожної; пара `archive_id` + `number` унікальна |
| `checksum_records` | Обчислені контрольні суми; `is_valid` порожнє, якщо еталону не було |
| `test_results` | Результати тестування на пошкодження |
| `operation_logs` | Журнал операцій; `archive_id` може бути порожнім (наприклад, невдале створення) |
| `peers` | Знайдені вузли мережі; ключ — UUID вузла |
| `shared_archives` | Позначка спільного доступу, не більше однієї на архів |
| `transfer_sessions` | Сеанси передачі. Поточна версія записує завантаження (`DOWNLOAD`) |
| `settings` | Налаштування «ключ — значення» |

Видалення архіву каскадно видаляє всі залежні рядки (`ON DELETE CASCADE`). Доступ до таблиць ізольовано
патерном Repository: інтерфейси `*Repository` і реалізації `Jdbc*Repository` у пакеті `core.repository`.
