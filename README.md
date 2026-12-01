# TicketHub

Spring Boot ticket reservation application with a static web interface and MongoDB persistence.

## Run locally

Requirements: Java 21, Maven (or the included Maven wrapper), and MongoDB.

From PowerShell:

```powershell
$env:MONGODB_URI = "mongodb://localhost:27017/ticket_reservation_db"
.\mvnw.cmd spring-boot:run
```

Open [http://localhost:8083](http://localhost:8083). The application uses port `8083`.

The database URI can be changed with `MONGODB_URI`. Seed data is disabled by default so normal startup does not add demo accounts or events to MongoDB.

## Optional demo data

Only enable demo seeding when you intentionally want the sample accounts and events in the selected database:

```powershell
$env:MONGODB_URI = "mongodb://localhost:27017/tickethub_demo"
$env:APP_SEED_ENABLED = "true"
.\mvnw.cmd spring-boot:run
```

Sample login credentials:

| Role | Username | Password |
|---|---|---|
| Admin | `admin` | `admin123` |
| Organizer | `organizer` | `organizer123` |
| Customer | `customer` | `customer123` |

Seeding is additive: it creates a demo account only if that username is absent, and creates the sample events only when the events collection is empty. It does not reset or delete existing records. Do not use demo credentials outside a local development database.

## Main features

- Customer registration, login, event search, and ticket reservation management.
- Admin-managed users, events, reservations, and dashboard statistics.
- Organizers can manage their own events and view reservations for those events.
- JWT payload inspector and persisted light/dark theme selection.
- Role checks and record ownership are enforced by the backend, not only the interface.

## Reservation consistency

Seat counts are changed with atomic conditional MongoDB updates. A reservation and its event are stored in separate documents, so the service compensates the seat update if saving the reservation fails instead of using a multi-document transaction. This is suitable for the local lab setup, but compensation is not equivalent to a MongoDB transaction during process crashes or concurrent requests handled by multiple application instances.
