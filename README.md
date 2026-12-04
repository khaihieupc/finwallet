# FinWallet

FinWallet is a digital wallet application built with Java and Spring Boot.

The project aims to provide basic e-wallet features such as:
- User registration and authentication.
- Wallet management.
- Deposit and withdrawal.
- Money transfer between wallets.
- Transaction history.
## Tech Stack

- **Language:** Java 21
- **Framework:** Spring Boot 4.1.3
- **Database:** PostgreSQL 19
- **ORM:** Spring Data JPA / Hibernate
- **Database Migration:** Flyway
- **Build Tool:** Maven
- **Testing:** JUnit 5, Mockito
## Project Structure
```text
src/
├── main/
│   ├── java/
│   │   └── com/example/finwalletapplication/
│   │       ├── user/
│   │       │   ├── controller/
│   │       │   ├── service/
│   │       │   ├── repository/
│   │       │   ├── entity/
│   │       │   └── dto/
│   │       └── FinWalletApplication.java
│   └── resources/
│       ├── db/migration/
│       ├── application.yml
│       ├── application-dev.yml
│       └── application-prod.yml
└── test/
    └── java/
```    

## Requirements

- Java 21
- Maven 3.9+
- PostgreSQL 19

## Database Configuration

Create a PostgreSQL database:

```sql
CREATE DATABASE finwallet;
```
Configure environment variables:
- DB_URL
- DB_USER
- DB_PASSWORD

## Run Application

1. Clone the repository:

   git clone https://github.com/khaihieupc/finwallet.git

2. Navigate to the project directory:

   cd finwallet

3. Set environment variables:
```
   DB_URL=jdbc:postgresql://localhost:5433/finwallet
   DB_USER=postgres
   DB_PASSWORD=your_password
   ```

4. Run the application:

   mvnw.cmd spring-boot:run

## API Documentation

### Health Check

| Method | Endpoint | Description |
|---|---|---|
| GET | /api/health | Check application status |

### User

| Method | Endpoint | Description |
|---|---|---|
| POST | /api/users/register | Register a new user |