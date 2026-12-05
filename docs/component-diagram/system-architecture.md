# Component & System Architecture Diagram

```mermaid
flowchart TB
    subgraph Client["Frontend (Angular 21 Standalone)"]
        UI["Pages (Auth, Admin, Member, AI Coach)"]
        Guards["Auth / Role / Guest Guards + JWT Interceptor"]
    end

    subgraph Backend["Backend (Spring Boot 4.1.2 - Java 25)"]
        Controllers["REST Controllers (/api/**)"]
        Security["Spring Security + JwtAuthenticationFilter"]
        Services["Business Services (@Transactional)"]
        Repos["Spring Data JPA Repositories + Flyway (V1..V6)"]
        Schedulers["Schedulers (Membership & Payment Expiry)"]
    end

    subgraph DataAndExt["Database & External Services"]
        SQL[("Microsoft SQL Server (gym_management)")]
        VietQR["VietQR Image API"]
        SePay["SePay Webhook"]
        ZXing["ZXing QR Library (In-Process)"]
        Gemini["Google Gemini API"]
    end

    UI --> Guards --> Security --> Controllers --> Services --> Repos --> SQL
    Schedulers --> Services
    Services --> VietQR
    SePay -->|Authorization: Apikey| Controllers
    Services --> ZXing
    Services -->|x-goog-api-key| Gemini
```
